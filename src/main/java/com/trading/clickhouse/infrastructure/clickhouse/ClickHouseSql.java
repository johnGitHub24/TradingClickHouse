package com.trading.clickhouse.infrastructure.clickhouse;

import com.trading.clickhouse.domain.CandleInterval;

import java.util.Collections;
import java.util.List;

/**
 * 【職責】ClickHouse 端所有 SQL 的唯一出處（DDL＋查詢），方便單元測試逐字檢查（CH-001）。
 * <p>【技巧】
 * <ul>
 *   <li>使用者值（symbol、時間、日期、limit、tradeId）一律 {@code ?} 參數綁定，絕不字串拼接。</li>
 *   <li>唯一拼進 SQL 的是 {@link CandleInterval#clickHouseInterval()}——來自 enum 白名單，不是使用者字串
 *       （ClickHouse 的 {@code INTERVAL n UNIT} 不能當參數綁定）。</li>
 *   <li>查詢都加 {@code FINAL}：ReplacingMergeTree 的去重發生在背景合併，合併前同 tradeId 可能有兩列；
 *       FINAL 讓查詢當下就只看到一列，結果才正確。代價是查詢較慢，資料量大時可改成定期 OPTIMIZE 或物化彙總表。</li>
 * </ul>
 * <p>【概念】表設計重點見 {@link #CREATE_TRADE_TICKS} 與 {@code docs/資料庫設計.md}。
 */
public final class ClickHouseSql {

    private ClickHouseSql() {
    }

    /**
     * 成交事實表。
     * <ul>
     *   <li>{@code ReplacingMergeTree(ingested_at)}：排序鍵相同的列，合併時只留 ingested_at 最大的一列＝冪等去重。</li>
     *   <li>{@code PARTITION BY toYYYYMM(trade_time)}：月分區；查某天只讀該月、舊資料整區 DROP。</li>
     *   <li>{@code ORDER BY (symbol, trade_time, trade_id)}：稀疏主索引；「某商品某時段」範圍查詢可跳過大段資料。</li>
     *   <li>{@code LowCardinality(String)}：商品代碼種類少，字典編碼後更省空間、GROUP BY 更快。</li>
     *   <li>{@code bloom_filter} on trade_id：trade_id 不在排序鍵前綴，匯入去重查 IN (...) 時靠它跳 granule。</li>
     * </ul>
     */
    public static final String CREATE_TRADE_TICKS = """
            CREATE TABLE IF NOT EXISTS trade_ticks (
                trade_id    String,
                symbol      LowCardinality(String),
                trade_time  DateTime64(3),
                trade_date  Date MATERIALIZED toDate(trade_time),
                price       Decimal(18, 2),
                quantity    UInt32,
                side        Enum8('BUY' = 1, 'SELL' = 2),
                ingested_at DateTime64(3) DEFAULT now64(3),
                INDEX idx_trade_id trade_id TYPE bloom_filter GRANULARITY 4
            )
            ENGINE = ReplacingMergeTree(ingested_at)
            PARTITION BY toYYYYMM(trade_time)
            ORDER BY (symbol, trade_time, trade_id)
            """;

    /** 批次寫入（JDBC batch → 一次 INSERT 多列；ClickHouse 不適合逐筆寫）。 */
    public static final String INSERT_TICK =
            "INSERT INTO trade_ticks (trade_id, symbol, trade_time, price, quantity, side) VALUES (?, ?, ?, ?, ?, ?)";

    /** 每日報表：一次 GROUP BY symbol 同時算 OHLC、量、金額、買賣量、中位數口數。 */
    public static final String DAILY_STATS = """
            SELECT symbol,
                   count()                                   AS trades,
                   sum(quantity)                             AS volume,
                   sum(price * quantity)                     AS turnover,
                   argMin(price, (trade_time, trade_id))     AS open,
                   max(price)                                AS high,
                   min(price)                                AS low,
                   argMax(price, (trade_time, trade_id))     AS close,
                   sumIf(quantity, side = 'BUY')             AS buy_volume,
                   sumIf(quantity, side = 'SELL')            AS sell_volume,
                   quantileExact(0.5)(quantity)              AS median_qty
            FROM trade_ticks FINAL
            WHERE trade_date = ?
            GROUP BY symbol
            ORDER BY symbol
            """;

    /** Top-N 成交金額排行。 */
    public static final String TOP_SYMBOLS = """
            SELECT symbol,
                   sum(price * quantity) AS turnover,
                   sum(quantity)         AS volume,
                   count()               AS trades
            FROM trade_ticks FINAL
            WHERE trade_time >= ? AND trade_time < ?
            GROUP BY symbol
            ORDER BY turnover DESC, symbol
            LIMIT ?
            """;

    /** 全倉摘要（uniqExact＝精確去重計數）。 */
    public static final String SUMMARY = """
            SELECT count()                    AS total,
                   uniqExact(symbol)          AS symbols,
                   toString(min(trade_time))  AS first_time,
                   toString(max(trade_time))  AS last_time
            FROM trade_ticks FINAL
            """;

    /** 有資料的月分區。 */
    public static final String PARTITIONS =
            "SELECT DISTINCT toString(toYYYYMM(trade_time)) AS p FROM trade_ticks ORDER BY p";

    /**
     * 【職責】K 線查詢；週期片段來自白名單 enum。
     * <p>bucket 轉成字串回傳，Java 端用當地時間解析，避免 JDBC 驅動套時區轉換。
     */
    public static String ohlcv(CandleInterval interval) {
        return """
                SELECT toString(toStartOfInterval(trade_time, %s)) AS bucket,
                       argMin(price, (trade_time, trade_id))       AS open,
                       max(price)                                  AS high,
                       min(price)                                  AS low,
                       argMax(price, (trade_time, trade_id))       AS close,
                       sum(quantity)                               AS volume,
                       count()                                     AS trades,
                       sum(price * quantity)                       AS turnover
                FROM trade_ticks FINAL
                WHERE symbol = ? AND trade_time >= ? AND trade_time < ?
                GROUP BY bucket
                ORDER BY bucket
                """.formatted(interval.clickHouseInterval());
    }

    /**
     * 【職責】查哪些 tradeId 已存在（匯入前去重）。
     * <p>【技巧】只產生 n 個 {@code ?}（佔位符個數由程式決定，值仍走綁定）。
     */
    public static String existingTradeIds(int count) {
        if (count <= 0) {
            throw new IllegalArgumentException("count must be > 0");
        }
        return "SELECT trade_id FROM trade_ticks WHERE trade_id IN ("
                + String.join(", ", Collections.nCopies(count, "?")) + ")";
    }

    /** 啟動時要執行的 DDL（冪等）。 */
    public static List<String> schema() {
        return List.of(CREATE_TRADE_TICKS);
    }
}

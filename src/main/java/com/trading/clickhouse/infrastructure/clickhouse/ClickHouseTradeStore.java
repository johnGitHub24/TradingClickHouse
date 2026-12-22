package com.trading.clickhouse.infrastructure.clickhouse;

import com.trading.clickhouse.domain.Candle;
import com.trading.clickhouse.domain.CandleInterval;
import com.trading.clickhouse.domain.StoreSummary;
import com.trading.clickhouse.domain.SymbolDailyStats;
import com.trading.clickhouse.domain.SymbolTurnover;
import com.trading.clickhouse.domain.TradeTick;
import com.trading.clickhouse.infrastructure.TradeAnalyticsStore;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.temporal.ChronoField;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 【職責】真 ClickHouse 實作（{@code clickhouse} profile）：批次 INSERT＋聚合 SQL。
 * <p>【技巧】
 * <ul>
 *   <li>時間一律以字串 {@code yyyy-MM-dd HH:mm:ss.SSS} 綁定／讀回：DateTime64 不帶時區，
 *       ClickHouse 以伺服器時區（compose 設 Asia/Taipei）解讀，等於「交易所當地時間」原樣進出，
 *       避開 JDBC 驅動自作主張的時區換算。</li>
 *   <li>去重分兩層：寫入前查 {@code IN (...)} 擋掉大部分重送（回報 duplicates 準確）；
 *       兩個請求同時送同一 tradeId 時兩邊都可能判「不存在」而各寫一列——這時靠
 *       ReplacingMergeTree＋查詢 {@code FINAL} 保證統計只算一次。</li>
 * </ul>
 * <p>【邊界】不建庫（database 由 compose 的 CLICKHOUSE_DB 建立）；DDL 由 {@link #initSchema()} 冪等執行。
 */
public class ClickHouseTradeStore implements TradeAnalyticsStore {

    /** IN (...) 每次最多帶幾個 tradeId（避免 SQL 過長）。 */
    static final int ID_CHUNK = 1000;

    private static final DateTimeFormatter WRITE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");
    private static final DateTimeFormatter READ = new DateTimeFormatterBuilder()
            .appendPattern("yyyy-MM-dd")
            .optionalStart().appendPattern(" HH:mm:ss")
            .optionalStart().appendFraction(ChronoField.NANO_OF_SECOND, 0, 9, true).optionalEnd()
            .optionalEnd()
            .parseDefaulting(ChronoField.HOUR_OF_DAY, 0)
            .parseDefaulting(ChronoField.MINUTE_OF_HOUR, 0)
            .parseDefaulting(ChronoField.SECOND_OF_MINUTE, 0)
            .toFormatter();

    private final JdbcTemplate jdbc;

    public ClickHouseTradeStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** 執行 {@link ClickHouseSql#schema()}（CREATE ... IF NOT EXISTS，可重複跑）。 */
    public void initSchema() {
        ClickHouseSql.schema().forEach(jdbc::execute);
    }

    @Override
    public String name() {
        return "clickhouse";
    }

    /**
     * 【職責】去重後批次寫入。
     * <p>步驟：① 同批內依 tradeId 去重（保留第一筆）② 分段查已存在的 tradeId ③ 剩下的一次 batch INSERT。
     */
    @Override
    public int insertNew(List<TradeTick> ticks) {
        Map<String, TradeTick> unique = new LinkedHashMap<>();
        for (TradeTick t : ticks) {
            unique.putIfAbsent(t.tradeId(), t);
        }
        if (unique.isEmpty()) {
            return 0;
        }
        Set<String> existing = existingIds(new ArrayList<>(unique.keySet()));
        List<Object[]> rows = new ArrayList<>();
        for (TradeTick t : unique.values()) {
            if (!existing.contains(t.tradeId())) {
                rows.add(new Object[] {t.tradeId(), t.symbol(), t.tradeTime().format(WRITE),
                        t.price(), t.quantity(), t.side().name()});
            }
        }
        if (!rows.isEmpty()) {
            jdbc.batchUpdate(ClickHouseSql.INSERT_TICK, rows);
        }
        return rows.size();
    }

    @Override
    public List<Candle> ohlcv(String symbol, CandleInterval interval, LocalDateTime from, LocalDateTime to) {
        return jdbc.query(ClickHouseSql.ohlcv(interval), (rs, n) -> new Candle(
                        parseTime(rs.getString("bucket")),
                        rs.getBigDecimal("open"), rs.getBigDecimal("high"),
                        rs.getBigDecimal("low"), rs.getBigDecimal("close"),
                        rs.getLong("volume"), rs.getLong("trades"), rs.getBigDecimal("turnover")),
                symbol, from.format(WRITE), to.format(WRITE));
    }

    @Override
    public List<SymbolDailyStats> dailyStats(LocalDate tradeDate) {
        return jdbc.query(ClickHouseSql.DAILY_STATS, (rs, n) -> new SymbolDailyStats(
                        rs.getString("symbol"), rs.getLong("trades"), rs.getLong("volume"),
                        rs.getBigDecimal("turnover"),
                        rs.getBigDecimal("open"), rs.getBigDecimal("high"),
                        rs.getBigDecimal("low"), rs.getBigDecimal("close"),
                        rs.getLong("buy_volume"), rs.getLong("sell_volume"), medianAsLong(rs)),
                tradeDate.toString());
    }

    @Override
    public List<SymbolTurnover> topSymbolsByTurnover(LocalDateTime from, LocalDateTime to, int limit) {
        return jdbc.query(ClickHouseSql.TOP_SYMBOLS, (rs, n) -> new SymbolTurnover(
                        rs.getString("symbol"), rs.getBigDecimal("turnover"),
                        rs.getLong("volume"), rs.getLong("trades")),
                from.format(WRITE), to.format(WRITE), limit);
    }

    @Override
    public StoreSummary summary() {
        List<String> partitions = jdbc.queryForList(ClickHouseSql.PARTITIONS, String.class);
        return jdbc.queryForObject(ClickHouseSql.SUMMARY, (rs, n) -> {
            long total = rs.getLong("total");
            return new StoreSummary(name(), total, rs.getLong("symbols"),
                    total == 0 ? null : parseTime(rs.getString("first_time")),
                    total == 0 ? null : parseTime(rs.getString("last_time")),
                    partitions);
        });
    }

    private Set<String> existingIds(List<String> ids) {
        Set<String> found = new HashSet<>();
        for (int i = 0; i < ids.size(); i += ID_CHUNK) {
            List<String> chunk = ids.subList(i, Math.min(ids.size(), i + ID_CHUNK));
            found.addAll(jdbc.queryForList(ClickHouseSql.existingTradeIds(chunk.size()), String.class,
                    chunk.toArray()));
        }
        return found;
    }

    /** quantileExact 對整數欄回傳同型別，驅動可能給 Long 或 BigDecimal；統一成 long。 */
    private static long medianAsLong(ResultSet rs) throws SQLException {
        BigDecimal v = rs.getBigDecimal("median_qty");
        return v == null ? 0 : v.longValue();
    }

    /** 解析 ClickHouse 的 DateTime64／Date 字串（{@code 2026-12-22 08:45:00.000} 或 {@code 2026-12-22}）。 */
    static LocalDateTime parseTime(String text) {
        return LocalDateTime.parse(text.trim(), READ);
    }
}

package com.trading.clickhouse.infrastructure;

import com.trading.clickhouse.domain.Candle;
import com.trading.clickhouse.domain.CandleInterval;
import com.trading.clickhouse.domain.StoreSummary;
import com.trading.clickhouse.domain.SymbolDailyStats;
import com.trading.clickhouse.domain.SymbolTurnover;
import com.trading.clickhouse.domain.TradeTick;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 【職責】分析倉的儲存埠（port）：寫入成交、回答聚合查詢。只做資料存取，不做業務驗證。
 * <p>【技巧】兩個實作同一份契約測試（{@code TradeAnalyticsStoreContract}）：
 * <ul>
 *   <li>{@code InMemoryColumnarStore}：預設；Java 欄式陣列，免 Docker，進 check。</li>
 *   <li>{@code ClickHouseTradeStore}：{@code clickhouse} profile；ReplacingMergeTree＋FINAL。</li>
 * </ul>
 * <p>【概念】Service 只依賴本介面，所以「換成真 ClickHouse」只換 bean、不改 Service 與 API。
 * 時間窗一律半開區間 {@code [from, to)}，與 ClickHouse {@code trade_time >= ? AND trade_time < ?} 一致。
 */
public interface TradeAnalyticsStore {

    /** 實作代號（memory／clickhouse），顯示在摘要與報表上。 */
    String name();

    /**
     * 【職責】寫入一批成交，同 tradeId 只算一次（已存在或同批重複都略過）。
     *
     * @return 實際新寫入筆數（＝ 送入筆數 − 重複筆數）
     */
    int insertNew(List<TradeTick> ticks);

    /** 某商品、某週期、時間窗 {@code [from, to)} 的 K 線，依時間遞增。 */
    List<Candle> ohlcv(String symbol, CandleInterval interval, LocalDateTime from, LocalDateTime to);

    /** 某交易日每個商品一列的彙總，依 symbol 遞增。 */
    List<SymbolDailyStats> dailyStats(LocalDate tradeDate);

    /** 時間窗 {@code [from, to)} 內成交金額前 {@code limit} 名（金額大→小，同額依 symbol）。 */
    List<SymbolTurnover> topSymbolsByTurnover(LocalDateTime from, LocalDateTime to, int limit);

    /** 全倉摘要。 */
    StoreSummary summary();
}

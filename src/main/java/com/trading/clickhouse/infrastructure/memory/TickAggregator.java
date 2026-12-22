package com.trading.clickhouse.infrastructure.memory;

import com.trading.clickhouse.domain.Candle;
import com.trading.clickhouse.domain.SymbolDailyStats;
import com.trading.clickhouse.domain.TradeSide;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Arrays;

/**
 * 【職責】一組成交的累加器：一次掃描同時算 OHLC、量、金額、買賣量、中位數口數。
 * 給 {@link InMemoryColumnarStore} 用，K 線（每桶一個）與每日報表（每商品一個）共用。
 * <p>【技巧】對照 ClickHouse 聚合函式，一個欄位一個函式：
 * <table border="1">
 *   <caption>累加器欄位 ↔ ClickHouse</caption>
 *   <tr><th>欄位</th><th>ClickHouse</th></tr>
 *   <tr><td>open</td><td>argMin(price, (trade_time, trade_id))</td></tr>
 *   <tr><td>close</td><td>argMax(price, (trade_time, trade_id))</td></tr>
 *   <tr><td>high／low</td><td>max(price)／min(price)</td></tr>
 *   <tr><td>volume／trades</td><td>sum(quantity)／count()</td></tr>
 *   <tr><td>turnover</td><td>sum(price * quantity)</td></tr>
 *   <tr><td>buy／sellVolume</td><td>sumIf(quantity, side = 'BUY'／'SELL')</td></tr>
 *   <tr><td>medianQty</td><td>quantileExact(0.5)(quantity)</td></tr>
 * </table>
 * <p>【概念】open／close 不能用「第一個／最後一個加進來的」：資料可能亂序到達（補檔、重送），
 * 所以要比 (time, tradeId) 取最小／最大，結果才跟到達順序無關。
 */
final class TickAggregator {

    private BigDecimal open;
    private long openTime;
    private String openId;
    private BigDecimal close;
    private long closeTime;
    private String closeId;
    private BigDecimal high;
    private BigDecimal low;
    private long volume;
    private long trades;
    private BigDecimal turnover = BigDecimal.ZERO;
    private long buyVolume;
    private long sellVolume;
    private long[] quantities = new long[16];

    /**
     * 【職責】加入一筆成交。
     *
     * @param time  成交時間（當地時間換算的毫秒）
     * @param id    tradeId（同時間的第二排序鍵）
     * @param price 成交價
     * @param qty   口數
     * @param side  買賣方向
     */
    void add(long time, String id, BigDecimal price, long qty, TradeSide side) {
        // 步驟 1：open／close 依 (time, id) 取最早／最晚，與到達順序無關
        if (open == null || before(time, id, openTime, openId)) {
            open = price;
            openTime = time;
            openId = id;
        }
        if (close == null || before(closeTime, closeId, time, id)) {
            close = price;
            closeTime = time;
            closeId = id;
        }
        // 步驟 2：極值、量、金額
        high = high == null || price.compareTo(high) > 0 ? price : high;
        low = low == null || price.compareTo(low) < 0 ? price : low;
        volume += qty;
        turnover = turnover.add(price.multiply(BigDecimal.valueOf(qty)));
        // 步驟 3：買賣拆量（主動買／主動賣力道）
        if (side == TradeSide.BUY) {
            buyVolume += qty;
        } else {
            sellVolume += qty;
        }
        // 步驟 4：保留每筆口數給中位數（精確分位數需要全部值）
        if (trades == quantities.length) {
            quantities = Arrays.copyOf(quantities, quantities.length * 2);
        }
        quantities[(int) trades] = qty;
        trades++;
    }

    boolean isEmpty() {
        return trades == 0;
    }

    Candle toCandle(LocalDateTime bucketStart) {
        return new Candle(bucketStart, open, high, low, close, volume, trades, turnover);
    }

    SymbolDailyStats toDailyStats(String symbol) {
        return new SymbolDailyStats(symbol, trades, volume, turnover, open, high, low, close,
                buyVolume, sellVolume, medianQty());
    }

    long volume() {
        return volume;
    }

    long trades() {
        return trades;
    }

    BigDecimal turnover() {
        return turnover;
    }

    /**
     * 與 ClickHouse {@code quantileExact(0.5)} 同規則：排序後取索引 {@code floor(0.5 × n)}。
     * 例：口數 1,1,1,2,2,2,3,4（n=8）→ 索引 4 → 2。
     */
    private long medianQty() {
        long[] sorted = Arrays.copyOf(quantities, (int) trades);
        Arrays.sort(sorted);
        return sorted[Math.min(sorted.length - 1, sorted.length / 2)];
    }

    private static boolean before(long t1, String id1, long t2, String id2) {
        return t1 < t2 || (t1 == t2 && id1.compareTo(id2) < 0);
    }
}

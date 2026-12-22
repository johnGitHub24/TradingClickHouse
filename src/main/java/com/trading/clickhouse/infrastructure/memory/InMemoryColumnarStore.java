package com.trading.clickhouse.infrastructure.memory;

import com.trading.clickhouse.domain.Candle;
import com.trading.clickhouse.domain.CandleInterval;
import com.trading.clickhouse.domain.StoreSummary;
import com.trading.clickhouse.domain.SymbolDailyStats;
import com.trading.clickhouse.domain.SymbolTurnover;
import com.trading.clickhouse.domain.TradeSide;
import com.trading.clickhouse.domain.TradeTick;
import com.trading.clickhouse.infrastructure.TradeAnalyticsStore;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/**
 * 【職責】預設的分析倉實作：把成交以「欄式」存在記憶體，並在查詢時聚合（免 Docker，進 check）。
 * <p>【技巧】
 * <ul>
 *   <li><b>欄式（columnar）</b>：同一欄的值放在同一個陣列（times[]、quantities[]、prices…），
 *       不是一筆一個物件。查 K 線只碰 time／price／qty 三欄，其他欄完全不讀——這就是 ClickHouse 快的主因。</li>
 *   <li><b>依 symbol 分片</b>：對應 ClickHouse {@code ORDER BY (symbol, trade_time, …)} 的第一個鍵，
 *       查 TXF 時直接跳過 MTX 的資料。</li>
 *   <li><b>讀寫鎖</b>：寫入（去重＋附加）拿寫鎖，查詢拿讀鎖；多個查詢可並行，寫入時查詢等一下。</li>
 * </ul>
 * <p>【概念】冪等：ClickHouse 沒有唯一索引，靠 ReplacingMergeTree 在背景合併時去重、查詢加 FINAL；
 * 這裡用 {@code tradeIds} 集合在寫入當下擋重複，兩者對外結果相同（同 tradeId 只算一次）。
 * <p>【邊界】單 JVM、重啟即清空；只給 Demo／測試用，正式資料量請用 {@code clickhouse} profile。
 */
public class InMemoryColumnarStore implements TradeAnalyticsStore {

    private static final DateTimeFormatter YYYYMM = DateTimeFormatter.ofPattern("yyyyMM");

    private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();
    /** symbol → 該商品的欄式資料（TreeMap 讓報表天然依 symbol 排序）。 */
    private final Map<String, SymbolColumns> bySymbol = new TreeMap<>();
    /** 已寫入的 tradeId（冪等鍵）。 */
    private final Set<String> tradeIds = new HashSet<>();

    @Override
    public String name() {
        return "memory";
    }

    /**
     * 【職責】去重後附加到各 symbol 的欄位陣列。
     * <p>【技巧】去重與附加在同一把寫鎖內完成：兩個執行緒同時送同一批 tradeId，
     * 只有先拿到鎖的會寫入，後到的全部判為重複（CONC-001）。
     */
    @Override
    public int insertNew(List<TradeTick> ticks) {
        lock.writeLock().lock();
        try {
            int inserted = 0;
            for (TradeTick t : ticks) {
                // Set.add 回 false＝已存在（含同批前面已出現過）→ 略過
                if (!tradeIds.add(t.tradeId())) {
                    continue;
                }
                bySymbol.computeIfAbsent(t.symbol(), s -> new SymbolColumns()).append(t);
                inserted++;
            }
            return inserted;
        } finally {
            lock.writeLock().unlock();
        }
    }

    /**
     * 【職責】只掃指定 symbol 的欄位，依週期切桶累加成 K 線。
     * <p>步驟：① 取該 symbol 分片（不存在＝空結果）② 逐列過濾時間窗 ③ 算桶起點、丟進該桶的累加器
     * ④ TreeMap 依桶起點排序輸出。
     */
    @Override
    public List<Candle> ohlcv(String symbol, CandleInterval interval, LocalDateTime from, LocalDateTime to) {
        long fromMs = toMillis(from);
        long toMs = toMillis(to);
        lock.readLock().lock();
        try {
            SymbolColumns col = bySymbol.get(symbol);
            if (col == null) {
                return List.of();
            }
            TreeMap<LocalDateTime, TickAggregator> buckets = new TreeMap<>();
            for (int i = 0; i < col.size; i++) {
                long t = col.times[i];
                if (t < fromMs || t >= toMs) {
                    continue;
                }
                LocalDateTime bucket = interval.bucketStart(fromMillis(t));
                buckets.computeIfAbsent(bucket, b -> new TickAggregator())
                        .add(t, col.tradeIds.get(i), col.prices.get(i), col.quantities[i], col.side(i));
            }
            List<Candle> out = new ArrayList<>(buckets.size());
            buckets.forEach((start, agg) -> out.add(agg.toCandle(start)));
            return out;
        } finally {
            lock.readLock().unlock();
        }
    }

    @Override
    public List<SymbolDailyStats> dailyStats(LocalDate tradeDate) {
        long fromMs = toMillis(tradeDate.atStartOfDay());
        long toMs = toMillis(tradeDate.plusDays(1).atStartOfDay());
        lock.readLock().lock();
        try {
            List<SymbolDailyStats> out = new ArrayList<>();
            bySymbol.forEach((symbol, col) -> {
                TickAggregator agg = aggregate(col, fromMs, toMs);
                if (!agg.isEmpty()) {
                    out.add(agg.toDailyStats(symbol));
                }
            });
            return out;
        } finally {
            lock.readLock().unlock();
        }
    }

    @Override
    public List<SymbolTurnover> topSymbolsByTurnover(LocalDateTime from, LocalDateTime to, int limit) {
        long fromMs = toMillis(from);
        long toMs = toMillis(to);
        lock.readLock().lock();
        try {
            List<SymbolTurnover> rows = new ArrayList<>();
            bySymbol.forEach((symbol, col) -> {
                TickAggregator agg = aggregate(col, fromMs, toMs);
                if (!agg.isEmpty()) {
                    rows.add(new SymbolTurnover(symbol, agg.turnover(), agg.volume(), agg.trades()));
                }
            });
            // 與 SQL 相同：ORDER BY turnover DESC, symbol LIMIT n
            rows.sort(Comparator.comparing(SymbolTurnover::turnover).reversed()
                    .thenComparing(SymbolTurnover::symbol));
            return rows.subList(0, Math.min(limit, rows.size()));
        } finally {
            lock.readLock().unlock();
        }
    }

    @Override
    public StoreSummary summary() {
        lock.readLock().lock();
        try {
            long min = Long.MAX_VALUE;
            long max = Long.MIN_VALUE;
            Set<String> partitions = new TreeSet<>();
            for (SymbolColumns col : bySymbol.values()) {
                for (int i = 0; i < col.size; i++) {
                    long t = col.times[i];
                    min = Math.min(min, t);
                    max = Math.max(max, t);
                    partitions.add(fromMillis(t).format(YYYYMM));
                }
            }
            boolean empty = tradeIds.isEmpty();
            return new StoreSummary(name(), tradeIds.size(), bySymbol.size(),
                    empty ? null : fromMillis(min), empty ? null : fromMillis(max), List.copyOf(partitions));
        } finally {
            lock.readLock().unlock();
        }
    }

    private static TickAggregator aggregate(SymbolColumns col, long fromMs, long toMs) {
        TickAggregator agg = new TickAggregator();
        for (int i = 0; i < col.size; i++) {
            long t = col.times[i];
            if (t >= fromMs && t < toMs) {
                agg.add(t, col.tradeIds.get(i), col.prices.get(i), col.quantities[i], col.side(i));
            }
        }
        return agg;
    }

    /** 當地時間 → 毫秒（以 UTC 偏移 0 換算，只當排序／比較用，不代表真實 UTC 時刻）。 */
    private static long toMillis(LocalDateTime t) {
        return t.toInstant(ZoneOffset.UTC).toEpochMilli();
    }

    private static LocalDateTime fromMillis(long ms) {
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), ZoneOffset.UTC);
    }

    /**
     * 【職責】單一 symbol 的欄式資料：同一欄一個陣列，第 i 列＝各陣列第 i 格。
     * <p>【技巧】基本型別欄（時間、口數、方向）用 long[]／byte[]，不裝箱；容量不足時倍增。
     */
    private static final class SymbolColumns {
        private final List<String> tradeIds = new ArrayList<>();
        private final List<BigDecimal> prices = new ArrayList<>();
        private long[] times = new long[64];
        private long[] quantities = new long[64];
        private byte[] sides = new byte[64];
        private int size;

        void append(TradeTick t) {
            if (size == times.length) {
                int cap = size * 2;
                times = Arrays.copyOf(times, cap);
                quantities = Arrays.copyOf(quantities, cap);
                sides = Arrays.copyOf(sides, cap);
            }
            times[size] = toMillis(t.tradeTime());
            quantities[size] = t.quantity();
            sides[size] = (byte) t.side().ordinal();
            tradeIds.add(t.tradeId());
            prices.add(t.price());
            size++;
        }

        TradeSide side(int i) {
            return TradeSide.values()[sides[i]];
        }
    }
}

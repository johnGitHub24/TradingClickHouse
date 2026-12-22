package com.trading.clickhouse.application;

import com.trading.clickhouse.common.ApiException;
import com.trading.clickhouse.config.AnalyticsProperties;
import com.trading.clickhouse.domain.TradeSide;
import com.trading.clickhouse.domain.TradeTick;
import com.trading.clickhouse.dto.BulkResponse;
import com.trading.clickhouse.dto.IngestResponse;
import com.trading.clickhouse.dto.SeedResponse;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * 【職責】Demo 資料：①「種子」＝12 筆可手算的教學成交 ②「大量灌入」＝N 筆可重現的隨機漫步成交。
 * <p>【技巧】
 * <ul>
 *   <li>種子 tradeId＝{@code SEED-yyyyMMdd-nn}：同一天再種一次全部重複（inserted=0、duplicates=12），示範冪等。</li>
 *   <li>大量灌入用 {@code new Random(交易日 epochDay)}：同一天同筆數產生完全相同的資料 → 再灌一次也全部重複；
 *       時間均勻分布在 08:45～13:45（日盤 5 小時），方便看 1h／1d K 線。</li>
 * </ul>
 * <p>【概念】種子數字刻意小到能手算（見 {@code docs/名詞小辭典.md}）：
 * TXF 5m 第一根 O=18000 H=18040 L=17995 C=18040 V=14；每日 VWAP 18019.69。
 * 兩條路都走 {@link TradeIngestService#ingestTicks(List)}，與正式 API 匯入同一套分批／去重。
 */
@Service
public class DemoSeedService {

    private static final DateTimeFormatter DAY = DateTimeFormatter.BASIC_ISO_DATE;
    private static final LocalTime SESSION_OPEN = LocalTime.of(8, 45);
    private static final long SESSION_MILLIS = 5L * 60 * 60 * 1000;

    /** 種子：時間、商品、價、口數、方向（TXF 8 筆、MTX 4 筆）。 */
    private static final Object[][] SEED = {
            {"08:45:05", "TXF", "18000", 2, TradeSide.BUY},
            {"08:45:30", "TXF", "18010", 1, TradeSide.SELL},
            {"08:45:50", "TXF", "17995", 3, TradeSide.BUY},
            {"08:46:10", "TXF", "18020", 1, TradeSide.BUY},
            {"08:46:40", "TXF", "18030", 2, TradeSide.SELL},
            {"08:47:15", "TXF", "18025", 4, TradeSide.BUY},
            {"08:49:59", "TXF", "18040", 1, TradeSide.SELL},
            {"08:50:00", "TXF", "18050", 2, TradeSide.BUY},
            {"08:45:10", "MTX", "18002", 5, TradeSide.BUY},
            {"08:45:40", "MTX", "18008", 3, TradeSide.SELL},
            {"08:46:20", "MTX", "18015", 10, TradeSide.BUY},
            {"08:51:00", "MTX", "18020", 4, TradeSide.SELL},
    };

    /** 大量灌入的商品：代碼、起始價、跳動單位（TE 電子期 0.05）。 */
    private static final Object[][] BULK_SYMBOLS = {
            {"TXF", "18000", "1"},
            {"MTX", "18000", "1"},
            {"TE", "900", "0.05"},
    };

    private final TradeIngestService ingestService;
    private final int bulkMaxCount;

    public DemoSeedService(TradeIngestService ingestService, AnalyticsProperties props) {
        this.ingestService = ingestService;
        this.bulkMaxCount = props.bulkMaxCount();
    }

    /**
     * 【職責】寫入 12 筆固定教學成交。
     */
    public SeedResponse seed(LocalDate tradeDate) {
        List<TradeTick> ticks = seedTicks(tradeDate);
        IngestResponse r = ingestService.ingestTicks(ticks);
        return new SeedResponse(tradeDate, r.received(), r.inserted(), r.duplicates(), List.of("TXF", "MTX"));
    }

    /**
     * 【職責】產生並寫入 {@code count} 筆隨機漫步成交，回報寫入耗時與吞吐。
     * <p>步驟：① 檢查 1～bulkMaxCount ② 以交易日為亂數種子產生資料（不計時）③ 計時呼叫匯入。
     */
    public BulkResponse bulk(LocalDate tradeDate, int count) {
        if (count < 1 || count > bulkMaxCount) {
            throw ApiException.badRequest("count must be between 1 and " + bulkMaxCount);
        }
        List<TradeTick> ticks = bulkTicks(tradeDate, count);
        long start = System.nanoTime();
        IngestResponse r = ingestService.ingestTicks(ticks);
        long elapsedMs = Math.max(1, (System.nanoTime() - start) / 1_000_000);
        return new BulkResponse(tradeDate, count, r.inserted(), r.duplicates(), r.batches(), elapsedMs,
                count * 1000L / elapsedMs);
    }

    /** 12 筆種子（儲存層契約測試也拿這份當固定資料）。 */
    public static List<TradeTick> seedTicks(LocalDate tradeDate) {
        String day = tradeDate.format(DAY);
        List<TradeTick> out = new ArrayList<>(SEED.length);
        for (int i = 0; i < SEED.length; i++) {
            Object[] r = SEED[i];
            out.add(new TradeTick(
                    "SEED-%s-%02d".formatted(day, i + 1),
                    (String) r[1],
                    LocalDateTime.of(tradeDate, LocalTime.parse((String) r[0])),
                    new BigDecimal((String) r[2]),
                    (Integer) r[3],
                    (TradeSide) r[4]));
        }
        return out;
    }

    /**
     * 【職責】可重現的隨機漫步成交。
     * <p>【技巧】每個商品各自一條價格路徑：每筆 ±0～3 個跳動單位；口數 1～10 偏小量（平方分布）。
     */
    static List<TradeTick> bulkTicks(LocalDate tradeDate, int count) {
        Random rnd = new Random(tradeDate.toEpochDay());
        String day = tradeDate.format(DAY);
        BigDecimal[] last = new BigDecimal[BULK_SYMBOLS.length];
        for (int s = 0; s < BULK_SYMBOLS.length; s++) {
            last[s] = new BigDecimal((String) BULK_SYMBOLS[s][1]);
        }
        LocalDateTime open = LocalDateTime.of(tradeDate, SESSION_OPEN);
        List<TradeTick> out = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            // 商品權重 50% / 30% / 20%
            int pick = rnd.nextInt(10);
            int s = pick < 5 ? 0 : pick < 8 ? 1 : 2;
            BigDecimal tick = new BigDecimal((String) BULK_SYMBOLS[s][2]);
            BigDecimal next = last[s].add(tick.multiply(BigDecimal.valueOf(rnd.nextInt(7) - 3)));
            if (next.signum() > 0) {
                last[s] = next;
            }
            double u = rnd.nextDouble();
            long qty = 1 + (long) (u * u * 10);
            LocalDateTime time = open.plusNanos((i * SESSION_MILLIS / count) * 1_000_000L);
            out.add(new TradeTick("BULK-%s-%07d".formatted(day, i), (String) BULK_SYMBOLS[s][0], time,
                    last[s], Math.min(qty, 10), rnd.nextBoolean() ? TradeSide.BUY : TradeSide.SELL));
        }
        return out;
    }
}

package com.trading.clickhouse.application;

import com.trading.clickhouse.common.ApiException;
import com.trading.clickhouse.config.AnalyticsProperties;
import com.trading.clickhouse.dto.IngestResponse;
import com.trading.clickhouse.dto.TradeIngestRequest;
import com.trading.clickhouse.dto.TradeTickRequest;
import com.trading.clickhouse.domain.TradeTick;
import com.trading.clickhouse.infrastructure.TradeAnalyticsStore;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * 【職責】成交匯入：正規化 → 分批 → 交給儲存層去重寫入，回報 inserted／duplicates。
 * <p>【技巧】
 * <ul>
 *   <li><b>分批</b>：依 {@code trading.analytics.batch-size} 切段，每段一次寫入。ClickHouse 每次 INSERT
 *       會產生一個 data part，逐筆寫會讓背景合併追不上（"Too many parts"）——所以「少次大批」是硬規則。</li>
 *   <li><b>價格正規化</b>：統一成 2 位小數（對齊 {@code Decimal(18, 2)}），兩種儲存實作輸出的數字格式一致。</li>
 *   <li><b>指標</b>：{@code analytics.ingest.trades{result=inserted|duplicate}} 可在 /actuator/prometheus 看到。</li>
 * </ul>
 * <p>【概念】冪等由儲存層負責（同 tradeId 只算一次），Service 只負責統計與分批；
 * API 匯入與 Demo 種子／大量灌入都走 {@link #ingestTicks(List)} 同一條路。
 */
@Service
public class TradeIngestService {

    private final TradeAnalyticsStore store;
    private final int batchSize;
    private final Counter insertedCounter;
    private final Counter duplicateCounter;

    public TradeIngestService(TradeAnalyticsStore store, AnalyticsProperties props, MeterRegistry meters) {
        this.store = store;
        this.batchSize = Math.max(1, props.batchSize());
        this.insertedCounter = Counter.builder("analytics.ingest.trades").tag("result", "inserted")
                .description("Trades written to the analytics store").register(meters);
        this.duplicateCounter = Counter.builder("analytics.ingest.trades").tag("result", "duplicate")
                .description("Trades skipped because tradeId already exists").register(meters);
    }

    /**
     * 【職責】API 入口：把已通過 @Valid 的請求轉成領域物件後匯入。
     */
    public IngestResponse ingest(TradeIngestRequest request) {
        List<TradeTick> ticks = request.trades().stream().map(TradeIngestService::toTick).toList();
        return ingestTicks(ticks);
    }

    /**
     * 【職責】分批寫入並彙總結果。
     * <p>步驟：① 正規化價格 ② 每 batchSize 筆一段呼叫 {@code store.insertNew}
     * ③ duplicates＝收到 − 寫入 ④ 更新 Prometheus 計數器。
     */
    public IngestResponse ingestTicks(List<TradeTick> ticks) {
        int inserted = 0;
        int batches = 0;
        for (int i = 0; i < ticks.size(); i += batchSize) {
            List<TradeTick> chunk = new ArrayList<>(Math.min(batchSize, ticks.size() - i));
            for (TradeTick t : ticks.subList(i, Math.min(ticks.size(), i + batchSize))) {
                chunk.add(normalize(t));
            }
            inserted += store.insertNew(chunk);
            batches++;
        }
        int duplicates = ticks.size() - inserted;
        insertedCounter.increment(inserted);
        duplicateCounter.increment(duplicates);
        return new IngestResponse(ticks.size(), inserted, duplicates, batches, store.name());
    }

    private static TradeTick toTick(TradeTickRequest r) {
        return new TradeTick(r.tradeId(), r.symbol(), r.tradeTime(), r.price(), r.quantity(), r.side());
    }

    /** 價格統一 2 位小數；超過 2 位視為輸入錯誤（API 端已有 @Digits，這裡擋程式內部呼叫）。 */
    private static TradeTick normalize(TradeTick t) {
        BigDecimal price;
        try {
            price = t.price().setScale(2, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException e) {
            throw ApiException.badRequest("price has more than 2 decimals: " + t.tradeId());
        }
        return new TradeTick(t.tradeId(), t.symbol(), t.tradeTime(), price, t.quantity(), t.side());
    }
}

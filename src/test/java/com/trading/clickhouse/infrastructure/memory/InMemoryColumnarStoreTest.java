package com.trading.clickhouse.infrastructure.memory;

import com.trading.clickhouse.domain.StoreSummary;
import com.trading.clickhouse.domain.TradeSide;
import com.trading.clickhouse.domain.TradeTick;
import com.trading.clickhouse.infrastructure.TradeAnalyticsStore;
import com.trading.clickhouse.infrastructure.TradeAnalyticsStoreContract;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 【職責】記憶體欄式儲存：跑共用契約＋本實作專屬的併發與摘要測試。
 */
@DisplayName("InMemoryColumnarStore unit (contract + CONC-001)")
class InMemoryColumnarStoreTest extends TradeAnalyticsStoreContract {

    @Override
    protected TradeAnalyticsStore newStore() {
        return new InMemoryColumnarStore();
    }

    @Test
    @DisplayName("CONC-001 8 條執行緒同時寫同一批 500 筆 → 合計只寫入 500 筆")
    void concurrentSameBatch_insertsOnce() throws Exception {
        List<TradeTick> batch = new ArrayList<>();
        for (int i = 0; i < 500; i++) {
            batch.add(new TradeTick("CONC-" + i, "TE", day.atTime(10, 0).plusSeconds(i),
                    new BigDecimal("900.05"), 1, TradeSide.BUY));
        }
        ExecutorService pool = Executors.newFixedThreadPool(8);
        CountDownLatch gun = new CountDownLatch(1);
        try {
            List<Future<Integer>> results = new ArrayList<>();
            for (int t = 0; t < 8; t++) {
                results.add(pool.submit(() -> {
                    gun.await();
                    return store.insertNew(batch);
                }));
            }
            gun.countDown();
            int total = 0;
            for (Future<Integer> f : results) {
                total += f.get();
            }
            assertThat(total).isEqualTo(500);
        } finally {
            pool.shutdownNow();
        }
        assertThat(store.dailyStats(day)).filteredOn(s -> s.symbol().equals("TE"))
                .singleElement().satisfies(s -> assertThat(s.trades()).isEqualTo(500));
    }

    @Test
    @DisplayName("摘要：總筆數、商品數、首末時間、月分區")
    void summary() {
        StoreSummary s = store.summary();
        assertThat(s.store()).isEqualTo("memory");
        assertThat(s.totalTrades()).isEqualTo(12);
        assertThat(s.symbolCount()).isEqualTo(2);
        assertThat(s.firstTradeTime()).isEqualTo(at("08:45:05"));
        assertThat(s.lastTradeTime()).isEqualTo(at("08:51:00"));
        assertThat(s.partitions()).containsExactly("%d%02d".formatted(day.getYear(), day.getMonthValue()));
    }

    @Test
    @DisplayName("空倉摘要：0 筆、時間為 null")
    void emptySummary() {
        StoreSummary s = new InMemoryColumnarStore().summary();
        assertThat(s.totalTrades()).isZero();
        assertThat(s.firstTradeTime()).isNull();
        assertThat(s.partitions()).isEmpty();
    }
}

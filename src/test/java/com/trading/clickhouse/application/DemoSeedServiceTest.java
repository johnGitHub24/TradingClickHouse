package com.trading.clickhouse.application;

import com.trading.clickhouse.common.ApiException;
import com.trading.clickhouse.domain.TradeTick;
import com.trading.clickhouse.dto.BulkResponse;
import com.trading.clickhouse.dto.SeedResponse;
import com.trading.clickhouse.infrastructure.memory.InMemoryColumnarStore;
import com.trading.clickhouse.support.TestProps;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 【職責】SEED-001／BULK-001（單元）：種子固定 12 筆且冪等；大量灌入可重現、在日盤時段內、上限守門。
 */
@DisplayName("DemoSeedService unit (SEED-001/BULK-001)")
class DemoSeedServiceTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 22);
    private DemoSeedService service;

    @BeforeEach
    void setUp() {
        TradeIngestService ingest = new TradeIngestService(new InMemoryColumnarStore(), TestProps.of(1000, 5000, 5000),
                new SimpleMeterRegistry());
        service = new DemoSeedService(ingest, TestProps.of(1000, 5000, 5000));
    }

    @Test
    @DisplayName("SEED-001 第一次 12 筆寫入；同日第二次 inserted=0、duplicates=12")
    void seed_isIdempotent() {
        SeedResponse first = service.seed(DAY);
        SeedResponse second = service.seed(DAY);

        assertThat(first.inserted()).isEqualTo(12);
        assertThat(second.inserted()).isZero();
        assertThat(second.duplicates()).isEqualTo(12);
        assertThat(first.symbols()).containsExactly("TXF", "MTX");
    }

    @Test
    @DisplayName("SEED-001 種子 tradeId＝SEED-yyyyMMdd-nn；TXF 8 筆、MTX 4 筆")
    void seedTicks_shape() {
        List<TradeTick> ticks = DemoSeedService.seedTicks(DAY);
        assertThat(ticks).hasSize(12);
        assertThat(ticks.get(0).tradeId()).isEqualTo("SEED-20261222-01");
        assertThat(ticks).filteredOn(t -> t.symbol().equals("TXF")).hasSize(8);
        assertThat(ticks).filteredOn(t -> t.symbol().equals("MTX")).hasSize(4);
    }

    @Test
    @DisplayName("BULK-001 同日同筆數產生的資料完全相同；時間落在 08:45～13:45；價格 > 0")
    void bulkTicks_reproducible() {
        List<TradeTick> a = DemoSeedService.bulkTicks(DAY, 3000);
        List<TradeTick> b = DemoSeedService.bulkTicks(DAY, 3000);

        assertThat(a).isEqualTo(b);
        assertThat(a).allSatisfy(t -> {
            assertThat(t.tradeTime()).isAfterOrEqualTo(DAY.atTime(8, 45)).isBefore(DAY.atTime(13, 45));
            assertThat(t.price().signum()).isPositive();
            assertThat(t.quantity()).isBetween(1L, 10L);
        });
        assertThat(a).extracting(TradeTick::symbol).contains("TXF", "MTX", "TE");
    }

    @Test
    @DisplayName("BULK-001 灌入 3000 → inserted=3000、3 批；再灌一次全部重複；超過上限 → 400")
    void bulk_insertAndGuard() {
        BulkResponse r = service.bulk(DAY, 3000);
        assertThat(r.inserted()).isEqualTo(3000);
        assertThat(r.batches()).isEqualTo(3);
        assertThat(r.elapsedMs()).isPositive();

        assertThat(service.bulk(DAY, 3000).duplicates()).isEqualTo(3000);
        assertThatThrownBy(() -> service.bulk(DAY, 5001)).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> service.bulk(DAY, 0)).isInstanceOf(ApiException.class);
    }
}

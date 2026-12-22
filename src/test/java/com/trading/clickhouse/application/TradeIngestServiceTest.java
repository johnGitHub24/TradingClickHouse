package com.trading.clickhouse.application;

import com.trading.clickhouse.common.ApiException;
import com.trading.clickhouse.domain.TradeSide;
import com.trading.clickhouse.domain.TradeTick;
import com.trading.clickhouse.dto.IngestResponse;
import com.trading.clickhouse.dto.TradeIngestRequest;
import com.trading.clickhouse.dto.TradeTickRequest;
import com.trading.clickhouse.infrastructure.TradeAnalyticsStore;
import com.trading.clickhouse.infrastructure.memory.InMemoryColumnarStore;
import com.trading.clickhouse.support.TestProps;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 【職責】INGEST-001／002（單元）：分批、價格正規化、inserted／duplicates 統計、Prometheus 計數。
 */
@DisplayName("TradeIngestService unit (INGEST-001/002)")
class TradeIngestServiceTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 22);

    @Test
    @SuppressWarnings("unchecked")
    @DisplayName("INGEST-001 12 筆、batchSize=5 → 分 3 批（5+5+2）送儲存層；價格統一 2 位小數")
    void ingest_chunksByBatchSize() {
        TradeAnalyticsStore store = mock(TradeAnalyticsStore.class);
        when(store.insertNew(anyList())).thenAnswer(inv -> ((List<?>) inv.getArgument(0)).size());
        when(store.name()).thenReturn("mock");
        TradeIngestService service = new TradeIngestService(store, TestProps.of(5, 5000, 1000), new SimpleMeterRegistry());

        IngestResponse r = service.ingestTicks(DemoSeedService.seedTicks(DAY));

        assertThat(r).isEqualTo(new IngestResponse(12, 12, 0, 3, "mock"));
        ArgumentCaptor<List<TradeTick>> batches = ArgumentCaptor.forClass(List.class);
        verify(store, times(3)).insertNew(batches.capture());
        assertThat(batches.getAllValues()).extracting(List::size).containsExactly(5, 5, 2);
        assertThat(batches.getAllValues().get(0).get(0).price()).isEqualTo(new BigDecimal("18000.00"));
    }

    @Test
    @DisplayName("INGEST-002 同一批再送一次 → inserted=0、duplicates=12；Prometheus 計數同步")
    void ingest_twice_isIdempotent() {
        SimpleMeterRegistry meters = new SimpleMeterRegistry();
        TradeIngestService service = new TradeIngestService(new InMemoryColumnarStore(), TestProps.defaults(), meters);

        assertThat(service.ingestTicks(DemoSeedService.seedTicks(DAY)).inserted()).isEqualTo(12);
        IngestResponse again = service.ingestTicks(DemoSeedService.seedTicks(DAY));

        assertThat(again.inserted()).isZero();
        assertThat(again.duplicates()).isEqualTo(12);
        assertThat(meters.get("analytics.ingest.trades").tag("result", "inserted").counter().count()).isEqualTo(12);
        assertThat(meters.get("analytics.ingest.trades").tag("result", "duplicate").counter().count()).isEqualTo(12);
    }

    @Test
    @DisplayName("INGEST-001 API 請求 → 領域物件：欄位一一對應")
    void ingest_fromRequest() {
        TradeIngestService service = new TradeIngestService(new InMemoryColumnarStore(), TestProps.defaults(),
                new SimpleMeterRegistry());
        TradeIngestRequest req = new TradeIngestRequest(List.of(
                new TradeTickRequest("API-1", "TXF", LocalDateTime.parse("2026-12-22T09:00:00"),
                        new BigDecimal("18100.5"), 3, TradeSide.BUY)));

        IngestResponse r = service.ingest(req);

        assertThat(r.received()).isEqualTo(1);
        assertThat(r.inserted()).isEqualTo(1);
        assertThat(r.store()).isEqualTo("memory");
    }

    @Test
    @DisplayName("INGEST-003 程式內部送 3 位小數價格 → 400（不默默截斷）")
    void ingest_rejectsTooManyDecimals() {
        TradeIngestService service = new TradeIngestService(new InMemoryColumnarStore(), TestProps.defaults(),
                new SimpleMeterRegistry());
        TradeTick bad = new TradeTick("BAD-1", "TE", LocalDateTime.parse("2026-12-22T09:00:00"),
                new BigDecimal("900.125"), 1, TradeSide.BUY);

        assertThatThrownBy(() -> service.ingestTicks(List.of(bad)))
                .isInstanceOf(ApiException.class).hasMessageContaining("2 decimals");
    }
}

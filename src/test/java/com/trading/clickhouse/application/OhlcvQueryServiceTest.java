package com.trading.clickhouse.application;

import com.trading.clickhouse.common.ApiException;
import com.trading.clickhouse.dto.OhlcvResponse;
import com.trading.clickhouse.infrastructure.memory.InMemoryColumnarStore;
import com.trading.clickhouse.support.TestProps;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 【職責】OHLCV-001／003（單元）：正常查詢回顯條件；三道守門（週期白名單、時間窗、根數上限）回 400。
 */
@DisplayName("OhlcvQueryService unit (OHLCV-001/003)")
class OhlcvQueryServiceTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 22);
    private InMemoryColumnarStore store;
    private OhlcvQueryService service;

    @BeforeEach
    void setUp() {
        store = new InMemoryColumnarStore();
        store.insertNew(DemoSeedService.seedTicks(DAY));
        service = new OhlcvQueryService(store, TestProps.of(5000, 100, 1000));
    }

    @Test
    @DisplayName("OHLCV-001 5m 查詢：回顯 symbol／interval／store，2 根 K 棒")
    void query_ok() {
        OhlcvResponse r = service.query("TXF", "5m", DAY.atTime(8, 45), DAY.atTime(9, 0));

        assertThat(r.symbol()).isEqualTo("TXF");
        assertThat(r.interval()).isEqualTo("5m");
        assertThat(r.store()).isEqualTo("memory");
        assertThat(r.candles()).hasSize(2);
        assertThat(r.candles().get(0).close()).isEqualByComparingTo("18040");
    }

    @Test
    @DisplayName("OHLCV-003 非白名單週期 → 400")
    void query_badInterval() {
        assertThatThrownBy(() -> service.query("TXF", "2m", DAY.atTime(8, 45), DAY.atTime(9, 0)))
                .isInstanceOf(ApiException.class).hasMessageContaining("unsupported interval");
    }

    @Test
    @DisplayName("OHLCV-003 from ≥ to → 400；小寫 symbol → 400")
    void query_badWindowOrSymbol() {
        LocalDateTime t = DAY.atTime(9, 0);
        assertThatThrownBy(() -> service.query("TXF", "1m", t, t))
                .isInstanceOf(ApiException.class).hasMessageContaining("from must be before to");
        assertThatThrownBy(() -> service.query("txf", "1m", DAY.atTime(8, 45), t))
                .isInstanceOf(ApiException.class).hasMessageContaining("invalid symbol");
    }

    @Test
    @DisplayName("OHLCV-003 查詢保護：maxCandles=100，1m 查 2 小時（120 根）→ 400；改 5m（24 根）→ OK")
    void query_tooManyCandles() {
        assertThatThrownBy(() -> service.query("TXF", "1m", DAY.atTime(8, 0), DAY.atTime(10, 0)))
                .isInstanceOf(ApiException.class).hasMessageContaining("120 candles > max 100");
        assertThat(service.query("TXF", "5m", DAY.atTime(8, 0), DAY.atTime(10, 0)).candles()).hasSize(2);
    }
}

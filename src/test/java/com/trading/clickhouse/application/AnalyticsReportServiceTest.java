package com.trading.clickhouse.application;

import com.trading.clickhouse.common.ApiException;
import com.trading.clickhouse.dto.DailyReportResponse;
import com.trading.clickhouse.dto.DailyReportRow;
import com.trading.clickhouse.dto.TopSymbolsResponse;
import com.trading.clickhouse.infrastructure.memory.InMemoryColumnarStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 【職責】REPORT-001／STATS-001（單元）：VWAP 計算與捨入、Top-N 參數守門、摘要委派。
 */
@DisplayName("AnalyticsReportService unit (REPORT-001/STATS-001)")
class AnalyticsReportServiceTest {

    private static final LocalDate DAY = LocalDate.of(2026, 12, 22);
    private AnalyticsReportService service;

    @BeforeEach
    void setUp() {
        InMemoryColumnarStore store = new InMemoryColumnarStore();
        store.insertNew(DemoSeedService.seedTicks(DAY));
        service = new AnalyticsReportService(store);
    }

    @Test
    @DisplayName("REPORT-001 VWAP：TXF 288315÷16=18019.6875→18019.69；MTX 396264÷22=18012.00")
    void dailyReport_vwap() {
        DailyReportResponse r = service.dailyReport(DAY);

        assertThat(r.store()).isEqualTo("memory");
        assertThat(r.rows()).extracting(DailyReportRow::symbol).containsExactly("MTX", "TXF");
        assertThat(r.rows().get(0).vwap()).isEqualTo(new BigDecimal("18012.00"));
        assertThat(r.rows().get(1).vwap()).isEqualTo(new BigDecimal("18019.69"));
        assertThat(service.dailyReport(DAY.plusDays(1)).rows()).isEmpty();
    }

    @Test
    @DisplayName("REPORT-001 VWAP 捨入 HALF_UP；volume=0 回 0.00")
    void vwap_rounding() {
        assertThat(AnalyticsReportService.vwap(new BigDecimal("10"), 3)).isEqualTo(new BigDecimal("3.33"));
        assertThat(AnalyticsReportService.vwap(new BigDecimal("20"), 3)).isEqualTo(new BigDecimal("6.67"));
        assertThat(AnalyticsReportService.vwap(BigDecimal.ZERO, 0)).isEqualTo(new BigDecimal("0.00"));
    }

    @Test
    @DisplayName("STATS-001 Top-N：limit=1 只回 MTX；limit 0／51、from≥to → 400")
    void topSymbols() {
        TopSymbolsResponse r = service.topSymbols(DAY.atStartOfDay(), DAY.plusDays(1).atStartOfDay(), 1);
        assertThat(r.rows()).singleElement().satisfies(row -> assertThat(row.symbol()).isEqualTo("MTX"));

        assertThatThrownBy(() -> service.topSymbols(DAY.atStartOfDay(), DAY.plusDays(1).atStartOfDay(), 0))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> service.topSymbols(DAY.atStartOfDay(), DAY.plusDays(1).atStartOfDay(), 51))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> service.topSymbols(DAY.atStartOfDay(), DAY.atStartOfDay(), 5))
                .isInstanceOf(ApiException.class);
    }

    @Test
    @DisplayName("摘要委派儲存層：12 筆、2 商品")
    void summary() {
        assertThat(service.summary().totalTrades()).isEqualTo(12);
        assertThat(service.summary().symbolCount()).isEqualTo(2);
    }
}

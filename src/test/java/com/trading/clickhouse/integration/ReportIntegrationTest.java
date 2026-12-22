package com.trading.clickhouse.integration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 【職責】REPORT-001／STATS-001 整合：每日報表（VWAP、買賣量、中位數）、Top-N、倉庫摘要。
 * <p>【技巧】本類別專用交易日 2040-03-04；摘要的總筆數受其他整合測試影響，只斷言下限與分區。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Tag("integration")
@DisplayName("Report integration (REPORT-001/STATS-001)")
class ReportIntegrationTest {

    private static final String DAY = "2040-03-04";

    @Autowired
    MockMvc mockMvc;

    @BeforeEach
    void seed() throws Exception {
        mockMvc.perform(post("/api/v1/demo/seed").param("tradeDate", DAY)).andExpect(status().isOk());
    }

    @Test
    @DisplayName("REPORT-001: daily report per symbol with VWAP, buy/sell volume and median quantity")
    void dailyReport() throws Exception {
        mockMvc.perform(get("/api/v1/reports/daily").param("tradeDate", DAY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tradeDate").value(DAY))
                .andExpect(jsonPath("$.rows.length()").value(2))
                .andExpect(jsonPath("$.rows[0].symbol").value("MTX"))
                .andExpect(jsonPath("$.rows[0].volume").value(22))
                .andExpect(jsonPath("$.rows[0].turnover").value(396264))
                .andExpect(jsonPath("$.rows[0].vwap").value(18012.00))
                .andExpect(jsonPath("$.rows[0].medianQty").value(5))
                .andExpect(jsonPath("$.rows[1].symbol").value("TXF"))
                .andExpect(jsonPath("$.rows[1].trades").value(8))
                .andExpect(jsonPath("$.rows[1].volume").value(16))
                .andExpect(jsonPath("$.rows[1].turnover").value(288315))
                .andExpect(jsonPath("$.rows[1].vwap").value(18019.69))
                .andExpect(jsonPath("$.rows[1].open").value(18000))
                .andExpect(jsonPath("$.rows[1].high").value(18050))
                .andExpect(jsonPath("$.rows[1].low").value(17995))
                .andExpect(jsonPath("$.rows[1].close").value(18050))
                .andExpect(jsonPath("$.rows[1].buyVolume").value(12))
                .andExpect(jsonPath("$.rows[1].sellVolume").value(4))
                .andExpect(jsonPath("$.rows[1].medianQty").value(2));
    }

    @Test
    @DisplayName("REPORT-001: a day without trades returns empty rows")
    void dailyReport_emptyDay() throws Exception {
        mockMvc.perform(get("/api/v1/reports/daily").param("tradeDate", "2040-03-05"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rows.length()").value(0));
    }

    @Test
    @DisplayName("STATS-001: top symbols by turnover (MTX > TXF) and limit guard")
    void topSymbols() throws Exception {
        mockMvc.perform(get("/api/v1/stats/top-symbols")
                        .param("from", DAY + "T00:00:00").param("to", "2040-03-05T00:00:00"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.limit").value(5))
                .andExpect(jsonPath("$.rows.length()").value(2))
                .andExpect(jsonPath("$.rows[0].symbol").value("MTX"))
                .andExpect(jsonPath("$.rows[0].turnover").value(396264))
                .andExpect(jsonPath("$.rows[1].symbol").value("TXF"));

        mockMvc.perform(get("/api/v1/stats/top-symbols")
                        .param("from", DAY + "T00:00:00").param("to", "2040-03-05T00:00:00").param("limit", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rows.length()").value(1));

        mockMvc.perform(get("/api/v1/stats/top-symbols")
                        .param("from", DAY + "T00:00:00").param("to", "2040-03-05T00:00:00").param("limit", "51"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("STATS-001: store summary lists the month partition of seeded data")
    void summary() throws Exception {
        mockMvc.perform(get("/api/v1/stats/summary"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.store").value("memory"))
                .andExpect(jsonPath("$.totalTrades").value(greaterThanOrEqualTo(12)))
                .andExpect(jsonPath("$.partitions").value(hasItem("204003")));
    }
}

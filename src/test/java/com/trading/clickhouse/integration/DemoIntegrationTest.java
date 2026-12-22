package com.trading.clickhouse.integration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.greaterThan;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 【職責】SEED-001／BULK-001 整合：種子冪等、大量灌入分批與冪等、筆數上限。
 * <p>【技巧】種子用 2040-04-05、大量灌入用 2040-04-06，互不干擾。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Tag("integration")
@DisplayName("Demo integration (SEED-001/BULK-001)")
class DemoIntegrationTest {

    @Autowired
    MockMvc mockMvc;

    @Test
    @DisplayName("SEED-001: seed twice on the same day → 12 inserted, then 12 duplicates")
    void seed_isIdempotent() throws Exception {
        mockMvc.perform(post("/api/v1/demo/seed").param("tradeDate", "2040-04-05"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.received").value(12))
                .andExpect(jsonPath("$.inserted").value(12))
                .andExpect(jsonPath("$.duplicates").value(0))
                .andExpect(jsonPath("$.symbols[0]").value("TXF"));
        mockMvc.perform(post("/api/v1/demo/seed").param("tradeDate", "2040-04-05"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inserted").value(0))
                .andExpect(jsonPath("$.duplicates").value(12));
    }

    @Test
    @DisplayName("BULK-001: 12000 ticks in 3 batches, rerun is all duplicates, 1h candles cover the session")
    void bulk_batchesAndIdempotent() throws Exception {
        mockMvc.perform(post("/api/v1/demo/bulk").param("tradeDate", "2040-04-06").param("count", "12000"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.requested").value(12000))
                .andExpect(jsonPath("$.inserted").value(12000))
                .andExpect(jsonPath("$.batches").value(3))
                .andExpect(jsonPath("$.ticksPerSecond").value(greaterThan(0)));
        mockMvc.perform(post("/api/v1/demo/bulk").param("tradeDate", "2040-04-06").param("count", "12000"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inserted").value(0))
                .andExpect(jsonPath("$.duplicates").value(12000));

        // 08:45～13:45 → 1h 桶：08、09、10、11、12、13 共 6 根
        mockMvc.perform(get("/api/v1/ohlcv").param("symbol", "TXF").param("interval", "1h")
                        .param("from", "2040-04-06T00:00:00").param("to", "2040-04-07T00:00:00"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.candles.length()").value(6))
                .andExpect(jsonPath("$.candles[0].bucketStart").value("2040-04-06T08:00:00"));
        mockMvc.perform(get("/api/v1/reports/daily").param("tradeDate", "2040-04-06"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rows.length()").value(3));
    }

    @Test
    @DisplayName("BULK-001: count outside 1..200000 → 400")
    void bulk_countGuard() throws Exception {
        mockMvc.perform(post("/api/v1/demo/bulk").param("tradeDate", "2040-04-07").param("count", "0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(containsString("count must be between 1 and 200000")));
        mockMvc.perform(post("/api/v1/demo/bulk").param("tradeDate", "2040-04-07").param("count", "200001"))
                .andExpect(status().isBadRequest());
    }
}

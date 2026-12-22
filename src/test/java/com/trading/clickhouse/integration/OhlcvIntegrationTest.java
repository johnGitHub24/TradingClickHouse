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

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 【職責】OHLCV-001～003 整合：種子 → GET /api/v1/ohlcv，數字與單元層（契約測試）一致。
 * <p>【技巧】本類別專用交易日 2040-02-03；{@code @BeforeEach} 每次都種一次（冪等，重複無副作用）。
 * <p>【概念】時間窗是半開區間 [from, to)；08:50:00 屬於新的一根 5m K 線。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Tag("integration")
@DisplayName("OHLCV integration (OHLCV-001/002/003)")
class OhlcvIntegrationTest {

    private static final String DAY = "2040-02-03";

    @Autowired
    MockMvc mockMvc;

    @BeforeEach
    void seed() throws Exception {
        mockMvc.perform(post("/api/v1/demo/seed").param("tradeDate", DAY)).andExpect(status().isOk());
    }

    @Test
    @DisplayName("OHLCV-001: TXF 1m candles match the hand-calculated seed")
    void oneMinute_matchesSeed() throws Exception {
        mockMvc.perform(get("/api/v1/ohlcv")
                        .param("symbol", "TXF").param("interval", "1m")
                        .param("from", DAY + "T00:00:00").param("to", "2040-02-04T00:00:00"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.interval").value("1m"))
                .andExpect(jsonPath("$.store").value("memory"))
                .andExpect(jsonPath("$.candles.length()").value(5))
                .andExpect(jsonPath("$.candles[0].bucketStart").value(DAY + "T08:45:00"))
                .andExpect(jsonPath("$.candles[0].open").value(18000))
                .andExpect(jsonPath("$.candles[0].high").value(18010))
                .andExpect(jsonPath("$.candles[0].low").value(17995))
                .andExpect(jsonPath("$.candles[0].close").value(17995))
                .andExpect(jsonPath("$.candles[0].volume").value(6))
                .andExpect(jsonPath("$.candles[0].trades").value(3))
                .andExpect(jsonPath("$.candles[4].bucketStart").value(DAY + "T08:50:00"))
                .andExpect(jsonPath("$.candles[4].volume").value(2));
    }

    @Test
    @DisplayName("OHLCV-002: TXF 5m — 08:49:59 stays in 08:45, 08:50:00 opens a new candle")
    void fiveMinute_bucketBoundary() throws Exception {
        mockMvc.perform(get("/api/v1/ohlcv")
                        .param("symbol", "TXF").param("interval", "5m")
                        .param("from", DAY + "T08:45:00").param("to", DAY + "T09:00:00"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.candles.length()").value(2))
                .andExpect(jsonPath("$.candles[0].open").value(18000))
                .andExpect(jsonPath("$.candles[0].high").value(18040))
                .andExpect(jsonPath("$.candles[0].close").value(18040))
                .andExpect(jsonPath("$.candles[0].volume").value(14))
                .andExpect(jsonPath("$.candles[0].trades").value(7))
                .andExpect(jsonPath("$.candles[0].turnover").value(252215))
                .andExpect(jsonPath("$.candles[1].open").value(18050));
    }

    @Test
    @DisplayName("OHLCV-002: half-open window excludes the tick exactly at 'to'")
    void halfOpenWindow() throws Exception {
        mockMvc.perform(get("/api/v1/ohlcv")
                        .param("symbol", "TXF").param("interval", "1d")
                        .param("from", DAY + "T08:45:00").param("to", DAY + "T08:50:00"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.candles.length()").value(1))
                .andExpect(jsonPath("$.candles[0].volume").value(14));
    }

    @Test
    @DisplayName("OHLCV-003: query protection and parameter validation → 400")
    void guards_return400() throws Exception {
        mockMvc.perform(get("/api/v1/ohlcv").param("symbol", "TXF").param("interval", "1m")
                        .param("from", "2040-02-01T00:00:00").param("to", "2040-02-08T00:00:00"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(containsString("10080 candles > max 5000")));
        mockMvc.perform(get("/api/v1/ohlcv").param("symbol", "TXF").param("interval", "2m")
                        .param("from", DAY + "T00:00:00").param("to", "2040-02-04T00:00:00"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(containsString("unsupported interval")));
        mockMvc.perform(get("/api/v1/ohlcv").param("symbol", "TXF").param("interval", "1m")
                        .param("from", DAY + "T09:00:00").param("to", DAY + "T09:00:00"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/ohlcv").param("symbol", "txf; DROP").param("interval", "1m")
                        .param("from", DAY + "T00:00:00").param("to", "2040-02-04T00:00:00"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(containsString("invalid symbol")));
        mockMvc.perform(get("/api/v1/ohlcv").param("symbol", "TXF").param("interval", "1m")
                        .param("from", "2040/02/03").param("to", "2040-02-04T00:00:00"))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("OHLCV-001: unknown symbol returns empty candles (not 404)")
    void unknownSymbol_empty() throws Exception {
        mockMvc.perform(get("/api/v1/ohlcv").param("symbol", "ZZZ").param("interval", "5m")
                        .param("from", DAY + "T00:00:00").param("to", "2040-02-04T00:00:00"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.candles.length()").value(0));
    }
}

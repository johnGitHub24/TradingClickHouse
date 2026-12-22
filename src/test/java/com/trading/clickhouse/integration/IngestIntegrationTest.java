package com.trading.clickhouse.integration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 【職責】INGEST-001～003 整合：真 HTTP（MockMvc）→ Controller → Service → memory 分析倉。
 * <p>【技巧】本類別專用交易日 2040-01-02，不受其他整合測試（共用同一個 Spring context）影響。
 * <p>【概念】重送回 200 並計入 duplicates（冪等，不報錯）；格式錯誤一律 400，不寫入任何一筆。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Tag("integration")
@DisplayName("Ingest integration (INGEST-001/002/003)")
class IngestIntegrationTest {

    private static final String BATCH = """
            {"trades": [
              {"tradeId": "IT-ING-1", "symbol": "TXF", "tradeTime": "2040-01-02T09:00:00", "price": 18000, "quantity": 2, "side": "BUY"},
              {"tradeId": "IT-ING-2", "symbol": "TXF", "tradeTime": "2040-01-02T09:00:30", "price": 18010.5, "quantity": 1, "side": "SELL"},
              {"tradeId": "IT-ING-3", "symbol": "MTX", "tradeTime": "2040-01-02T09:01:00", "price": 18005.25, "quantity": 3, "side": "BUY"}
            ]}
            """;

    @Autowired
    MockMvc mockMvc;

    @Test
    @DisplayName("INGEST-001 + INGEST-002: batch inserts once, resend counts as duplicates and data is unchanged")
    void ingest_thenResend_isIdempotent() throws Exception {
        mockMvc.perform(post("/api/v1/trades").contentType(MediaType.APPLICATION_JSON).content(BATCH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.received").value(3))
                .andExpect(jsonPath("$.inserted").value(3))
                .andExpect(jsonPath("$.duplicates").value(0))
                .andExpect(jsonPath("$.store").value("memory"));

        mockMvc.perform(post("/api/v1/trades").contentType(MediaType.APPLICATION_JSON).content(BATCH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inserted").value(0))
                .andExpect(jsonPath("$.duplicates").value(3));

        // 報表仍只算一次：TXF 2 筆、量 3；價格正規化成 2 位小數
        mockMvc.perform(get("/api/v1/reports/daily").param("tradeDate", "2040-01-02"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rows.length()").value(2))
                .andExpect(jsonPath("$.rows[1].symbol").value("TXF"))
                .andExpect(jsonPath("$.rows[1].trades").value(2))
                .andExpect(jsonPath("$.rows[1].volume").value(3))
                .andExpect(jsonPath("$.rows[1].turnover").value(54010.5))
                .andExpect(jsonPath("$.rows[0].open").value(18005.25));
    }

    @ParameterizedTest(name = "INGEST-003 [{index}] {0}")
    @ValueSource(strings = {
            "{\"trades\": []}",
            "{\"trades\": [{\"tradeId\": \"X1\", \"symbol\": \"txf\", \"tradeTime\": \"2040-01-02T09:00:00\", \"price\": 1, \"quantity\": 1, \"side\": \"BUY\"}]}",
            "{\"trades\": [{\"tradeId\": \"X2\", \"symbol\": \"TXF\", \"tradeTime\": \"2040-01-02T09:00:00\", \"price\": 1.005, \"quantity\": 1, \"side\": \"BUY\"}]}",
            "{\"trades\": [{\"tradeId\": \"X3\", \"symbol\": \"TXF\", \"tradeTime\": \"2040-01-02T09:00:00\", \"price\": -1, \"quantity\": 1, \"side\": \"BUY\"}]}",
            "{\"trades\": [{\"tradeId\": \"X4\", \"symbol\": \"TXF\", \"tradeTime\": \"2040-01-02T09:00:00\", \"price\": 1, \"quantity\": 0, \"side\": \"BUY\"}]}",
            "{\"trades\": [{\"tradeId\": \"X5\", \"symbol\": \"TXF\", \"tradeTime\": \"2040-01-02T09:00:00\", \"price\": 1, \"quantity\": 1}]}",
            "{\"trades\": [{\"tradeId\": \"bad id!\", \"symbol\": \"TXF\", \"tradeTime\": \"2040-01-02T09:00:00\", \"price\": 1, \"quantity\": 1, \"side\": \"BUY\"}]}",
            "{\"trades\": [{\"tradeId\": \"X6\", \"symbol\": \"TXF\", \"tradeTime\": \"2040-01-02T09:00:00\", \"price\": 1, \"quantity\": 1, \"side\": \"HOLD\"}]}",
            "not json"
    })
    @DisplayName("INGEST-003: invalid payload → 400 with error message")
    void invalidPayload_returns400(String body) throws Exception {
        mockMvc.perform(post("/api/v1/trades").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(content().string(containsString("error")));
    }
}

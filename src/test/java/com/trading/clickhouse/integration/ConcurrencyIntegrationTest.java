package com.trading.clickhouse.integration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 【職責】CONC-001 整合：8 條執行緒同時對同一交易日按「種子」，全部加總只寫入 12 筆。
 * <p>【技巧】CountDownLatch 讓所有執行緒同時起跑，放大競態；斷言 Σinserted＝12、Σduplicates＝8×12−12。
 * <p>【概念】冪等在併發下也要成立：memory 實作的「查重＋寫入」在同一把寫鎖內完成。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Tag("integration")
@DisplayName("Concurrency integration (CONC-001)")
class ConcurrencyIntegrationTest {

    private static final String DAY = "2040-05-07";
    private static final int THREADS = 8;

    @Autowired
    MockMvc mockMvc;

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    @DisplayName("CONC-001: 8 concurrent seeds → exactly 12 rows written in total")
    void concurrentSeeds_writeOnce() throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(THREADS);
        try {
            List<Future<JsonNode>> futures = new ArrayList<>();
            for (int i = 0; i < THREADS; i++) {
                futures.add(pool.submit(() -> {
                    start.await();
                    String body = mockMvc.perform(post("/api/v1/demo/seed").param("tradeDate", DAY))
                            .andExpect(status().isOk())
                            .andReturn().getResponse().getContentAsString();
                    return mapper.readTree(body);
                }));
            }
            start.countDown();

            int inserted = 0;
            int duplicates = 0;
            for (Future<JsonNode> f : futures) {
                JsonNode r = f.get(30, TimeUnit.SECONDS);
                inserted += r.get("inserted").asInt();
                duplicates += r.get("duplicates").asInt();
            }
            assertThat(inserted).isEqualTo(12);
            assertThat(duplicates).isEqualTo(THREADS * 12 - 12);
        } finally {
            pool.shutdownNow();
        }

        mockMvc.perform(get("/api/v1/reports/daily").param("tradeDate", DAY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rows[1].trades").value(8))
                .andExpect(jsonPath("$.rows[0].trades").value(4));
    }
}

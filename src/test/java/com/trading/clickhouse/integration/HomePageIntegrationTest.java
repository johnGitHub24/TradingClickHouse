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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 【職責】DASH-001／TRACE-001／STORY-001 整合：首頁、系統檢測 manifest、呼叫鏈與重點程式資料都可由同埠取得。
 * <p>【技巧】MockMvc 對 welcome「/」常只得到 forward、body 空，所以直接取 index.html。
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Tag("integration")
@DisplayName("Home page integration (DASH-001/TRACE-001/STORY-001)")
class HomePageIntegrationTest {

    @Autowired
    MockMvc mockMvc;

    @Test
    @DisplayName("DASH-001: home page has demo entry, SVP mount, glossary first and traced buttons")
    void homePage() throws Exception {
        mockMvc.perform(get("/index.html"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("TradingClickHouse")))
                .andExpect(content().string(containsString("data-eos-demo-entry")))
                .andExpect(content().string(containsString("eos-svp-mount")))
                .andExpect(content().string(containsString("nav-glossary")))
                .andExpect(content().string(containsString("data-trace=\"action:ohlcv\"")))
                .andExpect(content().string(containsString("details class=\"story\"")));
    }

    @Test
    @DisplayName("DASH-001: service-links manifest lists page entries and glossary")
    void serviceLinksManifest() throws Exception {
        mockMvc.perform(get("/service-links.manifest.json"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("頁面功能入口")))
                .andExpect(content().string(containsString("名詞小辭典")));
    }

    @Test
    @DisplayName("TRACE-001: code-trace.json is served")
    void codeTrace() throws Exception {
        mockMvc.perform(get("/code-trace.json"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("action:ohlcv")));
    }

    @Test
    @DisplayName("STORY-001: story-code.json is served")
    void storyCode() throws Exception {
        mockMvc.perform(get("/story-code.json"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("snippets")));
    }

    @Test
    @DisplayName("DASH-001: blueprint and glossary pages are served")
    void learningPages() throws Exception {
        mockMvc.perform(get("/blueprint/index.html"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("ReplacingMergeTree")));
        mockMvc.perform(get("/docs/glossary.html"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("VWAP")));
    }
}

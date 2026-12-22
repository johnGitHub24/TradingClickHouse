package com.trading.clickhouse;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * 【職責】TradingClickHouse 進入點：歷史成交分析（OHLCV K 線／每日報表／統計）。
 * <p>【概念】寫入路徑（匯入成交）與讀取路徑（聚合查詢）都經過 {@code TradeAnalyticsStore} 介面；
 * 預設 memory（Java 欄式儲存，免 Docker），{@code clickhouse} profile 換成真 ClickHouse。
 * <p>本機請用 Gradle {@code bootRun}（勿對本類別綠箭頭）。
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class TradingClickHouseApplication {

    public static void main(String[] args) {
        SpringApplication.run(TradingClickHouseApplication.class, args);
    }
}

package com.trading.clickhouse.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 【職責】{@code trading.analytics.*} 設定。
 *
 * @param store        儲存實作：{@code memory}（預設）／{@code clickhouse}
 * @param batchSize    匯入時每批送儲存層的筆數上限
 * @param maxCandles   單次 K 線查詢最多回幾根（查詢保護）
 * @param bulkMaxCount 「大量灌入」單次上限
 * @param clickhouse   ClickHouse 連線設定（只有 store=clickhouse 時用到）
 */
@ConfigurationProperties(prefix = "trading.analytics")
public record AnalyticsProperties(
        @DefaultValue("memory") String store,
        @DefaultValue("5000") int batchSize,
        @DefaultValue("5000") int maxCandles,
        @DefaultValue("200000") int bulkMaxCount,
        @DefaultValue ClickHouse clickhouse
) {

    /**
     * 【職責】ClickHouse 連線；密碼只從環境變數／.env 來（yml 無字面預設）。
     *
     * @param url        JDBC URL，如 {@code jdbc:clickhouse://localhost:8123/analytics}
     * @param username   帳號
     * @param password   密碼（CLICKHOUSE_PASSWORD）
     * @param initSchema 啟動時是否執行 CREATE TABLE IF NOT EXISTS
     */
    public record ClickHouse(
            @DefaultValue("jdbc:clickhouse://localhost:8123/analytics") String url,
            @DefaultValue("trading") String username,
            @DefaultValue("") String password,
            @DefaultValue("true") boolean initSchema
    ) {
    }
}

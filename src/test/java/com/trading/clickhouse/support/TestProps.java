package com.trading.clickhouse.support;

import com.trading.clickhouse.config.AnalyticsProperties;

/**
 * 【職責】單元測試用的 {@link AnalyticsProperties}（不起 Spring 也能建 Service）。
 */
public final class TestProps {

    private TestProps() {
    }

    /** batchSize／maxCandles／bulkMaxCount 可調，其餘用預設。 */
    public static AnalyticsProperties of(int batchSize, int maxCandles, int bulkMaxCount) {
        return new AnalyticsProperties("memory", batchSize, maxCandles, bulkMaxCount,
                new AnalyticsProperties.ClickHouse("jdbc:clickhouse://localhost:8123/analytics", "trading", "", false));
    }

    /** 與 application.yml 相同的預設值。 */
    public static AnalyticsProperties defaults() {
        return of(5000, 5000, 200_000);
    }
}

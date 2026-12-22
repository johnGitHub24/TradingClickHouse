package com.trading.clickhouse.infrastructure.clickhouse;

import com.trading.clickhouse.infrastructure.TradeAnalyticsStore;
import com.trading.clickhouse.infrastructure.TradeAnalyticsStoreContract;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 【職責】同一份契約打真 ClickHouse（ReplacingMergeTree＋FINAL＋argMin/argMax／quantileExact）。
 * <p>【技巧】{@code @Tag("clickhouse")}：不進 test／integrationTest／check；
 * 先 {@code docker compose up -d clickhouse}，再 {@code .\gradlew.bat clickhouseTest}。
 * 連線取自環境變數 CLICKHOUSE_URL／CLICKHOUSE_USER／CLICKHOUSE_PASSWORD（.env）。
 */
@Tag("clickhouse")
@DisplayName("ClickHouse live contract (manual, needs Docker)")
class ClickHouseLiveContractTest extends TradeAnalyticsStoreContract {

    private static HikariDataSource ds;

    @Override
    protected TradeAnalyticsStore newStore() {
        if (ds == null) {
            ds = new HikariDataSource();
            ds.setDriverClassName("com.clickhouse.jdbc.Driver");
            ds.setJdbcUrl(env("CLICKHOUSE_URL", "jdbc:clickhouse://localhost:8123/analytics"));
            ds.setUsername(env("CLICKHOUSE_USER", "trading"));
            ds.setPassword(env("CLICKHOUSE_PASSWORD", ""));
            ds.setMaximumPoolSize(2);
        }
        ClickHouseTradeStore store = new ClickHouseTradeStore(new JdbcTemplate(ds));
        store.initSchema();
        return store;
    }

    @AfterAll
    static void close() {
        if (ds != null) {
            ds.close();
        }
    }

    private static String env(String key, String fallback) {
        String v = System.getenv(key);
        return v == null || v.isBlank() ? fallback : v;
    }
}

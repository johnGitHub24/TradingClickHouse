package com.trading.clickhouse.config;

import com.trading.clickhouse.infrastructure.TradeAnalyticsStore;
import com.trading.clickhouse.infrastructure.clickhouse.ClickHouseTradeStore;
import com.trading.clickhouse.infrastructure.memory.InMemoryColumnarStore;
import com.zaxxer.hikari.HikariDataSource;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 【職責】依 {@code trading.analytics.store} 決定 {@link TradeAnalyticsStore} 用哪個實作。
 * <p>【技巧】兩個巢狀設定類各帶 {@code @ConditionalOnProperty}：memory 模式完全不建 DataSource，
 * 所以 check／本機 Demo 不需要 Docker；clickhouse 模式才建 Hikari 連線池與 JdbcTemplate。
 * <p>【概念】Service 只認介面——這就是「換儲存不改業務」的切換點（Ports &amp; Adapters）。
 */
@Configuration
public class AnalyticsStoreConfig {

    /** 預設：記憶體欄式儲存。 */
    @Configuration
    @ConditionalOnProperty(name = "trading.analytics.store", havingValue = "memory", matchIfMissing = true)
    static class MemoryStoreConfig {

        @Bean
        TradeAnalyticsStore tradeAnalyticsStore() {
            return new InMemoryColumnarStore();
        }
    }

    /** {@code clickhouse} profile：真 ClickHouse（JDBC over HTTP :8123）。 */
    @Configuration
    @ConditionalOnProperty(name = "trading.analytics.store", havingValue = "clickhouse")
    static class ClickHouseStoreConfig {

        @Bean(destroyMethod = "close")
        HikariDataSource clickHouseDataSource(AnalyticsProperties props) {
            HikariDataSource ds = new HikariDataSource();
            ds.setDriverClassName("com.clickhouse.jdbc.Driver");
            ds.setJdbcUrl(props.clickhouse().url());
            ds.setUsername(props.clickhouse().username());
            ds.setPassword(props.clickhouse().password());
            ds.setPoolName("clickhouse");
            ds.setMaximumPoolSize(4);
            return ds;
        }

        @Bean
        TradeAnalyticsStore tradeAnalyticsStore(HikariDataSource clickHouseDataSource, AnalyticsProperties props) {
            ClickHouseTradeStore store = new ClickHouseTradeStore(new JdbcTemplate(clickHouseDataSource));
            if (props.clickhouse().initSchema()) {
                store.initSchema();
            }
            return store;
        }
    }
}

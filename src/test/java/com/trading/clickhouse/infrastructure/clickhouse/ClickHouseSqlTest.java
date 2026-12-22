package com.trading.clickhouse.infrastructure.clickhouse;

import com.trading.clickhouse.domain.CandleInterval;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 【職責】CH-001（單元層專屬）：ClickHouse SQL 的關鍵設計逐字守住，不需要起 ClickHouse。
 * <p>【概念】真 SQL 是否跑得動由 {@code ClickHouseLiveContractTest}（clickhouseTest，需 Docker）驗；
 * 這裡守的是「不會被改壞的設計決策」：FINAL、參數綁定、白名單 INTERVAL、表引擎與分區。
 */
@DisplayName("ClickHouse SQL unit (CH-001)")
class ClickHouseSqlTest {

    @Test
    @DisplayName("CH-001 表設計：ReplacingMergeTree＋月分區＋排序鍵＋LowCardinality＋bloom_filter")
    void tableDesign() {
        String ddl = ClickHouseSql.CREATE_TRADE_TICKS;
        assertThat(ddl).contains("CREATE TABLE IF NOT EXISTS trade_ticks")
                .contains("ENGINE = ReplacingMergeTree(ingested_at)")
                .contains("PARTITION BY toYYYYMM(trade_time)")
                .contains("ORDER BY (symbol, trade_time, trade_id)")
                .contains("symbol      LowCardinality(String)")
                .contains("price       Decimal(18, 2)")
                .contains("trade_date  Date MATERIALIZED toDate(trade_time)")
                .contains("TYPE bloom_filter");
    }

    @ParameterizedTest
    @EnumSource(CandleInterval.class)
    @DisplayName("CH-001 K 線 SQL：INTERVAL 片段只來自白名單、值全走 ? 綁定、查詢帶 FINAL")
    void ohlcvSql(CandleInterval interval) {
        String sql = ClickHouseSql.ohlcv(interval);
        assertThat(sql).contains("toStartOfInterval(trade_time, " + interval.clickHouseInterval() + ")")
                .contains("argMin(price, (trade_time, trade_id))")
                .contains("argMax(price, (trade_time, trade_id))")
                .contains("FROM trade_ticks FINAL")
                .contains("WHERE symbol = ? AND trade_time >= ? AND trade_time < ?");
        assertThat(sql.chars().filter(c -> c == '?').count()).isEqualTo(3);
    }

    @Test
    @DisplayName("CH-001 報表／排行／摘要都查 FINAL，且只用 ? 綁定")
    void aggregateQueriesUseFinal() {
        assertThat(ClickHouseSql.DAILY_STATS).contains("FROM trade_ticks FINAL").contains("WHERE trade_date = ?")
                .contains("quantileExact(0.5)(quantity)").contains("sumIf(quantity, side = 'BUY')");
        assertThat(ClickHouseSql.TOP_SYMBOLS).contains("FROM trade_ticks FINAL")
                .contains("ORDER BY turnover DESC, symbol").contains("LIMIT ?");
        assertThat(ClickHouseSql.SUMMARY).contains("FROM trade_ticks FINAL").contains("uniqExact(symbol)");
        assertThat(ClickHouseSql.INSERT_TICK.chars().filter(c -> c == '?').count()).isEqualTo(6);
    }

    @Test
    @DisplayName("CH-001 去重查詢：佔位符個數＝tradeId 個數；0 個直接拒絕")
    void existingIdsPlaceholders() {
        assertThat(ClickHouseSql.existingTradeIds(3))
                .isEqualTo("SELECT trade_id FROM trade_ticks WHERE trade_id IN (?, ?, ?)");
        assertThatThrownBy(() -> ClickHouseSql.existingTradeIds(0)).isInstanceOf(IllegalArgumentException.class);
    }
}

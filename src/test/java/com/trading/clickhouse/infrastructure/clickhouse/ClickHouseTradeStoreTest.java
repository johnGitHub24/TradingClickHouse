package com.trading.clickhouse.infrastructure.clickhouse;

import com.trading.clickhouse.domain.TradeSide;
import com.trading.clickhouse.domain.TradeTick;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 【職責】CH-001（單元）：ClickHouseTradeStore 的寫入流程（去重、分段查 IN、時間字串綁定）不靠真 DB 驗證。
 */
@DisplayName("ClickHouseTradeStore unit (CH-001)")
class ClickHouseTradeStoreTest {

    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final ClickHouseTradeStore store = new ClickHouseTradeStore(jdbc);

    @Test
    @SuppressWarnings("unchecked")
    @DisplayName("CH-001 同批重複＋已存在的 tradeId 都不寫；時間以當地時間字串綁定")
    void insertNew_filtersDuplicates() {
        TradeTick a = tick("A", "2026-12-22T08:45:05");
        TradeTick b = tick("B", "2026-12-22T08:45:30.250");
        when(jdbc.queryForList(anyString(), eq(String.class), any(Object[].class))).thenReturn(List.of("A"));

        int inserted = store.insertNew(List.of(a, b, b));

        assertThat(inserted).isEqualTo(1);
        ArgumentCaptor<List<Object[]>> rows = ArgumentCaptor.forClass(List.class);
        verify(jdbc).batchUpdate(eq(ClickHouseSql.INSERT_TICK), rows.capture());
        assertThat(rows.getValue()).singleElement().satisfies(r -> {
            assertThat(r[0]).isEqualTo("B");
            assertThat(r[2]).isEqualTo("2026-12-22 08:45:30.250");
            assertThat(r[5]).isEqualTo("SELL");
        });
    }

    @Test
    @DisplayName("CH-001 全部已存在 → 不發 INSERT；2500 筆分 3 段查 IN（每段 ≤1000）")
    void insertNew_chunksExistenceCheck() {
        List<TradeTick> many = new ArrayList<>();
        for (int i = 0; i < 2500; i++) {
            many.add(tick("T" + i, "2026-12-22T09:00:00"));
        }
        List<String> all = many.stream().map(TradeTick::tradeId).toList();
        when(jdbc.queryForList(anyString(), eq(String.class), any(Object[].class)))
                .thenReturn(all.subList(0, 1000), all.subList(1000, 2000), all.subList(2000, 2500));

        assertThat(store.insertNew(many)).isZero();

        verify(jdbc, times(3)).queryForList(anyString(), eq(String.class), any(Object[].class));
        verify(jdbc, never()).batchUpdate(anyString(), anyList());
    }

    @Test
    @DisplayName("CH-001 解析 ClickHouse 時間字串：DateTime64／DateTime／Date 三種格式")
    void parseTime() {
        assertThat(ClickHouseTradeStore.parseTime("2026-12-22 08:45:00.000")).isEqualTo("2026-12-22T08:45");
        assertThat(ClickHouseTradeStore.parseTime("2026-12-22 08:45:30")).isEqualTo("2026-12-22T08:45:30");
        assertThat(ClickHouseTradeStore.parseTime("2026-12-22")).isEqualTo("2026-12-22T00:00");
    }

    private static TradeTick tick(String id, String time) {
        return new TradeTick(id, "TXF", LocalDateTime.parse(time), new BigDecimal("18000.00"), 1,
                id.equals("A") ? TradeSide.BUY : TradeSide.SELL);
    }
}

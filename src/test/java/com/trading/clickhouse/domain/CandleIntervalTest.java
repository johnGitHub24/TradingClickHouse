package com.trading.clickhouse.domain;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 【職責】OHLCV-002（單元）：K 線切桶＝向下取整到週期起點；白名單解析。
 */
@DisplayName("CandleInterval unit (OHLCV-002)")
class CandleIntervalTest {

    @Test
    @DisplayName("OHLCV-002 切桶：5m 的 08:49:59 → 08:45；08:50:00 → 08:50；1h、1d 同理")
    void bucketStart() {
        LocalDateTime t = LocalDateTime.parse("2026-12-22T08:49:59.999");
        assertThat(CandleInterval.FIVE_MINUTES.bucketStart(t)).isEqualTo("2026-12-22T08:45");
        assertThat(CandleInterval.FIVE_MINUTES.bucketStart(LocalDateTime.parse("2026-12-22T08:50:00")))
                .isEqualTo("2026-12-22T08:50");
        assertThat(CandleInterval.ONE_MINUTE.bucketStart(t)).isEqualTo("2026-12-22T08:49");
        assertThat(CandleInterval.FIFTEEN_MINUTES.bucketStart(t)).isEqualTo("2026-12-22T08:45");
        assertThat(CandleInterval.ONE_HOUR.bucketStart(t)).isEqualTo("2026-12-22T08:00");
        assertThat(CandleInterval.ONE_DAY.bucketStart(t)).isEqualTo("2026-12-22T00:00");
    }

    @Test
    @DisplayName("OHLCV-003 白名單：1m／5m／15m／1h／1d 以外（含 null、SQL 片段）一律 empty")
    void fromCode() {
        assertThat(CandleInterval.fromCode("5m")).contains(CandleInterval.FIVE_MINUTES);
        assertThat(CandleInterval.fromCode(" 1d ")).contains(CandleInterval.ONE_DAY);
        assertThat(CandleInterval.fromCode("2m")).isEmpty();
        assertThat(CandleInterval.fromCode("1 MINUTE) --")).isEmpty();
        assertThat(CandleInterval.fromCode(null)).isEmpty();
    }
}

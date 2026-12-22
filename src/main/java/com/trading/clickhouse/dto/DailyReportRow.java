package com.trading.clickhouse.dto;

import java.math.BigDecimal;

/**
 * 【職責】每日報表一列（某商品）：儲存層彙總＋Service 算出的 VWAP。
 *
 * @param symbol     商品
 * @param trades     筆數
 * @param volume     量（口）
 * @param turnover   成交金額
 * @param vwap       成交量加權平均價＝turnover ÷ volume（2 位小數，HALF_UP）
 * @param open       開
 * @param high       高
 * @param low        低
 * @param close      收
 * @param buyVolume  主動買量
 * @param sellVolume 主動賣量
 * @param medianQty  單筆口數中位數
 */
public record DailyReportRow(
        String symbol,
        long trades,
        long volume,
        BigDecimal turnover,
        BigDecimal vwap,
        BigDecimal open,
        BigDecimal high,
        BigDecimal low,
        BigDecimal close,
        long buyVolume,
        long sellVolume,
        long medianQty
) {
}

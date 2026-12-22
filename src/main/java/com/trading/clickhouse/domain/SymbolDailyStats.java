package com.trading.clickhouse.domain;

import java.math.BigDecimal;

/**
 * 【職責】某交易日、某商品的彙總統計（每日報表一列）。
 * <p>【概念】一次 GROUP BY symbol 就同時算出 OHLC、量、金額、買賣量與中位數口數——
 * 欄式儲存只讀需要的欄位，所以「一次掃描算多個聚合」比多次查詢便宜得多。
 * <ul>
 *   <li>{@code medianQty}：ClickHouse {@code quantileExact(0.5)(quantity)}；偶數筆取排序後第 n/2 筆（上中位數）。</li>
 *   <li>VWAP 不在這裡存：由 Service 用 turnover ÷ volume 算，兩種儲存實作共用同一個捨入規則。</li>
 * </ul>
 *
 * @param symbol     商品代碼
 * @param trades     成交筆數
 * @param volume     成交量（口）
 * @param turnover   成交金額
 * @param open       開盤價
 * @param high       最高價
 * @param low        最低價
 * @param close      收盤價
 * @param buyVolume  主動買量
 * @param sellVolume 主動賣量
 * @param medianQty  單筆口數中位數
 */
public record SymbolDailyStats(
        String symbol,
        long trades,
        long volume,
        BigDecimal turnover,
        BigDecimal open,
        BigDecimal high,
        BigDecimal low,
        BigDecimal close,
        long buyVolume,
        long sellVolume,
        long medianQty
) {
}

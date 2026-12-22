package com.trading.clickhouse.domain;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 【職責】分析倉現況摘要：總筆數、商品數、時間範圍、分區（月）清單。
 * <p>【概念】{@code partitions} 對應 ClickHouse {@code PARTITION BY toYYYYMM(trade_time)}：
 * 查某一天只會讀那個月的分區；刪舊資料可整個分區 DROP，不用逐列 DELETE。
 *
 * @param store          儲存實作（memory／clickhouse）
 * @param totalTrades    總成交筆數（已去重）
 * @param symbolCount    商品數
 * @param firstTradeTime 最早成交時間（無資料為 null）
 * @param lastTradeTime  最晚成交時間（無資料為 null）
 * @param partitions     有資料的月分區，如 {@code 202612}
 */
public record StoreSummary(
        String store,
        long totalTrades,
        long symbolCount,
        LocalDateTime firstTradeTime,
        LocalDateTime lastTradeTime,
        List<String> partitions
) {
}

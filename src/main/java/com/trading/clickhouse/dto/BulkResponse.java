package com.trading.clickhouse.dto;

import java.time.LocalDate;

/**
 * 【職責】大量灌入結果：產生 N 筆隨機漫步成交並批次寫入的耗時。
 *
 * @param tradeDate      交易日
 * @param requested      要求筆數
 * @param inserted       新寫入
 * @param duplicates     重複略過（同日同 count 再灌一次＝全部重複）
 * @param batches        寫入批次數
 * @param elapsedMs      寫入耗時（毫秒，不含產生資料）
 * @param ticksPerSecond 寫入吞吐（筆／秒）
 */
public record BulkResponse(LocalDate tradeDate, int requested, int inserted, int duplicates, int batches,
                           long elapsedMs, long ticksPerSecond) {
}

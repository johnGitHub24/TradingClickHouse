package com.trading.clickhouse.dto;

/**
 * 【職責】匯入結果：收到幾筆、新寫入幾筆、重複略過幾筆、分成幾批送儲存層。
 * <p>恆等式：{@code received = inserted + duplicates}。
 *
 * @param received   收到筆數
 * @param inserted   新寫入筆數
 * @param duplicates 重複（tradeId 已存在或同批重複）筆數
 * @param batches    送進儲存層的批次數
 * @param store      儲存實作
 */
public record IngestResponse(int received, int inserted, int duplicates, int batches, String store) {
}

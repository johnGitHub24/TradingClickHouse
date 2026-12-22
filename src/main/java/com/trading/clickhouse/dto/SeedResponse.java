package com.trading.clickhouse.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * 【職責】種子 Demo 結果：固定 12 筆教學成交（TXF 8 筆、MTX 4 筆）。
 * <p>第二次對同一天種子 → inserted=0、duplicates=12（冪等示範）。
 *
 * @param tradeDate  交易日
 * @param received   送出筆數（固定 12）
 * @param inserted   新寫入
 * @param duplicates 重複略過
 * @param symbols    涵蓋商品
 */
public record SeedResponse(LocalDate tradeDate, int received, int inserted, int duplicates, List<String> symbols) {
}

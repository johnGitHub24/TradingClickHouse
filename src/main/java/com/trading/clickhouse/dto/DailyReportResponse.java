package com.trading.clickhouse.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * 【職責】每日成交報表。
 *
 * @param tradeDate 交易日
 * @param store     儲存實作
 * @param rows      每商品一列，依 symbol 排序；當日無成交為空陣列
 */
public record DailyReportResponse(LocalDate tradeDate, String store, List<DailyReportRow> rows) {
}

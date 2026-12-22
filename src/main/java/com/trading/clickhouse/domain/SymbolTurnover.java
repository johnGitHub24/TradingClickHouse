package com.trading.clickhouse.domain;

import java.math.BigDecimal;

/**
 * 【職責】Top-N 排行的一列：某時間窗內某商品的成交金額／量／筆數。
 *
 * @param symbol   商品代碼
 * @param turnover 成交金額（排序鍵，大→小）
 * @param volume   成交量
 * @param trades   成交筆數
 */
public record SymbolTurnover(String symbol, BigDecimal turnover, long volume, long trades) {
}

package com.trading.clickhouse.dto;

import com.trading.clickhouse.domain.SymbolTurnover;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 【職責】成交金額 Top-N 排行。
 *
 * @param from  起（含）
 * @param to    迄（不含）
 * @param limit 取前幾名
 * @param store 儲存實作
 * @param rows  排行（金額大→小）
 */
public record TopSymbolsResponse(LocalDateTime from, LocalDateTime to, int limit, String store,
                                 List<SymbolTurnover> rows) {
}

package com.trading.clickhouse.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * 【職責】批次匯入請求：一次送多筆成交（上限 10,000）。
 * <p>【概念】分析倉偏好「少次、大批」寫入；單筆 API 只會製造大量小 part，所以契約就設計成批次。
 *
 * @param trades 成交清單（每筆都 @Valid）
 */
public record TradeIngestRequest(
        @NotEmpty @Size(max = 10_000) List<@Valid TradeTickRequest> trades
) {
}

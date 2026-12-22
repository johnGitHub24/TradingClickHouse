package com.trading.clickhouse.dto;

import com.trading.clickhouse.domain.TradeSide;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 【職責】匯入 API 的單筆成交（外部輸入，全部欄位做格式驗證）。
 * <p>【概念】price 最多 2 位小數：對應 ClickHouse {@code Decimal(18, 2)}，避免寫入時被默默截斷。
 *
 * @param tradeId   上游成交編號（冪等鍵）；英數與 {@code _ . : -}
 * @param symbol    商品代碼（大寫英數 2～10 碼）
 * @param tradeTime 成交時間（ISO，交易所當地時間），如 {@code 2026-12-22T08:45:05}
 * @param price     成交價（&gt; 0，最多 2 位小數）
 * @param quantity  口數（1～1,000,000）
 * @param side      BUY／SELL
 */
public record TradeTickRequest(
        @NotBlank @Size(max = 64) @Pattern(regexp = "[A-Za-z0-9_.:-]+") String tradeId,
        @NotBlank @Pattern(regexp = "[A-Z0-9]{2,10}") String symbol,
        @NotNull LocalDateTime tradeTime,
        @NotNull @Positive @Digits(integer = 16, fraction = 2) BigDecimal price,
        @Positive @Max(1_000_000) long quantity,
        @NotNull TradeSide side
) {
}

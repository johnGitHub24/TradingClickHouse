package com.trading.clickhouse.dto;

import com.trading.clickhouse.domain.Candle;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 【職責】K 線查詢結果（含查詢條件回顯，方便前台與 Smoke 對照）。
 *
 * @param symbol   商品
 * @param interval 週期代碼（1m／5m／…）
 * @param from     起（含）
 * @param to       迄（不含）
 * @param store    儲存實作
 * @param candles  K 棒，依時間遞增；沒有成交的時段不會補空棒
 */
public record OhlcvResponse(
        String symbol,
        String interval,
        LocalDateTime from,
        LocalDateTime to,
        String store,
        List<Candle> candles
) {
}

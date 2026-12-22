package com.trading.clickhouse.domain;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 【職責】一根 K 棒（OHLCV）：開／高／低／收／量，外加筆數與成交金額。
 * <p>【概念】open＝桶內「最早」一筆的價（ClickHouse {@code argMin(price, (trade_time, trade_id))}）；
 * close＝「最晚」一筆的價（{@code argMax}）。同一毫秒多筆時用 tradeId 當第二排序鍵，結果才穩定可重現。
 *
 * @param bucketStart K 棒起點（含）
 * @param open        開盤價
 * @param high        最高價
 * @param low         最低價
 * @param close       收盤價
 * @param volume      成交量（口）
 * @param trades      成交筆數
 * @param turnover    成交金額（Σ price × qty）
 */
public record Candle(
        LocalDateTime bucketStart,
        BigDecimal open,
        BigDecimal high,
        BigDecimal low,
        BigDecimal close,
        long volume,
        long trades,
        BigDecimal turnover
) {
}

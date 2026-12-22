package com.trading.clickhouse.application;

import com.trading.clickhouse.common.ApiException;
import com.trading.clickhouse.config.AnalyticsProperties;
import com.trading.clickhouse.domain.Candle;
import com.trading.clickhouse.domain.CandleInterval;
import com.trading.clickhouse.dto.OhlcvResponse;
import com.trading.clickhouse.infrastructure.TradeAnalyticsStore;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.regex.Pattern;

/**
 * 【職責】K 線（OHLCV）查詢：驗證參數 → 查詢保護 → 交給儲存層聚合。
 * <p>【技巧】三道守門，全部回 400（不讓壞查詢打到分析倉）：
 * <ol>
 *   <li>週期白名單（1m／5m／15m／1h／1d）——同時保證拼進 SQL 的 INTERVAL 片段是安全常數。</li>
 *   <li>時間窗 {@code from < to}（半開區間 [from, to)）。</li>
 *   <li>根數上限 {@code max-candles}：例如 1m 查一整年＝52 萬根，直接拒絕，要求改大週期。</li>
 * </ol>
 * <p>【概念】OLAP 查詢很便宜但不是免費——「查詢保護」是分析服務對外開放時一定要有的閘門。
 */
@Service
public class OhlcvQueryService {

    private static final Pattern SYMBOL = Pattern.compile("[A-Z0-9]{2,10}");

    private final TradeAnalyticsStore store;
    private final int maxCandles;

    public OhlcvQueryService(TradeAnalyticsStore store, AnalyticsProperties props) {
        this.store = store;
        this.maxCandles = props.maxCandles();
    }

    /**
     * 【職責】查某商品的 K 線。
     *
     * @param symbol       商品（大寫英數）
     * @param intervalCode 週期代碼
     * @param from         起（含）
     * @param to           迄（不含）
     */
    public OhlcvResponse query(String symbol, String intervalCode, LocalDateTime from, LocalDateTime to) {
        if (symbol == null || !SYMBOL.matcher(symbol).matches()) {
            throw ApiException.badRequest("invalid symbol: must be 2-10 uppercase letters/digits");
        }
        CandleInterval interval = CandleInterval.fromCode(intervalCode)
                .orElseThrow(() -> ApiException.badRequest("unsupported interval: " + intervalCode
                        + " (allowed: 1m, 5m, 15m, 1h, 1d)"));
        if (!from.isBefore(to)) {
            throw ApiException.badRequest("from must be before to");
        }
        long seconds = Duration.between(from, to).getSeconds();
        long candles = Math.ceilDiv(seconds, interval.seconds());
        if (candles > maxCandles) {
            throw ApiException.badRequest("time window too large: " + candles + " candles > max " + maxCandles
                    + "; use a larger interval");
        }
        List<Candle> rows = store.ohlcv(symbol, interval, from, to);
        return new OhlcvResponse(symbol, interval.code(), from, to, store.name(), rows);
    }
}

package com.trading.clickhouse.application;

import com.trading.clickhouse.common.ApiException;
import com.trading.clickhouse.domain.StoreSummary;
import com.trading.clickhouse.domain.SymbolDailyStats;
import com.trading.clickhouse.dto.DailyReportResponse;
import com.trading.clickhouse.dto.DailyReportRow;
import com.trading.clickhouse.dto.TopSymbolsResponse;
import com.trading.clickhouse.infrastructure.TradeAnalyticsStore;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 【職責】報表與統計：每日成交報表（含 VWAP）、成交金額 Top-N、分析倉摘要。
 * <p>【技巧】VWAP 在 Service 算（turnover ÷ volume，2 位小數 HALF_UP），不交給儲存層：
 * memory 與 ClickHouse 的除法精度不同，集中在一處算才保證兩種實作數字一模一樣。
 * <p>【概念】VWAP（成交量加權平均價）＝「今天平均每口成交在什麼價位」，比單純平均價更能代表實際成本；
 * 法人常拿它當執行品質的基準（買在 VWAP 以下＝執行得好）。
 */
@Service
public class AnalyticsReportService {

    static final int MAX_TOP_LIMIT = 50;

    private final TradeAnalyticsStore store;

    public AnalyticsReportService(TradeAnalyticsStore store) {
        this.store = store;
    }

    /**
     * 【職責】某交易日的每商品報表。
     * <p>例（種子 TXF）：turnover 288315 ÷ volume 16 = 18019.6875 → VWAP 18019.69。
     */
    public DailyReportResponse dailyReport(LocalDate tradeDate) {
        List<DailyReportRow> rows = store.dailyStats(tradeDate).stream()
                .map(AnalyticsReportService::toRow)
                .toList();
        return new DailyReportResponse(tradeDate, store.name(), rows);
    }

    /**
     * 【職責】時間窗內成交金額前 N 名（N＝1～50）。
     */
    public TopSymbolsResponse topSymbols(LocalDateTime from, LocalDateTime to, int limit) {
        if (!from.isBefore(to)) {
            throw ApiException.badRequest("from must be before to");
        }
        if (limit < 1 || limit > MAX_TOP_LIMIT) {
            throw ApiException.badRequest("limit must be between 1 and " + MAX_TOP_LIMIT);
        }
        return new TopSymbolsResponse(from, to, limit, store.name(), store.topSymbolsByTurnover(from, to, limit));
    }

    /** 分析倉摘要（總筆數、商品數、時間範圍、月分區）。 */
    public StoreSummary summary() {
        return store.summary();
    }

    /** VWAP＝turnover ÷ volume；volume 為 0 時回 0（理論上不會發生：有列就有量）。 */
    static BigDecimal vwap(BigDecimal turnover, long volume) {
        if (volume == 0) {
            return BigDecimal.ZERO.setScale(2);
        }
        return turnover.divide(BigDecimal.valueOf(volume), 2, RoundingMode.HALF_UP);
    }

    private static DailyReportRow toRow(SymbolDailyStats s) {
        return new DailyReportRow(s.symbol(), s.trades(), s.volume(), s.turnover(), vwap(s.turnover(), s.volume()),
                s.open(), s.high(), s.low(), s.close(), s.buyVolume(), s.sellVolume(), s.medianQty());
    }
}

package com.trading.clickhouse.api;

import com.trading.clickhouse.application.AnalyticsReportService;
import com.trading.clickhouse.application.OhlcvQueryService;
import com.trading.clickhouse.domain.StoreSummary;
import com.trading.clickhouse.dto.DailyReportResponse;
import com.trading.clickhouse.dto.OhlcvResponse;
import com.trading.clickhouse.dto.TopSymbolsResponse;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 【職責】分析查詢 HTTP 入口：K 線、每日報表、Top-N、摘要。全部唯讀 GET。
 * <p>【概念】讀取路徑與寫入路徑分開（CQRS 精神）：交易系統的 OLTP 庫不扛這些大範圍聚合，
 * 由分析倉回答，互不拖累。
 */
@RestController
@RequestMapping("/api/v1")
public class AnalyticsController {

    private final OhlcvQueryService ohlcvService;
    private final AnalyticsReportService reportService;

    public AnalyticsController(OhlcvQueryService ohlcvService, AnalyticsReportService reportService) {
        this.ohlcvService = ohlcvService;
        this.reportService = reportService;
    }

    /** GET /api/v1/ohlcv?symbol=TXF&amp;interval=5m&amp;from=…&amp;to=… — K 線。 */
    @GetMapping("/ohlcv")
    public OhlcvResponse ohlcv(@RequestParam String symbol,
                               @RequestParam(defaultValue = "1m") String interval,
                               @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
                               @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to) {
        return ohlcvService.query(symbol, interval, from, to);
    }

    /** GET /api/v1/reports/daily?tradeDate=2026-12-22 — 每日成交報表。 */
    @GetMapping("/reports/daily")
    public DailyReportResponse daily(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate tradeDate) {
        return reportService.dailyReport(tradeDate);
    }

    /** GET /api/v1/stats/top-symbols?from=…&amp;to=…&amp;limit=5 — 成交金額排行。 */
    @GetMapping("/stats/top-symbols")
    public TopSymbolsResponse topSymbols(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime to,
            @RequestParam(defaultValue = "5") int limit) {
        return reportService.topSymbols(from, to, limit);
    }

    /** GET /api/v1/stats/summary — 分析倉摘要。 */
    @GetMapping("/stats/summary")
    public StoreSummary summary() {
        return reportService.summary();
    }
}

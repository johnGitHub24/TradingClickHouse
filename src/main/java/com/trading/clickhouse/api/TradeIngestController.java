package com.trading.clickhouse.api;

import com.trading.clickhouse.application.TradeIngestService;
import com.trading.clickhouse.dto.IngestResponse;
import com.trading.clickhouse.dto.TradeIngestRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 【職責】成交匯入 HTTP 入口：只做 @Valid 與委派，不碰儲存層。
 * <p>【概念】上游（撮合／成交回報）把成交批次推進來；同 tradeId 重送回 200 但算進 duplicates，不報錯——
 * 重送在分散式系統是常態，冪等比拒絕更好用。
 */
@RestController
@RequestMapping("/api/v1")
public class TradeIngestController {

    private final TradeIngestService ingestService;

    public TradeIngestController(TradeIngestService ingestService) {
        this.ingestService = ingestService;
    }

    /** POST /api/v1/trades — 批次匯入成交。 */
    @PostMapping("/trades")
    public IngestResponse ingest(@Valid @RequestBody TradeIngestRequest request) {
        return ingestService.ingest(request);
    }
}

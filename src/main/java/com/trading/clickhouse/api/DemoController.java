package com.trading.clickhouse.api;

import com.trading.clickhouse.application.DemoSeedService;
import com.trading.clickhouse.dto.BulkResponse;
import com.trading.clickhouse.dto.SeedResponse;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

/**
 * 【職責】Demo 資料 HTTP 入口：種子（12 筆教學成交）與大量灌入（N 筆隨機漫步）。
 * <p>【邊界】教學用；正式環境應關閉或加權限（本倉無 Security 模組）。
 */
@RestController
@RequestMapping("/api/v1/demo")
public class DemoController {

    private final DemoSeedService seedService;

    public DemoController(DemoSeedService seedService) {
        this.seedService = seedService;
    }

    /** POST /api/v1/demo/seed?tradeDate=2026-12-22 */
    @PostMapping("/seed")
    public SeedResponse seed(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate tradeDate) {
        return seedService.seed(tradeDate);
    }

    /** POST /api/v1/demo/bulk?tradeDate=2026-12-21&amp;count=20000 */
    @PostMapping("/bulk")
    public BulkResponse bulk(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate tradeDate,
                             @RequestParam(defaultValue = "20000") int count) {
        return seedService.bulk(tradeDate, count);
    }
}

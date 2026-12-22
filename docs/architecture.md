# TradingClickHouse 架構

> 權威：[TradingClickHouse-SPEC.md](../TradingClickHouse-SPEC.md)。圖解版：同埠 `/blueprint/`、`/docs/codeGraphic.html`。

## 1. 為什麼要獨立的分析倉

交易系統的 OLTP 庫（PostgreSQL）擅長「一筆一筆寫、隨時改」。歷史分析（一年的 5 分 K、每日 VWAP、成交排行）要掃上億列，放在 OLTP 上會吃滿 I/O、拖慢下單。做法是把成交**批次複製**到欄式 OLAP（ClickHouse），讀寫分離：

| 面向 | OLTP | 本倉（OLAP） |
|------|------|--------------|
| 寫入 | 逐筆、交易一致 | 批次（每 5000 筆一次） |
| 唯一性 | UNIQUE 約束 | ReplacingMergeTree＋匯入前查重 |
| 典型查詢 | `WHERE id = ?` | `GROUP BY toStartOfInterval(...)` |
| 舊資料 | `DELETE` | `DROP PARTITION`（月） |

## 2. 分層

```
static/（index.html、app.js、SVG K 線）
   │ fetch
api/          TradeIngestController · AnalyticsController · DemoController      ← 只做 HTTP 轉換／@Valid
   │
application/  TradeIngestService · OhlcvQueryService · AnalyticsReportService · DemoSeedService
   │          （分批、查詢保護、VWAP、Demo 資料）
   ▼
infrastructure/TradeAnalyticsStore（port）
   ├─ memory/InMemoryColumnarStore ＋ TickAggregator        ← 預設；欄式陣列＋讀寫鎖
   └─ clickhouse/ClickHouseTradeStore ＋ ClickHouseSql      ← clickhouse profile；JdbcTemplate
domain/       TradeTick · Candle · CandleInterval（白名單）· SymbolDailyStats · SymbolTurnover · StoreSummary
config/       AnalyticsProperties · AnalyticsStoreConfig（@ConditionalOnProperty 二選一）
```

規則：Controller 不碰儲存層；Service 只依賴 port；SQL 只出現在 `ClickHouseSql`。

## 3. 雙實作如何保證一致

| 項目 | memory | ClickHouse | 一致手段 |
|------|--------|------------|----------|
| 冪等 | `HashSet<tradeId>`，查重＋附加同一把寫鎖 | 同批去重 → `IN (...)` 查已存在 → batch INSERT；ReplacingMergeTree＋FINAL | 契約測試 INGEST-002 |
| 開／收 | `TickAggregator` 比 `(time, tradeId)` | `argMin/argMax(price, (trade_time, trade_id))` | 契約測試亂序案例 |
| 切桶 | `CandleInterval#bucketStart` | `toStartOfInterval(trade_time, INTERVAL …)` | OHLCV-001／002 |
| 中位數 | 排序後取 `floor(n/2)` | `quantileExact(0.5)` | REPORT-001 |
| VWAP | 都不算——`AnalyticsReportService` 統一算 | 同左 | 單一出處 |
| 價格 scale | 匯入時正規化成 2 位 | `Decimal(18,2)` | `TradeIngestService#normalize` |
| 時間 | `LocalDateTime`（以 UTC 偏移換毫秒，只做比較） | `DateTime64(3)`，伺服器 TZ=Asia/Taipei；時間以字串綁定、bucket 以 `toString` 回傳 | 不讓 JDBC 做時區轉換 |

`TradeAnalyticsStoreContract`（抽象測試）同一份斷言：`InMemoryColumnarStoreTest` 進 check；`ClickHouseLiveContractTest`（`@Tag("clickhouse")`）走 `gradlew clickhouseTest`。

## 4. 匯入路徑

1. `POST /api/v1/trades`（@Valid：tradeId 格式、symbol 大寫、price ≤ 2 位小數、qty 1～1e6）
2. `TradeIngestService#ingestTicks`：價格 `setScale(2, UNNECESSARY)` → 每 `batch-size`（5000）筆一段 → `store.insertNew(chunk)`
3. 回 `received / inserted / duplicates / batches / store`；Micrometer `analytics.ingest.trades{result}` 累加
4. Demo 種子與大量灌入走同一個 `ingestTicks`

## 5. 查詢路徑

- `OhlcvQueryService#query`：symbol 格式 → 週期白名單 → `from < to` → 預估根數 ≤ `max-candles` → `store.ohlcv`
- `AnalyticsReportService#dailyReport`：`store.dailyStats` → 補 VWAP
- `AnalyticsReportService#topSymbols`：limit 1～50 → `store.topSymbolsByTurnover`

## 6. 設定

| 鍵 | 預設 | 說明 |
|----|------|------|
| `trading.analytics.store` | `memory` | `clickhouse` profile 改 `clickhouse` |
| `trading.analytics.batch-size` | 5000 | 每批寫入筆數 |
| `trading.analytics.max-candles` | 5000 | K 線查詢保護 |
| `trading.analytics.bulk-max-count` | 200000 | 大量灌入上限 |
| `trading.analytics.clickhouse.url` | `jdbc:clickhouse://localhost:8123/analytics` | `CLICKHOUSE_URL` |
| `trading.analytics.clickhouse.username` | `trading` | `CLICKHOUSE_USER` |
| `trading.analytics.clickhouse.password` | （clickhouse profile 無預設） | `CLICKHOUSE_PASSWORD`（.env） |
| `trading.analytics.clickhouse.init-schema` | true | 啟動時 `CREATE TABLE IF NOT EXISTS` |

## 7. 延伸（非本倉範圍）

- Kafka Engine＋Materialized View：成交直接從 topic 進 ClickHouse，並預聚合 1m K 線表
- `ReplicatedReplacingMergeTree`＋Distributed 表：多節點
- TTL：`TTL trade_time + INTERVAL 3 YEAR` 自動清舊資料

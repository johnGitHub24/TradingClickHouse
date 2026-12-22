# TradingClickHouse 測試

## 入口

| 指令 | 說明 |
|------|------|
| `.\scripts\check.ps1` | unit + integration（memory 分析倉，免 Docker） |
| `.\gradlew.bat clickhouseTest` | 真 ClickHouse 契約（需 `docker compose up -d clickhouse`；讀 `.env`；**不**進 check） |
| `.\docs\run-l0-smoke.ps1` | 真開埠 L0（含 demo-entry） |
| `.\docs\run-smoke-l1.ps1` | API + UI Smoke |
| `.\docs\run-release-gate.ps1` | Release Gate（`-SkipCheck` 可略過 check） |

Gradle 任務分工：`test` 排除 `integration`／`clickhouse` 標籤；`integrationTest` 只跑 `integration`；`clickhouseTest` 只跑 `clickhouse`。測試用 `CLICKHOUSE_PASSWORD` 由 `testEnv` 注入假值（`clickhouseTest` 除外）。

## Case（單元＋整合成對）

| ID | 單元 | 整合 | 重點 |
|----|------|------|------|
| INGEST-001 | TradeIngestServiceTest | IngestIntegrationTest | 批次匯入；價格正規化 2 位；分批數 |
| INGEST-002 | TradeIngestServiceTest／TradeAnalyticsStoreContract | IngestIntegrationTest | 重送 → 200、inserted=0、duplicates=N；同批內重複只寫一次 |
| INGEST-003 | TradeIngestServiceTest（3 位小數 → 400） | IngestIntegrationTest（9 種壞 payload） | 驗證失敗 400，不寫入 |
| OHLCV-001 | OhlcvQueryServiceTest／TradeAnalyticsStoreContract | OhlcvIntegrationTest | TXF 1m 5 根；第一根 O18000 H18010 L17995 C17995 V6 |
| OHLCV-002 | CandleIntervalTest／TradeAnalyticsStoreContract | OhlcvIntegrationTest | 5m 邊界（08:49:59 → 08:45、08:50:00 → 08:50）；半開區間；亂序不影響開收 |
| OHLCV-003 | OhlcvQueryServiceTest | OhlcvIntegrationTest | 根數上限、週期白名單、from≥to、symbol 格式 → 400 |
| REPORT-001 | AnalyticsReportServiceTest／TradeAnalyticsStoreContract | ReportIntegrationTest | VWAP 18019.69／18012.00；買賣量；中位數 2／5 |
| STATS-001 | AnalyticsReportServiceTest／TradeAnalyticsStoreContract／InMemoryColumnarStoreTest | ReportIntegrationTest | Top-N MTX > TXF；limit 1～50；摘要分區 |
| SEED-001 | DemoSeedServiceTest | DemoIntegrationTest | 12 筆；同日重種全部重複 |
| BULK-001 | DemoSeedServiceTest | DemoIntegrationTest | 可重現（同日同資料）；分批；1h 6 根；上限 200000 |
| CONC-001 | InMemoryColumnarStoreTest（8 執行緒 × 500 筆） | ConcurrencyIntegrationTest（8 個種子請求） | 併發重送只寫一次 |
| CH-001 | ClickHouseSqlTest／ClickHouseTradeStoreTest | —（unit-layer-only；真 DB 見 ClickHouseLiveContractTest） | SQL 只綁 `?`、INTERVAL 白名單、FINAL、DDL 引擎／分區／排序鍵；批次查重分段 |
| TRACE-001／DASH-001 | CodeTraceMapTest | HomePageIntegrationTest | code-trace 每格類別#方法存在；首頁 Demo 入口／SVP／名詞置頂 |
| STORY-001 | StoryCodeMapTest | HomePageIntegrationTest（可服務） | story-code 與 data-ref 雙向對齊；cases ≥2 列；flow |

**真 ClickHouse 契約**：`ClickHouseLiveContractTest extends TradeAnalyticsStoreContract`（OHLCV／REPORT／STATS／INGEST-002／亂序），與 memory 同一份斷言。

## 風險情境測試（EOS `testing.md` §風險情境測試）

本倉沒有帳戶扣款，但有「同 tradeId 只算一次」的冪等承諾，且上游重送常是併發的；查詢端則有「一個請求不能拖垮分析倉」的保護承諾。

| 種類 | Case | 測試類別 | 驗證 | 層 |
|------|------|----------|------|----|
| Concurrency | CONC-001 | `InMemoryColumnarStoreTest`、`ConcurrencyIntegrationTest` | 單元：8 執行緒同時 `insertNew` 同一批 500 筆 → Σ寫入＝500、倉內 500 筆；整合：8 個 `POST /demo/seed` 同日併發 → 全 200、Σinserted＝12、Σduplicates＝84、報表 TXF 8／MTX 4 | 成對 |
| Idempotency | INGEST-002 | `TradeIngestServiceTest`、`TradeAnalyticsStoreContract`、`IngestIntegrationTest` | 同批重送 → 200、inserted 0；報表筆數不變；同一批內自己重複只寫一次 | 成對 |
| Idempotency | SEED-001／BULK-001 | `DemoSeedServiceTest`、`DemoIntegrationTest` | tradeId 決定性產生 → 重種／重灌全部重複 | 成對 |
| Query protection | OHLCV-003 | `OhlcvQueryServiceTest`、`OhlcvIntegrationTest` | 10080 根 > 5000、`2m`、from≥to、`txf; DROP` → 400 | 成對 |
| SQL safety | CH-001 | `ClickHouseSqlTest`、`ClickHouseTradeStoreTest` | 參數綁定、白名單片段、FINAL | unit-only |
| Kafka | — | — | **N/A**：無 Kafka 依賴（REST 批次匯入） | — |
| Security | — | — | **N/A**：無 Spring Security；`CLICKHOUSE_PASSWORD` 只走 `.env` | — |

## UI Smoke（runner）

`/test/runner.html`：SEED-001、OHLCV-001～003、REPORT-001、STATS-001、INGEST-002、BULK-001（6000 筆）、CONC-001（8 個種子請求 `Promise.all`）、DASH-001。

每輪用隨機交易日（2041～2099 年），同一個 bootRun 內重跑不會撞到前一輪或首頁的資料。頁尾唯讀表「風險情境測試」來源 `static/test/risk-cases.json`，與本檔同步。

## Demo-ready（真開埠）

```powershell
.\gradlew.bat bootRun                       # 終端 A
.\docs\run-release-gate.ps1 -SkipCheck      # 終端 B：L0 → API smoke → UI smoke → runner 服務檢查
.\docs\run-manual.ps1                       # 截圖操作手冊 → docs/manual/ → /manual/
```

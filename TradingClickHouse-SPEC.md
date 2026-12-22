# TradingClickHouse 規格書

> Authority contract. Conflicts resolve to this file.

## 1. 定位

單機 Spring Boot：**歷史成交分析倉（OLAP）**教學金樣——填補 TradingSolution RoadMap「ClickHouse 歷史成交／分析資料（OHLCV・報表・統計）」缺口。

- 成交 tick 批次匯入（冪等：同 tradeId 只算一次）
- OHLCV K 線（1m／5m／15m／1h／1d）、每日報表（VWAP、買賣量、中位數口數）、成交金額 Top-N、倉庫摘要
- **Ports & Adapters 雙實作**：預設 `memory` 欄式倉（免 Docker、`check` 全綠）；`clickhouse` profile 接真 ClickHouse，同一份契約測試保證數字一致
- 同埠 Demo UI（SVG K 線）；`check` 不依賴 Docker

## 2. 請求流

```
上游成交（OLTP／撮合）或 Demo 種子／大量灌入
        │  POST /api/v1/trades、/api/v1/demo/seed、/api/v1/demo/bulk
        ▼
 TradeIngestService：價格正規化（2 位）→ 每 5000 筆一批 → insertNew（去重）
        │
        ▼
 TradeAnalyticsStore（port）──memory：InMemoryColumnarStore（欄式陣列）
                            └─clickhouse：ClickHouseTradeStore（ReplacingMergeTree＋FINAL）
        │
        ▼
 GET /api/v1/ohlcv · /reports/daily · /stats/top-symbols · /stats/summary
```

## 3. 技術棧

| 層 | 選型 |
|----|------|
| 語言 | Java 21 |
| 框架 | Spring Boot 4.2 · Web MVC · Validation · Actuator＋Micrometer Prometheus · springdoc |
| 分析倉 | memory（預設）／ClickHouse 24.x（`clickhouse` profile；`clickhouse-jdbc` 0.11 + Hikari + JdbcTemplate） |
| 埠 | **8109**（ClickHouse 8123／9000，選用） |

## 4. 核心不變量

1. **冪等**：同 `tradeId` 不論重送幾次、是否併發，只計一次；重送回 `200`（計入 `duplicates`），不是 409。
2. **OHLC 決定性**：開／收依 `(trade_time, trade_id)` 取最早／最晚，與到達順序無關。
3. **半開時間窗** `[from, to)`：首尾相接的窗不重複計算。
4. **查詢保護**：單次 K 線預估根數 ≤ `max-candles`（預設 5000）；週期只允許白名單。
5. **金額精度**：價格 `Decimal(18,2)`／`BigDecimal` scale 2；VWAP＝成交金額 ÷ 量，2 位 HALF_UP，**只在 Service 算**。
6. **SQL 安全**：使用者值一律 `?` 綁定；唯一拼接片段 `INTERVAL n UNIT` 來自 enum 白名單。
7. **兩種實作數字一致**：`TradeAnalyticsStoreContract` 同一份斷言跑 memory（check）與 ClickHouse（`clickhouseTest`）。

## 5. 種子資料（教學數字的唯一來源）

同一交易日 12 筆（TXF 8、MTX 4），tradeId `SEED-yyyyMMdd-nn`：

| 預期 | 值 |
|------|----|
| TXF 5m 08:45 | O 18000 H 18040 L 17995 C 18040 V 14（7 筆）成交金額 252215 |
| TXF 5m 08:50 | O=H=L=C 18050 V 2 |
| TXF 日 | 8 筆、量 16、金額 288315、VWAP **18019.69**、買 12／賣 4、中位數 2 |
| MTX 日 | 4 筆、量 22、金額 396264、VWAP **18012.00**、買 15／賣 7、中位數 5 |
| Top-N | MTX（396264）> TXF（288315） |

## 6. 非目標

- 真實交易所行情接入（見 TradingMarketDataPipeline）、Kafka Engine 直連
- 物化檢視（Materialized View）預聚合、分散式 ClickHouse 叢集／Replicated 表
- 認證授權（無 Spring Security；Demo 端點正式環境應關閉）

## 7. 驗證

- `.\scripts\check.ps1` → unit + integration（memory 實作）
- 真 ClickHouse：`docker compose up -d clickhouse` → `.\gradlew.bat clickhouseTest`（不進 check）
- Case：`docs/testing.md`
- Demo-ready：`bootRun` 後 `.\docs\run-release-gate.ps1 -SkipCheck`（真開埠 L0／API／UI Smoke）

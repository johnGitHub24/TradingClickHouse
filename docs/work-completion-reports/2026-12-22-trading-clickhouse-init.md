# TradingClickHouse 完工檢核 — 2026-12-22

## 證據（EOS-LOOP-RELEASE）

```text
check: PASS（84 tests，0 failures；unit + integration）
fix-intellij-run: OK（bootRun (Gradle)）
bootRun: UP :8109（store=memory）
L0: ALL_L0_SMOKE_OK (health=UP, demo-entry=OK, runner=200)
L1 API: ALL_API_SMOKE_OK (SEED-001, OHLCV-001/002/003, REPORT-001, STATS-001, INGEST-002)
UI automation: PASS -Headed（SEED／OHLCV-001～003／REPORT／STATS／INGEST-002／BULK／CONC／DASH 10/10）
verify-runner: ALL_RUNNER_SERVED_OK
manual: MANUAL_OK 8 steps → docs/manual/操作手冊.html
Release: ALL_RELEASE_GATE_OK (-SkipCheck)
clickhouseTest（真 ClickHouse 契約）: 未執行 — Docker 未啟動；手動 `docker compose up -d` 後 `gradlew clickhouseTest`
EOS-GRAPH: N/A
```

## 實測數字（真開埠，與 docs/testing.md／名詞小辭典一致）

| 項目 | 結果 |
|------|------|
| 種子 | 12 筆 → 重種 dup 12 |
| TXF 1m | 5 根；第一根 O18000 H18010 L17995 C17995 V6 |
| TXF 5m | 08:45 V14／7 筆／金額 252215；08:50 V2 |
| 查詢保護 | 1m × 7 天 = 10080 根 > 5000 → 400 |
| 每日報表 | TXF VWAP 18019.69；MTX VWAP 18012.00 |
| Top-N | MTX 396264.00 > TXF 288315.00 |
| 冪等 | API 重送 1 → dup 1 |

## 交付摘要

- 路徑 A demo-ready-full（presentation on）：歷史成交分析 OHLCV／報表／統計
- 埠 8109；Ports & Adapters：記憶體欄式倉（預設）↔ ClickHouse（`clickhouse` profile）
- 同埠 Demo／hover tip（6 traces）／story 重點程式（8 段）／藍圖／名詞小辭典／SVP／截圖手冊
- 機密：`env.example`＋`scripts/init-env.ps1`；yml 與 compose 的 `CLICKHOUSE_PASSWORD` 無預設
- TradingSolution：`projects/trading-click-house.yaml`；architecture-blueprint 兩處 ClickHouse 缺口改為 TradingClickHouse；`fintech-core-realtime` 路線插在行情管線之後；RoadMap 重產（38 專案）

## 已知限制

- 真 ClickHouse 路徑僅有契約測試與 SQL 設計，本次未對真實 ClickHouse 執行（Docker 未啟動）
- `data-and-api/clickhouse-analytics` 技能在 roadmap 標 planned（SKILL.md 尚未抽回 EOS）

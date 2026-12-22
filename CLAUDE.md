# TradingClickHouse — 專案規則（薄）

繼承：EngineeringOS eos-minimal @ **0.1.29**
公版：`EngineeringOS/eos-minimal/`
權威規格：[TradingClickHouse-SPEC.md](TradingClickHouse-SPEC.md)

## EOS 採用模式
- eos-adoption: demo-ready-full
- demo-presentation: on # docs/eos-demo.profile.json

## 與公版差異

- Backend port: **8109**（ClickHouse 8123／9000 選用）
- Framework: Spring Boot 4.2 · Java 21 · Web MVC · Actuator＋Micrometer Prometheus（**無 JPA**）
- 分析倉：預設 `trading.analytics.store=memory`（欄式記憶體，免 Docker，進 check）；`clickhouse` profile 接真 ClickHouse（`clickhouse-jdbc`＋Hikari＋JdbcTemplate）
- optional-frontend: **yes**（同埠靜態 `src/main/resources/static/`）
- 驗證入口：`.\scripts\check.ps1`（`gradlew check`＝unit + integration）
- 真 ClickHouse 契約：`docker compose up -d clickhouse` → `.\gradlew.bat clickhouseTest`（`@Tag("clickhouse")`，**不**進 check）
- 本機 Demo：IntelliJ／Gradle `bootRun`（**勿**對 `*Application` 綠箭頭）→ http://localhost:8109/
- IntelliJ：`.\scripts\fix-intellij-run.ps1` → Run 選 **TradingClickHouseApplication**／**bootRun (Gradle)**
- **Demo-ready：** `bootRun` 後 `.\docs\run-release-gate.ps1`；UI Smoke `/test/runner.html`
- **Graph：** `docs/graph-routing.md`（單 Agent → `EOS-GRAPH=N/A`）
- Docs standard：`knowledge/documentation.md`
- **機密＝`.env`：** `env.example`＋`scripts/init-env.ps1`；`bootRun` 依賴 `initEnv`；`CLICKHOUSE_PASSWORD` 在 `clickhouse` profile 與 `docker-compose.yml` 皆無預設；測試以 Gradle `testEnv` 注入假值（`clickhouseTest` 除外，讀 `.env`）（EOS `security.md` §機密與 `.env` SOP）
- 無 Spring Security → 無 `docs/驗證設計.md`

## 本專案專屬

- Domain: 歷史成交分析倉 — 批次匯入（冪等）→ OHLCV K 線／每日報表（VWAP）／Top-N／摘要
- Case：INGEST-001～003、OHLCV-001～003、REPORT-001、STATS-001、SEED-001、BULK-001、CONC-001、CH-001（unit-only）、TRACE-001／STORY-001／DASH-001
- SQL 唯一出處：`ClickHouseSql`（使用者值只走 `?`；`INTERVAL` 片段只來自 `CandleInterval` enum）
- 兩實作同一份契約：`TradeAnalyticsStoreContract`（memory 進 check；ClickHouse 走 `clickhouseTest`）
- hover 呼叫鏈：`static/code-trace.json`（CodeTraceMapTest）；重點程式：`static/story-code.json`（StoryCodeMapTest）
- **操作手冊（機制 5）：** `bootRun` 後 `.\docs\run-manual.ps1` → `/manual/`
- 架構：`docs/architecture.md`；DB：`docs/資料庫設計.md`；ER：`docs/ER模型教學.md`；測試：`docs/testing.md`
- API：[API規格書.md](API規格書.md)

## DTO 寫法

- **領域值／DTO／API 回應** → Java `record`（本倉無 JPA Entity）

## 註解深度
- comment_verbosity: **detailed**
- 權威：`EngineeringOS/eos-minimal/knowledge/comments.md` §0／§3b
- 結構：【職責】【技巧】【概念】

## Git Remote
- 帳號：`johnGitHub24`；一專案一 repo
- 規範：`EngineeringOS/eos-minimal/knowledge/專案上船-GitHub.md`

## 回寫
問題與公版改善建議 → `EngineeringOS/eos-minimal/feedback/SYNC_LOG.md`

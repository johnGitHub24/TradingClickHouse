# TradingClickHouse — 專案規則（薄）

繼承：EngineeringOS eos-minimal @ **0.1.29**
公版：`EngineeringOS/eos-minimal/`
權威規格：[TradingClickHouse-SPEC.md](TradingClickHouse-SPEC.md)

## EOS 採用模式
- eos-adoption: demo-ready-full
- demo-presentation: on

## 與公版差異

- Backend port: **8109**（ClickHouse 8123／9000 選用）
- Framework: Spring Boot 4.2 · Java 21 · Web MVC · Micrometer Prometheus（無 JPA）
- 分析倉：預設 memory（進 check）；`clickhouse` profile 接真 ClickHouse
- optional-frontend: **yes**（同埠靜態）
- 驗證入口：`.\scripts\check.ps1`；真 ClickHouse：`.\gradlew.bat clickhouseTest`（不進 check）
- 本機 Demo：Gradle `bootRun`（**勿**綠箭頭）→ http://localhost:8109/
- **機密＝`.env`：** `env.example`＋`scripts/init-env.ps1`；`CLICKHOUSE_PASSWORD` 在 yml／compose 無預設（EOS `security.md` §機密與 `.env` SOP）
- **hover tip／重點程式／操作手冊（必做）：** `code-trace.json`＋`story-code.json`＋`.\docs\run-manual.ps1` → `/manual/`

## 本專案專屬

- Domain: 歷史成交分析倉（OHLCV・每日報表・統計）
- Case：見 `docs/testing.md`

## 註解深度
- comment_verbosity: **detailed**

## Git Remote
- 帳號：`johnGitHub24`；一專案一 repo

## 回寫
→ `EngineeringOS/eos-minimal/feedback/SYNC_LOG.md`

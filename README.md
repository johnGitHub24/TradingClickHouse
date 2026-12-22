# TradingClickHouse

歷史成交分析倉（OHLCV・每日報表・統計）— 成交批次匯入 → 欄式分析倉 → K 線／VWAP／Top-N。EngineeringOS 路徑 A Demo-ready 金樣，填補 TradingSolution RoadMap 的 ClickHouse 缺口。

## 快速開始

```powershell
.\scripts\check.ps1                       # unit + integration（memory 分析倉，免 Docker）
.\gradlew.bat bootRun                     # http://localhost:8109/
.\docs\run-release-gate.ps1 -SkipCheck    # 另開終端：真開埠 L0／API／UI Smoke
```

IntelliJ：`.\scripts\fix-intellij-run.ps1` → **TradingClickHouseApplication**（Gradle bootRun；勿綠箭頭）。

### 選用：真 ClickHouse

```powershell
.\scripts\init-env.ps1                    # .env 產生 CLICKHOUSE_PASSWORD
docker compose up -d clickhouse           # :8123（/play 可下 SQL）
.\gradlew.bat clickhouseTest              # 同一份契約測試打真 ClickHouse（不進 check）
.\gradlew.bat bootRun --args="--spring.profiles.active=clickhouse"
```

## Demo 劇本（首頁）

1. **種子 Demo** → 12 筆；再按一次 → duplicates=12（冪等）
2. **查 K 線** TXF・5m → 08:45 O18000 H18040 L17995 C18040 V14
3. **每日報表** → TXF VWAP 18019.69、MTX VWAP 18012.00
4. **成交金額 Top-N** → MTX 396264 > TXF 288315
5. **大量灌入** 20000 筆（灌入日＝前一天）→ 4 批、吞吐量；把交易日改成前一天看 1h K 線

## 文件入口

| 文件 | 說明 |
|------|------|
| [TradingClickHouse-SPEC.md](TradingClickHouse-SPEC.md) | 權威規格 |
| [API規格書.md](API規格書.md) | HTTP 契約 |
| [docs/architecture.md](docs/architecture.md) | 架構（Ports & Adapters、雙實作） |
| [docs/testing.md](docs/testing.md) | Case／DoD |
| [docs/資料庫設計.md](docs/資料庫設計.md) | ClickHouse 表設計 |
| [docs/ER模型教學.md](docs/ER模型教學.md) | 事實表／分區／排序鍵教學 |
| [docs/名詞小辭典.md](docs/名詞小辭典.md) | 名詞＋數據案例 |
| [docs/codeGraphic.html](docs/codeGraphic.html) | 類別關係與呼叫順序 |
| [CLAUDE.md](CLAUDE.md) | 薄 AI 規則 |

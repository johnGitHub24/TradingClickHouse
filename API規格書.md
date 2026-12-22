# TradingClickHouse API 規格書

Base URL：`http://localhost:8109`　·　Swagger：`/swagger-ui.html`　·　OpenAPI：`/v3/api-docs`

## 共通

- 時間：ISO-8601 本地時間（交易所時區 Asia/Taipei），如 `2026-12-22T08:45:05`；日期 `2026-12-22`。
- 時間窗：半開區間 `[from, to)`。
- 錯誤：`{"error": "<訊息>", "status": 400}`；參數缺漏、格式錯、驗證失敗、查詢保護一律 400。
- 回應中的 `store`：`memory` 或 `clickhouse`（目前使用的分析倉實作）。

## 1. 匯入

### POST /api/v1/trades

批次匯入成交（1～10000 筆）。冪等：已存在的 `tradeId` 不寫入，計入 `duplicates`，仍回 200。

```json
{
  "trades": [
    { "tradeId": "T-0001", "symbol": "TXF", "tradeTime": "2026-12-22T09:00:00",
      "price": 18000, "quantity": 2, "side": "BUY" }
  ]
}
```

| 欄位 | 規則 |
|------|------|
| tradeId | 必填，≤64，`[A-Za-z0-9_.:-]+` |
| symbol | 必填，`[A-Z0-9]{2,10}` |
| tradeTime | 必填 |
| price | 必填，> 0，最多 2 位小數 |
| quantity | 1～1,000,000 |
| side | `BUY`／`SELL` |

**200**

```json
{ "received": 1, "inserted": 1, "duplicates": 0, "batches": 1, "store": "memory" }
```

## 2. 查詢

### GET /api/v1/ohlcv

| 參數 | 必填 | 說明 |
|------|------|------|
| symbol | ✓ | 商品 |
| interval | | `1m`（預設）／`5m`／`15m`／`1h`／`1d` |
| from | ✓ | 起（含） |
| to | ✓ | 迄（不含） |

查詢保護：`ceil((to − from) ÷ 週期) > 5000` → 400 `time window too large: N candles > max 5000; use a larger interval`。

**200**（種子日 TXF 5m）

```json
{
  "symbol": "TXF", "interval": "5m",
  "from": "2026-12-22T00:00:00", "to": "2026-12-23T00:00:00", "store": "memory",
  "candles": [
    { "bucketStart": "2026-12-22T08:45:00", "open": 18000.00, "high": 18040.00, "low": 17995.00,
      "close": 18040.00, "volume": 14, "trades": 7, "turnover": 252215.00 },
    { "bucketStart": "2026-12-22T08:50:00", "open": 18050.00, "high": 18050.00, "low": 18050.00,
      "close": 18050.00, "volume": 2, "trades": 1, "turnover": 36100.00 }
  ]
}
```

沒有成交的商品／時段回空陣列（不是 404）。

### GET /api/v1/reports/daily?tradeDate=2026-12-22

每商品一列，依 symbol 排序。`vwap`＝turnover ÷ volume（2 位、HALF_UP）；`medianQty`＝口數中位數（quantileExact 0.5）。

```json
{
  "tradeDate": "2026-12-22", "store": "memory",
  "rows": [
    { "symbol": "MTX", "trades": 4, "volume": 22, "turnover": 396264.00, "vwap": 18012.00,
      "open": 18002.00, "high": 18020.00, "low": 18002.00, "close": 18020.00,
      "buyVolume": 15, "sellVolume": 7, "medianQty": 5 },
    { "symbol": "TXF", "trades": 8, "volume": 16, "turnover": 288315.00, "vwap": 18019.69,
      "open": 18000.00, "high": 18050.00, "low": 17995.00, "close": 18050.00,
      "buyVolume": 12, "sellVolume": 4, "medianQty": 2 }
  ]
}
```

### GET /api/v1/stats/top-symbols?from=…&to=…&limit=5

依成交金額 DESC（同額依 symbol）取前 N；`limit` 1～50（預設 5），超出 → 400。

```json
{ "from": "2026-12-22T00:00:00", "to": "2026-12-23T00:00:00", "limit": 5, "store": "memory",
  "rows": [ { "symbol": "MTX", "turnover": 396264.00, "volume": 22, "trades": 4 },
            { "symbol": "TXF", "turnover": 288315.00, "volume": 16, "trades": 8 } ] }
```

### GET /api/v1/stats/summary

```json
{ "store": "memory", "totalTrades": 12, "symbolCount": 2,
  "firstTradeTime": "2026-12-22T08:45:05", "lastTradeTime": "2026-12-22T08:51:00",
  "partitions": ["202612"] }
```

## 3. Demo（教學用；正式環境應關閉）

### POST /api/v1/demo/seed?tradeDate=2026-12-22

寫入 12 筆固定成交（見 SPEC §5）。同日再呼叫 → `inserted=0, duplicates=12`。

```json
{ "tradeDate": "2026-12-22", "received": 12, "inserted": 12, "duplicates": 0, "symbols": ["TXF", "MTX"] }
```

### POST /api/v1/demo/bulk?tradeDate=2026-12-21&count=20000

以交易日為亂數種子產生 `count` 筆隨機漫步成交（TXF／MTX／TE 權重 50／30／20，時間均勻分布 08:45～13:45），分批寫入並計時。`count` 1～200000，超出 → 400。同日同筆數重灌 → 全部 duplicates。

```json
{ "tradeDate": "2026-12-21", "requested": 20000, "inserted": 20000, "duplicates": 0,
  "batches": 4, "elapsedMs": 85, "ticksPerSecond": 235294 }
```

## 4. 維運

| 路徑 | 說明 |
|------|------|
| `/actuator/health` | 健康檢查 |
| `/actuator/prometheus` | 指標；`analytics_ingest_trades_total{result="inserted"|"duplicate"}` |

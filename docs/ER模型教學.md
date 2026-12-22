# ER 模型教學：分析倉的「一張寬表」

> 同埠圖解：`/docs/erModel.html`、`/blueprint/` §5。權威欄位定義：[資料庫設計.md](資料庫設計.md)。

## 1. 讀圖

```mermaid
erDiagram
  TRADE_TICKS {
    String trade_id "冪等鍵"
    LowCardinality_String symbol "ORDER BY 第 1 位"
    DateTime64_3 trade_time "ORDER BY 第 2 位、分區依據"
    Date trade_date "MATERIALIZED"
    Decimal_18_2 price
    UInt32 quantity
    Enum8 side
    DateTime64_3 ingested_at "版本欄"
  }
  SYMBOL_DIM ||--o{ TRADE_TICKS : "商品（示意，未實作）"
```

- 只有一張**事實表**：一列＝一筆成交。沒有外鍵，沒有 JOIN 才是常態。
- `SYMBOL_DIM` 是星狀模型的**維度**示意（商品名稱、跳動單位）。維度很小，需要時用 ClickHouse Dictionary 或小表 JOIN。

## 2. 和 OLTP 正規化的差別

| 問題 | OLTP（3NF，見 TradingRDBS） | OLAP（本倉） |
|------|------------------------------|--------------|
| 商品名稱放哪？ | 獨立 symbol 表，訂單存 FK | 事實表只存代碼；名稱在維度 |
| 為什麼不拆表？ | 避免更新異常 | 成交不會被更新；JOIN 在大量掃描時很貴 |
| 唯一性 | UNIQUE 約束 | 排序鍵＋ReplacingMergeTree（最終一致）＋FINAL |
| 主鍵用途 | 唯一識別一列 | 決定資料在磁碟上的排列順序（稀疏索引） |

## 3. 排序鍵怎麼選（練習）

查詢「TXF 今天 08:45～09:00 的 1m K 線」：

| 排序鍵 | 需要讀的資料 |
|--------|--------------|
| `(symbol, trade_time, trade_id)` ✅ | 只讀 TXF 那 15 分鐘 |
| `(trade_time, symbol)` | 讀所有商品那 15 分鐘，再過濾 |
| `(trade_id)` | 幾乎全表 |

原則：**最常過濾、基數較低的欄放前面**；能讓相同值相鄰（壓縮更好）。

## 4. 種子資料在磁碟上的順序

| 順序 | trade_id | symbol | trade_time |
|------|----------|--------|------------|
| 1 | SEED-…-09 | MTX | 08:45:10 |
| 2 | SEED-…-10 | MTX | 08:45:40 |
| 3 | SEED-…-11 | MTX | 08:46:20 |
| 4 | SEED-…-12 | MTX | 08:51:00 |
| 5 | SEED-…-01 | TXF | 08:45:05 |
| … | … | TXF | … |
| 12 | SEED-…-08 | TXF | 08:50:00 |

MTX 在前（字典序）、各自依時間排序——所以查 TXF 是一段連續資料。

/**
 * TradingClickHouse UI Smoke — 對齊 docs/testing.md
 * 每案必有 note：說明功能測試目的（EOS C-03）。
 * <p>每輪用隨機交易日（2041～2099 年）：同一個 bootRun 內重跑 Runner，不會撞到前一輪或首頁種子的資料，
 * 數字（K 線、VWAP、Top-N）才能每次都精確斷言。
 */

const JSON_HEADERS = { 'Content-Type': 'application/json' };

/**
 * 【職責】產生本輪專用交易日；日固定 1～27，隔天一定存在（半開區間 to＝D+1 不必處理月底）。
 */
function randomTradeDate() {
  const y = 2041 + Math.floor(Math.random() * 59);
  const m = 1 + Math.floor(Math.random() * 12);
  const d = 1 + Math.floor(Math.random() * 27);
  return y + '-' + String(m).padStart(2, '0') + '-' + String(d).padStart(2, '0');
}

function nextDay(day) {
  const [y, m, d] = day.split('-').map(Number);
  return y + '-' + String(m).padStart(2, '0') + '-' + String(d + 1).padStart(2, '0');
}

async function call(method, path, body) {
  const opts = { method, headers: JSON_HEADERS, cache: 'no-store' };
  if (body !== undefined) opts.body = JSON.stringify(body);
  const r = await fetch(path, opts);
  const text = await r.text();
  let json = null;
  try { json = text ? JSON.parse(text) : null; } catch { json = null; }
  return { status: r.status, body: json };
}

async function ok(method, path, body) {
  const r = await call(method, path, body);
  if (r.status !== 200) throw new Error(method + ' ' + path + ' HTTP ' + r.status + ' ' + JSON.stringify(r.body));
  return r.body;
}

function expectEq(label, actual, expected) {
  if (Number(actual) !== Number(expected)) throw new Error(label + ' expected ' + expected + ' got ' + actual);
}

const ohlcvUrl = (day, symbol, interval) =>
  '/api/v1/ohlcv?symbol=' + symbol + '&interval=' + interval + '&from=' + day + 'T00:00:00&to=' + nextDay(day) + 'T00:00:00';

export const cases = [
  {
    id: 'SEED-001',
    name: '種子 12 筆 → 再種一次全部重複',
    note: '功能測試：一鍵種子寫入 TXF 8＋MTX 4 筆教學成交；同日再按一次必須冪等。成功條件：第一次 inserted=12、第二次 inserted=0／duplicates=12。',
    async run(ctx) {
      ctx.day = randomTradeDate();
      const first = await ok('POST', '/api/v1/demo/seed?tradeDate=' + ctx.day);
      expectEq('first inserted', first.inserted, 12);
      const again = await ok('POST', '/api/v1/demo/seed?tradeDate=' + ctx.day);
      expectEq('second inserted', again.inserted, 0);
      expectEq('second duplicates', again.duplicates, 12);
      return 'day=' + ctx.day + ' 12 → 0 (dup 12)';
    }
  },
  {
    id: 'OHLCV-001',
    name: 'TXF 1m K 線（第一根 O18000 H18010 L17995 C17995 V6）',
    note: '功能測試：分鐘 K 線的開高低收量是否等於手算值；open／close 依成交時間決定。成功條件：5 根、第一根 O=18000 H=18010 L=17995 C=17995 V=6、最後一根 08:50 V=2。',
    async run(ctx) {
      const r = await ok('GET', ohlcvUrl(ctx.day, 'TXF', '1m'));
      expectEq('candles', r.candles.length, 5);
      const c = r.candles[0];
      expectEq('open', c.open, 18000); expectEq('high', c.high, 18010);
      expectEq('low', c.low, 17995); expectEq('close', c.close, 17995); expectEq('volume', c.volume, 6);
      if (!String(r.candles[4].bucketStart).endsWith('T08:50:00')) throw new Error('last bucket ' + r.candles[4].bucketStart);
      return '5 candles, first O18000 H18010 L17995 C17995 V6 (store=' + r.store + ')';
    }
  },
  {
    id: 'OHLCV-002',
    name: 'TXF 5m 切桶邊界（08:49:59 留在 08:45，08:50:00 開新根）',
    note: '功能測試：時間桶向下取整與邊界歸屬。成功條件：2 根；第一根 O=18000 H=18040 L=17995 C=18040 V=14（7 筆）、成交金額 252215；第二根 O=18050 V=2。',
    async run(ctx) {
      const r = await ok('GET', ohlcvUrl(ctx.day, 'TXF', '5m'));
      expectEq('candles', r.candles.length, 2);
      const [a, b] = r.candles;
      expectEq('open', a.open, 18000); expectEq('high', a.high, 18040); expectEq('close', a.close, 18040);
      expectEq('volume', a.volume, 14); expectEq('trades', a.trades, 7); expectEq('turnover', a.turnover, 252215);
      expectEq('2nd open', b.open, 18050); expectEq('2nd volume', b.volume, 2);
      return '08:45 V14/n7/252215 · 08:50 V2';
    }
  },
  {
    id: 'OHLCV-003',
    name: '查詢保護：1m × 7 天、未知週期 → 400',
    note: '功能測試：分析 API 對外開放時的閘門——根數超過 5000、週期不在白名單、時間窗顛倒都要擋。成功條件：三種請求都 HTTP 400 且回 error 訊息（不是 500）。',
    async run(ctx) {
      const tooMany = await call('GET', '/api/v1/ohlcv?symbol=TXF&interval=1m&from=2041-01-01T00:00:00&to=2041-01-08T00:00:00');
      if (tooMany.status !== 400 || !String(tooMany.body?.error).includes('10080')) throw new Error('too many: ' + tooMany.status + ' ' + JSON.stringify(tooMany.body));
      const badInterval = await call('GET', ohlcvUrl(ctx.day, 'TXF', '2m'));
      if (badInterval.status !== 400) throw new Error('2m HTTP ' + badInterval.status);
      const reversed = await call('GET', '/api/v1/ohlcv?symbol=TXF&interval=1m&from=' + ctx.day + 'T10:00:00&to=' + ctx.day + 'T09:00:00');
      if (reversed.status !== 400) throw new Error('reversed HTTP ' + reversed.status);
      return '400 × 3（10080 candles > 5000、2m、from>to）';
    }
  },
  {
    id: 'REPORT-001',
    name: '每日報表：TXF VWAP 18019.69、MTX VWAP 18012.00',
    note: '功能測試：每商品一列的日統計與 VWAP（成交金額 ÷ 量，2 位四捨五入）。成功條件：2 列；TXF 筆數 8、量 16、金額 288315、VWAP 18019.69、買 12／賣 4、中位數 2；MTX 量 22、VWAP 18012.00、中位數 5。',
    async run(ctx) {
      const r = await ok('GET', '/api/v1/reports/daily?tradeDate=' + ctx.day);
      expectEq('rows', r.rows.length, 2);
      const mtx = r.rows.find((x) => x.symbol === 'MTX');
      const txf = r.rows.find((x) => x.symbol === 'TXF');
      expectEq('TXF trades', txf.trades, 8); expectEq('TXF volume', txf.volume, 16);
      expectEq('TXF turnover', txf.turnover, 288315); expectEq('TXF vwap', txf.vwap, 18019.69);
      expectEq('TXF buy', txf.buyVolume, 12); expectEq('TXF sell', txf.sellVolume, 4); expectEq('TXF median', txf.medianQty, 2);
      expectEq('MTX volume', mtx.volume, 22); expectEq('MTX vwap', mtx.vwap, 18012); expectEq('MTX median', mtx.medianQty, 5);
      return 'TXF VWAP ' + txf.vwap + ' · MTX VWAP ' + mtx.vwap;
    }
  },
  {
    id: 'STATS-001',
    name: '成交金額 Top-N：MTX 396264 > TXF 288315',
    note: '功能測試：時間窗內依成交金額排序；limit 超過 50 要擋。成功條件：第 1 名 MTX（396264）、第 2 名 TXF（288315）；limit=51 → HTTP 400。',
    async run(ctx) {
      const r = await ok('GET', '/api/v1/stats/top-symbols?from=' + ctx.day + 'T00:00:00&to=' + nextDay(ctx.day) + 'T00:00:00&limit=5');
      if (r.rows[0]?.symbol !== 'MTX' || r.rows[1]?.symbol !== 'TXF') throw new Error('order ' + JSON.stringify(r.rows));
      expectEq('MTX turnover', r.rows[0].turnover, 396264);
      const bad = await call('GET', '/api/v1/stats/top-symbols?from=' + ctx.day + 'T00:00:00&to=' + nextDay(ctx.day) + 'T00:00:00&limit=51');
      if (bad.status !== 400) throw new Error('limit 51 HTTP ' + bad.status);
      return 'MTX 396264 > TXF 288315 · limit 51 → 400';
    }
  },
  {
    id: 'INGEST-002',
    name: 'API 匯入同一批兩次 → 第二次全部 duplicates',
    note: '功能測試：上游重送同一批成交（重試是常態），分析倉不可重複計算。成功條件：第一次 inserted=2；第二次 HTTP 200、inserted=0、duplicates=2；格式錯（3 位小數）→ 400。',
    async run(ctx) {
      const day = randomTradeDate();
      const tag = Date.now().toString(36);
      const batch = { trades: [
        { tradeId: 'UI-' + tag + '-1', symbol: 'TXF', tradeTime: day + 'T09:00:00', price: 18000, quantity: 1, side: 'BUY' },
        { tradeId: 'UI-' + tag + '-2', symbol: 'TXF', tradeTime: day + 'T09:00:01', price: 18001.5, quantity: 2, side: 'SELL' }
      ] };
      const first = await ok('POST', '/api/v1/trades', batch);
      expectEq('first inserted', first.inserted, 2);
      const again = await ok('POST', '/api/v1/trades', batch);
      expectEq('again inserted', again.inserted, 0); expectEq('again duplicates', again.duplicates, 2);
      const bad = await call('POST', '/api/v1/trades', { trades: [{ ...batch.trades[0], tradeId: 'UI-' + tag + '-3', price: 1.005 }] });
      if (bad.status !== 400) throw new Error('3 decimals HTTP ' + bad.status);
      ctx.ingestDay = day;
      return '2 → 0 (dup 2) · 1.005 → 400';
    }
  },
  {
    id: 'BULK-001',
    name: '大量灌入 6000 筆 → 2 批；重灌全部重複',
    note: '功能測試：批次寫入（batch-size 5000）與可重現的隨機資料（同日同筆數＝同一批 tradeId）。成功條件：inserted=6000、batches=2、ticksPerSecond>0；同日重灌 inserted=0、duplicates=6000；報表 3 個商品。',
    async run() {
      const day = randomTradeDate();
      const first = await ok('POST', '/api/v1/demo/bulk?tradeDate=' + day + '&count=6000');
      expectEq('inserted', first.inserted, 6000); expectEq('batches', first.batches, 2);
      if (!(first.ticksPerSecond > 0)) throw new Error('ticksPerSecond ' + first.ticksPerSecond);
      const again = await ok('POST', '/api/v1/demo/bulk?tradeDate=' + day + '&count=6000');
      expectEq('again inserted', again.inserted, 0); expectEq('again duplicates', again.duplicates, 6000);
      const report = await ok('GET', '/api/v1/reports/daily?tradeDate=' + day);
      expectEq('symbols', report.rows.length, 3);
      return 'day=' + day + ' 6000 in ' + first.elapsedMs + ' ms (~' + first.ticksPerSecond + '/s) · rerun dup 6000';
    }
  },
  {
    id: 'CONC-001',
    name: '同日 8 個種子請求同時送出 → 只寫入 12 筆',
    note: '功能測試：冪等在併發下也要成立（多個上游同時重送）。成功條件：8 筆全部 HTTP 200、Σinserted=12、Σduplicates=84；報表 TXF 8 筆、MTX 4 筆。',
    async run() {
      const day = randomTradeDate();
      const results = await Promise.all(Array.from({ length: 8 }, () => call('POST', '/api/v1/demo/seed?tradeDate=' + day)));
      if (results.some((r) => r.status !== 200)) throw new Error('statuses ' + results.map((r) => r.status).join(','));
      const inserted = results.reduce((s, r) => s + r.body.inserted, 0);
      const dup = results.reduce((s, r) => s + r.body.duplicates, 0);
      expectEq('Σinserted', inserted, 12); expectEq('Σduplicates', dup, 84);
      const report = await ok('GET', '/api/v1/reports/daily?tradeDate=' + day);
      expectEq('TXF trades', report.rows.find((x) => x.symbol === 'TXF').trades, 8);
      return 'day=' + day + ' 8×200 Σinserted=12 Σdup=84';
    }
  },
  {
    id: 'DASH-001',
    name: '首頁含 Demo 入口、data-trace 與重點程式',
    note: '功能測試：教學前台契約是否齊——Demo 入口卡、名詞小辭典置頂、K 線按鈕 hover 呼叫鏈、重點程式 data-ref、倉庫摘要可讀。成功條件：首頁含 data-eos-demo-entry、nav-glossary、action:ohlcv、OhlcvQueryService#query；code-trace 有 action:ohlcv；summary store 有值。',
    async run() {
      const map = await fetch('/code-trace.json', { cache: 'no-store' }).then((r) => r.json());
      if (!map.traces?.['action:ohlcv']) throw new Error('missing action:ohlcv');
      const html = await fetch('/', { cache: 'no-store' }).then((r) => r.text());
      for (const needle of ['data-eos-demo-entry', 'nav-glossary', 'data-trace="action:ohlcv"', 'data-ref="application.OhlcvQueryService#query"']) {
        if (!html.includes(needle)) throw new Error('home missing ' + needle);
      }
      const summary = await ok('GET', '/api/v1/stats/summary');
      if (!summary.store) throw new Error('summary without store');
      return 'demo-entry + traces ok · store=' + summary.store + ' total=' + summary.totalTrades;
    }
  }
];

/**
 * 【職責】渲染「風險情境測試（由 gradlew check 整合測試驗證）」唯讀表。
 * <p>【技巧】資料來源 {@code /test/risk-cases.json}（與 docs/testing.md §風險情境測試同步）；
 * 字串一律經 {@code textContent} 寫入，不拼 innerHTML。
 * <p>【概念】表格不放 {@code .fail} 類別：headless 以頁面上 {@code .fail} 數量判定失敗。
 */
export async function renderRiskCases(body) {
  if (!body) return;
  try {
    const res = await fetch('/test/risk-cases.json', { cache: 'no-store' });
    if (!res.ok) throw new Error('HTTP ' + res.status);
    const data = await res.json();
    for (const row of data.cases) {
      const tr = document.createElement('tr');
      for (const v of [row.caseId, row.category, row.verifies, row.testClass, row.runner, row.bugFixed || '—']) {
        const td = document.createElement('td');
        td.textContent = v;
        tr.appendChild(td);
      }
      body.appendChild(tr);
    }
  } catch (e) {
    const tr = document.createElement('tr');
    const td = document.createElement('td');
    td.colSpan = 6;
    td.textContent = 'risk-cases.json 載入失敗：' + e;
    tr.appendChild(td);
    body.appendChild(tr);
  }
}

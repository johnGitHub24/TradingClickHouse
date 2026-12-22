/**
 * 【職責】TradingClickHouse 操作手冊劇本（自動截圖＋紅框標註）。
 * 【概念】EOS 機制 5 同埠裁剪；真開埠後 .\docs\run-manual.ps1 重產。
 * 【技巧】callout 的 sel 必須畫面上找得到，否則產生失敗；expect 用函式時讀實際 API 回應，數字不寫死。
 */

export const meta = {
  title: 'TradingClickHouse 操作手冊',
  subtitle: '歷史成交 → OHLCV K 線 → 每日報表（VWAP）→ Top-N 統計（自動截圖＋編號標註）',
  prereq: [
    { item: '網址', value: 'http://localhost:8109/', note: 'Gradle bootRun（勿對 *Application 綠箭頭）' },
    { item: '倉庫', value: 'store=memory', note: '預設欄式記憶體倉；`clickhouse` profile 換真 ClickHouse，畫面相同' },
    { item: '驗證', value: 'check.ps1', note: '單元＋整合不進本手冊' },
    { item: '重產', value: '.\\docs\\run-manual.ps1', note: 'bootRun UP 後執行；標註找不到即失敗' }
  ]
};

export const chapters = [
  { id: 'start', title: '開始：Demo 入口與種子' },
  { id: 'query', title: '查詢：K 線、報表、Top-N' },
  { id: 'ops', title: '大量灌入與背後程式' }
];

export const outcomes = [
  { key: 'ohlcv', label: 'K 線有資料', step: 'ohlcv', tone: 'ok' },
  { key: 'report', label: 'VWAP 報表', step: 'daily', tone: 'ok' }
];

const findRow = (rows, symbol) => (Array.isArray(rows) ? rows.find((r) => r.symbol === symbol) : null);

export const steps = [
  {
    id: 'overview',
    chapter: 'start',
    title: '首頁全貌：Demo 入口與操作列',
    shot: 'full',
    async run({ ui }) {
      await ui.open();
    },
    callouts: [
      { sel: '[data-eos-demo-entry="true"]', text: 'Demo 入口：名詞小辭典（第一個）／操作手冊／藍圖／Runner' },
      { sel: '[data-testid="store-badge"]', text: '目前倉庫：memory 或 clickhouse' },
      { sel: '[data-testid="btn-seed"]', text: '種子 Demo：寫入 12 筆教學成交' },
      { sel: '[data-testid="btn-ohlcv"]', text: '查 K 線（依商品／週期）' }
    ],
    purpose: '一頁看懂入口：上方教學捷徑，中間操作列，下方 K 線／報表／Top-N 面板。',
    ops: ['開啟 http://localhost:8109/', '確認右上倉庫徽章', '需要名詞時先點「名詞小辭典」'],
    expect: '首頁載入；Demo 入口、倉庫徽章與操作按鈕可見。',
    cases: ['DASH-001'],
    api: 'GET /actuator/health · GET /api/v1/stats/summary',
    traceKey: null
  },
  {
    id: 'seed',
    chapter: 'start',
    title: '種子 Demo：TXF 8 筆＋MTX 4 筆',
    shot: 'full',
    async run({ ui, state }) {
      state.seed = await ui.seed();
    },
    callouts: [
      { sel: '[data-testid="input-trade-date"]', text: '交易日（預設今日）' },
      { sel: '[data-testid="btn-seed"]', text: '種子 Demo' },
      { sel: '[data-testid="toast"]', text: '提示：新寫入／重複筆數' },
      { sel: '[data-testid="summary"]', text: '摘要區顯示回應 JSON' }
    ],
    purpose: '寫入固定 12 筆教學成交（含一筆亂序到達）。同日再按一次全部算重複，不會灌出雙倍成交量。',
    ops: ['確認 tradeDate', '按「種子 Demo」', '看 toast 的 inserted／duplicates'],
    expect: (s) => `inserted=${s.seed?.inserted ?? '?'}；duplicates=${s.seed?.duplicates ?? '?'}（首次 12／0，重按 0／12）`,
    cases: ['SEED-001', 'INGEST-002'],
    api: 'POST /api/v1/demo/seed?tradeDate=',
    traceKey: 'action:seed'
  },
  {
    id: 'ohlcv',
    chapter: 'query',
    title: '查 K 線：TXF 1 分鐘',
    shot: 'full',
    scrollTo: '#panel-ohlcv',
    async run({ ui, state }) {
      await ui.select('[data-testid="select-symbol"]', 'TXF');
      await ui.select('[data-testid="select-interval"]', '1m');
      state.ohlcv = await ui.ohlcv();
    },
    callouts: [
      { sel: '[data-testid="select-interval"]', text: '週期白名單：1m／5m／15m／1h／1d' },
      { sel: '[data-testid="ohlcv-chart"]', text: 'K 線：紅漲綠跌，下方灰柱為成交量' },
      { sel: '[data-testid="ohlcv-body"]', text: '每根 O／H／L／C／V 明細' }
    ],
    purpose: '同一批成交依時間切桶聚合成 K 線；開盤＝最早一筆、收盤＝最晚一筆（亂序到達也正確）。',
    ops: ['商品選 TXF、週期選 1m', '按「查 K 線」', '對照第一根：O18000 H18010 L17995 C17995 V6'],
    expect: (s) => {
      const c = s.ohlcv?.candles?.[0];
      return `candles=${s.ohlcv?.candles?.length ?? '?'}；第一根 O${c?.open ?? '?'} H${c?.high ?? '?'} L${c?.low ?? '?'} C${c?.close ?? '?'} V${c?.volume ?? '?'}`;
    },
    cases: ['OHLCV-001', 'OHLCV-002'],
    api: 'GET /api/v1/ohlcv?symbol=&interval=&from=&to=',
    traceKey: 'action:ohlcv'
  },
  {
    id: 'daily',
    chapter: 'query',
    title: '每日報表：VWAP、買賣量、中位數',
    shot: 'full',
    scrollTo: '#panel-report',
    async run({ ui, state }) {
      state.report = await ui.daily();
    },
    callouts: [
      { sel: '[data-testid="btn-daily"]', text: '每日報表' },
      { sel: '[data-testid="report-body"]', text: '每商品一列：筆數／量／金額／VWAP／買賣量／中位數' }
    ],
    purpose: 'VWAP＝成交金額 ÷ 成交量（BigDecimal、2 位、HALF_UP），只在 Service 算一次，記憶體倉與 ClickHouse 結果一致。',
    ops: ['按「每日報表」', '對照 TXF VWAP 18019.69、MTX VWAP 18012.00'],
    expect: (s) => {
      const t = findRow(s.report?.rows, 'TXF');
      const m = findRow(s.report?.rows, 'MTX');
      return `TXF VWAP=${t?.vwap ?? '?'}（量 ${t?.volume ?? '?'}）；MTX VWAP=${m?.vwap ?? '?'}（量 ${m?.volume ?? '?'}）`;
    },
    cases: ['REPORT-001'],
    api: 'GET /api/v1/reports/daily?tradeDate=',
    traceKey: 'action:daily'
  },
  {
    id: 'top',
    chapter: 'query',
    title: '成交金額 Top-N',
    shot: 'full',
    scrollTo: '#panel-top',
    async run({ ui, state }) {
      state.top = await ui.top();
    },
    callouts: [
      { sel: '[data-testid="btn-top"]', text: '成交金額 Top-N（limit 5）' },
      { sel: '[data-testid="top-body"]', text: '依成交金額排序：MTX 量大排第一' }
    ],
    purpose: 'GROUP BY 商品後依成交金額排序；分析庫最擅長的「掃大量列、回少量列」。',
    ops: ['按「成交金額 Top-N」', '確認 MTX 在 TXF 之前'],
    expect: (s) => `第一名=${s.top?.rows?.[0]?.symbol ?? '?'}（${s.top?.rows?.[0]?.turnover ?? '?'}）`,
    cases: ['STATS-001'],
    api: 'GET /api/v1/stats/top-symbols?from=&to=&limit=5',
    traceKey: 'action:top'
  },
  {
    id: 'bulk',
    chapter: 'ops',
    title: '大量灌入：隨機漫步 20,000 筆',
    shot: 'full',
    async run({ ui, state }) {
      state.bulk = await ui.bulk();
    },
    callouts: [
      { sel: '[data-testid="input-bulk-date"]', text: '灌入日（預設交易日前一天，不污染教學數字）' },
      { sel: '[data-testid="input-bulk-count"]', text: '筆數（上限 200,000）' },
      { sel: '[data-testid="btn-bulk"]', text: '大量灌入' },
      { sel: '[data-testid="summary"]', text: '回應：inserted／batches（每批 5,000）' }
    ],
    purpose: '模擬真實寫入量：分批 5,000 筆一次 INSERT（ClickHouse 喜歡大批、少次）。',
    ops: ['保留預設日期與筆數', '按「大量灌入」', '看 batches 數'],
    expect: (s) => `inserted=${s.bulk?.inserted ?? '?'}；batches=${s.bulk?.batches ?? '?'}`,
    cases: ['BULK-001'],
    api: 'POST /api/v1/demo/bulk?tradeDate=&count=',
    traceKey: 'action:bulk'
  },
  {
    id: 'hover',
    chapter: 'ops',
    title: 'hover 呼叫鏈：K 線按鈕 tip',
    shot: 'full',
    keepScroll: true,
    async run({ ui }) {
      await ui.hover('[data-testid="btn-ohlcv"]');
    },
    callouts: [
      { sel: '[data-testid="btn-ohlcv"]', text: '帶 data-trace 的查 K 線鈕' },
      { sel: '[data-testid="trace-tip"]', text: 'tooltip：HTTP 入口→Controller→Service→Store 中文' }
    ],
    purpose: '不黑箱：滑鼠懸停即可看到實際呼叫鏈（EOS 機制 4）。',
    ops: ['把滑鼠移到「查 K 線」', '閱讀 tip 內容'],
    expect: '出現 trace-tip；含 AnalyticsController／OhlcvQueryService／TradeAnalyticsStore。',
    cases: ['TRACE-001', 'DASH-001'],
    api: '（前端）/code-trace.json',
    traceKey: 'action:ohlcv'
  },
  {
    id: 'story',
    chapter: 'ops',
    title: '重點程式：流程圖＋程式＋案例表',
    shot: 'full',
    scrollTo: '#story-panel',
    async run({ ui }) {
      await ui.openStory();
    },
    callouts: [
      { sel: '#story-panel details.story > summary', text: '範例 ⇄ 程式 對照' },
      { sel: '#story-panel .peek-row .peek-cases', text: '展開後：流程圖、精華程式、案例數據表' }
    ],
    purpose: '每列「▼ 重點程式」展開該方法的流程圖與案例數字，直接對照畫面上的結果。',
    ops: ['捲到「範例 ⇄ 程式 對照」', '按第一列「▼ 重點程式」'],
    expect: '展開區含流程圖、程式摘錄與至少 2 列案例。',
    cases: ['STORY-001'],
    api: '（前端）/story-code.json',
    traceKey: null
  }
];

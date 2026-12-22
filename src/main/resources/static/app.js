/**
 * 【職責】TradingClickHouse 同埠 Demo 前端：種子／大量灌入 → K 線（SVG）→ 每日報表 → Top-N → 倉庫摘要。
 * 【技巧】只呼叫公開 REST API，不做任何計算（OHLC、VWAP 全由後端算），前端只負責「畫」；
 *         伺服器回來的字串進 innerHTML 前一律 esc()，數字用 fmt() 統一格式。
 * 【概念】K 線查詢的時間窗固定為「交易日 00:00 起的整天」半開區間 [D, D+1)，
 *         1m 週期最多 1440 根，仍在後端查詢保護上限（5000 根）之內。
 */
(function () {
  const $ = (id) => document.getElementById(id);

  /** 本機時區的 yyyy-MM-dd（不用 toISOString：台北早上 8 點前會變成 UTC 前一天）。 */
  function localDate(d) {
    const z = (n) => String(n).padStart(2, '0');
    return `${d.getFullYear()}-${z(d.getMonth() + 1)}-${z(d.getDate())}`;
  }

  function addDays(dateStr, days) {
    const [y, m, d] = dateStr.split('-').map(Number);
    return localDate(new Date(y, m - 1, d + days));
  }

  function esc(v) {
    return String(v == null ? '' : v)
      .replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;').replace(/'/g, '&#39;');
  }

  function fmt(n) {
    if (n == null || n === '') return '—';
    const num = Number(n);
    return Number.isFinite(num) ? num.toLocaleString('en-US', { maximumFractionDigits: 2 }) : esc(n);
  }

  function toast(msg) {
    const el = $('toast');
    if (el) el.textContent = msg;
  }

  async function api(method, path) {
    const res = await fetch(path, { method, headers: { 'Accept': 'application/json' } });
    const text = await res.text();
    let data = null;
    try { data = text ? JSON.parse(text) : null; } catch { data = { raw: text }; }
    if (!res.ok) {
      throw new Error((data && data.error) || text || res.status);
    }
    return data;
  }

  const tradeDate = () => $('tradeDate').value || localDate(new Date());
  const dayWindow = () => ({ from: `${tradeDate()}T00:00:00`, to: `${addDays(tradeDate(), 1)}T00:00:00` });

  function renderSummary(obj) {
    $('summary').textContent = JSON.stringify(obj, null, 2);
  }

  // ---------- K 線 SVG ----------
  // 【步驟】1) 算價格範圍（最高 high、最低 low，留 5% 邊）→ 2) 每根分配等寬欄位
  //         → 3) 影線（high～low 細線）＋實體（open～close 矩形）→ 4) 底部 25% 畫成交量柱。
  // 台灣慣例：收 ≥ 開 為紅（上漲），收 < 開 為綠（下跌）。
  function drawCandles(candles) {
    const svg = $('chart');
    const W = 1000, H = 300, priceH = H * 0.72, volTop = H * 0.78;
    if (!candles.length) {
      svg.innerHTML = `<text x="${W / 2}" y="${H / 2}" fill="#b0a684" text-anchor="middle" font-size="18">此區間沒有成交</text>`;
      return;
    }
    let hi = -Infinity, lo = Infinity, maxVol = 0;
    candles.forEach((c) => {
      hi = Math.max(hi, Number(c.high));
      lo = Math.min(lo, Number(c.low));
      maxVol = Math.max(maxVol, c.volume);
    });
    const pad = (hi - lo) * 0.05 || 1;
    hi += pad; lo -= pad;
    const y = (p) => ((hi - Number(p)) / (hi - lo)) * priceH;
    const slot = W / candles.length;
    const body = Math.max(1, slot * 0.6);

    const parts = [];
    candles.forEach((c, i) => {
      const x = i * slot + slot / 2;
      const up = Number(c.close) >= Number(c.open);
      const color = up ? '#ef4444' : '#22c55e';
      const top = y(Math.max(Number(c.open), Number(c.close)));
      const bh = Math.max(1, Math.abs(y(c.open) - y(c.close)));
      const vh = maxVol ? (c.volume / maxVol) * (H - volTop) : 0;
      parts.push(
        `<line x1="${x}" x2="${x}" y1="${y(c.high)}" y2="${y(c.low)}" stroke="${color}" stroke-width="1"/>`,
        `<rect x="${x - body / 2}" y="${top}" width="${body}" height="${bh}" fill="${color}">` +
          `<title>${esc(c.bucketStart)} O${c.open} H${c.high} L${c.low} C${c.close} V${c.volume}</title></rect>`,
        `<rect x="${x - body / 2}" y="${H - vh}" width="${body}" height="${vh}" fill="${color}" opacity="0.45"/>`
      );
    });
    parts.push(
      `<text x="6" y="14" fill="#b0a684" font-size="12">${fmt(hi - pad)}</text>`,
      `<text x="6" y="${priceH - 4}" fill="#b0a684" font-size="12">${fmt(lo + pad)}</text>`
    );
    svg.innerHTML = parts.join('');
  }

  function renderCandles(resp) {
    const rows = resp.candles || [];
    $('ohlcv-caption').textContent = ` ${resp.symbol} · ${resp.interval} · ${rows.length} 根 · store=${resp.store}`;
    drawCandles(rows);
    const body = $('ohlcv-body');
    if (!rows.length) {
      body.innerHTML = '<tr><td colspan="7" class="muted">此區間沒有成交（先按「種子 Demo」）</td></tr>';
      return;
    }
    body.innerHTML = rows.map((c) => {
      const cls = Number(c.close) >= Number(c.open) ? 'up' : 'dn';
      return `<tr><td>${esc(String(c.bucketStart).replace('T', ' '))}</td><td>${fmt(c.open)}</td><td>${fmt(c.high)}</td>` +
        `<td>${fmt(c.low)}</td><td class="${cls}">${fmt(c.close)}</td><td>${fmt(c.volume)}</td><td>${fmt(c.trades)}</td></tr>`;
    }).join('');
  }

  function renderReport(resp) {
    const body = $('report-body');
    const rows = resp.rows || [];
    if (!rows.length) {
      body.innerHTML = '<tr><td colspan="8" class="muted">當日沒有成交</td></tr>';
      return;
    }
    body.innerHTML = rows.map((r) =>
      `<tr><td>${esc(r.symbol)}</td><td>${fmt(r.trades)}</td><td>${fmt(r.volume)}</td><td>${fmt(r.turnover)}</td>` +
      `<td><strong>${fmt(r.vwap)}</strong></td><td>${fmt(r.open)} / ${fmt(r.high)} / ${fmt(r.low)} / ${fmt(r.close)}</td>` +
      `<td>${fmt(r.buyVolume)} / ${fmt(r.sellVolume)}</td><td>${fmt(r.medianQty)}</td></tr>`
    ).join('');
  }

  function renderTop(resp) {
    const body = $('top-body');
    const rows = resp.rows || [];
    if (!rows.length) {
      body.innerHTML = '<tr><td colspan="5" class="muted">區間內沒有成交</td></tr>';
      return;
    }
    body.innerHTML = rows.map((r, i) =>
      `<tr><td>${i + 1}</td><td>${esc(r.symbol)}</td><td>${fmt(r.turnover)}</td><td>${fmt(r.volume)}</td><td>${fmt(r.trades)}</td></tr>`
    ).join('');
  }

  // ---------- 動作 ----------

  async function seed() {
    const data = await api('POST', `/api/v1/demo/seed?tradeDate=${tradeDate()}`);
    renderSummary({ seed: data });
    toast(`種子完成 inserted=${data.inserted} duplicates=${data.duplicates}（${data.symbols.join(', ')}）`);
    return data;
  }

  async function bulk() {
    const date = $('bulkDate').value || addDays(tradeDate(), -1);
    const count = Number($('bulkCount').value) || 20000;
    toast(`灌入 ${count} 筆到 ${date} …`);
    const data = await api('POST', `/api/v1/demo/bulk?tradeDate=${date}&count=${count}`);
    renderSummary({ bulk: data });
    toast(`灌入完成 inserted=${data.inserted} batches=${data.batches} ${data.elapsedMs} ms（約 ${fmt(data.ticksPerSecond)} 筆/秒）`);
    return data;
  }

  async function ohlcv() {
    const w = dayWindow();
    const q = `symbol=${encodeURIComponent($('symbol').value)}&interval=${encodeURIComponent($('interval').value)}` +
      `&from=${w.from}&to=${w.to}`;
    const data = await api('GET', `/api/v1/ohlcv?${q}`);
    renderCandles(data);
    renderSummary({ ohlcv: { symbol: data.symbol, interval: data.interval, candles: data.candles.length, store: data.store } });
    toast(`K 線 ${data.candles.length} 根`);
    return data;
  }

  async function daily() {
    const data = await api('GET', `/api/v1/reports/daily?tradeDate=${tradeDate()}`);
    renderReport(data);
    renderSummary({ dailyReport: data });
    toast(`每日報表 ${data.rows.length} 個商品`);
    return data;
  }

  async function top() {
    const w = dayWindow();
    const data = await api('GET', `/api/v1/stats/top-symbols?from=${w.from}&to=${w.to}&limit=5`);
    renderTop(data);
    renderSummary({ topSymbols: data });
    toast(`Top-N ${data.rows.length} 筆`);
    return data;
  }

  async function summary() {
    const data = await api('GET', '/api/v1/stats/summary');
    renderSummary({ summary: data });
    const badge = $('store-badge');
    if (badge) badge.textContent = `store ${data.store} · ${fmt(data.totalTrades)} 筆`;
    toast(`倉庫 ${fmt(data.totalTrades)} 筆，分區 ${data.partitions.join(', ') || '—'}`);
    return data;
  }

  /** 手冊與 UI Smoke 共用的完整流程：種子 → K 線 → 報表 → Top-N。 */
  async function runDemo() {
    await seed();
    await ohlcv();
    await daily();
    await top();
  }

  window.runDemo = runDemo;

  document.addEventListener('DOMContentLoaded', () => {
    $('tradeDate').value = localDate(new Date());
    $('bulkDate').value = addDays($('tradeDate').value, -1);
    $('tradeDate').addEventListener('change', () => { $('bulkDate').value = addDays(tradeDate(), -1); });

    fetch('/actuator/health').then((r) => r.json()).then((d) => {
      const el = $('health-badge');
      if (!el) return;
      el.textContent = 'health ' + (d.status || '?');
      if (d.status !== 'UP') el.classList.add('down');
    }).catch(() => {
      const el = $('health-badge');
      if (el) { el.textContent = 'health DOWN'; el.classList.add('down'); }
    });
    api('GET', '/api/v1/stats/summary').then((d) => {
      $('store-badge').textContent = `store ${d.store} · ${fmt(d.totalTrades)} 筆`;
    }).catch(() => { $('store-badge').textContent = 'store ?'; });

    const bind = (id, fn) => $(id).addEventListener('click', () => fn().catch((e) => toast('錯誤：' + e.message)));
    bind('btn-seed', seed);
    bind('btn-bulk', bulk);
    bind('btn-ohlcv', ohlcv);
    bind('btn-daily', daily);
    bind('btn-top', top);
    bind('btn-summary', summary);
  });
})();

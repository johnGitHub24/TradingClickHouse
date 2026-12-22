/**
 * 【職責】在「範例 ⇄ 程式 對照」每一列的右欄加上「▼ 重點程式」鈕，點擊後在該列下方展開
 *         程式片段（含中文註解）與做法說明，讓讀者不必翻完整專案原始碼就能看懂這一步。
 * 【技巧】說明資料只放在 /story-code.json（key = 該列 code[data-ref] 的值；非 Java 的列用 tr[data-peek="doc:xxx"]）；本檔不寫死任何內容，
 *         新增說明只要加 JSON，不必改 HTML。展開列在第一次點擊才建立；所有文字一律用 textContent
 *         （不用 innerHTML），JSON 內容即使含 &lt; 或引號也不會變成標籤。
 *         選填的 cases 會畫成案例表（headers／rows，emphasis 標綠、danger 標紅），用具體數字把規則走一遍。
 *         flow（Mermaid 原始碼，一行一個字串）會畫成「程式流程圖」，展開時才從 CDN 載入 Mermaid；離線則顯示原始碼。
 * 【概念】story-ref.js 負責把類別名轉成 Javadoc 連結；本檔只負責「展開說明」，兩者都只讀 data-ref。
 *         沒有對應說明的列（例如「同上」）不會出現按鈕。方法名以程式為準，改名要同步 JSON
 *         （StoryCodeMapTest 會擋）。
 */
(function () {
  'use strict';

  var JSON_URL = '/story-code.json';

  function el(tag, cls, text) {
    var node = document.createElement(tag);
    if (cls) { node.className = cls; }
    if (text != null) { node.textContent = text; }
    return node;
  }

  /** 一行程式：整行註解、行內 " // 註解" 以較淡的顏色顯示，其餘原樣。 */
  function renderLine(line) {
    var row = el('span', 'ln');
    var trimmed = line.trim();
    if (trimmed.indexOf('//') === 0 || trimmed.indexOf('/*') === 0 || trimmed.indexOf('*') === 0 || trimmed.indexOf('#') === 0) {
      row.className = 'ln cm';
      row.textContent = line;
      return row;
    }
    var k = line.indexOf(' // ');
    if (k < 0) { k = line.indexOf(' # '); }   // PowerShell／示意用的行內註解
    if (k >= 0) {
      row.appendChild(document.createTextNode(line.slice(0, k + 1)));
      row.appendChild(el('span', 'cm', line.slice(k + 1)));
    } else {
      row.textContent = line;
    }
    return row;
  }

  function renderCode(lines) {
    var pre = el('pre', 'peek-code');
    var code = el('code');
    lines.forEach(function (line) {
      code.appendChild(renderLine(line));
      code.appendChild(document.createTextNode('\n'));
    });
    pre.appendChild(code);
    return pre;
  }

  /**
   * 案例表：用具體數字把規則「走一遍」。
   * 每個案例 = 標題＋（選填）前言＋表格＋（選填）結語；emphasis／danger 是要標成綠／紅的列索引（從 0 起算，不含表頭）。
   * 所有儲存格一律 textContent，JSON 內容不會被當成 HTML。
   */
  function renderCases(cases) {
    var wrap = el('div', 'peek-cases');
    cases.forEach(function (c) {
      var box = el('section', 'peek-case');
      box.appendChild(el('h5', 'peek-case-title', '案例：' + c.title));
      if (c.intro) { box.appendChild(el('p', 'peek-case-intro', c.intro)); }

      var scroll = el('div', 'peek-table-wrap');
      var table = el('table', 'peek-table');
      var headRow = el('tr');
      c.headers.forEach(function (h) { headRow.appendChild(el('th', null, h)); });
      table.appendChild(el('thead')).appendChild(headRow);

      var body = el('tbody');
      var em = c.emphasis || [];
      var bad = c.danger || [];
      c.rows.forEach(function (cells, i) {
        var tr = el('tr', em.indexOf(i) >= 0 ? 'is-em' : (bad.indexOf(i) >= 0 ? 'is-bad' : null));
        cells.forEach(function (cell) { tr.appendChild(el('td', null, cell)); });
        body.appendChild(tr);
      });
      table.appendChild(body);
      scroll.appendChild(table);
      box.appendChild(scroll);

      if (c.note) { box.appendChild(el('p', 'peek-case-note', c.note)); }
      wrap.appendChild(box);
    });
    return wrap;
  }

  // ---------- 程式流程圖（Mermaid）----------
  // flow（陣列，一行一個字串）是 Mermaid 原始碼。節點可用 :::ok（綠）／:::err（紅）／:::db（紫）／:::io（藍），
  // 對應的 classDef 在這裡統一補上，JSON 裡不必重複。Mermaid 函式庫只在「第一次展開有流程圖的列」才從 CDN 載入；
  // 載不到（離線）時，流程圖區塊改顯示原始碼，其他內容不受影響。
  var MERMAID_URL = 'https://cdn.jsdelivr.net/npm/mermaid@10/dist/mermaid.min.js';
  var STD_CLASSES = [
    'classDef ok fill:#10321d,stroke:#3fb950,color:#d6ffe0',
    'classDef err fill:#3a1518,stroke:#f85149,color:#ffd6d6',
    'classDef db fill:#2b2440,stroke:#a371f7,color:#e6dcff',
    'classDef io fill:#16314f,stroke:#58a6ff,color:#cfe3ff'
  ];
  var mermaidPromise = null;
  var renderChain = Promise.resolve();   // 所有流程圖排成一條佇列，一次只畫一張

  function loadMermaid() {
    if (mermaidPromise) { return mermaidPromise; }
    mermaidPromise = new Promise(function (resolve, reject) {
      if (window.mermaid) { resolve(window.mermaid); return; }
      var s = document.createElement('script');
      s.src = MERMAID_URL;
      s.onload = function () {
        window.mermaid.initialize({
          startOnLoad: false, theme: 'dark', securityLevel: 'strict',
          flowchart: { htmlLabels: true, curve: 'basis', useMaxWidth: true }
        });
        resolve(window.mermaid);
      };
      s.onerror = function () { mermaidPromise = null; reject(new Error('mermaid load failed')); };
      document.head.appendChild(s);
    });
    return mermaidPromise;
  }

  /** 流程圖區塊：先放原始碼（textContent），展開時再交給 Mermaid 轉成 SVG。 */
  function renderFlow(lines) {
    var box = el('section', 'peek-flow');
    box.appendChild(el('h5', 'peek-flow-title', '程式流程圖'));
    var src = lines.join('\n');
    if (src.indexOf('classDef ok') < 0) { src += '\n' + STD_CLASSES.join('\n'); }
    var body = el('div', 'peek-flow-body', src);
    box.appendChild(body);
    return box;
  }

  /** 展開某一列時，把還沒轉換的流程圖交給 Mermaid；失敗就保留原始碼並加上說明。 */
  function renderFlows(row) {
    var pending = Array.prototype.filter.call(row.querySelectorAll('.peek-flow-body'), function (n) {
      return !n.getAttribute('data-flow');
    });
    if (pending.length === 0) { return; }
    pending.forEach(function (n) { n.setAttribute('data-flow', 'pending'); });
    // 一張一張串行畫：Mermaid 同時被多次呼叫（例如「展開全部重點」）會互相干擾，產生空白圖
    loadMermaid().then(function (m) {
      pending.forEach(function (n) {
        renderChain = renderChain.then(function () {
          return m.run({ nodes: [n], suppressErrors: true });
        }).then(function () {
          n.setAttribute('data-flow', n.getAttribute('data-processed') ? 'done' : 'error');
        }, function () {
          n.setAttribute('data-flow', 'error');
        });
      });
    }).catch(function () {
      pending.forEach(function (n) {
        n.setAttribute('data-flow', 'offline');
        var tip = el('p', 'peek-flow-offline', '（需要網路載入 Mermaid 才能畫圖；以下是流程圖原始碼）');
        n.parentNode.insertBefore(tip, n);
      });
    });
  }

  /** 一個 ref 的展開內容：標題（Class#method）＋流程圖（選填）＋程式片段＋案例表（選填）＋做法重點。 */
  function renderItem(ref, item) {
    var box = el('section', 'peek-item');
    var h = el('h4', 'peek-title');
    // 非 Java 的列（doc:xxx）用 JSON 的 label 當標題前綴；Java 用「類別#方法」或只有類別名
    h.appendChild(el('code', null, item.label || ref.slice(ref.lastIndexOf('.') + 1)));
    h.appendChild(document.createTextNode(' ' + item.title));
    box.appendChild(h);
    if (item.flow && item.flow.length) { box.appendChild(renderFlow(item.flow)); }
    box.appendChild(renderCode(item.code));
    if (item.cases && item.cases.length) { box.appendChild(renderCases(item.cases)); }
    var ul = el('ul', 'peek-notes');
    item.notes.forEach(function (n) { ul.appendChild(el('li', null, n)); });
    box.appendChild(ul);
    return box;
  }

  function buildPeekRow(tr, refs, snippets) {
    var row = el('tr', 'peek-row');
    row.hidden = true;
    var td = el('td');
    td.colSpan = tr.cells.length;
    refs.forEach(function (ref) { td.appendChild(renderItem(ref, snippets[ref])); });
    row.appendChild(td);
    return row;
  }

  function setOpen(btn, row, open) {
    row.hidden = !open;
    btn.setAttribute('aria-expanded', open ? 'true' : 'false');
    btn.textContent = open ? '▲ 收合' : '▼ 重點程式';
    if (open) { renderFlows(row); }   // 列可見之後才畫圖（隱藏中的元素量不到尺寸，圖會擠成一團）
  }

  function attach(snippets) {
    document.querySelectorAll('.story').forEach(function (story) {
      var peeks = [];
      story.querySelectorAll('.story-table tr').forEach(function (tr) {
        var last = tr.cells[tr.cells.length - 1];
        if (!last || tr.cells.length < 2) { return; }
        var refs = [];
        // 先看整列的 data-peek（非 Java 檔：前台 JS、腳本、JSON…，可用空白分隔多個 key），再看右欄 code[data-ref]
        (tr.getAttribute('data-peek') || '').split(/\s+/).forEach(function (key) {
          if (key && snippets[key] && refs.indexOf(key) < 0) { refs.push(key); }
        });
        last.querySelectorAll('code[data-ref]').forEach(function (c) {
          var ref = c.getAttribute('data-ref');
          if (snippets[ref] && refs.indexOf(ref) < 0) { refs.push(ref); }
        });
        if (refs.length === 0) { return; }

        var btn = el('button', 'peek-btn', '▼ 重點程式');
        btn.type = 'button';
        btn.setAttribute('aria-expanded', 'false');
        var row = null;
        btn.addEventListener('click', function () {
          if (!row) {
            row = buildPeekRow(tr, refs, snippets);
            tr.parentNode.insertBefore(row, tr.nextSibling);
          }
          setOpen(btn, row, row.hidden);
        });
        last.insertBefore(btn, last.firstChild);
        peeks.push(btn);
      });

      if (peeks.length === 0) { return; }
      var bar = el('div', 'peek-bar');
      var openAll = el('button', 'peek-btn', '展開全部重點');
      var closeAll = el('button', 'peek-btn', '收合全部重點');
      openAll.type = closeAll.type = 'button';
      openAll.addEventListener('click', function () {
        peeks.forEach(function (b) { if (b.getAttribute('aria-expanded') !== 'true') { b.click(); } });
      });
      closeAll.addEventListener('click', function () {
        peeks.forEach(function (b) { if (b.getAttribute('aria-expanded') === 'true') { b.click(); } });
      });
      bar.appendChild(openAll);
      bar.appendChild(closeAll);
      story.insertBefore(bar, story.querySelector('.story-table'));
    });
  }

  fetch(JSON_URL, { cache: 'no-store' })
    .then(function (r) { return r.json(); })
    .then(function (data) { attach(data.snippets || {}); })
    .catch(function (e) { console.warn('story-code.json 載入失敗，略過重點程式展開', e); });
})();

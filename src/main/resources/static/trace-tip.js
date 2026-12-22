/**
 * 【職責】hover 呼叫鏈提示：滑過帶 data-trace 的元素時，顯示「入口 → Controller → Service → Domain」中文說明。
 * <p>【技巧】用事件委派（document 層級 mouseover／mouseout），新增按鈕只要加 data-trace 屬性，不必逐顆綁事件；
 *   內容一律用 textContent 組裝，不用 innerHTML，避免字串被當成標記執行。
 * <p>【概念】不黑箱：讀者把滑鼠放在按鈕上，就能看到這次點擊實際會經過哪些方法；對照表是 /code-trace.json，
 *   由 CodeTraceMapTest 與程式碼保持一致。
 */
(function () {
    'use strict';

    let table = null;
    let loading = null;

    const tip = document.createElement('div');
    tip.className = 'trace-tip';
    tip.setAttribute('data-testid', 'trace-tip');
    tip.style.display = 'none';
    document.body.appendChild(tip);

    /**
     * 只載入一次對照表；失敗時回傳 null，提示就不顯示（不影響頁面操作）。
     */
    function loadTable() {
        if (!loading) {
            loading = fetch('/code-trace.json')
                .then((r) => r.json())
                .then((d) => { table = d; return d; })
                .catch(() => null);
        }
        return loading;
    }

    /**
     * 把 FQN 縮成「類別.方法」，讓提示好讀；完整名稱放在 title 屬性。
     */
    function shortName(fqn) {
        const hash = fqn.indexOf('#');
        const cls = fqn.slice(0, hash);
        const method = fqn.slice(hash + 1);
        return cls.slice(cls.lastIndexOf('.') + 1) + '.' + method;
    }

    /**
     * 依 key 組出提示內容（全部以 textContent 寫入）。
     */
    function render(key) {
        const trace = table.traces[key];
        const entry = trace.entry;
        const entryKey = entry.kind + ' ' + entry.method + ' ' + entry.path;
        tip.textContent = '';

        const head = document.createElement('div');
        head.className = 'trace-tip-head';
        head.textContent = '呼叫鏈 · ' + key;
        tip.appendChild(head);

        const entryLine = document.createElement('div');
        entryLine.className = 'trace-tip-entry';
        entryLine.textContent = entryKey + '｜' + (table.entries[entryKey] || '');
        tip.appendChild(entryLine);

        const zh = document.createElement('div');
        zh.className = 'trace-tip-zh';
        zh.textContent = trace.zh;
        tip.appendChild(zh);

        const list = document.createElement('ol');
        list.className = 'trace-tip-chain';
        trace.chain.forEach((fqn) => {
            const li = document.createElement('li');
            li.title = fqn;
            const name = document.createElement('code');
            name.textContent = shortName(fqn);
            li.appendChild(name);
            const desc = document.createElement('span');
            desc.textContent = '　' + (table.methods[fqn] || '');
            li.appendChild(desc);
            list.appendChild(li);
        });
        tip.appendChild(list);
    }

    /**
     * 預設放在元素下方；下方放不下（提示較高）就改放上方；超出視窗右側時往左靠齊。
     * <p>【技巧】必須先把 display 設為 block，才量得到提示的實際高度。
     */
    function place(el) {
        const r = el.getBoundingClientRect();
        const width = Math.min(460, window.innerWidth - 16);
        const left = Math.max(8, Math.min(r.left, window.innerWidth - width - 8));
        tip.style.width = width + 'px';
        tip.style.left = left + 'px';
        // 視窗很矮時，提示最高只能到視窗高度減邊距；超出部分裁掉，保證提示本身永遠在畫面內。
        tip.style.maxHeight = Math.max(120, window.innerHeight - 16) + 'px';
        tip.style.overflow = 'hidden';
        tip.style.display = 'block';
        const h = tip.offsetHeight;
        let top = r.bottom + 6;
        if (top + h > window.innerHeight - 8) {
            top = Math.max(8, r.top - h - 6);
        }
        tip.style.top = top + 'px';
    }

    document.addEventListener('mouseover', async (e) => {
        const el = e.target instanceof Element ? e.target.closest('[data-trace]') : null;
        if (!el) return;
        const d = await loadTable();
        const key = el.getAttribute('data-trace');
        if (!d || !d.traces[key]) return;
        render(key);
        place(el);
    });

    document.addEventListener('mouseout', (e) => {
        const el = e.target instanceof Element ? e.target.closest('[data-trace]') : null;
        if (el) tip.style.display = 'none';
    });
})();

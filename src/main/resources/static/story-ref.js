/**
 * 【職責】把「範例 ⇄ 程式 對照」表裡的 <code data-ref="pkg.Class#method"> 顯示成「Class#method」。
 * 【技巧】只靠 data-ref 單一來源；本倉沒有對外提供 Javadoc 站，所以只顯示名稱（滑過可看完整路徑）。
 *         若之後有 Javadoc 站，把 JAVADOC_BASE 設成 '/docs/javadoc/{{BASE_PACKAGE_PATH}}/' 就會自動變成連結。
 * 【概念】對照表是教學 VIEW；方法名以程式為準（改名後請同步 index.html 的 data-ref、story-code.json 與 code-trace.json）。
 */
(function () {
  var PKG = '{{BASE_PACKAGE}}.';   // 專案根套件（與 StoryCodeMapTest 的 PKG 一致）
  var JAVADOC_BASE = '';   // 空字串＝不產生連結

  document.querySelectorAll('code[data-ref]').forEach(function (el) {
    var ref = el.getAttribute('data-ref');
    var hash = ref.indexOf('#');
    var cls = hash >= 0 ? ref.slice(0, hash) : ref;
    var method = hash >= 0 ? ref.slice(hash + 1) : '';
    var name = cls.slice(cls.lastIndexOf('.') + 1);
    var label = name + (method ? '#' + method : '');
    el.title = PKG + ref;
    el.textContent = '';
    if (!JAVADOC_BASE) {
      el.textContent = label;
      return;
    }
    var pkg = cls.slice(0, cls.lastIndexOf('.'));
    var a = document.createElement('a');
    a.href = JAVADOC_BASE + pkg + '/' + name + '.html';
    a.target = '_blank';
    a.rel = 'noopener';
    a.textContent = label;
    el.appendChild(a);
  });
})();

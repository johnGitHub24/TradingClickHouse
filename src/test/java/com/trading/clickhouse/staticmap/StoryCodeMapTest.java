package com.trading.clickhouse.staticmap;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 範本：EOS new-project-docs-matrix.md §完整性 C11（機制 7）；本倉套用於 com.trading.clickhouse.staticmap。
 *
 * Case STORY-001（單元）：story-code.json（首頁「▼ 重點程式」展開內容）與頁面、程式對齊。
 *
 * <p>【職責】防止教學說明漂移：方法改名或被刪，說明還留著卻指向不存在的程式；
 * 或頁面新增了一列對照，卻忘了補說明。涵蓋後端 Java 與前台 JS 兩種來源。
 * <p>【技巧】雙向檢查。<br>
 * ① JSON → 頁面／程式：每個 key 必須在 index.html 有對應（Java 用 {@code data-ref}，非 Java 用
 * {@code tr[data-peek="doc:…"]}）；Java key 必須指向真實存在的類別或方法（反射，含 private 方法）；
 * 每筆必須有標題、程式片段與做法說明；{@code doc:} 還必須有 {@code label}。<br>
 * ② 頁面 → JSON：index.html 裡每一個 {@code data-ref}、每一個 {@code data-peek} 都必須有說明
 * （全部故事組都被涵蓋，不是只檢查第一組）。<br>
 * ③ 選填的 {@code cases}（案例表）結構正確：每列欄數等於表頭、標記的列索引在範圍內。<br>
 * ④ 每筆都必須有 {@code flow}（Mermaid 程式流程圖原始碼），並通過結構檢查。
 * <p>【概念】純靜態檔＋反射，不啟動 Spring，屬單元層；對照 CodeTraceMapTest（DASH-001，hover 呼叫鏈）。
 * key 格式：{@code pkg.Class#method}（方法）、{@code pkg.Class}（只講整個類別，例如 record、設定類）、
 * {@code doc:xxx}（非 Java 檔案：前台 JS、HTML 載入順序）。
 */
class StoryCodeMapTest {

    private static final String PKG = "com.trading.clickhouse.";
    private static final String DOC_PREFIX = "doc:";
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    @DisplayName("STORY-001 every snippet maps to a page row and an existing class/method, with full content")
    void snippetsConsistent() throws Exception {
        JsonNode snippets = loadSnippets();
        String html = loadIndexHtml();
        Set<String> peekKeys = pageKeys(html, "data-peek=\"([^\"]+)\"", true);

        assertThat(snippets).as("snippets object").isNotNull();
        assertThat(snippets.size()).as("at least one snippet").isGreaterThan(0);

        Iterator<String> keys = snippets.propertyNames().iterator();
        while (keys.hasNext()) {
            String ref = keys.next();
            JsonNode s = snippets.get(ref);

            if (ref.startsWith(DOC_PREFIX)) {
                assertThat(peekKeys).as("index.html has no data-peek for %s (orphan snippet)", ref).contains(ref);
                assertThat(s.path("label").asText()).as("label of %s", ref).isNotBlank();
            } else {
                assertThat(html).as("index.html has no data-ref for %s (orphan snippet)", ref)
                        .contains("data-ref=\"" + ref + "\"");
                assertClassOrMethodExists(ref);
            }

            assertThat(s.path("title").asText()).as("title of %s", ref).isNotBlank();
            assertThat(s.path("code").isArray() && s.path("code").size() > 0)
                    .as("code lines of %s", ref).isTrue();
            assertThat(s.path("notes").isArray() && s.path("notes").size() > 0)
                    .as("notes of %s", ref).isTrue();
            for (JsonNode n : s.path("notes")) {
                assertThat(n.asText()).as("blank note in %s", ref).isNotBlank();
            }
            assertCasesWellFormed(ref, s.path("cases"));
            assertFlowWellFormed(ref, s.path("flow"));
        }
    }

    /**
     * 程式流程圖（Mermaid 原始碼）：每個片段都必須有一張。這裡只做「不啟動瀏覽器也能抓到的」結構檢查：
     * 是字串陣列、第一行是 flowchart／graph 加方向、每行雙引號成對、至少有一條箭頭、沒有 script 標籤。
     * Mermaid 語法本身是否畫得出來，要靠瀏覽器驗證。
     */
    private static void assertFlowWellFormed(String ref, JsonNode flow) {
        assertThat(flow.isArray() && flow.size() >= 3).as("flow (mermaid lines) of %s", ref).isTrue();
        assertThat(flow.get(0).asText().trim()).as("first flow line of %s", ref)
                .matches("(flowchart|graph) (TD|TB|BT|LR|RL)");
        boolean hasArrow = false;
        for (JsonNode line : flow) {
            String text = line.asText();
            long quotes = text.chars().filter(c -> c == '"').count();
            assertThat(quotes % 2).as("unbalanced double quotes in flow of %s: %s", ref, text).isEqualTo(0);
            assertThat(text.toLowerCase()).as("script in flow of %s", ref).doesNotContain("<script");
            hasArrow |= text.contains("-->");
        }
        assertThat(hasArrow).as("flow of %s needs at least one arrow", ref).isTrue();
    }

    /**
     * 案例表（C11 必做）：每個 snippet 至少 1 張表、每張表至少 2 列資料（種子 Demo 數字 list）。
     */
    private static void assertCasesWellFormed(String ref, JsonNode cases) {
        assertThat(cases.isMissingNode() || cases.isNull()).as("cases of %s is required (data list)", ref).isFalse();
        assertThat(cases.isArray() && cases.size() >= 1).as("cases of %s need ≥1 table", ref).isTrue();
        for (JsonNode c : cases) {
            String title = c.path("title").asText();
            assertThat(title).as("case title in %s", ref).isNotBlank();
            JsonNode headers = c.path("headers");
            JsonNode rows = c.path("rows");
            assertThat(headers.isArray() && headers.size() > 0).as("headers of case '%s' in %s", title, ref).isTrue();
            assertThat(rows.isArray() && rows.size() >= 2)
                    .as("rows of case '%s' in %s need ≥2 data rows (list)", title, ref).isTrue();
            for (JsonNode h : headers) {
                assertThat(h.asText()).as("blank header in case '%s' of %s", title, ref).isNotBlank();
            }
            for (JsonNode row : rows) {
                assertThat(row.size()).as("column count of a row in case '%s' of %s", title, ref).isEqualTo(headers.size());
                for (JsonNode cell : row) {
                    assertThat(cell.asText()).as("blank cell in case '%s' of %s", title, ref).isNotBlank();
                }
            }
            for (String key : new String[] {"emphasis", "danger"}) {
                for (JsonNode idx : c.path(key)) {
                    assertThat(idx.asInt(-1)).as("%s index in case '%s' of %s", key, title, ref)
                            .isBetween(0, rows.size() - 1);
                }
            }
        }
    }

    @Test
    @DisplayName("STORY-001 every data-ref / data-peek on the page (all stories) has a snippet")
    void everyPageRowHasSnippet() throws Exception {
        JsonNode snippets = loadSnippets();
        String html = loadIndexHtml();

        Set<String> refs = pageKeys(html, "data-ref=\"([^\"]+)\"", false);
        Set<String> peeks = pageKeys(html, "data-peek=\"([^\"]+)\"", true);

        assertThat(refs).as("data-ref count on page").isNotEmpty();
        assertThat(peeks).as("data-peek count on page (frontend rows)").isNotEmpty();
        for (String ref : refs) {
            assertThat(snippets.has(ref)).as("data-ref %s has no snippet in story-code.json", ref).isTrue();
        }
        for (String key : peeks) {
            assertThat(snippets.has(key)).as("data-peek %s has no snippet in story-code.json", key).isTrue();
        }
    }

    private JsonNode loadSnippets() throws Exception {
        return mapper.readTree(new ClassPathResource("static/story-code.json").getInputStream()).get("snippets");
    }

    private static String loadIndexHtml() throws Exception {
        return new String(new ClassPathResource("static/index.html").getInputStream().readAllBytes(),
                StandardCharsets.UTF_8);
    }

    /** 從頁面抽出屬性值；data-peek 可用空白分隔多個 key，所以要拆開。 */
    private static Set<String> pageKeys(String html, String regex, boolean splitBySpace) {
        Set<String> out = new HashSet<>();
        Matcher m = Pattern.compile(regex).matcher(html);
        while (m.find()) {
            if (splitBySpace) {
                Arrays.stream(m.group(1).trim().split("\\s+")).filter(k -> !k.isEmpty()).forEach(out::add);
            } else {
                out.add(m.group(1));
            }
        }
        return out;
    }

    /** ref 為 {@code Class#method}（方法必須存在）或只有 {@code Class}（類別必須存在）。 */
    private static void assertClassOrMethodExists(String ref) throws Exception {
        int hash = ref.indexOf('#');
        String className = hash < 0 ? ref : ref.substring(0, hash);
        Class<?> cls = Class.forName(PKG + className);
        if (hash < 0) {
            return;
        }
        String name = ref.substring(hash + 1);
        boolean found = false;
        for (Method m : cls.getDeclaredMethods()) {
            if (m.getName().equals(name)) {
                found = true;
                break;
            }
        }
        assertThat(found).as("missing method %s", ref).isTrue();
    }
}


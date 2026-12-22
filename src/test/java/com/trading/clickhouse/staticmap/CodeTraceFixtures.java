package com.trading.clickhouse.staticmap;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 【職責】載入前台呼叫鏈對照表 {@code static/code-trace.json}（DASH-001／TRACE），轉成 Java 端好斷言的 {@link CodeTrace}。
 * <p>【技巧】從 classpath 讀（main resources 在測試 classpath 上），單元與整合共用。
 * <p>【概念】tooltip 顯示的「入口 → Controller → Service → Store」全部來自這份 JSON；
 * 反射驗證每個「類別#方法」真的存在，重構改名時測試會紅。
 */
public final class CodeTraceFixtures {

    private static final String RESOURCE = "static/code-trace.json";
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private CodeTraceFixtures() {
    }

    /**
     * 【職責】對照表中的一筆 trace。
     *
     * @param key    前台 data-trace，如 {@code action:seed}
     * @param kind   入口種類 HTTP／NONE
     * @param method HTTP 方法
     * @param path   HTTP 路徑樣板
     * @param chain  呼叫鏈，每格為 {@code 完整類別名#方法名}
     */
    public record CodeTrace(String key, String kind, String method, String path, List<String> chain) {

        public String entryRef() {
            return chain.isEmpty() ? null : chain.get(0);
        }

        /** 與前端 {@code trace-tip.js#entryKey} 同規則。 */
        public String entryKey() {
            return switch (kind) {
                case "HTTP" -> "HTTP " + method + " " + path;
                default -> null;
            };
        }
    }

    public static List<CodeTrace> load() {
        List<CodeTrace> result = new ArrayList<>();
        readRoot().path("traces").properties().iterator().forEachRemaining(e -> result.add(toTrace(e.getKey(), e.getValue())));
        return result;
    }

    public static Map<String, String> entries() {
        return textMap(readRoot().path("entries"));
    }

    public static Map<String, String> methods() {
        return textMap(readRoot().path("methods"));
    }

    private static Map<String, String> textMap(JsonNode node) {
        Map<String, String> result = new LinkedHashMap<>();
        node.properties().iterator().forEachRemaining(e -> result.put(e.getKey(), e.getValue().asText()));
        return result;
    }

    private static JsonNode readRoot() {
        try (InputStream in = CodeTraceFixtures.class.getClassLoader().getResourceAsStream(RESOURCE)) {
            if (in == null) {
                throw new IllegalStateException("classpath 找不到 " + RESOURCE);
            }
            return MAPPER.readTree(in);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot parse " + RESOURCE, e);
        }
    }

    private static CodeTrace toTrace(String key, JsonNode node) {
        JsonNode entry = node.path("entry");
        List<String> chain = new ArrayList<>();
        node.path("chain").forEach(n -> chain.add(n.asText()));
        return new CodeTrace(key, entry.path("kind").asText("NONE"),
                entry.path("method").asText(null), entry.path("path").asText(null),
                List.copyOf(chain));
    }

    public static Class<?> classOf(String ref) throws ClassNotFoundException {
        return Class.forName(ref.substring(0, ref.indexOf('#')));
    }

    public static String methodNameOf(String ref) {
        return ref.substring(ref.indexOf('#') + 1);
    }

    public static Optional<Method> findMethod(String ref) throws ClassNotFoundException {
        String name = methodNameOf(ref);
        for (Class<?> c = classOf(ref); c != null && c != Object.class; c = c.getSuperclass()) {
            Optional<Method> m = Arrays.stream(c.getDeclaredMethods())
                    .filter(it -> it.getName().equals(name) && !it.isSynthetic())
                    .findFirst();
            if (m.isPresent()) {
                return m;
            }
        }
        return Optional.empty();
    }
}


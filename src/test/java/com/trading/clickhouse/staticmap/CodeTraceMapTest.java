package com.trading.clickhouse.staticmap;

import com.trading.clickhouse.staticmap.CodeTraceFixtures.CodeTrace;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.web.bind.annotation.RequestMapping;

import java.lang.reflect.Method;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 【職責】DASH-001：前台呼叫鏈對照表 {@code code-trace.json} 的每個「類別#方法」都真的存在於程式碼。
 * <p>【技巧】不起 Spring，只用反射；入口方法需帶 {@code @RequestMapping} 家族。
 * <p>【概念】與 FinTechDemo／TradingSettlement CodeTraceMapTest 同規；改 Controller／Service 方法名要同步改 JSON。
 */
@DisplayName("Code trace map unit (DASH-001)")
class CodeTraceMapTest {

    private static final List<CodeTrace> TRACES = CodeTraceFixtures.load();

    @Test
    @DisplayName("DASH-001: code-trace.json loads with action traces")
    void mapLoads_withActionTraces() {
        assertThat(TRACES).hasSizeGreaterThanOrEqualTo(6);
        assertThat(TRACES).extracting(CodeTrace::key)
                .contains("action:seed", "action:bulk", "action:ohlcv", "action:daily", "action:top", "action:summary");
        assertThat(TRACES).extracting(CodeTrace::kind).containsOnly("HTTP");
    }

    @TestFactory
    @DisplayName("DASH-001: every chain ref resolves to a real class#method")
    Stream<DynamicTest> everyRef_resolves() {
        return TRACES.stream().map(t -> DynamicTest.dynamicTest(t.key(), () -> {
            assertThat(t.chain()).as(t.key() + " 呼叫鏈").hasSizeGreaterThanOrEqualTo(2);
            for (String ref : t.chain()) {
                assertThat(ref).as("ref 格式").matches("com\\.trading\\.clickhouse\\.[\\w.]+\\.[A-Z]\\w*#\\w+");
                assertThat(CodeTraceFixtures.findMethod(ref)).as(t.key() + " → " + ref).isPresent();
            }
        }));
    }

    @Test
    @DisplayName("DASH-001: every entry and chain ref has a zh explanation, no orphans")
    void glossary_coversEveryEntryAndRef() {
        Set<String> usedEntries = TRACES.stream().map(CodeTrace::entryKey).filter(Objects::nonNull)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        Set<String> usedMethods = TRACES.stream().flatMap(t -> t.chain().stream())
                .collect(Collectors.toCollection(LinkedHashSet::new));
        Map<String, String> entries = CodeTraceFixtures.entries();
        Map<String, String> methods = CodeTraceFixtures.methods();

        assertThat(usedEntries).as("entries 缺說明").allSatisfy(k -> assertThat(entries.get(k)).as(k).isNotBlank());
        assertThat(usedMethods).as("methods 缺說明").allSatisfy(r -> assertThat(methods.get(r)).as(r).isNotBlank());
        assertThat(entries.keySet()).as("entries 多出沒用到的").isSubsetOf(usedEntries);
        assertThat(methods.keySet()).as("methods 多出沒用到的").isSubsetOf(usedMethods);
    }

    @TestFactory
    @DisplayName("DASH-001: entry method carries @RequestMapping family")
    Stream<DynamicTest> entryMethod_hasMatchingAnnotation() {
        return TRACES.stream().map(t -> DynamicTest.dynamicTest(t.key() + " " + t.kind(), () -> {
            Method entry = CodeTraceFixtures.findMethod(t.entryRef()).orElseThrow();
            assertThat(AnnotatedElementUtils.hasAnnotation(entry, RequestMapping.class))
                    .as(t.entryRef() + " 應帶 @RequestMapping 家族").isTrue();
        }));
    }
}


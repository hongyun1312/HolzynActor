/*
 * Copyright (c) 2026 HONGYUN
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package com.holzyn.actor;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 路由快照基线（R4a-A5；施工图 §5.1 D6 / L4-11）。
 *
 * <p><b>为什么要快照而不是看 {@code /actuator/mappings}</b>：D6 的结论是「不暴露 mappings 端点」
 * （信息面最小化：路由表等于把整套 API 结构摊到运维面上）。等价性由「枚举全部
 * {@link RequestMappingHandlerMapping} 的注册项」保证——这和那个端点读的是同一份注册表。</p>
 *
 * <p><b>它守的是什么</b>：R4 是一次「搬运」而非改功能。路由集合变了，要么是契约层挪包时
 * 控制器漏了扫描（表现为少一条），要么是有人顺手加了接口（多一条）——两种都该在 CI 里被拦下，
 * 而不是等某个前端页面 404。</p>
 *
 * <p><b>怎么更新基线</b>（只应在「确实要改路由」时执行）：</p>
 * <pre>{@code
 * mvn -o -f backend/pom.xml -pl actor-app -am \
 *   '-Dtest=MappingsSnapshotTest' -Dmappings.update=true test
 * }</pre>
 * 基线文件：{@code backend/architecture/mappings-baseline.txt}（与表归属、契约清单同目录）。
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "HOLOZYN_ACTOR_DATA_DIR=target/smoke-data",
                "holzyn.actor.data-dir=target/smoke-data",
                "HOLOZYN_ACTOR_UPLOAD_DIR=target/smoke-uploads",
                "holzyn.actor.upload-dir=target/smoke-uploads",
                "spring.datasource.url=jdbc:h2:file:target/smoke-data/holzyn-registry;MODE=MySQL;DATABASE_TO_LOWER=TRUE;CASE_INSENSITIVE_IDENTIFIERS=TRUE;LOCK_TIMEOUT=10000",
                "holzyn.actor.h2.tcp-enabled=false",
                "holzyn.actor.demo-world.seed-enabled=false",
                // R6-A3：springdoc 只有 test 作用域，但它在测试容器里仍会自动装配
                // OpenApiWebMvcResource，凭空多出 /v3/api-docs 与 /v3/api-docs.yaml 两条路由。
                // 这两条在**发布的 jar 里不存在**（运行时没有该依赖），若写进基线，等于让
                // 「路由快照」去描述一个测试期幻影，故在本测试的上下文里关掉文档端点。
                // 契约导出由 OpenApiSpecExportTest 自己开 springdoc，不受这里影响。
                "springdoc.api-docs.enabled=false",
                "springdoc.swagger-ui.enabled=false",
        })
class MappingsSnapshotTest {

    /** 基线文件名（`backend/architecture/` 下）。 */
    private static final String BASELINE_NAME = "mappings-baseline.txt";

    /** 更新模式：`-Dmappings.update=true` 时把当前快照写回基线。 */
    private static final boolean UPDATE = Boolean.getBoolean("mappings.update");

    @Autowired
    private RequestMappingHandlerMapping requestMappingHandlerMapping;

    @Test
    @DisplayName("路由集合与基线一致（R4 是搬运：多一条少一条都要有人解释）")
    void mappingsMatchBaseline() throws IOException {
        List<String> actual = snapshot();
        Path baseline = BackendPaths.architecture(BASELINE_NAME);

        if (UPDATE || !Files.exists(baseline)) {
            writeBaseline(baseline, actual);
            System.out.printf("[mappings] 已写入基线 %s（%d 条路由）%n", baseline, actual.size());
            return;
        }

        List<String> expected = readBaseline(baseline);
        Path actualFile = Path.of("target", "mappings-actual.txt");
        Files.createDirectories(actualFile.getParent());
        Files.write(actualFile, actual, StandardCharsets.UTF_8);

        List<String> added = new ArrayList<>(actual);
        added.removeAll(expected);
        List<String> removed = new ArrayList<>(expected);
        removed.removeAll(actual);

        assertTrue(added.isEmpty() && removed.isEmpty(), () -> """
                路由集合与基线不一致（R4 是搬运，路由变化必须有人解释）
                  新增 %d 条：%s
                  消失 %d 条：%s
                当前快照已写到 %s；确认无误后用 -Dmappings.update=true 重跑本测试更新基线。"""
                .formatted(added.size(), added, removed.size(), removed, actualFile));
        assertEquals(expected, actual, "排序后的路由清单必须逐行一致");
    }

    /**
     * 枚举当前注册的全部路由，规范化成一行一条。
     *
     * <p>一行 {@code METHOD path -> 控制器#方法}：方法集合为空的（`@RequestMapping` 不限方法）
     * 记 {@code ANY}；同一处理器注册多个 path 时逐个展开。用 {@link TreeSet} 排序，
     * 保证与类加载顺序无关。</p>
     *
     * @return 排序后的行
     */
    private List<String> snapshot() {
        Set<String> lines = new TreeSet<>();
        for (Map.Entry<RequestMappingInfo, HandlerMethod> entry
                : requestMappingHandlerMapping.getHandlerMethods().entrySet()) {
            RequestMappingInfo info = entry.getKey();
            HandlerMethod handler = entry.getValue();
            Set<String> methods = new LinkedHashSet<>();
            info.getMethodsCondition().getMethods().forEach(method -> methods.add(method.name()));
            if (methods.isEmpty()) {
                methods.add("ANY");
            }
            String target = handler.getBeanType().getName() + "#" + handler.getMethod().getName();
            for (String pattern : info.getPatternValues()) {
                for (String method : methods) {
                    lines.add(method + " " + pattern + " -> " + target);
                }
            }
        }
        return new ArrayList<>(lines);
    }

    private static List<String> readBaseline(Path baseline) throws IOException {
        List<String> lines = new ArrayList<>();
        for (String line : Files.readAllLines(baseline, StandardCharsets.UTF_8)) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                continue;
            }
            lines.add(trimmed);
        }
        return lines;
    }

    private static void writeBaseline(Path baseline, List<String> actual) throws IOException {
        List<String> out = new ArrayList<>();
        out.add("# HolzynActor 路由快照基线（R4a-A5；施工图 §5.1 D6 / L4-11）");
        out.add("# 一行一条：METHOD path -> 控制器全名#方法；ANY = @RequestMapping 不限方法");
        out.add("# 更新方式：mvn -o -f backend/pom.xml -pl actor-app -am '-Dtest=MappingsSnapshotTest' -Dmappings.update=true test");
        out.add("# 只有「确实要改路由」时才更新；基线 diff 非空必须在提交说明里写清楚为什么。");
        out.add("# 本条数：" + actual.size());
        out.addAll(actual);
        Files.createDirectories(baseline.getParent());
        Files.write(baseline, out, StandardCharsets.UTF_8);
    }
}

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
 * Routing snapshot baseline, from the container round and documented in section 5.1 of the design document.
 *
 * A snapshot is used instead of the actuator mappings endpoint because that endpoint is deliberately not
 * exposed, keeping the information surface minimal since the routing table would lay the whole API structure
 * open to operations. Equivalence is guaranteed by enumerating every registered RequestMappingHandlerMapping,
 * which reads the same registry that the endpoint would read.
 *
 * What it guards is a move rather than a feature change. If the set of routes changes, either a controller
 * was missed when the contract layer moved packages, which shows up as one route missing, or someone added an
 * endpoint along the way, which shows up as one extra route. Both should be caught in CI rather than by a
 * front-end page returning 404.
 *
 * The baseline is updated only when a route change is genuinely intended, by running
 * mvn -o -f backend/pom.xml -pl actor-app -am '-Dtest=MappingsSnapshotTest' -Dmappings.update=true test.
 * The baseline file is backend/architecture/mappings-baseline.txt, next to the table ownership and contract
 * inventory files.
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
                // springdoc has test scope only, but it still auto-configures OpenApiWebMvcResource inside
                // the test container, which adds the /v3/api-docs and /v3/api-docs.yaml routes out of
                // nowhere. Those routes do not exist in the released jar because the dependency is absent at
                // runtime, and writing them into the baseline would make the routing snapshot describe a
                // test-only phantom, so the documentation endpoints are switched off in this test context.
                // Contract export is unaffected because OpenApiSpecExportTest enables springdoc itself.
                "springdoc.api-docs.enabled=false",
                "springdoc.swagger-ui.enabled=false",
        })
class MappingsSnapshotTest {

    /** Name of the baseline file under backend/architecture/. */
    private static final String BASELINE_NAME = "mappings-baseline.txt";

    /** Update mode: with -Dmappings.update=true the current snapshot is written back to the baseline. */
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
     * Enumerates every currently registered route and normalises it into one line per route.
     *
     * A line reads METHOD path -> controller#method. A handler with an empty method set, which an unrestricted
     * @RequestMapping produces, is recorded as ANY, and a handler registered under several paths is expanded
     * one entry per path. A TreeSet provides the order, so the result does not depend on class loading order.
     *
     * The result is the sorted list of lines.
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

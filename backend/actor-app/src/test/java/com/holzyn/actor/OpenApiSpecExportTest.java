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

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 对外契约导出与防漂移（R6-A3，L6-1；施工图 §4.3.1）。
 *
 * <p><b>为什么由测试导出而不是 maven 插件</b>：{@code springdoc-openapi-maven-plugin} 要在
 * {@code integration-test} 阶段真实启动应用（默认 8080/18080），会撞 {@code data/} 的 H2 独占锁
 * （AGENTS §8.5.1）。本测试把「启动」限制在临时 data dir + 随机端口，是唯一不违纪律的路径。</p>
 *
 * <p><b>为什么只改 test scope</b>：生产 jar 零新增依赖，{@code /v3/api-docs} 不对运行态暴露；
 * 契约文件本身进 git，由本测试做「代码 ↔ spec」一致性断言——这比 CI 里的 {@code git diff}
 * 更早失败（同一个 {@code mvn test} 里就红）。</p>
 *
 * <p><b>更新方式</b>：{@code mvn test -Dtest=OpenApiSpecExportTest -Dopenapi.update=true}。
 * 只允许在「确实改了接口」时更新，并在提交说明里写明是哪几个端点。</p>
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "HOLOZYN_ACTOR_DATA_DIR=target/smoke-openapi-data",
                "holzyn.actor.data-dir=target/smoke-openapi-data",
                "HOLOZYN_ACTOR_UPLOAD_DIR=target/smoke-openapi-uploads",
                "holzyn.actor.upload-dir=target/smoke-openapi-uploads",
                "spring.datasource.url=jdbc:h2:file:target/smoke-openapi-data/holzyn-registry;MODE=MySQL;DATABASE_TO_LOWER=TRUE;CASE_INSENSITIVE_IDENTIFIERS=TRUE;LOCK_TIMEOUT=10000",
                "holzyn.actor.h2.tcp-enabled=false",
                "holzyn.actor.demo-world.seed-enabled=false",
                // 稳定化：键排序 + 关闭 actuator 端点收录（否则每次启停时间/端口都会进 spec）
                "springdoc.writer-with-order-by-keys=true",
                "springdoc.writer-with-default-pretty-printer=true",
                "springdoc.show-actuator=false"
        })
@Import(OpenApiContractTestConfig.class)
class OpenApiSpecExportTest {

    /** 契约文件位置（backend/architecture/contracts/openapi.yaml）。 */
    private static final Path CONTRACT = BackendPaths.backendRoot()
            .resolve("architecture").resolve("contracts").resolve("openapi.yaml");

    /** 实际导出物（漂移时留档，便于 diff；不参与提交）。 */
    private static final Path ACTUAL = Path.of("target", "openapi", "openapi-actual.yaml");

    /** 验收下限：实测 508 个方法级 mapping（path 会因多方法合并而更少），低于 450 说明扫描漏了模块。 */
    private static final int MIN_OPERATIONS = 450;

    private static final boolean UPDATE = Boolean.getBoolean("openapi.update");

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    @Autowired
    private ApplicationContext context;

    @Test
    void 契约与代码一致() throws Exception {
        String yaml = normalize(fetchApiDocs());
        assertTrue(yaml.contains("openapi:"), "导出物不是 OpenAPI 文档");
        // path 会因同一路径多方法（GET+POST）合并而少于操作数，所以数操作而不是数 path
        long operations = yaml.lines()
                .filter(line -> line.matches("^    (get|post|put|delete|patch|head|options):\\s*$"))
                .count();
        assertTrue(operations >= MIN_OPERATIONS,
                "导出的 operation 只有 " + operations + " 个（下限 " + MIN_OPERATIONS + "），疑似漏扫构件");

        if (UPDATE || !Files.exists(CONTRACT)) {
            Files.createDirectories(CONTRACT.getParent());
            Files.writeString(CONTRACT, yaml, StandardCharsets.UTF_8);
            System.out.printf("[openapi] 已写入契约 %s（%d 个 operation）%n", CONTRACT, operations);
            return;
        }

        String committed = normalize(Files.readString(CONTRACT, StandardCharsets.UTF_8));
        if (!committed.equals(yaml)) {
            Files.createDirectories(ACTUAL.getParent());
            Files.writeString(ACTUAL, yaml, StandardCharsets.UTF_8);
            assertEquals(committed, yaml,
                    "契约漂移：用 -Dopenapi.update=true 重新生成后审阅差异（破坏性变更必须升 /api/v2）");
        }
    }

    private String fetchApiDocs() throws Exception {
        String port = context.getEnvironment().getProperty("local.server.port");
        assertTrue(port != null && !port.isBlank(), "随机端口未写入 local.server.port");
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + "/v3/api-docs.yaml"))
                .timeout(Duration.ofSeconds(120))
                .GET()
                .build();
        HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertEquals(200, response.statusCode(), "springdoc 端点不可用：" + response.body());
        return response.body();
    }

    /**
     * 统一换行与行尾空白，并去掉 {@code servers} 段。
     *
     * <p>为什么要去 {@code servers}：springdoc 会用「本次请求的 host:port」填进去，
     * 而测试端口是随机的——留着它，契约文件每次生成都变，等于把随机端口写进 git。</p>
     */
    private static String normalize(String text) {
        List<String> raw = text.replace("\r\n", "\n").replace('\r', '\n')
                .lines()
                .map(line -> line.replaceAll("[ \\t]+$", ""))
                .toList();

        List<String> lines = new java.util.ArrayList<>(raw.size());
        boolean skippingServers = false;
        for (String line : raw) {
            if (line.startsWith("servers:")) {
                skippingServers = true;
                continue;
            }
            if (skippingServers) {
                if (line.matches("^[A-Za-z_].*")) {
                    skippingServers = false;
                } else {
                    continue;
                }
            }
            lines.add(line);
        }
        return String.join("\n", lines).strip() + "\n";
    }
}

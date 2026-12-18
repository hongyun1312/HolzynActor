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
 * Export of the external contract and detection of drift, from the contract round and documented in section
 * 4.3.1 of the design document.
 *
 * A test performs the export rather than a Maven plugin because the springdoc plugin would really start the
 * application during the integration-test phase on its default port, which collides with the exclusive H2 lock
 * on data/. This test confines startup to a temporary data directory and a random port, the only path that
 * respects the rules.
 *
 * Only the test scope changes, so the production jar gains no dependency and /v3/api-docs is never exposed at
 * runtime. The contract file itself is committed, and this test asserts consistency between code and spec,
 * which fails earlier than a git diff in CI because it goes red inside the same mvn test run.
 *
 * The contract is updated with mvn test -Dtest=OpenApiSpecExportTest -Dopenapi.update=true, only when
 * interfaces really changed, and the commit message must name the affected endpoints.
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
                // Stabilisation: sort the keys and exclude actuator endpoints, otherwise every startup time and
                // port would enter the spec.
                "springdoc.writer-with-order-by-keys=true",
                "springdoc.writer-with-default-pretty-printer=true",
                "springdoc.show-actuator=false"
        })
@Import(OpenApiContractTestConfig.class)
class OpenApiSpecExportTest {

    /** Location of the contract file, backend/architecture/contracts/openapi.yaml. */
    private static final Path CONTRACT = BackendPaths.backendRoot()
            .resolve("architecture").resolve("contracts").resolve("openapi.yaml");

    /** The actual export artifact, kept for diffing when drift occurs and not committed. */
    private static final Path ACTUAL = Path.of("target", "openapi", "openapi-actual.yaml");

    /** Lower acceptance bound: a real run exports 508 method-level mappings, with fewer paths because methods merge, so falling below 450 means a module was missed. */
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
        // A path with several methods, such as GET and POST, merges into one entry and is therefore fewer
        // than the operation count, so operations are counted rather than paths.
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
     * Normalises line endings and trailing whitespace and removes the servers section.
     *
     * The servers section is removed because springdoc fills it with the host and port of the current request
     * while the test port is random. Keeping it would change the contract file on every generation and write a
     * random port into the repository.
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

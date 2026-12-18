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

import com.holzyn.actor.app.web.ApiVersionAliasFilter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Acceptance of the /api/v1 alias, which the design document covers in section 4.2.4.
 *
 * A real port with @SpringBootTest is used because the alias is a servlet filter, and MockMvc behaves
 * differently from a real container when the filter chain is bypassed, particularly for getRequestURI() and
 * asynchronous dispatch semantics. A random port with the JDK HttpClient matches the production request path
 * exactly, avoids occupying port 18080, and never touches the real data/ database; the isolation properties
 * are listed in the annotation.
 *
 * The three endpoints are chosen because none of them needs a mounted world, all are read-only, and their
 * response bodies are fixed within one run. They also cover three shapes at once: pure computation as in the
 * health endpoints, a database query as in system/schema, and a list query as in model-apis. Equality of the
 * response body byte for byte is the strongest evidence that it is the same request.
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "HOLOZYN_ACTOR_DATA_DIR=target/smoke-alias-data",
                "holzyn.actor.data-dir=target/smoke-alias-data",
                "HOLOZYN_ACTOR_UPLOAD_DIR=target/smoke-alias-uploads",
                "holzyn.actor.upload-dir=target/smoke-alias-uploads",
                "spring.datasource.url=jdbc:h2:file:target/smoke-alias-data/holzyn-registry;MODE=MySQL;DATABASE_TO_LOWER=TRUE;CASE_INSENSITIVE_IDENTIFIERS=TRUE;LOCK_TIMEOUT=10000",
                "holzyn.actor.h2.tcp-enabled=false",
                "holzyn.actor.demo-world.seed-enabled=false"
        })
class ApiVersionAliasTest {

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    @Autowired
    private ApplicationContext context;

    @ParameterizedTest
    @ValueSource(strings = {"/api/system/schema", "/api/model-apis", "/api/model-apis/ready"})
    void 版本别名与原路径返回完全一致(String internalPath) throws Exception {
        HttpResponse<String> plain = get(internalPath);
        HttpResponse<String> versioned = get(internalPath.replaceFirst("^/api", "/api/v1"));

        assertEquals(plain.statusCode(), versioned.statusCode(),
                () -> "状态码不一致：" + internalPath + " vs /api/v1" + internalPath.substring(4));
        assertEquals(plain.headers().firstValue("content-type"), versioned.headers().firstValue("content-type"));
        assertEquals(plain.body(), versioned.body(), "响应体不一致：" + internalPath);
        assertFalse(plain.body().isBlank(), "响应体为空，端点可能不可用：" + internalPath);
    }

    @Test
    void 别名不产生任何新映射() {
        RequestMappingHandlerMapping mappings =
                context.getBean("requestMappingHandlerMapping", RequestMappingHandlerMapping.class);
        boolean hasVersionedMapping = mappings.getHandlerMethods().keySet().stream()
                .anyMatch(info -> info.toString().contains(ApiVersionAliasFilter.VERSION_PREFIX));
        assertFalse(hasVersionedMapping, "映射表中出现了 /api/v1：别名应只在过滤器层，不得改 Controller 映射");
    }

    @Test
    void 版本前缀判定与路径还原正确() {
        assertTrue(ApiVersionAliasFilter.isVersionedPath("/api/v1"));
        assertTrue(ApiVersionAliasFilter.isVersionedPath("/api/v1/worlds/1"));
        assertFalse(ApiVersionAliasFilter.isVersionedPath("/api/v1x"));
        assertFalse(ApiVersionAliasFilter.isVersionedPath("/api/worlds/1"));

        assertEquals("/api/worlds/1", ApiVersionAliasFilter.toInternalPath("/api/v1/worlds/1"));
        assertEquals("/api", ApiVersionAliasFilter.toInternalPath("/api/v1"));
        assertEquals("/api/v1/worlds/1", ApiVersionAliasFilter.toVersionedLocation("/api/worlds/1"));
        assertEquals("https://example.com/api/worlds", ApiVersionAliasFilter.toVersionedLocation(
                "https://example.com/api/worlds"));
    }

    private HttpResponse<String> get(String path) throws Exception {
        String port = context.getEnvironment().getProperty("local.server.port");
        assertTrue(port != null && !port.isBlank(), "随机端口未写入 local.server.port");
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + port + path))
                .timeout(Duration.ofSeconds(30))
                .GET()
                .build();
        return HTTP.send(request, HttpResponse.BodyHandlers.ofString());
    }
}

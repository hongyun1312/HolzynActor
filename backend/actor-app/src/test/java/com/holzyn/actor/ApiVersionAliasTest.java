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
 * {@code /api/v1} 别名验收（R6-A2，L6-2；施工图 §4.2.4）。
 *
 * <p><b>为什么走 {@code @SpringBootTest} + 真实端口</b>：别名是一个 servlet 过滤器，
 * MockMvc 不经过过滤器链时的行为与真实容器不同（尤其 {@code getRequestURI()} 与
 * 异步派发语义）。这里用随机端口 + JDK {@link HttpClient}，与线上请求路径完全一致，
 * 且不占用 18080、不碰 {@code data/} 真库（隔离参数见 {@code properties}）。</p>
 *
 * <p><b>为什么选这三个端点</b>：都不依赖「已挂载世界」，只读、且返回体在一次运行内确定；
 * 同时覆盖三种形态——纯计算（health 类）、DB 查询（system/schema）、列表查询（model-apis）。
 * 响应体逐字节相等是「同一请求」的最强判据。</p>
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

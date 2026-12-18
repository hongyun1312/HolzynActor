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

import com.holzyn.actor.runtime.module.ModuleHealthIndicator;
import com.holzyn.actor.runtime.module.ModuleRegistry;
import com.holzyn.actor.runtime.module.ModuleReport;
import com.holzyn.actor.runtime.module.ModuleState;
import com.holzyn.actor.shared.event.DomainEvent;
import com.holzyn.actor.shared.kernel.DomainEventBus;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.Status;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * End-to-end assertion of container wiring, which is the completion criterion of the container round in
 * section 7.1 of the design document.
 *
 * It lives in actor-app rather than in the runtime artifact because only the single packaging point sees all
 * 15 plugin artifacts. Inside the container artifact the container would see no module declaration at all and
 * the test would pass because it found nothing, which is the most typical false guard.
 *
 * The @SpringBootTest properties must match ApplicationContextSmokeTest word for word because Spring Test
 * caches contexts by configuration and properties, and only matching values let both tests share one startup.
 * This is not fussiness: a full context already takes minutes to start in this repository, and every additional
 * test that spins up another one adds a minute to the closing acceptance run.
 *
 * The test asserts the wiring facts rather than a successful start. A successful start proves only that no
 * exception was thrown, while whether all 15 modules were registered, whether all 162 contracts were bound to the
 * right provider, and whether any conflict exists must be read from the report item by item. In particular
 * conflicts must be empty, because a port conflict shows up at runtime as the wrong implementation being
 * injected, which raises no exception and only drifts the behaviour.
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
        })
class RuntimeModulesWiringTest {

    /** Module identifiers of the 15 plugin artifacts, which are 14 module artifacts plus the AI infrastructure artifact. */
    private static final Set<String> EXPECTED_MODULE_IDS = Set.of(
            "infra-ai", "world", "project", "map", "npc", "agent", "growth", "memory",
            "dialogue", "worldgen", "item", "decision", "platform", "unity", "ops");

    /**
     * Four provider-owned kernel contracts, described in section 5.4 of the design document.
     *
     * They are counted in the same ports total as the other contracts, but the provider must be the container
     * itself or the single owning provider: the simulation clock and the deterministic random source come from
     * the container, and the event journal comes from the world. A missing binding means that some batch claimed
     * a contract was delivered while it was never wired, which does not fail startup and only leaves a module
     * receiving null or no dependency at all at runtime.
     */
    private static final Set<String> EXPECTED_KERNEL_CONTRACTS = Set.of(
            "com.holzyn.actor.shared.kernel.SimClock",
            "com.holzyn.actor.shared.kernel.DomainEventBus",
            "com.holzyn.actor.shared.kernel.EventJournal",
            "com.holzyn.actor.shared.kernel.DeterministicRandom");

    /**
     * The contracts allowed to have no implementation.
     *
     * They are not missing implementations and fall into two groups. The callback and handle contracts, namely
     * the AI trace handle, evolution stream, workflow progress, the two callback shapes nested in their own port
     * (npc progress and conversation live), and the sandbox event listener, are passed in by the caller as a
     * lambda or an adapter inner class, so no bean should exist in the container. The conditional contract, the
     * inventory port, is wired only when the item domain is enabled.
     *
     * The list is pinned exactly because a report that is only printed never fails: a genuinely missing
     * implementation would later hide among these, since a contract with no implementation does not fail
     * startup and only yields null at runtime. With the list pinned, adding an entry turns the build red and
     * forces an explanation of whether it is a new callback contract or a forgotten implementation.
     */
    private static final Set<String> UNBOUND_CONTRACTS = Set.of(
            "AiTraceHandle",
            "EvolutionStream",
            "InventoryPort",
            "Listener",
            "ProgressListener",
            "SandboxEventListener",
            "WorkflowProgress");


    @Autowired
    private ApplicationContext context;

    @Autowired
    private ModuleRegistry registry;

    @Autowired
    private ModuleHealthIndicator moduleHealthIndicator;

    private String baseUrl() {
        String port = context.getEnvironment().getProperty("local.server.port");
        return "http://127.0.0.1:" + port;
    }

    @Test
    @DisplayName("容器登记 15 个模块、端口绑定无冲突、报告自洽")
    void containerRegistersEveryModuleWithoutPortConflicts() {
        ModuleReport report = registry.snapshot();

        assertEquals(ModuleState.READY, report.container().state(),
                () -> "容器未就绪，失败明细：" + report.container().failures());
        assertEquals(15, report.totals().modules(), "模块数应为 15（14 个 actor-module-* + actor-infra-ai）");

        Set<String> ids = report.modules().stream()
                .map(ModuleReport.Module::id)
                .collect(Collectors.toSet());
        assertEquals(EXPECTED_MODULE_IDS, ids, "模块清单与构件清单不一致");

        assertTrue(report.totals().ports() >= 162,
                "参与校验的契约数异常偏低（应为 155 个 port 接口 + 3 个嵌套回调接口 SandboxSsePort$SandboxEventListener"
                        + " / NpcProvisionPort$ProgressListener / ConversationLivePort$Listener"
                        + " + 4 个提供方内核契约 = 162）：" + report.totals().ports());
        assertTrue(report.conflicts().isEmpty(),
                () -> "存在端口冲突（≥2 实现且无唯一 @Primary）：" + report.conflicts());
        assertTrue(report.bindings().keySet().containsAll(EXPECTED_KERNEL_CONTRACTS),
                () -> "有内核契约没绑定（装配缺口不会报错，只会在运行期静默拿到 null）：实际绑定 "
                        + report.bindings().keySet());
        assertEquals(1, report.bindings().get("com.holzyn.actor.shared.kernel.DeterministicRandom").size(),
                "确定性随机必须恰好一个实现（两个实现 = 两个世界口径）");
        assertEquals(report.totals().ports(),
                report.totals().boundPorts() + report.conflicts().size() + report.totals().unboundPorts().size(),
                "契约总数必须等于「已绑定 + 冲突 + 未绑定」");
        assertEquals(new java.util.TreeSet<>(UNBOUND_CONTRACTS), Set.copyOf(report.totals().unboundPorts()),
                () -> "零实现契约清单发生变化：多出来的项要么是新增回调/条件契约（更新清单并写明理由），"
                        + "要么是真漏了实现（零实现不报错，运行期只会拿到 null）");
        assertEquals(ModuleState.READY, report.container().state());
        assertTrue(report.container().failures().isEmpty(),
                () -> "装配失败明细应为空：" + report.container().failures());

        // Print a snapshot for the acceptance report to cite, without asserting on it so that differences
        // between machines never turn into a red build.
        System.out.printf("[container] modules=%d ports=%d bound=%d unbound=%d conflicts=%d transition=%d unassigned=%d%n",
                report.totals().modules(), report.totals().ports(), report.totals().boundPorts(),
                report.totals().unboundPorts().size(), report.conflicts().size(),
                report.totals().transitionBeans(), report.totals().unassignedBeans());
    }

    @Test
    @DisplayName("/actuator/modules 可访问且返回模块清单（本机访问）")
    void modulesEndpointServesTheReport() throws IOException, InterruptedException {
        HttpResponse<String> response = get("/actuator/modules");

        assertEquals(200, response.statusCode(),
                () -> "端点未暴露或调用失败：" + response.body());
        String body = response.body();
        assertTrue(body.contains("\"modules\""), () -> "响应缺少 modules 段：" + body);
        assertTrue(body.contains("\"state\":\"READY\""), () -> "容器状态不是 READY：" + body);
        assertTrue(body.contains("actor-module-world"),
                () -> "响应里没有 world 构件（说明模块清单没被序列化）：" + body);
        assertTrue(body.toLowerCase(Locale.ROOT).contains("\"bindings\""),
                () -> "响应缺少 bindings 段：" + body);
    }

    @Test
    @DisplayName("健康聚合里注册了 modules 指示器（容器自检对运维可见）")
    void healthExposesModulesIndicator() {
        // The response body of /actuator/health is not asserted because Boot defaults to show-details=never
        // and returns only the aggregate status, so component names are absent from it, and changing that
        // would expose every indicator detail to operations for the sake of one assertion. Asserting that the
        // indicator is registered and reports UP states the wiring fact instead.
        assertTrue(context.containsBean("modulesHealthIndicator"),
                "ModuleHealthIndicator 未注册（Bean 名必须是 modulesHealthIndicator，"
                        + "否则 health 里的 key 不会是 modules）");

        Health health = moduleHealthIndicator.health();
        assertEquals(Status.UP, health.getStatus(),
                () -> "容器 READY 时健康指示器应为 UP，实际 details=" + health.getDetails());
        assertTrue(health.getDetails().containsKey("modules"),
                () -> "健康详情缺少模块数量：" + health.getDetails());
    }

    @Test
    @DisplayName("订阅计数进端点：发布一个域事件后 totals.eventsPublished 增加（R4a-A4）")
    void busCountersReachTheEndpoint() {
        long before = registry.snapshot().totals().eventsPublished();

        context.getBean(DomainEventBus.class)
                .publish(new DomainEvent.ActivityChanged(1L, 60L, "npc:1", "walk", "idle"));

        long after = registry.snapshot().totals().eventsPublished();
        assertEquals(before + 1, after,
                "发布 1 个域事件后发布计数必须 +1（计数没进端点等于运维看不见事件有没有在流）");
        assertEquals(0L, registry.snapshot().totals().eventsFailed(),
                "账本未启用时旁路 supports=false，不该产生投递失败");
    }

    private HttpResponse<String> get(String path) throws IOException, InterruptedException {
        HttpClient client = HttpClient.newHttpClient();
        HttpRequest request = HttpRequest.newBuilder(URI.create(baseUrl() + path)).GET().build();
        return client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }
}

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
 * 容器装配的端到端断言（R4a；施工图 §7.1 A1 的完成判据）。
 *
 * <p><b>为什么它在 {@code actor-app} 而不是 {@code actor-runtime}</b>：只有唯一打包点同时看得见
 * 全部 16 个插件构件。把这条断言放进容器构件，容器看不到任何 {@code @ActorModule} 声明，
 * 测试就会「因为一个模块都没有而通过」——那是最典型的假护栏。</p>
 *
 * <p><b>为什么 {@code @SpringBootTest} 属性必须与 {@link ApplicationContextSmokeTest} 逐字一致</b>：
 * Spring Test 按「配置 + 属性」缓存上下文，两处一致才能复用同一次启动（否则本测试会多花
 * 一分钟再起一个全量上下文）。这不是洁癖——本仓的全量上下文启动已经是分钟级，
 * 每加一个「顺手再起一个」的测试，收工验收就多一分钟。</p>
 *
 * <p><b>它断言的是「装配事实」而不是「启动成功」</b>：启动成功只能证明没有异常，
 * 16 个模块是不是都被登记、169 个端口是不是都绑对了、有没有冲突，都得逐条读报告。
 * 特别地，{@code conflicts} 必须为空——端口冲突在运行期表现为「注入到了不想要的那个实现」，
 * 不会抛异常，只会行为漂移。</p>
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

    /** 16 个插件构件（15 个 actor-module-* + actor-infra-ai）的模块 ID。 */
    private static final Set<String> EXPECTED_MODULE_IDS = Set.of(
            "infra-ai", "world", "project", "map", "npc", "agent", "growth", "memory",
            "dialogue", "companion", "worldgen", "item", "decision", "platform", "unity", "ops");

    /**
     * 四个「提供方内核契约」（施工图 §5.4 第 4 步）。
     *
     * <p>它们与 169 个 port 一起进 {@code ports} 计数，但**提供方必须是容器自己或唯一提供方**：
     * {@code SimClock} / {@code DeterministicRandom} 由容器供应，{@code EventJournal} 由 world 供应。
     * 少一个绑定意味着某个批次「说落地了其实没装配」——它不会让启动失败，只会让某个模块
     * 在运行期拿到 {@code null} 或者干脆拿不到依赖。</p>
     */
    private static final Set<String> EXPECTED_KERNEL_CONTRACTS = Set.of(
            "com.holzyn.actor.shared.kernel.SimClock",
            "com.holzyn.actor.shared.kernel.DomainEventBus",
            "com.holzyn.actor.shared.kernel.EventJournal",
            "com.holzyn.actor.shared.kernel.DeterministicRandom");

    /**
     * 允许「零实现」的 8 个契约。
     *
     * <p><b>为什么不是漏实现</b>：它们分三类。
     * <b>回调/句柄类</b>（{@code AiTraceHandle}、{@code EvolutionStream}、{@code WorkflowProgress}、
     * {@code CrowdProgressListener}、{@code ConversationLiveListener}、{@code SandboxEventListener}）
     * 由调用方以 lambda 或适配器内部类传入，容器里本来就不该有对应 Bean；
     * <b>条件装配类</b>（{@code InventoryPort} 随 {@code holzyn.actor.item.enabled} 装配）；
     * <b>实现专属类</b>（{@code LifeMemorySignalPort} 只由 {@code implementation=life} 提供，
     * 默认的 {@code legacy} 记忆实现没有这套信号，消费方按可选端口注入）。</p>
     *
     * <p><b>为什么锁成精确清单</b>：只打印不置断言时，将来某个真漏实现的端口会混在这几个里
     * 无人察觉（零实现不会让启动失败，只会在运行期拿到 {@code null}）。锁死清单后，
     * 新增一项就是红灯，必须解释是「新增回调契约」还是「忘了写实现」。</p>
     */
    private static final Set<String> UNBOUND_CONTRACTS = Set.of(
            "AiTraceHandle",
            "ConversationLiveListener",
            "CrowdProgressListener",
            "EvolutionStream",
            "InventoryPort",
            "LifeMemorySignalPort",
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
    @DisplayName("容器登记 16 个模块、端口绑定无冲突、报告自洽")
    void containerRegistersEveryModuleWithoutPortConflicts() {
        ModuleReport report = registry.snapshot();

        assertEquals(ModuleState.READY, report.container().state(),
                () -> "容器未就绪，失败明细：" + report.container().failures());
        assertEquals(16, report.totals().modules(), "模块数应为 16（15 个 actor-module-* + actor-infra-ai）");

        Set<String> ids = report.modules().stream()
                .map(ModuleReport.Module::id)
                .collect(Collectors.toSet());
        assertEquals(EXPECTED_MODULE_IDS, ids, "模块清单与构件清单不一致");

        assertTrue(report.totals().ports() >= 171,
                "参与校验的契约数异常偏低（应为 169 个 port + 4 个提供方内核契约 = 173）："
                        + report.totals().ports());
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
        Set<String> expectedUnbound = new java.util.TreeSet<>(UNBOUND_CONTRACTS);
        if (context.getBeanNamesForType(com.holzyn.actor.shared.port.LifeMemorySignalPort.class).length > 0) {
            // 生活记忆实现激活时该端口有实现，不再属于「零实现」；默认 legacy 下它应留在清单里。
            expectedUnbound.remove("LifeMemorySignalPort");
        }
        assertEquals(expectedUnbound, Set.copyOf(report.totals().unboundPorts()),
                () -> "零实现契约清单发生变化：多出来的项要么是新增回调/条件契约（更新清单并写明理由），"
                        + "要么是真漏了实现（零实现不报错，运行期只会拿到 null）");
        assertEquals(ModuleState.READY, report.container().state());
        assertTrue(report.container().failures().isEmpty(),
                () -> "装配失败明细应为空：" + report.container().failures());

        // 打印一份现场，便于验收报告引用（不做断言，避免把运行环境差异变成红灯）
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
        // 不通过 /actuator/health 的响应体断言：Boot 默认 show-details=never，只回聚合状态，
        // 组件名根本不在响应里（改它就得把全部 indicator 的细节摊到运维面上，为一个断言不值得）。
        // 直接断言「指示器已注册 + 报告 UP」，这才是「装配事实」。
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

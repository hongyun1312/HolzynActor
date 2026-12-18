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

import com.holzyn.actor.domain.memory.service.AgentMemoryService;
import com.holzyn.actor.domain.memory.plugin.EphemeralMemoryPort;
import com.holzyn.actor.domain.memory.plugin.MemoryPluginConfiguration;
import com.holzyn.actor.shared.port.memory.MemoryPort;
import com.holzyn.actor.app.wiring.LegacyMemoryPortAdapter;
import com.holzyn.actor.app.wiring.memory.MemoryAdapterConfiguration;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verification that the two memory plugin implementations can be switched, the core criterion of the plugin
 * contract work.
 *
 * It lives in actor-app because only this artifact sees both the plugin configuration and the transitional
 * adapter configuration at once. A plugin must not depend on the legacy artifact, and legacy should not depend
 * on a plugin just for a test, so the assembly point is the only place where the choice between the two
 * implementations can be verified.
 *
 * ApplicationContextRunner is used instead of another @SpringBootTest because the only thing to verify is the
 * three outcomes of conditional wiring: legacy by default, ephemeral when selected, and neither implementation
 * when the value is wrong. That needs no H2, no web container, and no 1,119 beans. Three runs on a minimal
 * context take milliseconds and point the failure straight at the condition annotations instead of burying it
 * under the stack trace of a 30 second startup smoke run.
 *
 * It guards a boundary of silent failure: when conditional wiring is wrong the application still starts, and
 * the only symptom is that MemoryPort disappears. Without this test, the problem would surface only after a
 * real world ran long enough for someone to notice that characters no longer remember anything.
 */
class MemoryPortSwitchTest {

    /** Holds the same value as the implementation property declared by the plugin and the adapter configuration. */
    private static final String KEY = "holzyn.actor.plugins.memory.implementation";

    /**
     * Replaces the legacy memory service with a mock.
     *
     * The mock is registered as a singleton rather than declared as a bean because AgentMemoryService carries a
     * dozen autowired repository and service fields, and under the normal bean lifecycle Spring would perform
     * field injection on the mock instance, which turns a conditional wiring test into assembling the whole
     * JPA repository stack. A manually registered singleton bypasses the post-processors and cuts that
     * dependency chain off exactly where needed.
     */
    private static final AgentMemoryService STUB = Mockito.mock(AgentMemoryService.class);

    /**
     * Mocks of the L2 and L3 memory repositories.
     *
     * They are registered for the same reason: the query port built by the adapter configuration takes these
     * two repositories as constructor arguments, because the port queries the tables itself once the read
     * surface is contract based. This test verifies only which of the two conditional implementations is
     * chosen and not the read behaviour, so empty mocks are enough. Leaving them out would fail with no
     * qualifying ActorMemoryRepository bean and turn a conditional wiring test into a full JPA assembly test.
     */
    private static final com.holzyn.actor.domain.memory.repository.ActorMemoryRepository MEMORY_REPOSITORY =
            Mockito.mock(com.holzyn.actor.domain.memory.repository.ActorMemoryRepository.class);

    private static final com.holzyn.actor.domain.memory.repository.ActorCoreMemoryRepository
            CORE_MEMORY_REPOSITORY =
            Mockito.mock(com.holzyn.actor.domain.memory.repository.ActorCoreMemoryRepository.class);

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withInitializer(context -> {
                context.getBeanFactory().registerSingleton("agentMemoryService", STUB);
                context.getBeanFactory().registerSingleton("actorMemoryRepository", MEMORY_REPOSITORY);
                context.getBeanFactory().registerSingleton("actorCoreMemoryRepository", CORE_MEMORY_REPOSITORY);
            })
            .withUserConfiguration(MemoryAdapterConfiguration.class, MemoryPluginConfiguration.class);

    @Test
    void 默认不配置时装配遗留实现() {
        runner.run(context -> {
            assertNull(context.getStartupFailure(), "默认配置必须能装配：" + context.getStartupFailure());
            assertEquals(1, context.getBeansOfType(MemoryPort.class).size(), "必须恰好一个 MemoryPort");
            assertInstanceOf(LegacyMemoryPortAdapter.class, context.getBean(MemoryPort.class),
                    "matchIfMissing=true 的默认实现是遗留桥接（行为与迁移前一致）");
        });
    }

    @Test
    void 显式legacy时装配遗留实现() {
        runner.withPropertyValues(KEY + "=legacy").run(context -> {
            assertNull(context.getStartupFailure(), String.valueOf(context.getStartupFailure()));
            assertInstanceOf(LegacyMemoryPortAdapter.class, context.getBean(MemoryPort.class));
        });
    }

    @Test
    void 切到ephemeral时换成进程内实现() {
        runner.withPropertyValues(KEY + "=ephemeral").run(context -> {
            assertNull(context.getStartupFailure(), String.valueOf(context.getStartupFailure()));
            assertEquals(1, context.getBeansOfType(MemoryPort.class).size(), "两个实现不能同时装配");
            assertInstanceOf(EphemeralMemoryPort.class, context.getBean(MemoryPort.class),
                    "切到 ephemeral 后，legacy 的记忆表与抽取管线一次都不该被调用");
        });
    }

    @Test
    void 取值写错时一个实现都不装配_由启动校验兜底() {
        runner.withPropertyValues(KEY + "=ephemerall").run(context -> {
            assertNull(context.getStartupFailure(), "条件装配本身不会失败——所以必须由 MemoryImplementationGuard 拦截");
            assertTrue(context.getBeansOfType(MemoryPort.class).isEmpty(),
                    "非法取值下两个实现都装不上：这就是那条静默失效边界");
        });
    }
}

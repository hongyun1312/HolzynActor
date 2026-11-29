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
import com.holzyn.actor.shared.port.MemoryPort;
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
 * 记忆插件的<b>双实现可切换</b>验证（R3 · B2 的核心判据）。
 *
 * <p><b>为什么放在 actor-app</b>：只有这里同时看得见插件（{@code MemoryPluginConfiguration}）与
 * 过渡适配器（{@code MemoryAdapterConfiguration}）——插件不能依赖 legacy，legacy 也不该为了测试
 * 反向依赖插件。装配点就是唯一能验证"两个实现如何被二选一"的地方（设计文档 §4.3 铁律 2）。</p>
 *
 * <p><b>为什么用 ApplicationContextRunner 而不是再开一个 @SpringBootTest</b>：要验证的只是
 * 条件装配的三种结局（默认 legacy / 指定 ephemeral / 写错值一个都不装），
 * 不需要 H2、不需要 Web 容器、不需要 1,119 个 Bean。用最小上下文跑三次，
 * 毫秒级且失败信息直指条件注解，而不是被一个 30 秒的启动冒烟的堆栈埋掉。</p>
 *
 * <p>它守的是一条静默失效边界：条件装配写错时应用<b>照样能起</b>，只是 {@code MemoryPort} 消失了；
 * 如果没有本测试，只有真实世界跑够久、发现角色不再记得任何事时才可能察觉。</p>
 */
class MemoryPortSwitchTest {

    /** 与 MemoryPluginConfiguration.IMPL_PROPERTY / MemoryAdapterConfiguration.IMPL_PROPERTY 同值。 */
    private static final String KEY = "holzyn.actor.plugins.memory.implementation";

    /**
     * 用 mock 顶掉遗留记忆服务。
     *
     * <p><b>为什么是 {@code registerSingleton} 而不是 {@code @Bean}</b>：{@code AgentMemoryService} 有十几个
     * {@code @Autowired} 字段（仓储/服务），走正常 Bean 生命周期时 Spring 会对这个 mock 实例做字段注入，
     * 于是「一个条件装配测试」变成「先把整套 JPA 仓储装配起来」。手动注册的单例不经过后处理器，
     * 正好切断这条依赖链。</p>
     */
    private static final AgentMemoryService STUB = Mockito.mock(AgentMemoryService.class);

    /**
     * L2 / L3 记忆仓储 mock。
     *
     * <p><b>为什么也要注册</b>： 起 {@code MemoryAdapterConfiguration.memoryQueryPort} 的构造入参
     * 是这两个仓储（读面契约化后端口要自己查表）。本测试只验证「条件装配二选一」，
     * 不验证读面行为，所以给空 mock 即可——不注册就会变成
     * {@code No qualifying bean of type ActorMemoryRepository}，把一个条件装配测试
     * 变成整套 JPA 装配测试。</p>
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

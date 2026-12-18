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

package com.holzyn.actor.domain.npc.plugin;

import com.holzyn.actor.domain.crowd.entity.ActorCrowdRuntime;
import com.holzyn.actor.domain.crowd.repository.ActorCrowdRuntimeRepository;
import com.holzyn.actor.shared.port.character.CrowdRuntimePort;

/**
 * {@link CrowdRuntimePort} 的过渡实现：{@code actor_crowd_runtime} 一行 → 两个只读结论（入边批次）。
 *
 * <p><b>为什么直接在适配器里查仓储，而不经过 {@code OrdinaryNpcService}</b>：那个门面是人群
 * <b>调度</b>的写侧（生成/落库/发事件），读一句「开没开」只会让调用方顺手带上一串调度依赖；
 * 而且它挂在 tick 链上，对话侧与调试侧一旦经它读，就会在启动期把「对话 → 调度 → 世界时钟」
 * 接成一条谁也不敢动的长链。这里只回答两列，直接读表最短也最不容易长歪。</p>
 *
 * <p><b>为什么「没有运行时行」要分成两种返回值</b>：{@link #scheduled} 是「未开启」是非题，
 * 没有行就是 false；{@link #latestSummary} 要拼进对话上下文，没有行时必须是空串而不是
 * {@code "null"} 或「（无）」，否则提示词里会多出一句废字。</p>
 *
 * <p><b> 迁移</b>：本类随 npc 主源码一起搬进 {@code actor-module-npc} 的 {@code plugin/}，
 * 届时把仓储换成构件内的同名仓储即可，契约与消费方零改动。</p>
 */
public class CrowdRuntimePortAdapter implements CrowdRuntimePort {

    /** 人群运行时「已开启」标记（{@code actor_crowd_runtime.enabled}） */
    private static final Integer ENABLED = 1;

    private final ActorCrowdRuntimeRepository crowdRuntimeRepository;

    /**
     * 居民调度门面（可空：只读装配下解析不到；{@link #scheduleProgrammatic} 静默跳过）。
     *
     * <p>为什么走 {@code ObjectProvider}：调度门面挂在 tick 链上，与引擎成环
     * （引擎 → 调度 → 世界时钟 → 引擎），构造期解析会把环拉直成启动失败。</p>
     */
    private final org.springframework.beans.factory.ObjectProvider<
            com.holzyn.actor.domain.crowd.service.OrdinaryNpcService> ordinaryNpcServiceProvider;

    /**
     * 构造。
     *
     * @param crowdRuntimeRepository 人群运行时仓储
     *
     * @param ordinaryNpcServiceProvider 居民调度门面（可能不存在）
     */
    public CrowdRuntimePortAdapter(ActorCrowdRuntimeRepository crowdRuntimeRepository,
                                   org.springframework.beans.factory.ObjectProvider<
                                           com.holzyn.actor.domain.crowd.service.OrdinaryNpcService>
                                           ordinaryNpcServiceProvider) {
        this.crowdRuntimeRepository = crowdRuntimeRepository;
        this.ordinaryNpcServiceProvider = ordinaryNpcServiceProvider;
    }

    @Override
    public void scheduleProgrammatic(long projectId, int hour, Long gameHour) {
        com.holzyn.actor.domain.crowd.service.OrdinaryNpcService service =
                ordinaryNpcServiceProvider == null ? null : ordinaryNpcServiceProvider.getIfAvailable();
        if (service == null) {
            return;
        }
        service.scheduleProgrammaticByGameHour(projectId, hour, gameHour);
    }

    @Override
    public boolean scheduled(long projectId) {
        ActorCrowdRuntime runtime = crowdRuntimeRepository.findByProjectId(projectId).orElse(null);
        return runtime != null && ENABLED.equals(runtime.getEnabled());
    }

    @Override
    public String latestSummary(long projectId) {
        ActorCrowdRuntime runtime = crowdRuntimeRepository.findByProjectId(projectId).orElse(null);
        if (runtime == null || runtime.getLatestSummary() == null) {
            return "";
        }
        return runtime.getLatestSummary();
    }
}

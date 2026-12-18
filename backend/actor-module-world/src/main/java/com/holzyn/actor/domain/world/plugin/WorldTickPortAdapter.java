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

package com.holzyn.actor.domain.world.plugin;

import com.holzyn.actor.domain.world.service.InfoDiffusionService;
import com.holzyn.actor.domain.world.service.MacroScheduler;
import com.holzyn.actor.domain.world.service.WorldFrameService;
import com.holzyn.actor.domain.world.service.WorldMemoryService;
import com.holzyn.actor.shared.port.world.WorldTickPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * {@link WorldTickPort} 的世界域实现（剩余次批）。
 *
 * <p><b>为什么每个挂钩单独 try/catch</b>：迁移前 {@code WorldEngine} 在每个调用点各包一层
 * try/catch（「失败隔离继续」），因为任何一个定时任务失败都不该让引擎的整轮 tick 停摆。
 * 把隔离收敛到适配器，语义完全等价，且新增挂钩不会忘记包。</p>
 *
 * <p><b>为什么事实清扫这里直连 {@code FactSweepService}</b>：{@code WorldFactPort#sweepHourly}
 * 是给<b>跨模块</b>消费方准备的同一份能力，两者指向同一个服务实现——不存在第二份清扫逻辑。
 * 端口互调（本类去调 {@code WorldFactPort}）只会让「谁拥有事实清扫」变得含糊，故此处直连。</p>
 */
public class WorldTickPortAdapter implements WorldTickPort {

    private static final Logger log = LoggerFactory.getLogger(WorldTickPortAdapter.class);

    /** 宏观调度（可空） */
    private final MacroScheduler macroScheduler;

    /** 信息扩散（可空） */
    private final InfoDiffusionService infoDiffusionService;

    /** 世界事实清扫（可空） */
    private final com.holzyn.actor.domain.world.fact.service.FactSweepService factSweepService;

    /** 世界帧生成（可空） */
    private final WorldFrameService worldFrameService;

    /** 世界记忆提炼（可空） */
    private final WorldMemoryService worldMemoryService;

    /**
     * 构造。
     *
     * @param macroScheduler 宏观调度（可空）
     *
     * @param infoDiffusionService 信息扩散（可空）
     *
     * @param factSweepService 世界事实清扫（可空）
     *
     * @param worldFrameService 世界帧生成（可空）
     *
     * @param worldMemoryService 世界记忆提炼（可空）
     */
    public WorldTickPortAdapter(MacroScheduler macroScheduler,
                                InfoDiffusionService infoDiffusionService,
                                com.holzyn.actor.domain.world.fact.service.FactSweepService factSweepService,
                                WorldFrameService worldFrameService,
                                WorldMemoryService worldMemoryService) {
        this.macroScheduler = macroScheduler;
        this.infoDiffusionService = infoDiffusionService;
        this.factSweepService = factSweepService;
        this.worldFrameService = worldFrameService;
        this.worldMemoryService = worldMemoryService;
    }

    @Override
    public void macroTickIfDue(long projectId, long gameSecond) {
        if (macroScheduler == null) {
            return;
        }
        try {
            macroScheduler.tickIfDue(projectId, gameSecond);
        } catch (Exception e) {
            log.warn("[世界心跳] 宏观调度失败（隔离继续）: project={} : {}", projectId, e.getMessage());
        }
    }

    @Override
    public void diffuseProject(long projectId, long gameSecond) {
        if (infoDiffusionService == null) {
            return;
        }
        try {
            infoDiffusionService.diffuseProject(projectId, gameSecond);
        } catch (Exception e) {
            log.warn("[世界心跳] 信息扩散失败（隔离继续）: project={} : {}", projectId, e.getMessage());
        }
    }

    @Override
    public void sweepFactsHourly(long projectId, long gameSecond) {
        if (factSweepService == null) {
            return;
        }
        try {
            factSweepService.hourly(projectId, gameSecond);
        } catch (Exception e) {
            log.warn("[世界心跳] 事实清扫失败（隔离继续）: project={} : {}", projectId, e.getMessage());
        }
    }

    @Override
    public void generateDailyFrameIfNeeded(long projectId, long gameDay, long gameSecond) {
        if (worldFrameService == null) {
            return;
        }
        try {
            worldFrameService.generateDailyFrameIfNeeded(projectId, gameDay, gameSecond);
        } catch (Exception e) {
            log.warn("[世界心跳] 世界帧生成失败（隔离继续）: project={} : {}", projectId, e.getMessage());
        }
    }

    @Override
    public void dailyDistillIfNeeded(long projectId, long gameDay, long gameSecond) {
        if (worldMemoryService == null) {
            return;
        }
        try {
            worldMemoryService.dailyDistillIfNeeded(projectId, gameDay, gameSecond);
        } catch (Exception e) {
            log.warn("[世界心跳] 世界记忆提炼失败（隔离继续）: project={} : {}", projectId, e.getMessage());
        }
    }
}

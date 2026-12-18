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

package com.holzyn.actor.domain.growth.plugin;

import com.holzyn.actor.domain.growth.attention.CognitiveAttentionService;
import com.holzyn.actor.domain.growth.evolution.PersonalityShiftService;
import com.holzyn.actor.domain.growth.infant.InfantBehaviorService;
import com.holzyn.actor.domain.growth.lod.BrainTierService;
import com.holzyn.actor.domain.growth.romance.MarriageService;
import com.holzyn.actor.domain.growth.stage.DevelopmentalStageService;
import com.holzyn.actor.shared.port.growth.GrowthLifecyclePort;
import org.springframework.beans.factory.ObjectProvider;

import java.util.List;

/**
 * 成长生命周期调度的过渡实现（随 growth 构件收口）。
 *
 * <p><b>为什么每个协作者都走 {@link ObjectProvider}</b>：这六件维护各自的开关、依赖与
 * AI 前置条件都不同，裁剪装配下经常只装其中两三件。让「缺一件就整个端口缺席」会把其余
 * 五件一起停掉——世界引擎只看见「到点了，跑维护」，缺哪件由提供方在内部跳过。</p>
 *
 * <p><b>为什么异常全吞</b>：这些都是「到点跑一遍」的维护任务，与引擎主推进没有数据依赖。
 * legacy 在引擎侧逐段 try/catch + {@code log.warn} 的既有语义就是「失败隔离继续」，
 * 端口把它收敛成一句「不抛」，调用方不再需要六段 try。</p>
 */
public class GrowthLifecyclePortAdapter implements GrowthLifecyclePort {

    /** 认知注意力（可能不存在） */
    private final ObjectProvider<CognitiveAttentionService> attentionProvider;

    /** 认知档位（可能不存在） */
    private final ObjectProvider<BrainTierService> brainTierProvider;

    /** 婴儿行为（可能不存在） */
    private final ObjectProvider<InfantBehaviorService> infantProvider;

    /** 发育阶段（可能不存在） */
    private final ObjectProvider<DevelopmentalStageService> stageProvider;

    /** 人格演化（可能不存在） */
    private final ObjectProvider<PersonalityShiftService> shiftProvider;

    /** 婚育（可能不存在） */
    private final ObjectProvider<MarriageService> marriageProvider;

    /**
     * 构造器。
     *
     * @param attentionProvider 认知注意力（可能不存在）
     *
     * @param brainTierProvider 认知档位（可能不存在）
     *
     * @param infantProvider 婴儿行为（可能不存在）
     *
     * @param stageProvider 发育阶段（可能不存在）
     *
     * @param shiftProvider 人格演化（可能不存在）
     *
     * @param marriageProvider 婚育（可能不存在）
     */
    public GrowthLifecyclePortAdapter(ObjectProvider<CognitiveAttentionService> attentionProvider,
                                      ObjectProvider<BrainTierService> brainTierProvider,
                                      ObjectProvider<InfantBehaviorService> infantProvider,
                                      ObjectProvider<DevelopmentalStageService> stageProvider,
                                      ObjectProvider<PersonalityShiftService> shiftProvider,
                                      ObjectProvider<MarriageService> marriageProvider) {
        this.attentionProvider = attentionProvider;
        this.brainTierProvider = brainTierProvider;
        this.infantProvider = infantProvider;
        this.stageProvider = stageProvider;
        this.shiftProvider = shiftProvider;
        this.marriageProvider = marriageProvider;
    }

    @Override
    public void tickAttentionAsync(long projectId, Long gameSecond) {
        CognitiveAttentionService service = attentionProvider.getIfAvailable();
        if (service == null) {
            return;
        }
        try {
            service.tickAsync(projectId, gameSecond);
        } catch (Exception e) {
            // 零阻断：注意力 tick 失败不影响引擎推进
        }
    }

    @Override
    public List<String> refreshBrainTiers(long projectId, Long gameSecond) {
        BrainTierService service = brainTierProvider.getIfAvailable();
        if (service == null) {
            return List.of();
        }
        try {
            List<String> promoted = service.refreshProject(projectId, gameSecond);
            return promoted == null ? List.of() : promoted;
        } catch (Exception e) {
            return List.of();
        }
    }

    @Override
    public void advanceInfants(long projectId, Long gameSecond) {
        InfantBehaviorService service = infantProvider.getIfAvailable();
        if (service == null) {
            return;
        }
        try {
            service.advanceInfants(projectId, gameSecond);
        } catch (Exception e) {
            // 零阻断
        }
    }

    @Override
    public void dailyStageMaintenance(long projectId, Long gameSecond) {
        DevelopmentalStageService service = stageProvider.getIfAvailable();
        if (service == null) {
            return;
        }
        try {
            service.dailyMaintenance(projectId, gameSecond);
        } catch (Exception e) {
            // 零阻断
        }
    }

    @Override
    public void cyclePersonalityShift(long projectId, Long gameSecond) {
        PersonalityShiftService service = shiftProvider.getIfAvailable();
        if (service == null) {
            return;
        }
        try {
            service.cycleCheck(projectId, gameSecond);
        } catch (Exception e) {
            // 零阻断
        }
    }

    @Override
    public void dailyMarriageCheck(long projectId, Long gameSecond) {
        MarriageService service = marriageProvider.getIfAvailable();
        if (service == null) {
            return;
        }
        try {
            service.dailyCheck(projectId, gameSecond);
        } catch (Exception e) {
            // 零阻断
        }
    }
}

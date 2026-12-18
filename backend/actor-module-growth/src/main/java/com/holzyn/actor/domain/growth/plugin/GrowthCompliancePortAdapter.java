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

import com.holzyn.actor.domain.growth.guard.GrowthGuardService;
import com.holzyn.actor.domain.growth.guard.GuardSubject;
import com.holzyn.actor.domain.growth.mask.MaskService;
import com.holzyn.actor.domain.growth.metrics.GrowthMetricsService;
import com.holzyn.actor.domain.growth.stage.GrowthGateService;
import com.holzyn.actor.domain.growth.stage.GrowthStage;
import com.holzyn.actor.domain.growth.stage.HardGateResult;
import com.holzyn.actor.shared.dto.growth.GuardVerdictView;
import com.holzyn.actor.shared.dto.growth.StageInfoView;
import com.holzyn.actor.shared.port.growth.GrowthCompliancePort;
import org.springframework.beans.factory.ObjectProvider;

import java.util.List;

/**
 * 成长合规契约的过渡实现（随 growth 构件收口）。
 *
 * <p><b>为什么护栏缺席时全部放行</b>：护栏是<b>保护网</b>，不是决策前置条件。服务没装配
 * （裁剪装配/单测）时拦不下任何东西，只能放行——这与 legacy 三处
 * {@code if (growthGuard == null) return decision/放行} 一致。反过来（缺省拦截）会让
 * 一次装配漏项变成「所有人不能说话」。</p>
 *
 * <p><b>为什么指标计数吞异常</b>：计数失败与业务无关，Micrometer 侧的问题不该把发言打断。</p>
 */
public class GrowthCompliancePortAdapter implements GrowthCompliancePort {

    /** 护栏服务（可能不存在） */
    private final ObjectProvider<GrowthGuardService> guardProvider;

    /** 指标服务（可能不存在） */
    private final ObjectProvider<GrowthMetricsService> metricsProvider;

    /** 面具服务（可能不存在） */
    private final ObjectProvider<MaskService> maskProvider;

    /** 硬门控服务（可能不存在；禁止项原文的唯一来源） */
    private final ObjectProvider<GrowthGateService> gateProvider;

    /**
     * 构造器。
     *
     * @param guardProvider 护栏服务（可能不存在）
     *
     * @param metricsProvider 指标服务（可能不存在）
     *
     * @param maskProvider 面具服务（可能不存在）
     *
     * @param gateProvider 硬门控服务（可能不存在）
     */
    public GrowthCompliancePortAdapter(ObjectProvider<GrowthGuardService> guardProvider,
                                       ObjectProvider<GrowthMetricsService> metricsProvider,
                                       ObjectProvider<MaskService> maskProvider,
                                       ObjectProvider<GrowthGateService> gateProvider) {
        this.guardProvider = guardProvider;
        this.metricsProvider = metricsProvider;
        this.maskProvider = maskProvider;
        this.gateProvider = gateProvider;
    }

    @Override
    public String dialogueBlockReason(long projectId, long characterId, String stage, String personaJson) {
        GrowthGuardService guard = guardProvider.getIfAvailable();
        if (guard == null || characterId <= 0) {
            return null;
        }
        try {
            return guard.dialogueBlockReason(projectId, new GuardSubject(characterId, stage, personaJson));
        } catch (Exception e) {
            return null;
        }
    }

    @Override
    public String dialogueViolationReason(long projectId, long characterId, String stage, String personaJson,
                                          List<String> partnerRefs, Long gameSecond, String replyText) {
        GrowthGuardService guard = guardProvider.getIfAvailable();
        if (guard == null || characterId <= 0 || replyText == null || replyText.isBlank()) {
            return null;
        }
        try {
            return guard.dialogueViolationReason(projectId,
                    new GuardSubject(characterId, stage, personaJson), partnerRefs, gameSecond, replyText);
        } catch (Exception e) {
            return null;
        }
    }

    @Override
    public GuardVerdictView validateDecision(long projectId, long characterId, String stage, String personaJson,
                                             String actionType, String actionDetail, Long gameSecond) {
        GrowthGuardService guard = guardProvider.getIfAvailable();
        if (guard == null || characterId <= 0) {
            return GuardVerdictView.PASS;
        }
        try {
            GrowthGuardService.DecisionGuardResult result = guard.validateDecision(projectId,
                    new GuardSubject(characterId, stage, personaJson), actionType, actionDetail, gameSecond);
            return result == null ? GuardVerdictView.PASS : new GuardVerdictView(result.blocked(), result.reason());
        } catch (Exception e) {
            return GuardVerdictView.PASS;
        }
    }

    @Override
    public List<String> forbiddenItems(long projectId, String npcRef) {
        GrowthGateService gateService = gateProvider.getIfAvailable();
        if (gateService == null || npcRef == null) {
            return List.of();
        }
        try {
            HardGateResult gate = gateService.gate(projectId, npcRef);
            if (gate == null || gate.forbidden() == null) {
                return List.of();
            }
            List<String> out = new java.util.ArrayList<>(gate.forbidden().size());
            for (HardGateResult.ForbiddenItem item : gate.forbidden()) {
                if (item != null && item.what() != null && !item.what().isBlank()) {
                    out.add(item.what());
                }
            }
            return out;
        } catch (Exception e) {
            return List.of();
        }
    }

    @Override
    public StageInfoView stageInfo(String stageCode) {
        GrowthStage stage = GrowthStage.of(stageCode);
        return stage == null ? null : new StageInfoView(stage.name(), stage.label(), stage.summary());
    }

    @Override
    public String maskDualSegment(long projectId, String selfRef, Long gameSecond, List<String> partnerRefs) {
        MaskService mask = maskProvider.getIfAvailable();
        if (mask == null || selfRef == null) {
            return "";
        }
        try {
            String text = mask.dualSegment(projectId, selfRef, gameSecond, partnerRefs, null);
            return text == null ? "" : text;
        } catch (Exception e) {
            return "";
        }
    }

    @Override
    public void evolveMaskOnViolation(long projectId, String npcRef, Long gameSecond, String reason) {
        MaskService mask = maskProvider.getIfAvailable();
        if (mask == null || npcRef == null) {
            return;
        }
        try {
            mask.evolveOnViolation(projectId, npcRef, gameSecond, reason);
        } catch (Exception e) {
            // 零阻断：面具演化失败不影响本轮发言
        }
    }

    @Override
    public void recordStageComplianceIntercept() {
        GrowthMetricsService metrics = metricsProvider.getIfAvailable();
        if (metrics == null) {
            return;
        }
        try {
            metrics.recordStageComplianceIntercept();
        } catch (Exception e) {
            // 指标失败与业务无关
        }
    }

    @Override
    public void recordMaskComplianceIntercept() {
        GrowthMetricsService metrics = metricsProvider.getIfAvailable();
        if (metrics == null) {
            return;
        }
        try {
            metrics.recordMaskComplianceIntercept();
        } catch (Exception e) {
            // 指标失败与业务无关
        }
    }
}

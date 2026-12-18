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

import com.holzyn.actor.domain.world.config.EnvironmentProperties;
import com.holzyn.actor.domain.world.service.EnvironmentContextService;
import com.holzyn.actor.domain.world.service.InfoPerceptionService;
import com.holzyn.actor.domain.world.service.MacroContextService;
import com.holzyn.actor.domain.world.service.MacroStateService;
import com.holzyn.actor.domain.world.service.MesoDirectiveRouter;
import com.holzyn.actor.domain.world.service.WorldOutlookService;
import com.holzyn.actor.shared.dto.world.EnvironmentThresholds;
import com.holzyn.actor.shared.view.EnvironmentContextVO;
import com.holzyn.actor.shared.port.world.WorldPerceptionPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * {@link WorldPerceptionPort} 的过渡实现。
 *
 * <p><b>为什么住在 legacy</b>：{@code InfoPerceptionService} / {@code EnvironmentContextService}
 * 仍在 legacy 的 {@code domain.world.service} 包（尚未迁出）；胶水只能暂时放这边， 清零。</p>
 *
 * <p><b>行为等价性</b>：</p>
 * <ul>
 * <li>{@link #worldDynamicsSegment} 直调同签名方法，不加工；（形态与 legacy 的
 * {@code if (infoPerceptionService != null)} + try/catch 一致，见下条）</li>
 * <li>{@link #weatherOf} 对应 {@code environmentContextService.computeContext(projectId, gameSecond)}
 * 后取 {@code getWeather()}；VO 的其余 19 个字段不跨模块。</li>
 * <li><b>异常收敛在适配器</b>：legacy 调用方（{@code NpcStateService}）在两条路径上都 try/catch
 * 降级为空串/{@code null}，且注释明确「不阻断状态驱动主流程」。把这份降级放在适配器，
 * 契约层就不必声明异常，未来新增消费方也不会因为「忘了 try/catch」而让状态驱动挂掉。</li>
 * </ul>
 *
 * <p><b>为什么两个服务都可空</b>：环境上下文服务在未配置 AI 的部署里可能缺席；信息感知服务在
 * 纯人口调度单测里可能缺席。缺席时分别返回空串 / {@code null}，与迁移前的 {@code != null} 判断一致。</p>
 *
 * <p><b>事务</b>：只读，本类不开事务（§5.4 T2）。</p>
 */
public class WorldPerceptionPortAdapter implements WorldPerceptionPort {

    private static final Logger log = LoggerFactory.getLogger(WorldPerceptionPortAdapter.class);

    /** 信息感知服务（可空） */
    private final InfoPerceptionService infoPerceptionService;

    /** 环境上下文服务（可空） */
    private final EnvironmentContextService environmentContextService;

    /** 宏观状态服务（可空：前瞻段的宏观快照摘要） */
    private final MacroStateService macroStateService;

    /** 世界走向服务（可空：前瞻段的【未来一天世界走向】） */
    private final WorldOutlookService worldOutlookService;

    /** 环境配置（可空：注入开关 + 极值阈值） */
    private final EnvironmentProperties environmentProperties;

    /** 行为多样性服务（可空：【状态涟漪】段） */
    private final com.holzyn.actor.domain.world.service.BehaviorDiversityService behaviorDiversityService;

    /** 宏观环境段服务（可空：【宏观环境】/【生计压力】段） */
    private final MacroContextService macroContextService;

    /** 中观指令路由（可空：【组织处境】段） */
    private final MesoDirectiveRouter mesoDirectiveRouter;

    /**
     * 构造适配器。
     *
     * @param infoPerceptionService 信息感知服务（可空）
     *
     * @param environmentContextService 环境上下文服务（可空）
     *
     * @param macroStateService 宏观状态服务（可空）
     *
     * @param worldOutlookService 世界走向服务（可空）
     *
     * @param environmentProperties 环境配置（可空）
     *
     * @param behaviorDiversityService 行为多样性服务（可空）
     *
     * @param macroContextService 宏观环境段服务（可空）
     *
     * @param mesoDirectiveRouter 中观指令路由（可空）
     */
    public WorldPerceptionPortAdapter(InfoPerceptionService infoPerceptionService,
                                      EnvironmentContextService environmentContextService,
                                      MacroStateService macroStateService,
                                      WorldOutlookService worldOutlookService,
                                      EnvironmentProperties environmentProperties,
                                      com.holzyn.actor.domain.world.service.BehaviorDiversityService behaviorDiversityService,
                                      MacroContextService macroContextService,
                                      MesoDirectiveRouter mesoDirectiveRouter) {
        this.infoPerceptionService = infoPerceptionService;
        this.environmentContextService = environmentContextService;
        this.macroStateService = macroStateService;
        this.worldOutlookService = worldOutlookService;
        this.environmentProperties = environmentProperties;
        this.behaviorDiversityService = behaviorDiversityService;
        this.macroContextService = macroContextService;
        this.mesoDirectiveRouter = mesoDirectiveRouter;
    }

    @Override
    public String worldDynamicsSegment(long projectId, String characterRef, Long gameSecond) {
        if (infoPerceptionService == null || characterRef == null) {
            return "";
        }
        try {
            return infoPerceptionService.worldDynamicsSegment(projectId, characterRef, gameSecond);
        } catch (Exception e) {
            log.warn("[世界感知] 【世界动态】段渲染失败（降级空串）: ref={} : {}", characterRef, e.getMessage());
            return "";
        }
    }

    @Override
    public String weatherOf(long projectId, Long gameSecond) {
        if (environmentContextService == null) {
            return null;
        }
        try {
            EnvironmentContextVO vo = environmentContextService.computeContext(projectId, gameSecond);
            return vo == null ? null : vo.getWeather();
        } catch (Exception e) {
            log.debug("[世界感知] 环境上下文计算失败（按未知天气）: project={} : {}", projectId, e.getMessage());
            return null;
        }
    }

    @Override
    public String behaviorRipple(long projectId, String characterRef, Long gameSecond) {
        if (behaviorDiversityService == null || characterRef == null) {
            return "";
        }
        try {
            String ripple = behaviorDiversityService.inject(projectId, characterRef, gameSecond, null);
            return ripple == null ? "" : ripple;
        } catch (Exception e) {
            log.debug("[世界感知] 【状态涟漪】段渲染失败（降级空串）: ref={} : {}", characterRef, e.getMessage());
            return "";
        }
    }

    @Override
    public EnvironmentContextVO environmentContext(long projectId, Long gameSecond) {
        if (environmentContextService == null) {
            return null;
        }
        try {
            return environmentContextService.computeContext(projectId, gameSecond);
        } catch (Exception e) {
            log.debug("[世界感知] 环境上下文计算失败（省略环境段）: project={} : {}", projectId, e.getMessage());
            return null;
        }
    }

    @Override
    public String environmentInjectionSegment(long projectId, Long gameSecond, int maxChars) {
        if (environmentContextService == null) {
            return "";
        }
        try {
            String text = environmentContextService.injectionSegment(projectId, gameSecond, maxChars);
            return text == null ? "" : text;
        } catch (Exception e) {
            log.debug("[世界感知] 环境段渲染失败（降级空串）: project={} : {}", projectId, e.getMessage());
            return "";
        }
    }

    @Override
    public String macroSummary(long projectId, String scope) {
        if (macroStateService == null) {
            return null;
        }
        try {
            var state = macroStateService.stateOf(projectId);
            if (state == null) {
                return null;
            }
            return macroStateService.buildSummary(state, scope == null ? "daily" : scope);
        } catch (Exception e) {
            log.debug("[世界感知] 宏观快照摘要失败（省略宏观段）: project={} : {}", projectId, e.getMessage());
            return null;
        }
    }

    @Override
    public String outlookSegment(long projectId) {
        if (worldOutlookService == null) {
            return null;
        }
        try {
            return worldOutlookService.outlookSegment(projectId);
        } catch (Exception e) {
            log.debug("[世界感知] 世界走向段失败（省略）: project={} : {}", projectId, e.getMessage());
            return null;
        }
    }

    @Override
    public String outlookTrendSummary(long projectId) {
        if (worldOutlookService == null) {
            return null;
        }
        try {
            return worldOutlookService.trendSummary(projectId);
        } catch (Exception e) {
            log.debug("[世界感知] 趋势摘要失败（省略）: project={} : {}", projectId, e.getMessage());
            return null;
        }
    }

    @Override
    public boolean environmentInjectionEnabled() {        return environmentProperties == null || environmentProperties.isInjectDecision();
    }

    @Override
    public EnvironmentThresholds environmentThresholds() {
        if (environmentProperties == null) {
            return null;
        }
        return new EnvironmentThresholds(environmentProperties.getStormTravelFeelslike(),
                environmentProperties.getDeepNightHour(),
                environmentProperties.getDeepNightFatigueEnergy(),
                environmentProperties.getExtremeColdC());
    }

    @Override
    public String macroDynamicsSegment(long projectId) {
        if (macroContextService == null) {
            return "";
        }
        try {
            String text = macroContextService.macroDynamicsSegment(projectId);
            return text == null ? "" : text;
        } catch (Exception e) {
            log.warn("[世界感知] 【宏观环境】段渲染失败（降级空串）: project={} : {}", projectId, e.getMessage());
            return "";
        }
    }

    @Override
    public String livelihoodSegment(long projectId) {
        if (macroContextService == null) {
            return "";
        }
        try {
            String text = macroContextService.livelihoodSegment(projectId);
            return text == null ? "" : text;
        } catch (Exception e) {
            log.warn("[世界感知] 【生计压力】段渲染失败（降级空串）: project={} : {}", projectId, e.getMessage());
            return "";
        }
    }

    @Override
    public String mesoPerceptionSegment(long projectId, String characterRef, Long gameSecond) {
        if (mesoDirectiveRouter == null || characterRef == null) {
            return "";
        }
        try {
            String text = mesoDirectiveRouter.composePerceptionSegment(projectId, characterRef, gameSecond);
            return text == null ? "" : text;
        } catch (Exception e) {
            log.warn("[世界感知] 【组织处境】段渲染失败（降级空串）: ref={} : {}", characterRef, e.getMessage());
            return "";
        }
    }
}

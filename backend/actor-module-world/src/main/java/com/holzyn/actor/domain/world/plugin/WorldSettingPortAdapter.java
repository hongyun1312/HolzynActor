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

import com.holzyn.actor.domain.world.service.MacroStateService;
import com.holzyn.actor.domain.world.service.WorldCommonKnowledgeService;
import com.holzyn.actor.domain.world.service.WorldToneService;
import com.holzyn.actor.shared.port.WorldSettingPort;
import com.holzyn.actor.shared.view.WorldTone;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * {@link WorldSettingPort} 的世界域实现（剩余次批）。
 *
 * <p><b>为什么 {@code worldTone} 缺席时回退 {@code STANDARD} 而不是抛异常</b>：程度档位只影响
 * 「宏观层跑不跑 / 常识库要不要生成」这类<b>可选步骤</b>。初始化编排在档位读不到时应当按
 * 标准档继续建世界（与迁移前 {@code worldToneService == null} 时跳过相关步骤的净效果一致：
 * 跳过的是「按档位裁剪」，不是「建世界」本身）。</p>
 *
 * <p><b>为什么 {@code macroTemplateName} 缺席时回空串</b>：它只用于初始化进度文案
 * （「已建立宏观模板（<name>）」），空串让文案降级为不带括号的形式，不阻断步骤推进。</p>
 */
public class WorldSettingPortAdapter implements WorldSettingPort {

    private static final Logger log = LoggerFactory.getLogger(WorldSettingPortAdapter.class);

    /** 世界程度服务（可空） */
    private final WorldToneService worldToneService;

    /** 宏观状态服务（可空） */
    private final MacroStateService macroStateService;

    /** 世界常识库服务（可空） */
    private final WorldCommonKnowledgeService commonKnowledgeService;

    /**
     * 构造。
     *
     * @param worldToneService 世界程度服务（可空）
     *
     * @param macroStateService 宏观状态服务（可空）
     *
     * @param commonKnowledgeService 世界常识库服务（可空）
     */
    public WorldSettingPortAdapter(WorldToneService worldToneService,
                                   MacroStateService macroStateService,
                                   WorldCommonKnowledgeService commonKnowledgeService) {
        this.worldToneService = worldToneService;
        this.macroStateService = macroStateService;
        this.commonKnowledgeService = commonKnowledgeService;
    }

    @Override
    public WorldTone worldTone(long projectId) {
        if (worldToneService == null) {
            return WorldTone.STANDARD;
        }
        try {
            WorldTone tone = worldToneService.tone(projectId);
            return tone == null ? WorldTone.STANDARD : tone;
        } catch (Exception e) {
            log.debug("[世界设定] 程度档位读取失败（按标准档）: project={} : {}", projectId, e.getMessage());
            return WorldTone.STANDARD;
        }
    }

    @Override
    public String toneBoundary(long projectId) {
        if (worldToneService == null) {
            return "";
        }
        try {
            String boundary = worldToneService.boundary(projectId);
            return boundary == null ? "" : boundary;
        } catch (Exception e) {
            log.debug("[世界设定] 程度边界读取失败（降级空串）: project={} : {}", projectId, e.getMessage());
            return "";
        }
    }

    @Override
    public void invalidateWorldTone(long projectId) {        if (worldToneService == null) {
            return;
        }
        worldToneService.invalidate(projectId);
    }

    @Override
    public boolean macroTemplateSkipped(long projectId) {
        return worldTone(projectId).skipsMacroTemplate();
    }

    @Override
    public String macroTemplateName(long projectId) {
        if (macroStateService == null) {
            return "";
        }
        try {
            var template = macroStateService.templateOf(projectId);
            return template == null || template.name() == null ? "" : template.name();
        } catch (Exception e) {
            log.debug("[世界设定] 宏观模板名读取失败（降级空串）: project={} : {}", projectId, e.getMessage());
            return "";
        }
    }

    @Override
    public void ensureMacroState(long projectId) {
        if (macroStateService == null) {
            return;
        }
        macroStateService.stateOf(projectId);
    }

    @Override
    public void generateCommonKnowledge(long userId, long projectId) {
        if (commonKnowledgeService == null) {
            return;
        }
        commonKnowledgeService.generate(userId, projectId);
    }
}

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
import com.holzyn.actor.domain.world.service.WorldModeService;
import com.holzyn.actor.shared.port.world.WorldSettingPort;
import com.holzyn.actor.shared.view.WorldMode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * {@link WorldSettingPort} 的世界域实现（剩余次批）。
 *
 * <p><b>为什么 {@code worldMode} 缺席时回退 {@code NORMAL} 而不是抛异常</b>：世界模式只影响
 * 「宏观层跑不跑 / 常识库要不要生成」这类<b>可选步骤</b>。初始化编排在模式读不到时应当按
 * 正常模式继续建世界（与迁移前服务缺席时跳过相关步骤的净效果一致：跳过的是「按模式裁剪」，
 * 不是「建世界」本身）。</p>
 *
 * <p><b>为什么 {@code macroTemplateName} 缺席时回空串</b>：它只用于初始化进度文案
 * （「已建立宏观模板（<name>）」），空串让文案降级为不带括号的形式，不阻断步骤推进。</p>
 */
public class WorldSettingPortAdapter implements WorldSettingPort {

    private static final Logger log = LoggerFactory.getLogger(WorldSettingPortAdapter.class);

    /** 世界模式服务（可空） */
    private final WorldModeService worldModeService;

    /** 宏观状态服务（可空） */
    private final MacroStateService macroStateService;

    /** 世界常识库服务（可空） */
    private final WorldCommonKnowledgeService commonKnowledgeService;

    /**
     * 构造。
     *
     * @param worldModeService 世界模式服务（可空）
     *
     * @param macroStateService 宏观状态服务（可空）
     *
     * @param commonKnowledgeService 世界常识库服务（可空）
     */
    public WorldSettingPortAdapter(WorldModeService worldModeService,
                                   MacroStateService macroStateService,
                                   WorldCommonKnowledgeService commonKnowledgeService) {
        this.worldModeService = worldModeService;
        this.macroStateService = macroStateService;
        this.commonKnowledgeService = commonKnowledgeService;
    }

    @Override
    public WorldMode worldMode(long projectId) {
        if (worldModeService == null) {
            return WorldMode.NORMAL;
        }
        try {
            WorldMode mode = worldModeService.mode(projectId);
            return mode == null ? WorldMode.NORMAL : mode;
        } catch (Exception e) {
            log.debug("[世界设定] 世界模式读取失败（按正常模式）: project={} : {}", projectId, e.getMessage());
            return WorldMode.NORMAL;
        }
    }

    @Override
    public com.holzyn.actor.shared.view.ContentLanguage contentLanguage(long projectId) {
        if (worldModeService == null) {
            return com.holzyn.actor.shared.view.ContentLanguage.DEFAULT;
        }
        try {
            var language = worldModeService.contentLanguage(projectId);
            return language == null ? com.holzyn.actor.shared.view.ContentLanguage.DEFAULT : language;
        } catch (Exception e) {
            log.debug("[世界设定] 输出语言读取失败（按默认语言）: project={} : {}", projectId, e.getMessage());
            return com.holzyn.actor.shared.view.ContentLanguage.DEFAULT;
        }
    }

    @Override
    public String modeBoundary(long projectId) {        if (worldModeService == null) {
            return "";
        }
        try {
            String boundary = worldModeService.boundary(projectId);
            return boundary == null ? "" : boundary;
        } catch (Exception e) {
            log.debug("[世界设定] 模式边界读取失败（降级空串）: project={} : {}", projectId, e.getMessage());
            return "";
        }
    }

    @Override
    public void invalidateWorldMode(long projectId) {
        if (worldModeService == null) {
            return;
        }
        worldModeService.invalidate(projectId);
    }

    @Override
    public boolean macroTemplateSkipped(long projectId) {
        return worldMode(projectId).skipsMacroTemplate();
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

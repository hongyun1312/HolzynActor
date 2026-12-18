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

package com.holzyn.actor.domain.platform.plugin;

import com.holzyn.actor.domain.settings.service.PromptService;
import com.holzyn.actor.shared.port.platform.PromptScenePort;

/**
 * {@link PromptScenePort} 的过渡实现：六个场景的组装 1:1 转发到 legacy 的 {@code PromptService}。
 *
 * <p><b>为什么只是转发</b>：段落顺序、占位符名、兜底文案都在 {@code PromptService} 里，迁出一个方法就抄一遍
 * 正文等于造第二份提示词工程。 把 {@code PromptService} 搬进 platform 构件后，本类由该服务直接实现。</p>
 */
public class PromptSceneAdapter implements PromptScenePort {

    private final PromptService promptService;

    /**
     * 构造。
     *
     * @param promptService 场景提示词组装服务
     */
    public PromptSceneAdapter(PromptService promptService) {
        this.promptService = promptService;
    }

    @Override
    public String actionGen(Long userId, Long projectId, String personaSummary, String situation, String tomSection,
                            String proactiveMemory, String strategyPreference, String worldOutlook) {
        return promptService.buildActionGenPrompt(userId, projectId, personaSummary, situation, tomSection,
                proactiveMemory, strategyPreference, worldOutlook);
    }

    @Override
    public String groupOrchestrator(Long userId, Long projectId, String membersSummary, String context,
                                    String background) {
        return promptService.buildGroupOrchestratorPrompt(userId, projectId, membersSummary, context, background);
    }

    @Override
    public String interruptResume(Long userId, Long projectId, String characterInfo, String stimulus,
                                  String interruptedTask, String currentState, String tomSection) {
        return promptService.buildInterruptResumePrompt(userId, projectId, characterInfo, stimulus,
                interruptedTask, currentState, tomSection);
    }

    @Override
    public String interruptProbe(Long userId, Long projectId, String characterInfo, String currentActivity,
                                 String stimulus) {
        return promptService.buildInterruptProbePrompt(userId, projectId, characterInfo, currentActivity, stimulus);
    }

    @Override
    public String worldEvent(Long userId, Long projectId, String worldSetting, String context) {
        return promptService.buildWorldEventPrompt(userId, projectId, worldSetting, context);
    }

    @Override
    public String worldEventPolish(Long userId, Long projectId, String worldSetting, String draft, String context,
                                   String atmosphere) {
        return promptService.buildWorldEventPolishPrompt(userId, projectId, worldSetting, draft, context, atmosphere);
    }
}

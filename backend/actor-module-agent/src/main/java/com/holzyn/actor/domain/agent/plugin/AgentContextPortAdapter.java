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

package com.holzyn.actor.domain.agent.plugin;

import com.holzyn.actor.domain.agent.context.AiContextInjector;
import com.holzyn.actor.shared.util.PromptSegments;
import com.holzyn.actor.domain.agent.runtime.TomInference;
import com.holzyn.actor.shared.port.agent.AgentContextPort;
import org.springframework.beans.factory.ObjectProvider;

/**
 * {@link AgentContextPort} 的过渡实现（第三批）。
 *
 * <p><b>为什么服务走 {@link ObjectProvider}</b>：{@code AiContextInjector} 读世界索引、
 * 角色与近期事件，本身挂在 agent 的上下文装配链上；世界侧的 AI 服务（环境/宏观/编年史）
 * 又在它下游被调用。构造注入会在装配阶段把两边的图连成一圈，provider 只在自己被调用时取值。</p>
 *
 * <p><b>为什么空实现返回空串</b>：注入器缺失（裁剪装配/单测）时提示词前缀应当为空，
 * 而不是让整段 AI 调用失败——前缀只是增强，不是必需。</p>
 */
public class AgentContextPortAdapter implements AgentContextPort {

    private final ObjectProvider<AiContextInjector> injectorProvider;

    public AgentContextPortAdapter(ObjectProvider<AiContextInjector> injectorProvider) {
        this.injectorProvider = injectorProvider;
    }

    @Override
    public String worldContextPrefix(Long projectId, String characterRef) {
        AiContextInjector injector = injectorProvider.getIfAvailable();
        if (injector == null) {
            return "";
        }
        String prefix = injector.worldContextPrefix(projectId, characterRef);
        return prefix == null ? "" : prefix;
    }

    @Override
    public String decisionStatePrefix(Long projectId, String characterRef, Long gameSecond) {
        AiContextInjector injector = injectorProvider.getIfAvailable();
        if (injector == null) {
            return "";
        }
        String prefix = injector.decisionStatePrefix(projectId, characterRef, gameSecond);
        return prefix == null ? "" : prefix;
    }

    @Override
    public String compose(Long projectId, String characterRef) {
        AiContextInjector injector = injectorProvider.getIfAvailable();
        if (injector == null) {
            return "";
        }
        // 注入器的 compose 段对 null 返回 null（无世界索引时），这里统一收成空串
        String text = injector.compose(projectId, characterRef);
        return text == null ? "" : text;
    }

    @Override
    public String worldBrief(Long projectId) {
        AiContextInjector injector = injectorProvider.getIfAvailable();
        if (injector == null) {
            return "";
        }
        String text = injector.worldBrief(projectId);
        return text == null ? "" : text;
    }

    @Override
    public String tomSegment(String personaJson) {
        String text = TomInference.segmentOf(personaJson);
        return text == null ? "" : text;
    }

    @Override
    public String dedupeSegments(String assembled) {
        String text = PromptSegments.dedupe(assembled);
        return text == null ? "" : text;
    }

    @Override
    public String memoryChainContext(Long projectId, String characterRef, Long gameSecond) {
        AiContextInjector injector = injectorProvider.getIfAvailable();
        if (injector == null) {
            return "";
        }
        // 无项目/角色时注入器返回 null（记忆链是角色级段，缺主体就没有链）
        String text = injector.memoryChainContext(projectId, characterRef, gameSecond);
        return text == null ? "" : text;
    }

    @Override
    public String characterCard(Long projectId, String characterRef) {
        AiContextInjector injector = injectorProvider.getIfAvailable();
        if (injector == null) {
            return "";
        }
        String text = injector.characterCard(projectId, characterRef);
        return text == null ? "" : text;
    }

    @Override
    public String worldDynamicsLine(Long projectId) {
        AiContextInjector injector = injectorProvider.getIfAvailable();
        if (injector == null) {
            return "";
        }
        String text = injector.worldDynamicsLine(projectId);
        return text == null ? "" : text;
    }

    @Override
    public String dialogueGuardRail(String name) {
        String text = AiContextInjector.dialogueGuardRail(name);
        return text == null ? "" : text;
    }

    /**
     * 判定输入串：委托注入器的 {@code decisionInput}；注入器缺席时原样返回题干。
     *
     * <p><b>为什么缺席时返回 {@code stateText} 而不是空串</b>：判定层拿到的这段文本就是题干，
     * 返回空串会让模型收到一道没有题目的题——失败方式比「少一段世界观」严重得多。</p>
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用
     *
     * @param stateText 情境文本
     *
     * @return 判定输入串
     */
    @Override
    public String decisionInput(Long projectId, String characterRef, String stateText) {
        AiContextInjector injector = injectorProvider.getIfAvailable();
        if (injector == null) {
            return stateText == null ? "" : stateText;
        }
        String text = injector.decisionInput(projectId, characterRef, stateText);
        return text == null ? (stateText == null ? "" : stateText) : text;
    }

    /**
     * 紧凑判定输入串：委托注入器的 {@code decisionInputCompact}；缺席时同 {@link #decisionInput}。
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用
     *
     * @param stateText 情境文本
     *
     * @return 紧凑判定输入串
     */
    @Override
    public String decisionInputCompact(Long projectId, String characterRef, String stateText) {
        AiContextInjector injector = injectorProvider.getIfAvailable();
        if (injector == null) {
            return stateText == null ? "" : stateText;
        }
        String text = injector.decisionInputCompact(projectId, characterRef, stateText);
        return text == null ? (stateText == null ? "" : stateText) : text;
    }

    /**
     * 是否启用紧凑判定输入：注入器缺席时按「关」处理（保守走完整输入）。
     *
     * @return true=走紧凑版
     */
    @Override
    public boolean decisionCompactEnabled() {
        AiContextInjector injector = injectorProvider.getIfAvailable();
        return injector != null && injector.decisionCompactEnabled();
    }
}

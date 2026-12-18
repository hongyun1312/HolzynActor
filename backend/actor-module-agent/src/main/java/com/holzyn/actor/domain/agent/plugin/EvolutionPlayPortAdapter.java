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

import com.holzyn.actor.domain.agent.roleplay.service.RoleplayService;
import com.holzyn.actor.shared.port.world.EvolutionPlayPort;
import com.holzyn.actor.shared.port.world.EvolutionStream;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Map;

/**
 * {@link EvolutionPlayPort} 的过渡实现：世界演化播放循环 → 角色扮演组件。
 *
 * <p><b>为什么不在这里把编排结果转成 record</b>：编排输出是 AI 直出的结构
 * （{@code messages/sceneEvent/joins/leaves/shouldFinish/...}），形状由提示词与模型共同决定，
 * 且调用方（播放循环）当下就是按字段取值在用。转成 record 等于给一份还会变的输出定签名；
 * 序列化一次让「字段什么时候出现」继续由生产方与消费方各自解释。见
 * {@link EvolutionPlayPort} 的类注释。</p>
 *
 * <p><b>为什么空结果返回空串而不是 {@code "null"}</b>：调用方据此区分「没有可用输出」与
 * 「输出是一个 JSON null」——前者要停止播放循环，后者是模型错误，两者处理不同。</p>
 */
public class EvolutionPlayPortAdapter implements EvolutionPlayPort {

    private final RoleplayService roleplayService;

    private final ObjectMapper objectMapper;

    /**
     * 构造。
     *
     * @param roleplayService 角色扮演组件（AI 编排实现）
     *
     * @param objectMapper JSON 映射器
     */
    public EvolutionPlayPortAdapter(RoleplayService roleplayService, ObjectMapper objectMapper) {
        this.roleplayService = roleplayService;
        this.objectMapper = objectMapper;
    }

    @Override
    public String selectCast(long userId, long projectId, Long requestedSceneId, String requestedBackground,
                             List<Long> requestedCharacterIds, String worldFrameSummary) {
        return toJson(roleplayService.selectEvolutionCast(userId, projectId, requestedSceneId,
                requestedBackground, requestedCharacterIds, worldFrameSummary));
    }

    @Override
    public String orchestrate(long userId, long projectId, long evolutionId, Long sceneId, String background,
                              List<Long> activeCharacterIds, String worldFrameSummary) {
        return toJson(roleplayService.orchestrateEvolution(userId, projectId, evolutionId, sceneId,
                background, activeCharacterIds, worldFrameSummary));
    }

    @Override
    public String scheduleBeat(long userId, long projectId, long evolutionId, Long sceneId, String background,
                               List<Long> activeCharacterIds, int turnCount, String worldFrameSummary) {
        return toJson(roleplayService.scheduleEvolutionBeat(userId, projectId, evolutionId, sceneId,
                background, activeCharacterIds, turnCount, worldFrameSummary));
    }

    @Override
    public boolean generateBeat(EvolutionStream stream, long evolutionId, long projectId, Long sceneId,
                                String background, long characterId, long userId, String beatType,
                                String scheduleReason, String worldFrameSummary) {
        return roleplayService.generateEvolutionBeat(stream, evolutionId, projectId, sceneId, background,
                characterId, userId, beatType, scheduleReason, worldFrameSummary);
    }

    /** 编排结果 → JSON 文本（{@code null} 归一成空串，见类注释）。 */
    private String toJson(Map<String, Object> result) {
        if (result == null) {
            return "";
        }
        return objectMapper.writeValueAsString(result);
    }
}

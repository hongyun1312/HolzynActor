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

package com.holzyn.actor.shared.port.world;


import java.util.List;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 世界演化的 AI 编排契约（播放循环不再直连角色扮演服务）。
 *
 * <p><b>为什么四个方法都返回 JSON 文本</b>：编排结果是<b>AI 直出的结构</b>
 * （{@code messages/sceneEvent/joins/leaves/shouldFinish/...}），其形状由提示词与模型共同决定，
 * 且调用方（播放循环）当下就是按「取字段」在用。把它固化成 record，等于给一份<b>还会变</b>
 * 的输出签名；而 {@code Map} 在契约层被禁。JSON 文本是此刻唯一诚实且不新增第二份真值的形状，
 * 与 {@link WorldAdvancePort} 同一取舍。</p>
 *
 * <p><b>为什么 {@link EvolutionStream} 从参数里来而不是返回值里带</b>：流式生成是「一边生成
 * 一边推送」，返回一个可迭代物会把「push 时机」交给调用方，AI 层就失去了破连接即停的能力
 * （见 {@link EvolutionStream#alive()}）。</p>
 *
 * <p><b>为什么世界帧摘要作为字符串传入</b>：它是<b>给模型的自然语言上下文</b>，不是数据契约；
 * 提供方只把它拼进提示词，不应理解帧结构。</p>
 */
@FrozenApi(since = "1.2.0", owner = "agent", status = FrozenApi.Status.DRAFT,
        note = "第 141 次：WorldEvolutionMechanismService 不再直连 RoleplayService")
public interface EvolutionPlayPort {

    /**
     * AI 选角：选场景/背景/参与角色。
     *
     * @param userId                  归属用户 ID
     *
     * @param projectId               项目 ID
     *
     * @param requestedSceneId        用户指定场景（可空）
     *
     * @param requestedBackground     用户指定背景（可空）
     *
     * @param requestedCharacterIds   用户指定角色（可空）
     *
     * @param worldFrameSummary       当前世界帧「今日世界状态」摘要（可空）
     *
     * @return 选角结果 JSON（{@code sceneId/background/characterIds/reason}）；无 AI 输出返回空串
     */
    String selectCast(long userId, long projectId, Long requestedSceneId, String requestedBackground,
                      List<Long> requestedCharacterIds, String worldFrameSummary);

    /**
     * AI 编排一轮：角色言行 + 加入/退场 + 收尾判定。
     *
     * @param userId            归属用户 ID
     *
     * @param projectId         项目 ID
     *
     * @param evolutionId       演化会话 ID
     *
     * @param sceneId           场景 ID（可空）
     *
     * @param background        场景背景（可空）
     *
     * @param activeCharacterIds 在场角色 ID
     *
     * @param worldFrameSummary 世界帧摘要（可空）
     *
     * @return 编排计划 JSON（{@code messages/sceneEvent/joins/leaves/shouldFinish/finishReason/summary}）；
     *         无有效输出返回空串
     */
    String orchestrate(long userId, long projectId, long evolutionId, Long sceneId, String background,
                       List<Long> activeCharacterIds, String worldFrameSummary);

    /**
     * 逐拍调度：选本拍发言/行动的角色，并给出场景变化与加入退场建议。
     *
     * @param userId             归属用户 ID
     *
     * @param projectId          项目 ID
     *
     * @param evolutionId        演化会话 ID
     *
     * @param sceneId            场景 ID（可空）
     *
     * @param background         场景背景（可空）
     *
     * @param activeCharacterIds 在场角色 ID
     *
     * @param turnCount          已推进节拍数
     *
     * @param worldFrameSummary  世界帧摘要（可空）
     *
     * @return 调度结果 JSON（{@code characterId/beatType/reason/sceneEvent/joins/leaves}）；无有效输出返回空串
     */
    String scheduleBeat(long userId, long projectId, long evolutionId, Long sceneId, String background,
                        List<Long> activeCharacterIds, int turnCount, String worldFrameSummary);

    /**
     * 生成一拍的流式内容（角色发言/行动），边生成边推送到 {@code stream}。
     *
     * @param stream            流式出口（非空；{@link EvolutionStream#alive()} 为 false 时须尽快停止）
     *
     * @param evolutionId       演化会话 ID
     *
     * @param projectId         项目 ID
     *
     * @param sceneId           场景 ID（可空）
     *
     * @param background        场景背景（可空）
     *
     * @param characterId       本拍角色 ID
     *
     * @param userId            归属用户 ID
     *
     * @param beatType          {@code text} / {@code action}
     *
     * @param scheduleReason    调度给出的理由（可空）
     *
     * @param worldFrameSummary 世界帧摘要（可空）
     *
     * @return true=本拍已完整生成并落库；false=连接断开/生成失败（调用方应停止播放循环）
     */
    boolean generateBeat(EvolutionStream stream, long evolutionId, long projectId, Long sceneId,
                         String background, long characterId, long userId, String beatType,
                         String scheduleReason, String worldFrameSummary);
}

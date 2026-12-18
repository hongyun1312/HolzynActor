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

package com.holzyn.actor.shared.port.growth;

import com.holzyn.actor.shared.dto.growth.GuardVerdictView;
import com.holzyn.actor.shared.dto.growth.StageInfoView;

import java.util.List;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 成长合规契约（P122）：阶段/空间/知识边界三条护栏 + 面具读面 + 拦截计数。
 *
 * <p><b>它是什么</b>：护栏问两个方向的问题——「这句话能不能说」（对话前置）与
 * 「这个决策能不能做」（决策后置），拦下来时给一句原因用于日志/程序化回应；放行时要记一笔
 * 「拦截了几次」的指标。同一簇里还有面具的双段渲染（{@code 【内心】/【表达】}）与越界后的面具演化——
 * 它们与护栏共享同一份「硬门控禁止项」，拆成两组端口会让这份禁止项被读两遍、口径分两处。</p>
 *
 * <p><b>为什么护栏返回原因而不是布尔</b>：拦下来时调用方要么落程序化兜底文本、要么写 trace；
 * 只给布尔，日志里就只剩「被拦了」而没有「为什么被拦」，线上无法区分「婴儿不会说话」与
 * 「这个决定超出阶段能力」。</p>
 *
 * <p><b>零阻断</b>：全部方法不抛异常。护栏是保护网，它自己挂了必须放行（fail-open），
 * 这条口径与 legacy 三个调用点一致。</p>
 */
@FrozenApi(since = "1.2.0", owner = "growth", status = FrozenApi.Status.DRAFT,
        note = "P122；B8 收尾替代 GrowthGuardService / GrowthMetricsService / MaskService 的直接持有")
public interface GrowthCompliancePort {

    /**
     * 对话前置硬阻断原因（如 INFANT 无语言输出能力）。
     *
     * @param projectId 项目 ID
     *
     * @param characterId 角色 ID
     *
     * @param stage 阶段码（可空）
     *
     * @param personaJson 档案 JSON（可空；护栏要读年龄/机能）
     *
     * @return 拦截原因；{@code null}=放行
     */
    String dialogueBlockReason(long projectId, long characterId, String stage, String personaJson);

    /**
     * 对话后置越界原因（说出来的话与硬门控禁止项冲突）。
     *
     * @param projectId 项目 ID
     *
     * @param characterId 角色 ID
     *
     * @param stage 阶段码（可空）
     *
     * @param personaJson 档案 JSON（可空）
     *
     * @param partnerRefs 对话伙伴引用（可空）
     *
     * @param gameSecond 当前游戏秒（可空）
     *
     * @param replyText 待校验的回复文本
     *
     * @return 越界原因；{@code null}=放行
     */
    String dialogueViolationReason(long projectId, long characterId, String stage, String personaJson,
                                   List<String> partnerRefs, Long gameSecond, String replyText);

    /**
     * 决策后置护栏（阶段能力 / 空间一致性 / 知识边界）。
     *
     * @param projectId 项目 ID
     *
     * @param characterId 角色 ID
     *
     * @param stage 阶段码（可空）
     *
     * @param personaJson 档案 JSON（可空）
     *
     * @param actionType 行动类型（{@code move_to}/{@code start_action}…；可空）
     *
     * @param actionDetail 行动描述（可空）
     *
     * @param gameSecond 当前游戏秒（可空）
     *
     * @return 裁决（永不 {@code null}；拦截时有原因）
     */
    GuardVerdictView validateDecision(long projectId, long characterId, String stage, String personaJson,
                                      String actionType, String actionDetail, Long gameSecond);

    /**
     * 硬门控禁止项原文清单（AI 润色文本的越界预检用；调用方自行分段匹配）。
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 角色引用（{@code npc:{id}}）
     *
     * @return 禁止项原文（无门控/失败返回空列表，永不 {@code null}）
     */
    List<String> forbiddenItems(long projectId, String npcRef);

    /**
     * 阶段信息（中文名 + 一句话特征；未知码返回 {@code null}）。
     *
     * @param stageCode 阶段码（可空）
     *
     * @return 阶段信息；未知码/空码返回 {@code null}
     */
    StageInfoView stageInfo(String stageCode);

    /**
     * 面具双段渲染（{@code 【内心与表达】}：真实 PAD 与表达 PAD 分离可见 + 当前面具的
     * 情境/抑制/允许/禁止）。
     *
     * @param projectId 项目 ID
     *
     * @param selfRef 角色引用（{@code npc:{id}}）
     *
     * @param gameSecond 当前游戏秒（可空）
     *
     * @param partnerRefs 在场伙伴引用（可空）
     *
     * @return 段文本（无面具/失败返回空串，永不 {@code null}）
     */
    String maskDualSegment(long projectId, String selfRef, Long gameSecond, List<String> partnerRefs);

    /**
     * 越界后面具演化（违规一次 → 相关面具强度上调/固化）。
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 角色引用（{@code npc:{id}}）
     *
     * @param gameSecond 当前游戏秒（可空）
     *
     * @param reason 触发原因（可空）
     */
    void evolveMaskOnViolation(long projectId, String npcRef, Long gameSecond, String reason);

    /** 阶段合规拦截计数 +1（指标面）。 */
    void recordStageComplianceIntercept();

    /** 面具合规拦截计数 +1（指标面）。 */
    void recordMaskComplianceIntercept();
}

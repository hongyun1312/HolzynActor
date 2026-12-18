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

package com.holzyn.actor.shared.port.decision;

import com.holzyn.actor.shared.dto.decision.BooleanVerdictView;
import com.holzyn.actor.shared.dto.decision.ChoiceVerdictView;
import com.holzyn.actor.shared.dto.decision.DecisionChoiceView;
import com.holzyn.actor.shared.dto.decision.DecisionOptionView;
import com.holzyn.actor.shared.dto.decision.DecisionSubjectView;
import com.holzyn.actor.shared.dto.decision.DecisionWeightView;
import com.holzyn.actor.shared.dto.decision.PersonaShiftVerdictView;
import com.holzyn.actor.shared.dto.decision.RelationDeltaVerdictView;
import com.holzyn.actor.shared.dto.decision.ScoreVerdictView;
import com.holzyn.actor.shared.dto.decision.SocialWillingnessQuery;
import com.holzyn.actor.shared.dto.decision.SocialWillingnessView;
import com.holzyn.actor.shared.dto.decision.SpaceSemanticVerdictView;
import com.holzyn.actor.shared.dto.decision.SubjectBooleanVerdictView;
import com.holzyn.actor.shared.dto.decision.SubjectChoiceVerdictView;
import com.holzyn.actor.shared.dto.decision.SubjectScoreVerdictView;

import java.util.List;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 判定层 choice 契约（P102）。
 *
 * <p><b>它是什么</b>：本地判定模型（0.6B 档）的「单选题」入口——给一组候选项与一段情境，
 * 让模型选出最自然的一项，并告诉你「这次结论采不采纳」。npc 的人群行动与空间候选两条路径
 * 都要用它。</p>
 *
 * <p><b>为什么调用方不该看到 {@code DecisionQuestion}/{@code DecisionState}/{@code DecisionGate.ChoiceOutcome}</b>：
 * 它们是判定层的协议对象（提示词模板、问题注册表、采样与升级策略）。暴露出去，等于让每个
 * 调用方自己拼问题、自己判「升级还是采纳」——这套语义只要有两份实现就会漂移。</p>
 *
 * <p><b>为什么候选用有序列表</b>：顺序决定提示词里的编号，而 {@code Map} 的迭代序不是承诺，
 * 同一次判定重复跑会得到不同 prompt（不可复现）。契约签名也本来就禁 {@code Map}。</p>
 *
 * <p><b>为什么 {@code scene} 是字符串</b>：场景码是判定层的注册键（{@code crowd_decision} /
 * {@code space_decision} …），枚举化会让每加一个场景就改契约与所有实现。</p>
 */
@FrozenApi(since = "1.2.0", owner = "decision", status = FrozenApi.Status.DRAFT,
        note = "P102；B7 替代 npc 直接注入 DecisionGate / DecisionTemplates / DecisionState")
public interface DecisionGatePort {

    /** 人群行动判定场景（普通 NPC 的单选题）。 */
    String SCENE_CROWD_DECISION = "crowd_decision";

    /**
     * 某个场景的判定是否启用（关闭时调用方回退程序化候选集）。
     *
     * @param scene 场景码
     *
     * @return true=启用
     */
    boolean enabled(String scene);

    /**
     * 一次 choice 判定（单题）。
     *
     * @param projectId 项目 ID
     *
     * @param characterId 角色 ID（写进判定 trace）
     *
     * @param stateKey 情境键（同一角色同一情境的去重/缓存键）
     *
     * @param stateText 情境文本（写进提示词）
     *
     * @param options 候选项（有序；至少 2 项才有意义）
     *
     * @return 判定结果（未采纳/空输出返回 {@link DecisionChoiceView#rejected()}）
     */
    DecisionChoiceView choice(long projectId, long characterId, String stateKey,
                              String stateText, List<DecisionOptionView> options);

    // ==================== 场景判定（P116） ====================
    //
    // 为什么是一批「具名场景方法」而不是一个能传题型/模板的通用方法：
    // 通用方法意味着调用方要知道「这一题用哪个模板、什么题型、几个候选项」，也就是把判定层的
    // 问题注册表复制到每个调用点——那正是 P102 拒绝暴露 DecisionQuestion/DecisionState 的原因。
    // 具名方法把「问什么」钉在提供方，调用方只交事实（情境文本 + 主体），拿回结构化结论。

    /** 意外判定场景（低概率小意外；boolean 批量）。默认关。 */
    String SCENE_ACCIDENT = "accident";

    /** 认知注意力场景（注意力档位；score）。 */
    String SCENE_ATTENTION = "attention";

    /** 微决策场景（{@code continue_current} / 搭话 / 起身活动 …；choice）。 */
    String SCENE_MICRO_DECISION = "micro_decision";

    /** 人格偏移场景（证据强度 score + 方向 choice 混批）。 */
    String SCENE_PERSONA_SHIFT = "persona_shift";

    /** 关系增量场景（变化量级 score + 方向 choice 混批）。 */
    String SCENE_RELATION_DELTA = "relation_delta";

    /** 空间候选场景（N 个语义前置条件 boolean + 行动 choice 混批）。 */
    String SCENE_SPACE_DECISION = "space_decision";

    /** 空间触发场景（这次变化值不值得重算；boolean）。 */
    String SCENE_SPACE_TRIGGER = "space_trigger";

    /** 生育意愿场景（score；默认关）。 */
    String SCENE_FERTILITY = "fertility";

    /** 求婚场景（choice；默认关）。 */
    String SCENE_PROPOSAL = "proposal";

    /** 心动场景（boolean；默认关）。 */
    String SCENE_ROMANCE_ATTRACT = "romance_attract";

    /** 面具情境识别场景（choice；默认关）。 */
    String SCENE_MASK_CONTEXT = "mask_context";

    /** 面具破绽场景（boolean；默认关）。 */
    String SCENE_MASK_BREACH = "mask_breach";

    /**
     * 某场景的采样模式（{@code argmax} / {@code sample} / {@code level} …）。
     *
     * <p><b>为什么把采样模式单独暴露</b>：调用方在「复核后重采样」时要用同一个模式，否则
     * 一次判定里会混两种抽样口径（模型按 argmax 选，重抽却按随机）。模式是场景配置，
     * 只能由提供方回答；返回字符串是因为它是配置键，不是枚举契约。</p>
     *
     * @param scene 场景码
     *
     * @return 采样模式（未配置返回提供方默认值）
     */
    String samplingMode(String scene);

    /**
     * 按给定分布与场景采样模式抽一个候选键。
     *
     * <p><b>为什么采样要留在提供方</b>：{@code argmax} 与 {@code sample} 的差别不是「随机或
     * 不随机」，而是「可复现」——前者对同一分布永远给同一答案，后者不是。这个语义属于判定层，
     * 复制到调用方就会出现「一半路径可复现、一半不可复现」。</p>
     *
     * @param scene 场景码（决定采样模式）
     *
     * @param weights 候选分布（顺序即提示词里的编号顺序）
     *
     * @return 选中的候选键（分布为空/全零返回 {@code null}）
     */
    String sample(String scene, List<DecisionWeightView> weights);

    /**
     * 人格偏移初判（证据强度 + 方向，一次前向两题）。
     *
     * @param projectId 项目 ID
     *
     * @param characterId 角色 ID（写进判定 trace）
     *
     * @param stateText 自包含的情境文本（证据摘要；调用方组装）
     *
     * @return 判定结果（未启用/失败时 {@code adopted()=false}，调用方升 Qwen 或跳过）
     */
    PersonaShiftVerdictView judgePersonaShift(long projectId, long characterId, String stateText);

    /**
     * 意外判定（每主体一道 boolean，一次批量）。
     *
     * @param projectId 项目 ID
     *
     * @param subjects 主体列表（{@code subject}=角色 ref，{@code text}=该角色此刻的自包含情境）
     *
     * @return 每主体一个结论（顺序与入参一致；未启用时整体为空列表）
     */
    List<SubjectBooleanVerdictView> judgeAccident(long projectId, List<DecisionSubjectView> subjects);

    /**
     * 认知注意力判定（每主体一道 score，一次批量）。
     *
     * @param projectId 项目 ID
     *
     * @param subjects 主体列表（{@code subject}=角色 ref）
     *
     * @return 每主体一个档位结论
     */
    List<SubjectScoreVerdictView> judgeAttention(long projectId, List<DecisionSubjectView> subjects);

    /**
     * 微决策意向判定（每主体一道 choice，一次批量）。
     *
     * @param projectId 项目 ID
     *
     * @param subjects 主体列表（{@code subject}=角色 ref）
     *
     * @return 每主体的意向选择
     */
    List<SubjectChoiceVerdictView> judgeMicroIntent(long projectId, List<DecisionSubjectView> subjects);

    /**
     * 事件相关度判定（每主体一道 score，一次批量）。
     *
     * <p><b>为什么事件文本单独一个参数</b>：题面里要引用事件原文（「这件事与你有多相关」），
     * 而每个主体的情境文本各不相同。把事件文本塞进每个 {@code subject.text} 会让同一段文字
     * 在 N 个 prompt 里重复 N 次并挤占上下文预算。</p>
     *
     * @param projectId 项目 ID
     *
     * @param subjects 主体列表（{@code subject}=角色 ref）
     *
     * @param eventText 事件原文（题面引用用；调用方已截断）
     *
     * @return 每主体的相关度档位
     */
    List<SubjectScoreVerdictView> judgeEventRelevance(long projectId, List<DecisionSubjectView> subjects,
                                                      String eventText);

    /**
     * 空间触发判定（这次变化值不值得重算空间；单题 boolean）。
     *
     * @param projectId 项目 ID
     *
     * @param characterId 角色 ID
     *
     * @param stateKey 情境键（同一触发器去重用）
     *
     * @param changeText 变化文本（题面与情境都用它；提供方负责截断）
     *
     * @param questionKey 问题键（由触发器码决定，调用方给）
     *
     * @return 判定结果（未采纳时调用方按程序化兜底=触发）
     */
    BooleanVerdictView judgeSpaceTrigger(long projectId, long characterId, String stateKey,
                                        String changeText, String questionKey);

    /**
     * 关系增量判定（量级 + 方向，一次前向两题）。
     *
     * @param projectId 项目 ID
     *
     * @param characterId 角色 ID（判定 trace 用）
     *
     * @param stateKey 情境键（通常 {@code 甲|乙}）
     *
     * @param stateText 共同经历的自包含情境文本
     *
     * @return 判定结果（未采纳时调用方用 fallback 增量）
     */
    RelationDeltaVerdictView judgeRelationDelta(long projectId, long characterId, String stateKey,
                                                String stateText);

    /**
     * 空间候选的语义判定（N 个语义前置条件 + 一个行动选择，同一 state 一次前向）。
     *
     * @param projectId 项目 ID
     *
     * @param characterId 角色 ID
     *
     * @param stateText 角色此刻的自包含情境文本
     *
     * @param preconditions 只有「规则判不了」的前置条件才进来（{@code subject}=条件键，
     *                      {@code text}=条件原文）
     *
     * @param actions 过滤后的候选行动（有序；至少 2 项）
     *
     * @return 语义判定结果
     */
    SpaceSemanticVerdictView judgeSpaceSemantics(long projectId, long characterId, String stateText,
                                                 List<DecisionSubjectView> preconditions,
                                                 List<DecisionOptionView> actions);

    // ==================== 婚育 / 面具场景（P117） ====================
    //
    // 这五个场景原先各有自己的 {@code *Judge} 组件（住在 decision 构件里，却只被 growth 调用，
    // 且返回值是 growth 的领域类型 -> 那条 decision -> growth 边就是这样长出来的）。
    // 现在它们只剩「一道题」的共同形状：调用方给情境文本（它才有实体与上下文），
    // 判定层负责题面、题型、采样与采纳判定。

    /**
     * 生育意愿判定（score 档位：0=不想 / 1=想 / 2=很想）。
     *
     * @param projectId 项目 ID
     *
     * @param characterId 角色 ID
     *
     * @param stateText 自包含情境文本（婚龄/已有子女/年龄/人口）
     *
     * @return 判定结果（未采纳时调用方回退 Qwen）
     */
    ScoreVerdictView judgeFertility(long projectId, long characterId, String stateText);

    /**
     * 求婚意愿判定（choice：{@code propose} / {@code not_now}）。
     *
     * @param projectId 项目 ID
     *
     * @param characterId 角色 ID
     *
     * @param stateText 自包含情境文本（恋爱天数 + 候选对象摘要）
     *
     * @return 判定结果
     */
    ChoiceVerdictView judgeProposal(long projectId, long characterId, String stateText);

    /**
     * 心动判定（boolean：是否对某人生出情愫）。
     *
     * @param projectId 项目 ID
     *
     * @param characterId 角色 ID
     *
     * @param stateText 自包含情境文本（好感 + 近期互动证据）
     *
     * @return 判定结果（{@code top1Prob} 可作置信度）
     */
    BooleanVerdictView judgeRomanceAttraction(long projectId, long characterId, String stateText);

    /**
     * 面具情境识别（choice：从调用方给的情境码里选一个）。
     *
     * @param projectId 项目 ID
     *
     * @param characterId 角色 ID
     *
     * @param stateText 自包含情境文本（对方身份描述）
     *
     * @param candidates 候选情境码（有序；键=情境码，文本=中文描述）
     *
     * @return 判定结果（{@code chosen()}=选中的情境码）
     */
    ChoiceVerdictView judgeMaskContext(long projectId, long characterId, String stateText,
                                       List<DecisionOptionView> candidates);

    /**
     * 面具破绽判定（boolean：这句话/这个动作是否让面具露出破绽）。
     *
     * @param projectId 项目 ID
     *
     * @param characterId 角色 ID
     *
     * @param stateText 自包含情境文本（触发物/状态 + 当前话语）
     *
     * @return 判定结果
     */
    BooleanVerdictView judgeMaskBreach(long projectId, long characterId, String stateText);

    /**
 * 社交意愿：此刻是否愿意停下回应/接话（新增）。
     *
     * <p><b>为什么这条判定单独成方法</b>：它不是「对某个已有决策打分」，而是<b>进入对话前的门</b>——
     * 拒绝/沉默/敷衍本身就是结果。判定层自己的升级策略（top-1 概率过低时换更强模型同题重问）
     * 与失败兜底（fail-open 愿意）都属于判定域的实现细节，调用方只该看到「愿意/不愿意 + 为什么」。</p>
     *
     * @param projectId 项目 ID
     *
     * @param characterId 角色 ID（trace/用量归属；可空）
     *
     * @param npcName 角色名（升级重问上下文；可空）
     *
     * @param stateText 情境文本（当前行动/身体与情绪状态/对方是谁与关系/场合）
     *
     * @return 判定结果（任何失败 fail-open=愿意）
     */
    SocialWillingnessView evaluateSocialWillingness(long projectId, Long characterId, String npcName,
                                                    String stateText);

    /**
 * 批量社交意愿（群聊/自主对话每轮一次前向； 新增）。
     *
     * <p>返回顺序与入参一一对应；升级项逐人重问（升级者少，不影响批量主链路）；任何失败 fail-open。</p>
     *
     * @param projectId 项目 ID
     *
     * @param queries 成员判定输入（{@code key} 由调用方给，结果按它对回原集合）
     *
     * @return 判定结果列表（与入参等长；无输入时为空列表）
     */
    List<SocialWillingnessView> evaluateSocialWillingnessBatch(long projectId, List<SocialWillingnessQuery> queries);

    /**
 * 拒绝时的台词（新增）。
     *
     * <p><b>为什么文案也在判定域</b>：拒绝的理由（忙/累/不熟/场合不对）是判定结果的语义，
     * 让它跟着结果一起产出，调用方就不必为四种处置码各写一套话术——那套话术一旦分叉，
     * 同一个理由在不同入口会说成两件事。</p>
     *
     * @param npcName 角色名（可空=用「对方」）
     *
     * @param reason 拒绝理由码（可空=按默认理由）
     *
     * @return 台词文本
     */
    String socialDenialText(String npcName, String reason);

    /**
 * 冲突仲裁：两个角色抢同一处空间/设施时，判定该谁先（新增）。
     *
     * <p><b>为什么在判定域而不在行动域</b>：这道题问的是「谁更该被让路」，输入是双方意图与
     * 紧要程度的自然语言化描述，输出是仲裁结论——它和 {@code crowd_decision} 是同一种
     * 「本地小模型选一个」的能力。放在行动域会让行动编排同时拥有两套仲裁口径。</p>
     *
     * <p>未启用/未采纳/失败时返回 {@code null}，调用方回退自身协商路径。</p>
     *
     * @param projectId 项目 ID
     *
     * @param characterId 角色 ID（判定 trace 归属）
     *
     * @param stateText 自包含的冲突情境文本（双方意图 + 紧要程度 + 场合）
     *
     * @return 仲裁结论键（{@code proceed} / {@code yield} …）；{@code null}=未采纳
     */
    String judgeNegotiation(long projectId, long characterId, String stateText);
}

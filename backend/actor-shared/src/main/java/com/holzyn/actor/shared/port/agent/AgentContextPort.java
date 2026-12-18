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

package com.holzyn.actor.shared.port.agent;

import com.holzyn.actor.shared.contract.FrozenApi;
import com.holzyn.actor.shared.port.memory.MemoryQueryPort;


/**
 * AI 上下文注入契约（P42；第三批）。
 *
 * <p><b>它是什么</b>：世界侧的 AI 调用（环境刷新、宏观、编年史、记忆提炼、展望）
 * 都要在提示词前面挂一段「这个世界此刻的样子」。这段前缀由 agent 侧的
 * {@code AiContextInjector} 组装（它要读世界索引/角色/近期事件，属于 agent 的装配知识），
 * 世界侧只是消费方。</p>
 *
 * <p><b>为什么只开一个方法</b>：世界侧全部调用点（7 个文件）都只用
 * {@code worldContextPrefix(projectId, characterRef)}，第二参数有 6 处传 {@code null}、
 * 1 处传角色 ref。开成「注入器」那种多方法的宽接口，等于把 agent 的提示词装配细节
 * 变成世界侧的公共 API。</p>
 *
 * <p><b>为什么返回空串而不是 null</b>：调用方一律是字符串拼接
 * （{@code prefix + 正文}），null 会直接变成 "null" 字面量写进提示词。</p>
 */
@FrozenApi(since = "1.2.0", owner = "agent", status = FrozenApi.Status.DRAFT,
        note = "第 141 次第三批；world 的 7 个 AI 服务不再直连 AiContextInjector")
public interface AgentContextPort {

    /**
     * 世界视角的提示词前缀。
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用（可空：世界级调用传 {@code null}）
     *
     * @return 前缀文本；无可用上下文时返回空串
     */
    String worldContextPrefix(Long projectId, String characterRef);

    /**
 * 角色视角的「当前世界动态 + 当前状态」前缀（补；途中交互的段 2D/2E）。
     *
     * <p><b>为什么不是 {@link #worldContextPrefix}</b>：那个是「这个世界此刻的样子」（项目级、
     * 与角色无关），本方法是「这个角色此刻的处境」（时节天气 + 自身生理/情绪）。两者在提示词里
     * 是两段不同的段落，合起来会让 world 的 7 个调用点凭空多出一段角色状态。</p>
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用（{@code npc:{id}}）
     *
     * @param gameSecond 当前游戏秒（可空：由实现按当前时钟取）
     *
     * @return 前缀文本；无可用上下文时返回空串
     */
    String decisionStatePrefix(Long projectId, String characterRef, Long gameSecond);

    /**
     * 角色视角的基础组合段（世界观简报 + 角色核心卡）。
     *
     * <p><b>为什么与 {@link #decisionStatePrefix} 分开</b>：两者的触发时机与内容层级不同——
     * 这个回答「他是谁、世界什么样」（稳定段），那个回答「此刻处境如何」（易变段）。
     * 合成一个方法会让「只要基础段」的调用点被迫多注入一段状态文本，反之亦然。</p>
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用（{@code npc:{id}}）
     *
     * @return 组合段文本；无可用上下文时返回空串
     */
    String compose(Long projectId, String characterRef);

    /**
     * 世界简报（项目级世界索引的短文本，不含角色卡）。
     *
     * @param projectId 项目 ID
     *
     * @return 简报文本；无可用上下文时返回空串
     */
    String worldBrief(Long projectId);

    /**
     * 从档案 JSON 里取「心智理论（ToM）」段（角色如何看待他人）。
     *
     * <p><b>为什么放在本契约而不是 shared.util</b>：这段文本的抽取规则属于 agent 的提示词装配
     * （它知道档案里哪一维是 ToM、缺省时该退回什么），与 {@link #compose} 同源。</p>
     *
     * @param personaJson 档案 JSON 原文（可空）
     *
     * @return 段文本；无法抽取时返回空串
     */
    String tomSegment(String personaJson);

    /**
     * 提示词段落去重合并（同一段内容在多个来源里出现时只保留一次）。
     *
     * @param assembled 已拼接的提示词全文（可空）
     *
     * @return 去重后的全文；入参为空返回空串
     */
    String dedupeSegments(String assembled);

    /**
 * 记忆链上下文段（补；跟随 {@code AiContextInjector#memoryChainContext}）。
     *
     * <p><b>为什么挂在上下文契约而不是记忆契约</b>：这段文本是「记忆条目 → 提示词段落」的
     * <b>装配</b>（挑哪几条、按什么顺序、加什么小标题），读的虽然是记忆表，长的却是提示词。
     * 放到 {@code MemoryQueryPort} 会让记忆提供方反过来懂提示词格式；放在上下文契约里，
     * 记忆侧只回答「有哪些条目」，装配口径仍然只有 {@code AiContextInjector} 一份。</p>
     *
     * <p><b>为什么三个参数和注入器一致</b>：growth 侧的 5 个调用点本来就在算「这个角色
     * 此刻的记忆链」，多一层参数重排只会让两边对不齐。</p>
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用（{@code npc:{id}} / {@code player:{id}}）
     *
     * @param gameSecond 当前游戏秒（可空：由实现按当前时钟取）
     *
     * @return 记忆链段文本；无可用条目时返回空串
     */
    String memoryChainContext(Long projectId, String characterRef, Long gameSecond);

    /**
 * 「我的身份与处境」段（新增；跟随 {@code AiContextInjector#characterCard}）。
     *
     * <p><b>谁需要</b>：{@code dialogue} 的上下文装配——对谈里角色要知道「我是谁、我在哪、
     * 我此刻是什么状态」，这段由 agent 侧的身份卡装配统一产出（角色卡/位置/状态三段拼接），
     * 对话侧只负责把它放进提示词。</p>
     *
     * <p><b>为什么不是 {@link #compose}</b>：{@code compose} 是对谈/行动共用的<b>整段</b>
     * 上下文（含世界观与关系），对话侧要按自己的顺序排版（角色卡在前、关系段在后），
     * 需要的是其中一段而不是整块。两段同源，改谁都不会漂移。</p>
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用（{@code npc:{id}}）
     *
     * @return 身份处境段文本；无可用数据时返回空串
     */
    String characterCard(Long projectId, String characterRef);

    /**
 * 世界动态一行摘要（新增；跟随 {@code AiContextInjector#worldDynamicsLine}）。
     *
     * <p><b>为什么单独一行而不是塞进 {@link #worldBrief}</b>：这是「刚发生什么」的时效段
     * （时间推进/近期事件），按每次装配实时计算；世界简报是「这个世界是什么样」的稳定段。
     * 两者的缓存寿命差一个数量级，合成一段会让稳定段每轮都失效（实测前缀缓存命中率掉一半）。</p>
     *
     * @param projectId 项目 ID
     *
     * @return 一行摘要；无动态时返回空串
     */
    String worldDynamicsLine(Long projectId);

    /**
 * 对话行为护栏（新增；跟随 {@code AiContextInjector#dialogueGuardRail}）。
     *
     * <p><b>为什么是无状态的 {@code name} 入参</b>：护栏是「你是{name}，不得跳出角色/不得代玩家发言」
     * 这类固定约束，只随角色名变化。它不需要项目、不需要查库，因此不放进任何「按 id 取上下文」
     * 的方法里——那样反而逼实现去查一次用不上的数据。</p>
     *
     * @param name 角色名（可空：用占位称呼）
     *
     * @return 护栏文本；{@code name} 为空时返回通用护栏
     */
    String dialogueGuardRail(String name);

    /**
 * 判定输入串（新增；跟随 {@code AiContextInjector#decisionInput}）。
     *
     * <p><b>为什么判定层要它</b>：判定是「角色视角」的提问——同一道题问不同的角色，
     * 答案取决于「我是谁、这个世界是什么样、我和对方什么关系」。这段装配（段 1A/1B/1C +
     * 2D/2H + 3I/3J）只存在于 {@code AiContextInjector} 一处；让判定层自己拼一份，
     * 同一个角色在「深思」与「快判」两条路径上会拿到两套世界观。</p>
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用（{@code npc:{id}}）
     *
     * @param stateText 情境文本（判定层的题干，作为段 2H 本轮输入）
     *
     * @return 判定输入串；注入器缺席时返回 {@code stateText} 原样
     */
    String decisionInput(Long projectId, String characterRef, String stateText);

    /**
 * 判定输入串的紧凑版（新增；跟随 {@code AiContextInjector#decisionInputCompact}）。
     *
     * <p><b>为什么不把「紧凑与否」做成 {@link #decisionInput} 的布尔参数</b>：紧凑版不是
     * 截断，而是换一套段裁剪口径（去示例、压世界简报、只留与本题相关的内核记忆）。
     * 布尔参数会让调用方以为两者只是长度差别，而真正的开关在提供方的配置里
     * （{@link #decisionCompactEnabled()}）。</p>
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用
     *
     * @param stateText 情境文本
     *
     * @return 紧凑判定输入串
     */
    String decisionInputCompact(Long projectId, String characterRef, String stateText);

    /**
 * 是否启用紧凑判定输入（新增）。
     *
     * <p>判定层要据此决定走哪一条装配；开关值属于 agent 侧的 AI 上下文策略，
     * 判定层不该自己读这份配置。</p>
     *
     * @return true=走紧凑版
     */
    boolean decisionCompactEnabled();
}

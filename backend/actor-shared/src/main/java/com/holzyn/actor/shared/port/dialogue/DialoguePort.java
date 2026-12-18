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

package com.holzyn.actor.shared.port.dialogue;

import com.holzyn.actor.shared.dto.dialogue.DialogueConversationView;
import com.holzyn.actor.shared.dto.dialogue.DialogueRelationUpdate;
import com.holzyn.actor.shared.dto.dialogue.DialogueTurnView;

import java.util.List;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 对话域契约（设计文档 §5.1 P54）。
 *
 * <p><b>谁提供</b>：{@code dialogue} 插件（{@code domain.dialogue} + {@code domain.conversation}
 * 两个包，会话实体与服务同属一个构件； 已把 {@code domain.npc.dialogue} 并入
 * {@code domain.dialogue}）。<b>谁消费</b>：world（对话抽取
 * 读最近 N 轮、时间线画世界事件、启动期定位回填）。</p>
 *
 * <p><b>为什么需要这个契约</b>：对话抽取是「读对话 → 调 AI → 抽出关系/承诺 → 写回」的闭环。读侧
 * 横跨两代消息表（{@code actor_talk_message} 按 ref、{@code actor_dialogue_message} 按 id），
 * 写侧是玩家关系表；三条链路原本都靠直接注入 dialogue 的实体与仓储，等于把对话表的编码细节
 * 复制进 world。</p>
 *
 * <p><b>刻意不在契约里</b>：会话创建/改名/归档、消息追加与改写（{@code appendUser} /
 * {@code swipe} / {@code remove}）。它们只在对话域内部被调用——把写路径也搬进契约，等于让
 * 每个模块都能往对话里插话，反而破坏「对话表由 dialogue 独占写入」。</p>
 *
 * <p><b>事务语义</b>（设计文档 §5.4）：实现禁止开新事务（T2）；{@link #consolidateRelation} 由
 * 提供方按既有短事务口径处理（它是毫秒级写阶段，AI 已在调用方事务外完成）。</p>
 */
@FrozenApi(since = "1.2.0", owner = "dialogue", status = FrozenApi.Status.DRAFT,
        note = "B5 收口 world 侧三条读链路 + 两处写入口；R4 对话插件化后翻 STABLE")
public interface DialoguePort {

    /**
     * 某会话的消息（按 ID 升序；含系统事件行）。
     *
     * <p>{@code channel} 决定读哪一代消息表：{@code "dialogue"} = 新对谈
     * （{@code actor_talk_message}），其余 = 旧对话（{@code actor_dialogue_message}）。
     * 这个分支是<b>表结构知识</b>，从前由消费方按 channel 自己判，现在收回提供方。</p>
     *
     * <p><b>不在这里截断条数</b>：调用方要的是「最近 N 轮」还是「整段会话」取决于它自己的
     * 提示词预算；提供方先截断会让「按角色过滤后再取尾」变得不可行。</p>
     *
     * @param projectId 项目 ID
     *
     * @param sessionId 会话 ID
     *
     * @param channel 通道（{@code "dialogue"} 或其它）
     *
     * @return 消息列表（无消息时为空列表，永不 {@code null}）
     */
    List<DialogueTurnView> turnsOf(long projectId, long sessionId, String channel);

    /**
 * 计划内全部对谈会话（按更新时间倒序； 新增）。
     *
     * <p><b>谁需要</b>：{@code ops} 的 NPC 调试全息图——它按角色筛「这个人参与过哪些会话」，
     * 再取最新一段会话的最近消息。没有这个方法，ops 只能直连 {@code DialogueSessionService}
     * 与它的 VO（VO 是对话域的内部形状，跨域引用就是一条新的编译期边）。</p>
     *
     * @param projectId 项目 ID
     *
     * @return 会话列表（可能为空，永不 {@code null}）
     */
    List<com.holzyn.actor.shared.dto.dialogue.DialogueSessionView> sessionsOfProject(long projectId);

    /**
     * 该项目下当前用户全部会话里的世界事件消息（{@code type=event}，按 ID 升序）。
     *
     * <p><b>为什么按「当前用户」而不是全项目</b>：旧对话是「玩家 ↔ 角色」的一对一会话，
     * 别的用户的会话消息不该出现在我的时间线上。用户维度由调用方给（它才知道当前用户）。</p>
     *
     * @param projectId 项目 ID
     *
     * @param userId 用户 ID
     *
     * @return 事件消息列表（无消息时为空列表，永不 {@code null}）
     */
    List<DialogueTurnView> eventTurnsOf(long projectId, long userId);

    /**
     * 待补地点 ID 的会话（{@code location_id} 为空且有地点文本）。
     *
     * @return 会话列表（无待补行时为空列表，永不 {@code null}）
     */
    List<DialogueConversationView> conversationsMissingLocation();

    /**
     * 回填一个会话的地点 ID。
     *
     * <p><b>为什么写入口在这里</b>：{@code actor_dialogue.location_id} 的唯一写方是 dialogue。
     * 回填逻辑（文本 → 规范化地点 ID）属于 world 的归一化能力，写库属于对话域——所以「算」与
     * 「写」分开：调用方算好 ID，提供方只落库。</p>
     *
     * @param conversationId 会话 ID
     *
     * @param locationId 地点 ID（{@code null}=不回填）
     */
    void relocateConversation(long conversationId, Long locationId);

    /**
     * 玩家档案名（用于把「玩家」渲染成具体名字）。
     *
     * @param userId 用户 ID
     *
     * @return 玩家名；无档案/名称为空时返回 {@code null}（由调用方决定降级文案）
     */
    String playerNameOf(long userId);

    /**
     * 应用一次关系沉淀写回（好感/信任叠加钳制、阶段/备注/摘要按非空覆盖、版本 +1）。
     *
     * @param update 写回内容
     */
    void consolidateRelation(DialogueRelationUpdate update);

    /**
     * 查找或创建一个角色与玩家的单聊会话（沙盘插话用）。
     *
     * <p><b>为什么「找或建」在提供方</b>：判定「已有单聊」要同时看成员表、会话模式、会话状态与
     * 最近更新时间，四条规则都是对话域的知识。放到调用方（沙盘干预）就等于把那四条抄进 map，
     * 而它们一改就会在沙盘上出现「又新建了一个单聊」。</p>
     *
     * <p><b>为什么 {@code npcType} 是入参</b>：成员类型（{@code special}/{@code common}）决定匹配哪类
     * 成员行；调用方本来就知道（它刚从角色查询拿到类型），再让提供方回查一次角色表只是多一次读。</p>
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 角色引用（{@code npc:{id}}）
     *
     * @param npcType 角色类型（{@code special}/{@code common}）
     *
     * @return 会话摘要（{@code sessionId} + {@code mode}；永不 {@code null}）
     */
    com.holzyn.actor.shared.dto.dialogue.DialogueSessionBrief ensureSingleConversation(long projectId, String npcRef,
                                                                              String npcType);

    /**
     * 会话所属项目（{@code null}=会话不存在）。
     *
     * <p><b>为什么在契约里</b>：沙盘 SSE 中心收到一条「某会话的消息落库」广播后，要先确认这条消息
     * 属于哪个项目才能转发给对应前端。这个映射只有对话域知道；让 map 去查会话表就是第二处读入口。</p>
     *
     * @param conversationId 会话 ID
     *
     * @return 项目 ID；会话不存在时 {@code null}
     */
    Long projectIdOfConversation(long conversationId);

    /**
     * 角色被删除时清理它在对话侧的两类成员行（会话成员 + 话题组成员）。
     *
     * <p><b>为什么是「一条方法」而不是两个 delete</b>：两张成员表的清理必须一起发生——
     * 只删一张会留下「会话里还有人、但角色已经不存在」的悬挂行，而悬挂行不会被任何列表页看见，
     * 只会在下次群聊渲染时变成「未知角色」。调用方（npc 的角色删除）只需要一个语义：
     * 「这个角色不再参与任何对话」。</p>
     *
     * @param characterId 角色 ID
     *
     * @param characterRef 角色引用（{@code npc:{id}}；话题组表按 ref 存）
     */
    void forgetCharacter(long characterId, String characterRef);
}

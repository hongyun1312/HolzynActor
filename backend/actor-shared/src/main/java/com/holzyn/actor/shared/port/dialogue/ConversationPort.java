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

import com.holzyn.actor.shared.dto.dialogue.ConversationDraft;
import com.holzyn.actor.shared.dto.dialogue.ConversationMemberDraft;
import com.holzyn.actor.shared.dto.dialogue.ConversationMemberView;
import com.holzyn.actor.shared.dto.dialogue.ConversationTurnDraft;
import com.holzyn.actor.shared.dto.dialogue.ConversationTurnEnd;
import com.holzyn.actor.shared.dto.dialogue.ConversationTurnView;
import com.holzyn.actor.shared.dto.dialogue.ConversationView;

import java.util.List;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 旧对话会话读写契约（P125； 落地）。
 *
 * <p><b>谁提供</b>：{@code dialogue} 插件（会话/消息/成员三张旧表：
 * {@code actor_dialogue} / {@code actor_dialogue_message} / {@code actor_dialogue_member}）。
 * <b>谁消费</b>：agent（扮演回复、群聊编排、事件路由、记忆抽取、上下文注入）、
 * ops（调试台、评估快照）、platform（助手干预）。</p>
 *
 * <p><b>为什么与 P54 {@link DialoguePort} 并存</b>：那是<b>新对谈</b>表
 * （{@code actor_talk_*}，按 {@code character_ref} 认人，玩家 ↔ 单角色一对一/群聊），
 * 本契约是<b>旧对话</b>表（按 {@code character_id} 认人，含「地点 NPC 内群」这种无玩家承载会话）。
 * 两代的身份口径、状态机、写路径都不同；把它们硬合成一个契约，就会重演设计文档 §2.2 的
 * 「一个域被切散三组」——调用方拿到一个 30 动词的门面，却只用到其中一半。</p>
 *
 * <p><b>为什么写入也在这个契约里</b>（与 P54 刻意只读相反）：旧表的写方<b>不在 dialogue</b>——
 * 回复引擎（agent 的 {@code RoleplayService}）、无玩家群聊编排
 * （{@code AutonomousChatService}）本来就直接 new 实体、直接 save。与其维持「表在对话域、
 * 写在外域」的既成事实，不如把写路径收进契约：表所有权仍在 dialogue（唯一 save 点），
 * 跨域写变成一次端口调用， 拆库时不必再回头做二次迁移。</p>
 *
 * <p><b>为什么一个契约装三张表</b>：会话头 / 消息 / 成员是同一个聚合的三个部分——建会话必然
 * 伴生成员行、追加消息必然刷新 {@code lastMessageAt}、归档必然连成员一起处理。拆成三个契约会让
 * {@code RoleplayService} 一个类注入三个端口（它三样都用），注入点翻倍而耦合一分未减。
 * 真正的边界不在动词粒度，而在这三张表由同一个领域拥有、由同一批事务写。</p>
 *
 * <p><b>事务语义</b>（设计文档 §5.4）：实现不得自己开事务（T2）；所有写方法由调用方的事务边界
 * 决定。{@code appendTurn} 是毫秒级单条写，调用方通常已在短事务里。</p>
 *
 * <p><b>异常语义</b>：查不到一律返回 {@code null}/空列表，不抛业务异常——同一份数据在
 * REST（要 404）、SSE（要断连）、后台任务（要跳过）里的失败语义不同，契约不该替调用方定状态码。
 * 「无权访问」由调用方用 {@code conversationOfOwned} 自己判。</p>
 */
@FrozenApi(since = "1.2.0", owner = "dialogue", status = FrozenApi.Status.DRAFT,
        note = "R3-B9 新增：旧对话三表（actor_dialogue/_message/_member）的跨域读写面；"
                + "agent 的扮演/群聊编排、ops 调试台、platform 助手干预都从这里进出")
public interface ConversationPort {

    // ==================== 会话头（actor_dialogue） ====================

    /**
     * 按 ID 取会话（不校验归属）。
     *
     * @param conversationId 会话 ID
     *
     * @return 会话投影；不存在返回 {@code null}
     */
    ConversationView conversationOf(long conversationId);

    /**
     * 按 ID 取会话并校验归属用户（「越权」与「不存在」都返回 {@code null}，由调用方决定文案）。
     *
     * @param conversationId 会话 ID
     *
     * @param userId 归属用户 ID
     *
     * @return 会话投影；不存在或不属于该用户返回 {@code null}
     */
    ConversationView conversationOfOwned(long conversationId, long userId);

    /**
     * 某项目下某用户的会话（按最近更新倒序）。
     *
     * @param projectId 项目 ID
     *
     * @param userId 用户 ID
     *
     * @return 会话列表（可能为空，永不 {@code null}）
     */
    List<ConversationView> conversationsOfProjectAndUser(long projectId, long userId);

    /**
     * 某项目下某类型 + 状态的会话（按最近更新倒序）。
     *
     * <p><b>为什么按「类型 + 状态」而不是按 mode</b>：NPC 内群（{@code conversationType=npc_group}）
     * 与常规群聊的 {@code mode} 都是 {@code group}，只有类型能区分「这是无玩家承载的自发闲聊场」。</p>
     *
     * @param projectId 项目 ID
     *
     * @param conversationType 会话类型（非空，如 {@code npc_group}）
     *
     * @param status 状态（可空=不限）
     *
     * @return 会话列表（可能为空，永不 {@code null}）
     */
    List<ConversationView> conversationsOfProjectByType(long projectId, String conversationType, String status);

    /**
     * 某项目下某模式的会话（按最近更新倒序）。
     *
     * @param projectId 项目 ID
     *
     * @param mode 模式（{@code single} / {@code group}）
     *
     * @return 会话列表（可能为空，永不 {@code null}）
     */
    List<ConversationView> conversationsOfProjectByMode(long projectId, String mode);

    /**
     * 新建会话（{@code status=active}、时间戳由实现填充）。
     *
     * @param draft 建会话入参
     *
     * @return 新会话 ID
     */
    long createConversation(ConversationDraft draft);

    /**
     * 刷新会话的最后消息时刻为「此刻」（追加消息后调用；列表排序依赖它）。
     *
     * @param conversationId 会话 ID
     */
    void markLastMessageAt(long conversationId);

    /**
     * 记录玩家参与时刻为「此刻」（玩家向内群发送首条消息时调用）。
     *
     * @param conversationId 会话 ID
     */
    void markPlayerParticipated(long conversationId);

    /**
     * 归档会话（{@code status=archived}；NPC 内群一轮收尾后置此状态，下次触发重新建）。
     *
     * @param conversationId 会话 ID
     */
    void archiveConversation(long conversationId);

    /**
     * 开关世界事件注入。
     *
     * @param conversationId 会话 ID
     *
     * @param enabled true=注入
     */
    void setWorldEventEnabled(long conversationId, boolean enabled);

    /**
     * 删除会话及其全部消息与成员（回收空转的内群会话用；物理删除，无软删列）。
     *
     * @param conversationId 会话 ID
     */
    void deleteConversation(long conversationId);

    // ==================== 消息（actor_dialogue_message） ====================

    /**
     * 会话全部消息（按 ID 升序）。
     *
     * @param conversationId 会话 ID
     *
     * @return 消息列表（可能为空，永不 {@code null}）
     */
    List<ConversationTurnView> turnsOf(long conversationId);

    /**
     * 会话最后一条消息。
     *
     * @param conversationId 会话 ID
     *
     * @return 最后一条；无消息返回 {@code null}
     */
    ConversationTurnView lastTurnOf(long conversationId);

    /**
     * 指定类型的消息（跨会话批量，按 ID 升序）。
     *
     * @param conversationIds 会话 ID 集合（空集合返回空列表）
     *
     * @param type 消息类型（{@code event} / {@code action}；可空=不限）
     *
     * @return 消息列表（可能为空，永不 {@code null}）
     */
    List<ConversationTurnView> turnsOfType(List<Long> conversationIds, String type);

    /**
     * 追加一条消息（{@code type} 空值按 {@code text} 归一，{@code status=done}）。
     *
     * @param draft 消息入参
     *
     * @return 落库后的消息投影（含 ID）
     */
    ConversationTurnView appendTurn(ConversationTurnDraft draft);

    /**
     * 占位一条流式消息（{@code status=streaming}），返回消息 ID 供前端先行渲染。
     *
     * <p><b>为什么需要这条两段式路径</b>：见 {@link ConversationTurnEnd}——流式回复必须先有 ID
     * 才能承载 token 增量，正文与用量只在 AI 结束后才知道。</p>
     *
     * @param draft 消息入参（{@code content} 可为空=空白占位）
     *
     * @return 新消息 ID；仓储缺席返回 {@code 0}
     */
    long beginTurn(ConversationTurnDraft draft);

    /**
     * 收尾一条流式消息（{@code status=done} + 回填正文/原始输出/用量）。
     *
     * @param turnId 消息 ID
     *
     * @param end 收尾入参（用量字段为 null 时保留原值）
     */
    void finishTurn(long turnId, ConversationTurnEnd end);

    /**
     * 把一条流式消息置为失败（{@code status=failed}）。
     *
     * <p><b>为什么正文可空</b>：AI 空响应时留下的是一行「失败但无正文」的留痕，前端据此提示重试；
     * 与「直接删掉这一行」的语义（调用方显式调 {@link #deleteTurn}）不同。</p>
     *
     * @param turnId 消息 ID
     *
     * @param content 保留的正文（可空）
     */
    void failTurn(long turnId, String content);

    /**
     * Marks a streaming message as stopped ({@code status=stopped}) and keeps what was written.
     *
     * <p>Separate from {@link #failTurn} on purpose: a stop and a model error look the same in the
     * transcript only if nobody stores the difference. A failed turn is a defect to retry; a stopped
     * turn is a line the player ended, so surfaces keep the fragment and label it as stopped instead
     * of offering a retry that would speak over a deliberate decision.</p>
     *
     * <p>The token is {@code stopped} rather than a longer synonym because the column is
     * {@code varchar(10)} since the first migration; a wider word would need a schema change to
     * record a five-letter fact.</p>
     *
     * @param turnId message id
     *
     * @param content the fragment already streamed (null or blank = nothing was produced)
     */
    void stopTurn(long turnId, String content);

    /**
     * 物理删除一条消息（空回复/占位回收用：不留「只有角色名」的空行）。
     *
     * @param turnId 消息 ID
     */
    void deleteTurn(long turnId);

    /**
     * 清空会话的全部消息（保留会话本身）。
     *
     * <p><b>为什么需要它</b>：无玩家群聊的「本轮回收」要把一段空转/失败的剧集消息清掉再重开，
     * 但会话行要留着（它有创建时间与地点，删了会让同一地点的内群反复重建）。
     * {@link #deleteConversation} 是「连会话一起删」，两者语义不同。</p>
     *
     * @param conversationId 会话 ID
     */
    void clearTurns(long conversationId);

    // ==================== 成员（actor_dialogue_member） ====================

    /**
     * 会话的活跃成员（按 ID 升序）。
     *
     * @param conversationId 会话 ID
     *
     * @return 成员列表（可能为空，永不 {@code null}）
     */
    List<ConversationMemberView> activeMembersOf(long conversationId);

    /**
     * 某角色参与过的会话成员行（按 ID 升序）。
     *
     * @param characterId 成员对象 ID
     *
     * @return 成员行列表（可能为空，永不 {@code null}）
     */
    List<ConversationMemberView> membersOfCharacter(long characterId);

    /**
     * 追加一位成员（同一会话同一成员重复调用应当是幂等的：实现按
     * {@code (conversationId, characterId)} 去重）。
     *
     * @param draft 成员入参
     *
     * @return 成员行 ID（已存在时返回既有行 ID）
     */
    long addMember(ConversationMemberDraft draft);

    /**
     * 移除会话里的某位成员（不存在时静默）。
     *
     * @param conversationId 会话 ID
     *
     * @param characterId 成员对象 ID
     */
    void removeMember(long conversationId, long characterId);

    /**
     * 移除某角色在<b>全部会话</b>里的成员行（角色被删除时清理悬挂成员）。
     *
     * @param characterId 成员对象 ID
     */
    void removeCharacterFromAll(long characterId);

    // ==================== 群聊配置（actor_group_chat_config） ====================

    /**
     * User-level reply cap for one group round.
     *
     * <p>The settings page reads it, so it lives on the contract instead of being reached through
     * the dialogue module's own config service.
     *
     * @param userId owning user
     *
     * @return reply cap (always positive)
     */
    int maxRepliesOf(long userId);

    /**
     * Save the user-level reply cap (the implementation clamps it into the legal range).
     *
     * @param userId owning user
     *
     * @param maxReplies desired value (out-of-range values are clamped by the implementation)
     *
     * @return the stored value
     */
    int saveMaxReplies(long userId, int maxReplies);

    /**
     * Whether player reply candidates may be generated automatically after a round.
     *
     * <p>Same reasoning as the reply cap: the switch is edited on the settings page and read by the
     * dialogue module, so both sides go through one contract instead of holding the table.
     *
     * @param userId owning user
     *
     * @return true when the user has no settings row or the stored flag is true
     */
    boolean suggestionsEnabledOf(long userId);

    /**
     * Save the reply-suggestion switch (creates the settings row when the user has none).
     *
     * @param userId owning user
     *
     * @param enabled desired value
     *
     * @return the stored value
     */
    boolean saveSuggestionsEnabled(long userId, boolean enabled);

    /**
     * Read the suggestions stored on one turn (empty when the turn has none).
     *
     * <p>The value is the raw JSON array persisted with the turn; the caller parses it, so this
     * contract stays free of a scripting type.
     *
     * @param turnId message id
     *
     * @return stored JSON, or an empty string
     */
    String suggestionsOf(long turnId);

    /**
     * Store suggestions on one turn, replacing any previous batch.
     *
     * @param turnId message id
     *
     * @param suggestionsJson JSON array to store (empty clears the column)
     */
    void saveSuggestions(long turnId, String suggestionsJson);
}

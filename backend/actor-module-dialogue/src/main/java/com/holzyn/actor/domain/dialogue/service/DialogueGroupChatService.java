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

package com.holzyn.actor.domain.dialogue.service;

import com.holzyn.actor.shared.error.AiCallException;
import com.holzyn.actor.shared.dto.AiChatRequest;
import com.holzyn.actor.shared.dto.AiUsage;
import com.holzyn.actor.shared.util.TokenEstimator;
import com.holzyn.actor.shared.port.AiGateway;
import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.util.NpcRefs;
import com.holzyn.actor.shared.port.PromptCatalog;
import com.holzyn.actor.shared.port.TraceContextPort;
import com.holzyn.actor.domain.dialogue.entity.ActorDialogueMessage;
import com.holzyn.actor.domain.dialogue.entity.ActorDialogueSession;
import com.holzyn.actor.domain.dialogue.vo.DialogueGroupMemberVO;
import com.holzyn.actor.shared.util.MemoryDedup;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.dto.AiUsageRecord;
import com.holzyn.actor.shared.port.UsageMeter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import com.holzyn.actor.domain.dialogue.service.DialogueGroupService;
import com.holzyn.actor.domain.dialogue.service.DialogueMessageService;
import com.holzyn.actor.domain.dialogue.service.DialogueSessionService;

/**
 * 对谈群聊回复编排（AI 调用，<b>不得带 {@code @Transactional}</b>）。
 * <p>职责（设计 §6.4/§8.2）：玩家发言 → <b>编排在场角色回应</b>——清醒成员按「贡献度」择人
 * （V1.3 修 D15：不再全员固定轮转，可沉默、可乱序、可互相接话），<b>每回应独立 AI 调用</b>
 * （复用单聊回应生成形态，串行流式，各自上下文=本人角色卡 + 场景段 + 刚才的话头（大意）
 * + 本群聊历史）；角色可接玩家的话、也可接其他角色的话（历史自然搭话）。</p>
 * <p><b>护栏（复用既有群聊编排 F1~F5 根治经验）</b>：</p>
 * <ul>
 *   <li>清醒过滤：睡着成员跳过（{@code DialogueGroupService.awakeMembers}，fail-open）；</li>
 *   <li>连选守卫：上一条群聊发言者与本轮成员相同 → 跳过（防自言自语/复读）；</li>
 *   <li>无进展检测：生成内容与最近一条群聊消息 Dice 重叠 ≥ {@value #NO_PROGRESS_DICE} → 跳过不落库；</li>
 *   <li>预算：每轮成员回应上限 {@value #ROUND_MEMBER_CAP}；</li>
 *   <li>失败跳过继续：单成员 AI 失败 → 该成员 error 事件，整轮继续（F2）；</li>
 *   <li>停止语义：流式期间连接断开 → 终止本轮不落库。</li>
 * </ul>
 * <p><b>SSE 事件契约（群聊）</b>：{@code meta(sessionId/type=group/total)} →
 * 每成员 {@code group-member(index/total/characterRef/characterName)} →
 * {@code token(delta/characterRef)*} → {@code group-member-done(messageId/content/characterRef/characterName/seq)}
 * ｜ {@code error(memberRef/message)} → 整轮 {@code done(sessionId/replied/skipped/failed)}。</p>
 * <p><b>架构不变量</b>：本服务含 AI 调用，不得带 {@code @Transactional}
 * （由 {@code AiCallOutsideTransactionTest.dialogueGroupChatIsNotTransactional} 反射断言守护）；
 * 落库全部委托 {@link DialogueMessageService}（短事务）；成员读取走 {@link DialogueGroupService}（零 AI）。</p>
 */
@Slf4j
@Service
public class DialogueGroupChatService {

    /** 群聊逐角色回复场景码（trace/模板版本留痕）。 */
    public static final String SCENE_GROUP_REPLY = "dialogue_group_reply";

    /** 群聊聊天用量记账场景码（UsageMeter 维度；与 trace 场景 dialogue_group_reply 区分） */
    public static final String SCENE_USAGE_GROUP = "dialogue_group_chat";

    /** 每轮成员回应上限（护栏预算）。 */
    static final int ROUND_MEMBER_CAP = 6;

    /**
     * 每轮实际发言人数上限（V1.3 修 D15）。
     * <p>原实现是「清醒成员全员依次」——4 个人永远按同一顺序各说一句，序列恒定，
     * 玩家看到的是节拍器。真人围桌聊天一轮只有两三个人接话，其余的听。</p>
     */
    static final int MAX_REPLIES_PER_ROUND = 4;

    /** 每轮发言人数占在场人数的比例（4 人 → 约 3 人开口）。 */
    static final double REPLY_RATIO = 0.65;

    /** 每轮至少发言人数（≥2 人才有「你一言我一语」）。 */
    static final int MIN_REPLIES_PER_ROUND = 2;

    /** 无进展检测阈值：新回复与最近一条群聊消息 Dice 重叠 ≥ 该值 → 跳过不落库。 */
    static final double NO_PROGRESS_DICE = 0.9;

    /** 跨说话人照抄判定阈值（连续重合字数；与 {@code TextEcho.DEFAULT_MIN_RUN} 同口径）。 */
    static final int ECHO_MIN_RUN = 12;

    /** 会话服务（会话隔离校验） */
    @Lazy
    @Autowired(required = false)
    private DialogueSessionService sessionService;

    /** 消息服务（短事务落库） */
    @Autowired(required = false)
    private DialogueMessageService messageService;

    /** 群聊成员服务（场景化成员/清醒过滤） */
    @Lazy
    @Autowired(required = false)
    private DialogueGroupService groupService;

    /** 上下文装配器 */
    @Lazy
    @Autowired(required = false)
    private DialogueContextAssembler assembler;

    /** 玩家-角色关系服务（玩家名） */
    @Lazy
    @Autowired(required = false)
    private DialogueRelationService relationService;

    /** 滚动窗口自动摘要服务（M4：群聊轮后触发超窗摘要） */
    @Lazy
    @Autowired(required = false)
    private DialogueSummaryService summaryService;

    /** 用量日志（M5：scene=dialogue_group_chat 记账；：P16 契约） */
    @Autowired(required = false)
    private UsageMeter usageLogService;

    /** 决策链路上下文（P25） */
    @Autowired
    private TraceContextPort traceContextPort;

    /** 提示词目录（P15） */
    @Autowired
    private PromptCatalog promptCatalog;

    /** AI 网关（流式） */
    @Lazy
    @Autowired(required = false)
    private AiGateway aiChatGateway;

    /** 角色名契约（名字走 P01，不再直连 actor_profile 仓储） */
    @Autowired(required = false)
    private CharacterQueryPort characterQueryPort;

    /** 关系动力学（V1.1 修 P0-3：群聊内 NPC↔NPC 互动需给关系值留增量；空则跳过。：改 P 关系契约） */
    @Lazy
    @Autowired(required = false)
    private com.holzyn.actor.shared.port.AgentRelationPort relationDynamicsService;

    /** 单轮互动好感增量（有来回的一轮里双方都发过言 → 各 +1，走既有钳制/事件/状态机）。 */
    static final int GROUP_PAIR_DELTA = 1;

    /** 世界回写（V1.2 M1：dialog 事件/位置/时间；开关关时 no-op） */
    @Lazy
    @Autowired(required = false)
    private com.holzyn.actor.shared.port.WorldDialogPort dialogWorldService;

    /**
     * 一轮群聊（SSE 串行流式逐角色回应）。
     *
     * @param projectId 项目 ID
     * @param userId    用户 ID
     * @param sessionId 会话 ID（须为群聊）
     * @param content   玩家发言（非空）
     * @param sink      SSE 输出口（群聊事件契约见类注释）
     */
    public void groupChat(Long projectId, Long userId, Long sessionId, String content, DialogueChatService.SseSink sink) {
        ActorDialogueSession session = sessionService.require(projectId, sessionId);
        if (!"group".equals(session.getType())) {
            throw new BizException(400, "仅群聊会话支持群聊发言");
        }
        // ① 玩家消息落库（短事务）
        messageService.appendUser(projectId, sessionId, content);
        // ② 历史（剔除刚落库的本轮发言——防「上一条」误判为自身）
        List<ActorDialogueMessage> history = messageService.listEntities(projectId, sessionId);
        if (!history.isEmpty() && "user".equals(history.get(history.size() - 1).getRole())) {
            history = history.subList(0, history.size() - 1);
        }
        // ③ 成员：清醒过滤（全员不清醒 → 仍按原名单 fail-open 兜底）
        List<DialogueGroupMemberVO> members = groupService.members(projectId, sessionId);
        List<DialogueGroupMemberVO> awake = groupService.awakeMembers(projectId, sessionId);
        List<DialogueGroupMemberVO> roster = awake.isEmpty() ? members : awake;
        if (roster.isEmpty()) {
            sink.send("error", Map.of("message", "群聊里还没有成员，先换场或拉人"));
            return;
        }
        // ④ 本轮发言计划（V1.3 修 D15）：不再「全员依次」，改为按贡献度择人 + 乱序 + 允许沉默
        List<String> allNames = members.stream().map(m -> m.characterName() == null
                ? nameOf(m.characterRef()) : m.characterName()).toList();
        String playerName = assembler == null ? "你" : playerNameOf(userId);
        List<DialogueGroupMemberVO> plan = planRound(roster, history, content);
        if (plan.isEmpty()) {
            plan = roster.subList(0, Math.min(MIN_REPLIES_PER_ROUND, roster.size()));
        }
        sink.send("meta", Map.of("sessionId", session.getId(), "type", "group", "total", plan.size()));
        List<ActorDialogueMessage> running = new ArrayList<>(history); // 本轮已产出回复追加，供后续成员看到
        int replied = 0, skipped = 0, failed = 0;
        boolean aborted = false;
        for (int i = 0; i < plan.size() && i < ROUND_MEMBER_CAP; i++) {
            DialogueGroupMemberVO member = plan.get(i);
            // 连选守卫：上一条群聊发言者与本人相同 → 跳过（防自言自语/复读）
            ActorDialogueMessage last = lastGroupMessage(running);
            if (last != null && member.characterRef().equals(last.getCharacterRef())) {
                skipped++;
                continue;
            }
            sink.send("group-member", Map.of("index", i + 1, "total", plan.size(),
                    "characterRef", member.characterRef(), "characterName", member.characterName()));
            DialogueContextAssembler.GroupTurnHint hint = turnHint(member, content, running, i == 0,
                    i == plan.size() - 1);
            Outcome out = streamMemberReply(projectId, userId, session, member, playerName,
                    content, running, allNames, sink, hint);
            if (out.aborted()) {
                aborted = true;
                break;
            }
            if (out.message() != null) {
                running.add(out.message());
                replied++;
            } else if (out.skippedDup()) {
                skipped++;
            } else {
                failed++;
            }
        }
        sink.send("done", Map.of("sessionId", session.getId(), "replied", replied,
                "skipped", skipped, "failed", failed, "aborted", aborted));
        // V1.1 修 P0-3：本轮真正来回过的 NPC 对 → 好感增量（此前群聊零写入，关系值恒等于种子值）
        applyGroupRelationDelta(projectId, history.size(), running);
        // M4 长对话滚动窗口自动摘要（done 后触发；超窗才发起 AI 摘要，零开销）
        if (summaryService != null) {
            try {
                summaryService.maybeSummarize(projectId, userId, sessionId);
            } catch (Exception e) {
                log.warn("[群聊] 自动摘要触发失败（fail-open，不影响本轮回复）: {}", e.getMessage());
            }
        }
        // V1.2 M1：群聊一轮 → 一条 dialog 汇总事件 + 位置/时间（开关开）
        onWorldRound(projectId, userId, session, roster, running);
    }

    /** V1.2 M1：把群聊本轮交给世界回写（摘要取本轮最后一条回复）。 */
    private void onWorldRound(Long projectId, Long userId, ActorDialogueSession session,
                              List<DialogueGroupMemberVO> roster, List<ActorDialogueMessage> running) {
        if (dialogWorldService == null || !dialogWorldService.enabled() || session == null) {
            return;
        }
        try {
            List<String> refs = roster.stream().map(DialogueGroupMemberVO::characterRef).toList();
            ActorDialogueMessage lastMsg = running == null || running.isEmpty()
                    ? null : running.get(running.size() - 1);
            String tail = lastMsg == null || lastMsg.getContent() == null ? "" : gistOf(lastMsg.getContent());
            String summary = "群聊（" + roster.size() + " 人在场）"
                    + (session.getLocationName() == null || session.getLocationName().isBlank()
                    ? "" : "于" + session.getLocationName()) + "：" + tail;
            com.holzyn.actor.shared.dto.WorldDialogRound round =
                    new com.holzyn.actor.shared.dto.WorldDialogRound("dialogue", projectId, userId,
                            session.getId(), "dialogue:" + session.getId(), session.getLocationId(),
                            session.getLocationName(), refs,
                            null, summary, lastMsg == null ? null : lastMsg.getId(), null,
                            session.getFrozenGameSecond(), null,
                            session.getFrozenGameSecond() != null, false, null, true);
            dialogWorldService.onPlayerRound(round);
        } catch (Exception e) {
            log.warn("[群聊] 世界回写失败（fail-open，不影响回复）: session={} : {}",
                    session.getId(), e.getMessage());
        }
    }

    /**
     * 群聊互动关系增量（V1.1 修 P0-3）。
     * <p>缺陷来源：群聊链路此前完全不写 {@code actor_character_relation}，16 对追踪里 14 对 Δ=0，
     * 「关系亲密度随互动史惯性演化」因此无法成立。此处只对<b>本轮双方都发过言</b>的 NPC 对给小额增量，
     * 走既有 {@link com.holzyn.actor.shared.port.AgentRelationPort#applyDialogPairDelta}
     * （双向对称 + 钳制 + 状态机 + 事件），不新增写入口、不新增表、零 AI 调用。</p>
     *
     * @param projectId  项目 ID
     * @param startIndex 历史长度（{@code running} 中下标小于它的属于本轮之前的旧消息）
     * @param running    本轮结束后的完整消息序列
     */
    private void applyGroupRelationDelta(Long projectId, int startIndex, List<ActorDialogueMessage> running) {
        if (relationDynamicsService == null || projectId == null || running == null || running.isEmpty()) {
            return;
        }
        Map<String, Integer> speaks = new LinkedHashMap<>();
        for (int i = Math.max(0, startIndex); i < running.size(); i++) {
            ActorDialogueMessage m = running.get(i);
            if (m == null || m.getCharacterRef() == null || m.getCharacterRef().isBlank()) {
                continue;
            }
            if (!"assistant".equals(m.getRole()) && !"group".equals(m.getRole())) {
                continue;
            }
            speaks.merge(m.getCharacterRef(), 1, Integer::sum);
        }
        // 只有一个人说话 → 没有「互相回应」，不加
        if (speaks.size() < 2) {
            return;
        }
        List<String> refs = new ArrayList<>(speaks.keySet());
        for (int i = 0; i < refs.size(); i++) {
            for (int j = i + 1; j < refs.size(); j++) {
                try {
                    relationDynamicsService.applyDialogPairDelta(projectId, refs.get(i), refs.get(j),
                            GROUP_PAIR_DELTA, "群聊互动：" + refs.get(i) + " ↔ " + refs.get(j));
                } catch (Exception e) {
                    log.warn("[群聊] 关系增量写入失败（fail-open）: {} ↔ {} : {}",
                            refs.get(i), refs.get(j), e.getMessage());
                }
            }
        }
    }

    /** 单成员回复结果。 */
    private record Outcome(ActorDialogueMessage message, boolean skippedDup, boolean aborted) {        static Outcome saved(ActorDialogueMessage m) {
            return new Outcome(m, false, false);
        }
        static Outcome dup() {
            return new Outcome(null, true, false);
        }
        static Outcome failed() {
            return new Outcome(null, false, false);
        }
        static Outcome abort() {
            return new Outcome(null, false, true);
        }
    }

    /**
     * 本轮发言计划（V1.3 修 D15：去节拍器）。
     *
     * <p>原实现「清醒成员全员依次」，四个人每轮按同一顺序各说一句，序列恒定——四轮下来
     * 唯一序列数是 1，读起来像打卡。这里改成真人围桌的规则：</p>
     * <ol>
     *   <li><b>点名必答</b>：玩家这轮提到谁的名字，谁一定开口，且排第一；</li>
     *   <li><b>贡献度择人</b>：没开过口的、隔了几轮没说的加权；刚说过、上一条就是他说的减权；</li>
     *   <li><b>人数有抖动</b>：按在场人数的 {@value #REPLY_RATIO} 取整后上下浮动一人，
     *       4 人时通常 2~4 人开口，其余人这轮沉默（沉默是正常的社交行为，不是故障）；</li>
     *   <li><b>顺序打乱</b>：除点名者外随机排序，避免「沈→林→小翠→周先生」的固定轮转。</li>
     * </ol>
     *
     * @param roster  清醒成员
     *
     * @param history 本轮之前的历史（用于判断谁刚说过话）
     *
     * @param content 玩家本轮发言（用于识别点名）
     *
     * @return 本轮计划发言的成员（顺序即发言顺序；至少 1 人）
     */
    List<DialogueGroupMemberVO> planRound(List<DialogueGroupMemberVO> roster,
                                          List<ActorDialogueMessage> history, String content) {
        if (roster == null || roster.isEmpty()) {
            return List.of();
        }
        if (roster.size() == 1) {
            return List.of(roster.get(0));
        }
        // ① 每个成员上次开口的位置（history 下标；没说过为 null）
        Map<String, Integer> lastSpokeAt = new LinkedHashMap<>();
        for (int i = 0; i < (history == null ? 0 : history.size()); i++) {
            ActorDialogueMessage m = history.get(i);
            if (m != null && m.getCharacterRef() != null && !m.getCharacterRef().isBlank()) {
                lastSpokeAt.put(m.getCharacterRef(), i);
            }
        }
        int horizon = history == null ? 0 : history.size();
        ActorDialogueMessage last = lastGroupMessage(history);
        String lastRef = last == null ? null : last.getCharacterRef();
        // ② 点名识别（玩家这轮提到谁）
        String addressedRef = null;
        for (DialogueGroupMemberVO m : roster) {
            String name = m.characterName() == null ? nameOf(m.characterRef()) : m.characterName();
            if (name != null && !name.isBlank() && content != null && content.contains(name)) {
                addressedRef = m.characterRef();
                break;
            }
        }
        // ③ 权重：没说过 > 隔了几轮 > 刚说过；上一条发言者最低
        TurnRng rng = new TurnRng(turnSeed(content, history, addressedRef));
        List<ScoredMember> scored = new ArrayList<>();
        for (DialogueGroupMemberVO m : roster) {
            double w = 1.0 + rng.nextDouble() * 0.8;
            Integer at = lastSpokeAt.get(m.characterRef());
            if (at == null) {
                w += 1.2;
            } else if (horizon - at <= 2) {
                w -= 1.0;
            }
            if (m.characterRef().equals(lastRef)) {
                w -= 1.5;
            }
            if (m.characterRef().equals(addressedRef)) {
                w += 10;
            }
            scored.add(new ScoredMember(m, w));
        }
        scored.sort((a, b) -> Double.compare(b.weight(), a.weight()));
        // ④ 人数：比例取整后 ±1，夹在 [2, cap] 内
        int cap = Math.min(MAX_REPLIES_PER_ROUND, roster.size());
        int base = (int) Math.round(roster.size() * REPLY_RATIO);
        int k = base + rng.nextInt(3) - 1;
        k = Math.max(MIN_REPLIES_PER_ROUND, Math.min(cap, k));
        if (addressedRef != null) {
            k = Math.max(2, Math.min(cap, Math.max(k, base)));
        }
        List<DialogueGroupMemberVO> picked = new ArrayList<>();
        for (int i = 0; i < k && i < scored.size(); i++) {
            picked.add(scored.get(i).member());
        }
        // ⑤ 顺序：点名者第一，其余打乱（固定轮转正是要被打散的东西）
        DialogueGroupMemberVO first = null;
        if (addressedRef != null) {
            for (DialogueGroupMemberVO m : picked) {
                if (m.characterRef().equals(addressedRef)) {
                    first = m;
                    break;
                }
            }
        }
        if (first == null) {
            first = picked.get(0);
        }
        picked.remove(first);
        shuffle(picked, rng);
        List<DialogueGroupMemberVO> plan = new ArrayList<>();
        plan.add(first);
        plan.addAll(picked);
        log.debug("[群聊] 本轮发言计划：{}（点名={}）", plan.stream()
                .map(m -> m.characterName()).toList(), addressedRef);
        return plan;
    }

    /**
     * 本轮随机种子（V1.3）：由「玩家发言 + 历史长度 + 上一条发言者」派生。
     *
     * <p>为什么不用 {@code new Random()}：架构守卫（R17）不允许世界推进路径出现无种子随机源；
     * 用当轮内容派生种子，既保证同一轮可复现（测试稳定），又让每一轮的人数/顺序随对话内容变化
     * ——这正是要打散的「固定轮转」。</p>
     */
    private static int turnSeed(String content, List<ActorDialogueMessage> history, String addressedRef) {
        int h = 17;
        if (content != null) {
            for (int i = 0; i < content.length(); i++) {
                h = h * 31 + content.charAt(i);
            }
        }
        h = h * 31 + (history == null ? 0 : history.size());
        if (addressedRef != null) {
            h = h * 31 + addressedRef.hashCode();
        }
        return h;
    }

    /** 就地洗牌（Fisher–Yates，种子来自 {@link TurnRng}）。 */
    private static <T> void shuffle(List<T> list, TurnRng rng) {
        for (int i = list.size() - 1; i > 0; i--) {
            int j = rng.nextInt(i + 1);
            T tmp = list.get(i);
            list.set(i, list.get(j));
            list.set(j, tmp);
        }
    }

    /**
     * 轮内确定性随机源（线性同余；零依赖、无 {@code java.util.Random}）。
     *
     * <p>只用于「这一轮让几个人开口、按什么顺序」这种表现层抖动，不参与世界演化，
     * 因此不需要加密强度，只需要同参同值、可复现。</p>
     */
    private static final class TurnRng {
        private int state;

        TurnRng(int seed) {
            this.state = seed == 0 ? 0x9E3779B9 : seed;
        }

        /** 0 ≤ x &lt; 1 */
        double nextDouble() {
            return (nextInt(1 << 24) & 0xFFFFFF) / (double) (1 << 24);
        }

        /** 0 ≤ x &lt; bound（bound ≤ 0 返回 0） */
        int nextInt(int bound) {
            if (bound <= 0) {
                return 0;
            }
            state = state * 1103515245 + 12345;
            return Math.floorMod(state >>> 8, bound);
        }
    }

    /**
     * 本轮提示（D15/D13）：告诉上下文装配器「这一轮该接谁」「能不能多说两句」。
     *
     * <p>首个发言者永远先接玩家；后续发言者有六成概率去接刚说话的那个角色（NPC 互相搭话），
     * 四成仍回玩家——这比「四个人依次答玩家」更像一桌人在聊天。</p>
     */
    private DialogueContextAssembler.GroupTurnHint turnHint(DialogueGroupMemberVO member, String content,
                                                            List<ActorDialogueMessage> running, boolean first,
                                                            boolean last) {
        String name = member.characterName() == null ? nameOf(member.characterRef()) : member.characterName();
        boolean addressed = content != null && name != null && !name.isBlank() && content.contains(name);
        String focus = null;
        if (!first) {
            ActorDialogueMessage prev = lastGroupMessage(running);
            if (prev != null && prev.getCharacterRef() != null
                    && !prev.getCharacterRef().equals(member.characterRef())) {
                TurnRng rng = new TurnRng(member.characterRef().hashCode() * 31
                        + (content == null ? 0 : content.hashCode()) + running.size());
                if (rng.nextDouble() < 0.6) {
                    focus = nameOf(prev.getCharacterRef());
                }
            }
        }
        // 每轮至多一人可「多说两句」：固定给最后一位，制造长短错落
        return new DialogueContextAssembler.GroupTurnHint(addressed, focus, last && !first);
    }

    /** 带权重的候选成员（发言计划用）。 */
    private record ScoredMember(DialogueGroupMemberVO member, double weight) {
    }

    /**
     * 单成员独立 AI 调用（串行流式生成 → 无进展检测 → 用量记账 → 落库）。
     * <p>失败 fail-open（F2）：单成员 error 事件，整轮继续。</p>
     */
    private Outcome streamMemberReply(Long projectId, Long userId, ActorDialogueSession session,
                                      DialogueGroupMemberVO member, String playerName, String content,
                                      List<ActorDialogueMessage> running, List<String> allNames,
                                      DialogueChatService.SseSink sink,
                                      DialogueContextAssembler.GroupTurnHint hint) {
        // 上下文装配（本人 L0 稳定前缀 + 群聊 L1 动态段 + 本轮「接谁」提示）
        DialogueContextAssembler.ComposedContext ctx;
        try {
            ctx = hint == null
                    ? assembler.composeGroup(projectId, userId, session, member.characterRef(),
                            member.characterName(), playerName, allNames, content, running)
                    : assembler.composeGroup(projectId, userId, session, member.characterRef(),
                            member.characterName(), playerName, allNames, content, running, hint);
        } catch (Exception e) {
            log.warn("[群聊] 上下文装配失败，降级最小上下文: {}", e.getMessage());
            ctx = new DialogueContextAssembler.ComposedContext(
                    "你是" + member.characterName() + "，绝不能跳出角色。", "【本轮】" + content);
        }
        // 2026-11-04 实测（群聊）：ctx.system() 是每角色恒定的角色卡段，按 system 交给网关会被整体
        // 后置到最后一条 user 末尾——群聊 prompt 末尾 2,250 字符全是卡，可缓存前缀只剩统一 system+契约，
        // 实测命中率被压到 44%。合并成单条 user 后，卡段进入「static 前缀 + 卡段」的长前缀。
        String cardPart = ctx.system() == null || ctx.system().isBlank() ? "" : ctx.system() + "\n\n";
        AiChatRequest request = new AiChatRequest(null,
                List.of(new AiChatRequest.ChatMessage("user", cardPart + (ctx.user() == null ? "" : ctx.user()))),
                promptCatalog.temperatureOf(SCENE_GROUP_REPLY),
                promptCatalog.maxOutputTokensOf(SCENE_GROUP_REPLY), false);
        StringBuilder answer = new StringBuilder();
        boolean[] broken = {false};
        AiUsage[] usage = {null};
        try {
            traceContextPort.traceScope(SCENE_GROUP_REPLY, NpcRefs.idOf(member.characterRef()), () -> {
                aiChatGateway.chatCompletionStream(userId, projectId, null, request,
                        delta -> {
                            if (broken[0]) {
                                return;
                            }
                            answer.append(delta);
                            if (!sink.send("token", Map.of("delta", delta, "characterRef", member.characterRef()))) {
                                broken[0] = true;
                            }
                        }, (AiUsage u) -> usage[0] = u);
            });
        } catch (Exception e) {
            String msg = e instanceof AiCallException ae && ae.getMessage() != null
                    ? ae.getMessage() : "回复生成失败：" + (e.getMessage() == null ? "未知错误" : e.getMessage());
            log.warn("[群聊] 成员回复失败（跳过继续）: ref={} : {}", member.characterRef(), e.getMessage());
            sink.send("error", Map.of("memberRef", member.characterRef(), "message", msg));
            return Outcome.failed();
        }
        // 停止语义：连接已断开 → 终止整轮（不落库）
        if (broken[0]) {
            log.info("[群聊] 连接已断开（用户停止），本轮终止不落库: session={}", session.getId());
            return Outcome.abort();
        }
        String text = answer.toString().trim();
        if (text.isBlank()) {
            log.warn("[群聊] 成员回复为空（跳过）: ref={}", member.characterRef());
            sink.send("error", Map.of("memberRef", member.characterRef(), "message", "回复为空"));
            return Outcome.failed();
        }
        // V1.3 修 D13/D16：生成后二次清洗（照抄别人的子句剪掉、整场动作旁白限量），
        // 清洗结果与流式内容不同时推 replace 事件让前端替换气泡文本。
        String cleaned = cleanReply(text, running, member, content);
        if (cleaned.isBlank()) {
            log.info("[群聊] 成员回复整句都是照抄他人（剪枝后为空），跳过不落库: ref={} 原文={}",
                    member.characterRef(), text);
            return Outcome.dup();
        }
        if (!cleaned.equals(text)) {
            log.info("[群聊] 成员回复已剪去照抄片段/重复旁白: ref={} 原={} 新={}",
                    member.characterRef(), text, cleaned);
            sink.send("group-member-replace", Map.of("characterRef", member.characterRef(),
                    "characterName", member.characterName() == null ? "" : member.characterName(),
                    "content", cleaned));
            text = cleaned;
        }
        // 无进展检测：与最近一条群聊消息 Dice 重叠 ≥ 阈值 → 跳过不落库（防复读/空转）
        ActorDialogueMessage last = lastGroupMessage(running);
        if (last != null && MemoryDedup.overlapScore(text, last.getContent()) >= NO_PROGRESS_DICE) {
            log.info("[群聊] 无进展（与上一条高度重复），跳过不落库: ref={}", member.characterRef());
            return Outcome.dup();
        }
        // M5 用量记账（scene=dialogue_group_chat；失败仅告警不阻断）
        recordUsage(userId, projectId, member, request, text, usage[0]);
        // 落库 + 单成员完成
        try {
            ActorDialogueMessage saved = messageService.appendGroup(projectId, session.getId(),
                    member.characterRef(), text, null);
            Map<String, Object> done = new LinkedHashMap<>();
            done.put("messageId", saved.getId());
            done.put("content", text);
            done.put("characterRef", member.characterRef());
            done.put("characterName", member.characterName());
            done.put("seq", saved.getSeq());
            sink.send("group-member-done", done);
            return Outcome.saved(saved);
        } catch (Exception e) {
            log.warn("[群聊] 回复落库失败（回答已生成，跳过落库）: {}", e.getMessage());
            sink.send("group-member-done", Map.of("content", text,
                    "characterRef", member.characterRef(), "characterName", member.characterName()));
            return Outcome.saved(null);
        }
    }

    /**
     * 回复清洗（V1.3 修 D13/D16，纯文本、零 AI）。
     *
     * <p>两层：</p>
     * <ol>
     *   <li><b>照抄剪枝</b>：与最近其他角色发言存在 ≥ {@value #ECHO_MIN_RUN} 字连续重合的子句整句删掉
     *       ——prompt 已经禁止复述，但实测模型仍会把上一句换个称呼搬过来；剪掉比留下回声好。</li>
     *   <li><b>动作旁白限量</b>：若最近两条群聊发言都以「（…）」动作开头，本条的段首动作也去掉，
     *       避免整场每句都是「（放下茶碗）…」。</li>
     * </ol>
     *
     * @param text    原始生成文本
     *
     * @param running 本轮之前 + 本轮已产出的消息
     *
     * @param member  当前发言成员
     *
     * @return 清洗后的文本（可能为空串=整句都是别人的话）
     */
    String cleanReply(String text, List<ActorDialogueMessage> running, DialogueGroupMemberVO member) {
        return cleanReply(text, running, member, null);
    }

    /**
     * 回复清洗（带玩家本轮发言版本）。
     *
     * <p>把玩家这轮说的话也纳入「不许照抄」的来源：实测有角色开口就是复读玩家的整句
     * （「几位都在啊，今儿这雨下得怪。」原样搬一遍再加半句自己的），读起来像回声。</p>
     *
     * @param text        原始生成文本
     *
     * @param running     本轮之前 + 本轮已产出的消息
     *
     * @param member      当前发言成员
     *
     * @param playerLine  玩家本轮发言（可空）
     *
     * @return 清洗后的文本（可能为空串=整句都是别人的话）
     */
    String cleanReply(String text, List<ActorDialogueMessage> running, DialogueGroupMemberVO member,
                      String playerLine) {
        if (text == null || text.isBlank()) {
            return "";
        }
        List<String> others = new ArrayList<>();
        if (playerLine != null && !playerLine.isBlank()) {
            others.add(playerLine);
        }
        int from = Math.max(0, (running == null ? 0 : running.size()) - 12);
        for (int i = from; i < (running == null ? 0 : running.size()); i++) {
            ActorDialogueMessage m = running.get(i);
            if (m == null || m.getContent() == null || m.getContent().isBlank()) {
                continue;
            }
            if (!("group".equals(m.getRole()) || "assistant".equals(m.getRole()))) {
                continue;
            }
            if (member.characterRef() != null && member.characterRef().equals(m.getCharacterRef())) {
                continue;
            }
            others.add(m.getContent());
        }
        String out = com.holzyn.actor.shared.util.TextEcho
                .stripEchoedClauses(text, others, ECHO_MIN_RUN);
        return stripRecurringAction(out, running);
    }

    /**
     * 段首动作旁白限量：最近两条群聊发言都带段首「（…）」时，去掉本条段首动作。
     */
    private String stripRecurringAction(String text, List<ActorDialogueMessage> running) {
        if (text == null || text.isBlank()) {
            return "";
        }
        String trimmed = text.trim();
        if (!trimmed.startsWith("（") && !trimmed.startsWith("(")) {
            return trimmed;
        }
        int close = trimmed.indexOf('）');
        int closeAscii = trimmed.indexOf(')');
        int end = close > 0 ? close : closeAscii;
        if (end <= 0 || end > 40) {
            return trimmed;
        }
        // 最近两条角色发言的段首是否也带动作
        int withAction = 0;
        int seen = 0;
        for (int i = (running == null ? 0 : running.size()) - 1; i >= 0 && seen < 2; i--) {
            ActorDialogueMessage m = running.get(i);
            if (m == null || m.getContent() == null || m.getContent().isBlank()) {
                continue;
            }
            if (!("group".equals(m.getRole()) || "assistant".equals(m.getRole()))) {
                continue;
            }
            seen++;
            String c = m.getContent().trim();
            if (c.startsWith("（") || c.startsWith("(")) {
                withAction++;
            }
        }
        if (withAction < 2) {
            return trimmed;
        }
        String rest = trimmed.substring(end + 1).trim();
        return rest.length() < 6 ? trimmed : rest;
    }

    /** 最近一条群聊/角色消息（空返回 null）。 */
    private ActorDialogueMessage lastGroupMessage(List<ActorDialogueMessage> list) {
        if (list == null) {
            return null;
        }
        for (int i = list.size() - 1; i >= 0; i--) {
            ActorDialogueMessage m = list.get(i);
            if (m == null || m.getContent() == null || m.getContent().isBlank()) {
                continue;
            }
            if ("group".equals(m.getRole()) || "assistant".equals(m.getRole())) {
                return m;
            }
        }
        return null;
    }

    /** 用量记账（M5：复用 {@link UsageMeter}，scene=dialogue_group_chat；失败仅告警）。 */
    private void recordUsage(Long userId, Long projectId, DialogueGroupMemberVO member,
                             AiChatRequest request, String answer, AiUsage usage) {
        if (usageLogService == null) {
            return;
        }
        try {
            Integer in = usage != null && usage.promptTokens() != null ? usage.promptTokens()
                    : TokenEstimator.estimatePromptTokens(request.messages());
            Integer out = usage != null && usage.completionTokens() != null ? usage.completionTokens()
                    : TokenEstimator.estimateTokens(answer);
            usageLogService.record(new AiUsageRecord(userId, projectId, NpcRefs.idOf(member.characterRef()),
                    null, null, SCENE_USAGE_GROUP, in, out, usage == null ? null : usage.cacheHitTokens(),
                    usage == null ? null : usage.cacheMissTokens(), null));
        } catch (Exception e) {
            log.warn("[群聊] 用量记账失败（忽略，不影响回复）: {}", e.getMessage());
        }
    }

    /**
     * 单句大意（≤24 字）：去掉段首动作括号，跳过开头碎句（V1.3 修 D20 / D35）。
     */
    private static String gistOf(String text) {
        return com.holzyn.actor.shared.util.TextGist.of(text);
    }

    /** 玩家名（关系服务读取失败回退「你」）。 */
    private String playerNameOf(Long userId) {        if (relationService == null) {
            return "你";
        }
        try {
            String name = relationService.playerNameOf(userId);
            return name == null || name.isBlank() ? "你" : name;
        } catch (Exception e) {
            return "你";
        }
    }

    /** 角色名（主表直查；失败返回「角色」）。 */
    private String nameOf(String characterRef) {
        if (characterQueryPort == null || characterRef == null) {
            return "角色";
        }
        try {
            Long id = NpcRefs.idOf(characterRef);
            if (id == null) {
                return "角色";
            }
            String n = characterQueryPort.nameOf(id);
            return n == null || n.isBlank() ? "角色" : n;
        } catch (Exception e) {
            return "角色";
        }
    }
}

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
import com.holzyn.actor.shared.dto.ai.AiChatRequest;
import com.holzyn.actor.shared.dto.ai.AiUsage;
import com.holzyn.actor.shared.util.DialogueFormat;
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
import com.holzyn.actor.shared.dto.ai.AiUsageRecord;
import com.holzyn.actor.shared.port.UsageMeter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import com.holzyn.actor.domain.dialogue.service.DialogueGroupService;
import com.holzyn.actor.domain.dialogue.service.DialogueMessageService;
import com.holzyn.actor.domain.dialogue.service.DialogueSessionService;

/**
 * Group chat reply orchestration. Contains AI calls, so it must never carry {@code @Transactional}.
 *
 * A player turn is answered by a subset of the awake roster picked by contribution, so members may
 * stay silent, speak out of order, or answer each other. Every reply is its own AI call with its own
 * context (own card + scene + gist of the last turn + group history), streamed one after another.
 *
 * Guards: asleep members are skipped; the member who spoke last is skipped to prevent monologue
 * loops; a reply overlapping the previous group message by at least {@value #NO_PROGRESS_DICE} Dice
 * is dropped instead of stored; a round is capped at {@value #ROUND_MEMBER_CAP} replies; one member
 * failing only fails that member and the round continues; a dropped connection aborts the round
 * before anything is stored.
 *
 * SSE contract: {@code meta} -> per member {@code group-member} -> {@code token}* ->
 * {@code group-member-done} or {@code group-member-error} -> one closing {@code done}. A member
 * error is deliberately not {@code error}: that event is terminal for the client and would abort
 * the whole round on a single member failure.
 *
 * Persisting is delegated to {@link DialogueMessageService} (short transactions) and roster reads
 * to {@link DialogueGroupService} (no AI).
 */
@Slf4j
@Service
public class DialogueGroupChatService {

    /** Trace scene code for a per-character reply. */
    public static final String SCENE_GROUP_REPLY = "dialogue_group_reply";

    /** Usage scene code, kept distinct from the trace scene so both dimensions stay readable. */
    public static final String SCENE_USAGE_GROUP = "dialogue_group_chat";

    /** Hard budget of member replies per round. */
    static final int ROUND_MEMBER_CAP = 6;

    /**
     * Upper bound of members that actually speak in one round. A round of four people answering in
     * the same order every time reads like a metronome; a real table has two or three join in and
     * the rest simply listen.
     */
    static final int MAX_REPLIES_PER_ROUND = 4;

    /** Share of the roster expected to speak (about three out of four). */
    static final double REPLY_RATIO = 0.65;

    /** Floor of speakers per round; two is the least that feels like a back and forth. */
    static final int MIN_REPLIES_PER_ROUND = 2;

    /** Dice overlap above which a reply repeats the previous group message and is dropped. */
    static final double NO_PROGRESS_DICE = 0.9;

    /** Longest verbatim run tolerated across speakers; same scale as {@code TextEcho.DEFAULT_MIN_RUN}. */
    static final int ECHO_MIN_RUN = 12;

    /**
     * Prompt labels the model sometimes echoes back inside brackets. The dialogue format reads a
     * bracketed unit as a thought, so an echoed {@code [This turn]} would be stored as the whole
     * reply and reach the player as an empty bubble. These are scaffolding, never dialogue.
     */
    static final Set<String> PROMPT_MARKER_LABELS = Set.of(
            "this turn", "turn", "scene", "current scene", "current state", "reply");

    /** Session service; validates session ownership and type. */
    @Lazy
    @Autowired(required = false)
    private DialogueSessionService sessionService;

    /** Message service; every write goes through its short transactions. */
    @Autowired(required = false)
    private DialogueMessageService messageService;

    /** Roster service; scene members and the awake filter. */
    @Lazy
    @Autowired(required = false)
    private DialogueGroupService groupService;

    /** Context assembler. */
    @Lazy
    @Autowired(required = false)
    private DialogueContextAssembler assembler;

    /** Relation service; resolves the player's display name. */
    @Lazy
    @Autowired(required = false)
    private DialogueRelationService relationService;

    /** Rolling window summarizer, fired after a round once history exceeds the window. */
    @Lazy
    @Autowired(required = false)
    private DialogueSummaryService summaryService;

    /** Usage ledger, scene = {@link #SCENE_USAGE_GROUP}. */
    @Autowired
    private UsageMeter usageLogService;

    /** Decision trace context. */
    @Autowired
    private TraceContextPort traceContextPort;

    /** Prompt catalog. */
    @Autowired
    private PromptCatalog promptCatalog;

    /** Streaming AI gateway. */
    @Lazy
    @Autowired
    private AiGateway aiChatGateway;

    /** Character names, resolved through the character contract instead of the repository. */
    @Autowired
    private CharacterQueryPort characterQueryPort;

    /** World output language, deciding the bracket shapes of a stored reply; null keeps Chinese. */
    private com.holzyn.actor.shared.port.world.WorldSettingPort worldSettingPort;

    /** Required setter: the port is always wired, and a constructor change would break every construction point. */
    @org.springframework.beans.factory.annotation.Autowired
    public void setWorldSettingPort(com.holzyn.actor.shared.port.world.WorldSettingPort port) {
        this.worldSettingPort = port;
    }

    /** World output language of a project, Chinese when the setting cannot be read. */
    private com.holzyn.actor.shared.view.ContentLanguage contentLanguageOf(Long projectId) {
        if (worldSettingPort == null || projectId == null) {
            return com.holzyn.actor.shared.view.ContentLanguage.DEFAULT;
        }
        try {
            return worldSettingPort.contentLanguage(projectId);
        } catch (RuntimeException e) {
            return com.holzyn.actor.shared.view.ContentLanguage.DEFAULT;
        }
    }

    /** Relation dynamics; a null port means no relation delta is written. */
    @Lazy
    @Autowired
    private com.holzyn.actor.shared.port.agent.AgentRelationPort relationDynamicsService;

    /** Affinity added to each pair that both spoke in the same round; clamping stays in the port. */
    static final int GROUP_PAIR_DELTA = 1;

    /** World write-back; a no-op while its switch is off. */
    @Lazy
    @Autowired
    private com.holzyn.actor.shared.port.world.WorldDialogPort dialogWorldService;

    /** One group round: members answer in turn, each streamed to the client as it is produced. */
    public void groupChat(Long projectId, Long userId, Long sessionId, String content, DialogueChatService.SseSink sink) {
        ActorDialogueSession session = sessionService.require(projectId, sessionId);
        if (!"group".equals(session.getType())) {
            throw new BizException(400, "仅群聊会话支持群聊发言");
        }
        // Player line is stored first, then read back as history.
        messageService.appendUser(projectId, sessionId, content);
        // Drop the just-stored player line so it cannot be mistaken for the previous speaker.
        List<ActorDialogueMessage> history = messageService.listEntities(projectId, sessionId);
        if (!history.isEmpty() && "user".equals(history.get(history.size() - 1).getRole())) {
            history = history.subList(0, history.size() - 1);
        }
        // Awake roster; when everyone is asleep the full roster answers anyway.
        List<DialogueGroupMemberVO> members = groupService.members(projectId, sessionId);
        List<DialogueGroupMemberVO> awake = groupService.awakeMembers(projectId, sessionId);
        List<DialogueGroupMemberVO> roster = awake.isEmpty() ? members : awake;
        if (roster.isEmpty()) {
            sink.send("error", Map.of("message", "群聊里还没有成员，先换场或拉人"));
            return;
        }
        // Speaking plan: contribution-weighted picks, shuffled order, silence allowed.
        List<String> allNames = members.stream().map(m -> m.characterName() == null
                ? nameOf(m.characterRef()) : m.characterName()).toList();
        String playerName = assembler == null ? "你" : playerNameOf(userId);
        List<DialogueGroupMemberVO> plan = planRound(roster, history, content);
        if (plan.isEmpty()) {
            plan = roster.subList(0, Math.min(MIN_REPLIES_PER_ROUND, roster.size()));
        }
        sink.send("meta", Map.of("sessionId", session.getId(), "type", "group", "total", plan.size()));
        List<ActorDialogueMessage> running = new ArrayList<>(history); // replies of this round, visible to later members
        int replied = 0, skipped = 0, failed = 0;
        boolean aborted = false;
        for (int i = 0; i < plan.size() && i < ROUND_MEMBER_CAP; i++) {
            DialogueGroupMemberVO member = plan.get(i);
            // Consecutive-speaker guard: the same member cannot answer twice in a row.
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
        // Affinity delta for pairs that actually exchanged turns this round.
        applyGroupRelationDelta(projectId, history.size(), running);
        // Rolling-window summary, only started once the history is over the window.
        if (summaryService != null) {
            try {
                summaryService.maybeSummarize(projectId, userId, sessionId);
            } catch (Exception e) {
                log.warn("[群聊] 自动摘要触发失败（fail-open，不影响本轮回复）: {}", e.getMessage());
            }
        }
        // One aggregated dialog event for the world write-back.
        onWorldRound(projectId, userId, session, roster, running);
    }

    /** Hands the round to the world write-back, summarizing with the last reply of the round. */
    private void onWorldRound(Long projectId, Long userId, ActorDialogueSession session,
                              List<DialogueGroupMemberVO> roster, List<ActorDialogueMessage> running) {
        if (!dialogWorldService.enabled() || session == null) {
            return;
        }
        try {
            List<String> refs = roster.stream().map(DialogueGroupMemberVO::characterRef).toList();
            ActorDialogueMessage lastMsg = running == null || running.isEmpty()
                    ? null : running.get(running.size() - 1);
            String tail = lastMsg == null || lastMsg.getContent() == null ? ""
                    : gistOf(DialogueFormat.speechOnly(lastMsg.getContent()));
            String summary = "群聊（" + roster.size() + " 人在场）"
                    + (session.getLocationName() == null || session.getLocationName().isBlank()
                    ? "" : "于" + session.getLocationName()) + "：" + tail;
            com.holzyn.actor.shared.dto.world.WorldDialogRound round =
                    new com.holzyn.actor.shared.dto.world.WorldDialogRound("dialogue", projectId, userId,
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
     * Affinity delta for group chat. The group path used to write no relation rows at all, so
     * tracked pairs kept their seed value forever and "affinity drifts with shared history" could
     * not hold. Only pairs where both sides spoke this round get the delta, applied through the
     * existing port (symmetric, clamped, event-emitting): no new writer, no new table, no AI call.
     */
    private void applyGroupRelationDelta(Long projectId, int startIndex, List<ActorDialogueMessage> running) {
        if (projectId == null || running == null || running.isEmpty()) {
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
        // A single speaker has nobody to answer, so there is no pair.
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

    /** Outcome of one member's reply. */
    private record Outcome(ActorDialogueMessage message, boolean skippedDup, boolean aborted) {
        static Outcome saved(ActorDialogueMessage m) {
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
     * Picks who speaks this round, and in what order.
     *
     * Rules, mirroring a real table: whoever the player names always answers and answers first;
     * members who never spoke, or have been quiet for a few turns, are weighted up, while the one who
     * just spoke is weighted down; the number of speakers wobbles around {@value #REPLY_RATIO} of the
     * roster, so silence stays normal instead of looking like a fault; and everyone but the addressed
     * member is shuffled so the same rotation cannot repeat.
     */
    List<DialogueGroupMemberVO> planRound(List<DialogueGroupMemberVO> roster,
                                          List<ActorDialogueMessage> history, String content) {
        if (roster == null || roster.isEmpty()) {
            return List.of();
        }
        if (roster.size() == 1) {
            return List.of(roster.get(0));
        }
        // Where each member last spoke, as a history index; absent means never.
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
        // Who the player addressed by name, if anyone.
        String addressedRef = null;
        for (DialogueGroupMemberVO m : roster) {
            String name = m.characterName() == null ? nameOf(m.characterRef()) : m.characterName();
            if (name != null && !name.isBlank() && content != null && content.contains(name)) {
                addressedRef = m.characterRef();
                break;
            }
        }
        // Weights: never spoke beats long quiet beats just spoke; the last speaker ranks lowest.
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
        // Speaker count: ratio rounded, then wobbled by one and clamped to the round budget.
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
        // Order: the addressed member leads, everyone else is shuffled to break the fixed rotation.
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
     * Seed for one round, derived from the player line, the history length and who spoke last.
     *
     * A seeded generator instead of {@code new Random()}: unseeded randomness is not allowed on world
     * advance paths, and deriving from the turn keeps a round reproducible in tests while still
     * varying head count and order with the conversation.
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

    /** In-place Fisher-Yates shuffle driven by {@link TurnRng}. */
    private static <T> void shuffle(List<T> list, TurnRng rng) {
        for (int i = list.size() - 1; i > 0; i--) {
            int j = rng.nextInt(i + 1);
            T tmp = list.get(i);
            list.set(i, list.get(j));
            list.set(j, tmp);
        }
    }

    /**
     * Deterministic per-round generator (linear congruential, no {@code java.util.Random}).
     *
     * Only used for presentation-level jitter such as how many members speak and in which order; it
     * never touches world evolution, so reproducible values matter far more than statistical quality.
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

        /** 0 ≤ x &lt; bound; a non-positive bound yields 0. */
        int nextInt(int bound) {
            if (bound <= 0) {
                return 0;
            }
            state = state * 1103515245 + 12345;
            return Math.floorMod(state >>> 8, bound);
        }
    }

    /**
     * Per-turn hint telling the assembler whom this member should answer and whether it may ramble.
     *
     * The first speaker always picks up the player; later speakers answer the previous character six
     * times out of ten and the player otherwise, which reads far more like one table talking than
     * four people answering the player in turn.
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
        // At most one member per round gets to say more: the last one, for uneven length.
        return new DialogueContextAssembler.GroupTurnHint(addressed, focus, last && !first);
    }

    /** Candidate member with its selection weight. */
    private record ScoredMember(DialogueGroupMemberVO member, double weight) {
    }

    /**
     * One member's own AI call: stream, then progress check, usage, persist. A failure only fails
     * this member and the round continues.
     */
    private Outcome streamMemberReply(Long projectId, Long userId, ActorDialogueSession session,
                                      DialogueGroupMemberVO member, String playerName, String content,
                                      List<ActorDialogueMessage> running, List<String> allNames,
                                      DialogueChatService.SseSink sink,
                                      DialogueContextAssembler.GroupTurnHint hint) {
        // Assembled context: the member's stable prefix plus the group's dynamic part and turn hint.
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
                    com.holzyn.actor.shared.util.PromptPhrases.stayInCharacter(member.characterName()),
                    "[This turn] " + content);
        }
        // The card is constant per character, so sending it as a separate system message pushes the
        // whole card behind the last user block and leaves only the shared prefix cacheable. Merging
        // both into one user message keeps card and prefix in a single long cacheable head.
        String cardPart = ctx.system() == null || ctx.system().isBlank() ? "" : ctx.system() + "\n\n";
        AiChatRequest request = new AiChatRequest(null,
                List.of(new AiChatRequest.ChatMessage("user", cardPart + (ctx.user() == null ? "" : ctx.user()))),
                promptCatalog.temperatureOf(SCENE_GROUP_REPLY),
                promptCatalog.maxOutputTokensOf(SCENE_GROUP_REPLY), false);
        StringBuilder answer = new StringBuilder();
        boolean[] broken = {false};
        AiUsage[] usage = {null};
        long startedAt = System.nanoTime();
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
            sink.send("group-member-error", Map.of("memberRef", member.characterRef(), "message", msg));
            return Outcome.failed();
        }
        // Stop semantics: a dropped connection aborts the round and nothing is stored.
        if (broken[0]) {
            log.info("[群聊] 连接已断开（用户停止），本轮终止不落库: session={}", session.getId());
            return Outcome.abort();
        }
        String text = answer.toString().trim();
        if (text.isBlank()) {
            log.warn("[群聊] 成员回复为空（跳过）: ref={}", member.characterRef());
            sink.send("group-member-error", Map.of("memberRef", member.characterRef(), "message", "回复为空"));
            return Outcome.failed();
        }
        // Second pass after generation: echoed clauses are cut and repeated action openers are
        // limited. When the result differs from what was streamed, the client gets a replace event.
        String cleaned = cleanReply(text, running, member, content);
        if (cleaned.isBlank()) {
            log.info("[群聊] 成员回复整句都是照抄他人（剪枝后为空），跳过不落库: ref={} 原文={}",
                    member.characterRef(), text);
            return Outcome.dup();
        }
        // A bubble with no speech is not a reply: the model sometimes answers with a truncated
        // gesture or an echoed prompt label instead of a line. Storing it shows an empty bubble to
        // the player, so the turn is released to another member instead.
        if (DialogueFormat.speechOnly(cleaned).isBlank()) {
            log.info("[群聊] 成员回复没有说话内容（只有动作或提示标记），跳过不落库: ref={} 原文={}",
                    member.characterRef(), DialogueFormat.normalize(cleaned));
            return Outcome.dup();
        }
        // Canonical form on save: one kind of content per line, in the world's bracket shapes.
        String canonical = DialogueFormat.normalize(cleaned, contentLanguageOf(projectId));
        if (!canonical.equals(text)) {
            log.info("[群聊] 成员回复已剪去照抄片段/重复旁白: ref={} 原={} 新={}",
                    member.characterRef(), text, canonical);
            sink.send("group-member-replace", Map.of("characterRef", member.characterRef(),
                    "characterName", member.characterName() == null ? "" : member.characterName(),
                    "content", canonical));
            text = canonical;
        }
        // Progress check: repeating the previous group message too closely is dropped, not stored.
        ActorDialogueMessage last = lastGroupMessage(running);
        if (last != null && MemoryDedup.overlapScore(DialogueFormat.speechOnly(text),
                DialogueFormat.speechOnly(last.getContent())) >= NO_PROGRESS_DICE) {
            log.info("[群聊] 无进展（与上一条高度重复），跳过不落库: ref={}", member.characterRef());
            return Outcome.dup();
        }
        // Latency is measured here because the gateway reports tokens only; without it the usage page
        // would show a zero duration for every group reply.
        int elapsedMs = (int) Math.min(Integer.MAX_VALUE, (System.nanoTime() - startedAt) / 1_000_000L);
        // Usage bookkeeping; a failure is logged and never blocks the reply.
        recordUsage(userId, projectId, member, request, text, usage[0], elapsedMs);
        // Persist, then close this member.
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
     * Cleans a reply before it is stored: echoed clauses are dropped and repeated action openers are
     * limited. Pure text, no AI. A blank result means the whole reply was somebody else's words.
     *
     * The prompt already forbids parroting, yet models still restate the previous line under another
     * name, and leaving the echo in reads worse than cutting it.
     */
    String cleanReply(String text, List<ActorDialogueMessage> running, DialogueGroupMemberVO member) {
        return cleanReply(text, running, member, null);
    }

    /**
     * Same as above, also treating the player's line as a source that must not be echoed. Characters
     * that open by repeating the player verbatim and then add half a sentence of their own read like
     * a tape running behind.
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
            others.add(DialogueFormat.speechOnly(m.getContent()));
        }
        // Echo detection runs on speech only: a shared gesture is not a repeated line.
        String speech = DialogueFormat.speechOnly(text);
        String stripped = com.holzyn.actor.shared.util.TextEcho
                .stripEchoedClauses(speech, others, ECHO_MIN_RUN);
        String kept = stripped.equals(speech)
                ? text : DialogueFormat.compose(null, stripped, firstThought(text));
        return withoutPromptMarkers(stripRecurringAction(kept, running));
    }

    /**
     * Drops bracketed prompt labels such as {@code [This turn]} from a reply. Returns the input
     * untouched when no label is present, so clean replies keep their exact shape and callers can
     * still compare before and after to decide whether a replace event is needed.
     */
    static String withoutPromptMarkers(String text) {
        if (text == null || text.isBlank()) {
            return text == null ? "" : text;
        }
        boolean marked = false;
        String action = "";
        String thought = "";
        for (DialogueFormat.Segment segment : DialogueFormat.parse(text)) {
            String value = segment.text().trim();
            if (segment.kind() != DialogueFormat.Kind.SPEECH
                    && PROMPT_MARKER_LABELS.contains(value.toLowerCase(Locale.ROOT))) {
                marked = true;
                continue;
            }
            if (segment.kind() == DialogueFormat.Kind.ACTION && action.isEmpty()) {
                action = value;
            } else if (segment.kind() == DialogueFormat.Kind.THOUGHT && thought.isEmpty()) {
                thought = value;
            }
        }
        if (!marked) {
            return text;
        }
        return DialogueFormat.compose(action.isEmpty() ? null : action,
                DialogueFormat.speechOnly(text), thought.isEmpty() ? null : thought);
    }

    /** Drops the action line when the two previous group lines both carried one. */
    private String stripRecurringAction(String text, List<ActorDialogueMessage> running) {
        if (text == null || text.isBlank()) {
            return "";
        }
        if (firstAction(text).isBlank()) {
            return text.trim();
        }
        // Whether the two most recent character lines also carried an action.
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
            if (!firstAction(m.getContent()).isBlank()) {
                withAction++;
            }
        }
        if (withAction < 2) {
            return text.trim();
        }
        String speech = DialogueFormat.speechOnly(text);
        return speech.length() < 6 ? text.trim() : DialogueFormat.compose(null, speech, firstThought(text));
    }

    /** First action line of a reply, or an empty string. */
    private static String firstAction(String text) {
        for (DialogueFormat.Segment segment : DialogueFormat.parse(text)) {
            if (segment.kind() == DialogueFormat.Kind.ACTION) {
                return segment.text();
            }
        }
        return "";
    }

    /** First inner thought of a reply, or an empty string. */
    private static String firstThought(String text) {
        for (DialogueFormat.Segment segment : DialogueFormat.parse(text)) {
            if (segment.kind() == DialogueFormat.Kind.THOUGHT) {
                return segment.text();
            }
        }
        return "";
    }

    /** Last character line in the list, or null. */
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

    /** Usage bookkeeping with scene = {@link #SCENE_USAGE_GROUP}; failures are only logged. */
    private void recordUsage(Long userId, Long projectId, DialogueGroupMemberVO member,
                             AiChatRequest request, String answer, AiUsage usage, int durationMs) {
        try {
            Integer in = usage != null && usage.promptTokens() != null ? usage.promptTokens()
                    : TokenEstimator.estimatePromptTokens(request.messages());
            Integer out = usage != null && usage.completionTokens() != null ? usage.completionTokens()
                    : TokenEstimator.estimateTokens(answer);
            usageLogService.record(new AiUsageRecord(userId, projectId, NpcRefs.idOf(member.characterRef()),
                    null, null, SCENE_USAGE_GROUP, in, out, usage == null ? null : usage.cacheHitTokens(),
                    usage == null ? null : usage.cacheMissTokens(), durationMs));
        } catch (Exception e) {
            log.warn("[群聊] 用量记账失败（忽略，不影响回复）: {}", e.getMessage());
        }
    }

    /** One-sentence gist, at most 24 characters, without the leading action parenthesis. */
    private static String gistOf(String text) {
        return com.holzyn.actor.shared.util.TextGist.of(text);
    }

    /** Player display name, falling back to the second person when it cannot be read. */
    private String playerNameOf(Long userId) {
        if (relationService == null) {
            return "你";
        }
        try {
            String name = relationService.playerNameOf(userId);
            return name == null || name.isBlank() ? "你" : name;
        } catch (Exception e) {
            return "你";
        }
    }

    /** Character name, falling back to the generic word for a character. */
    private String nameOf(String characterRef) {
        if (characterRef == null) {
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

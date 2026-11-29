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

package com.holzyn.actor.domain.companion.chat;

import com.holzyn.actor.domain.companion.ai.CompanionScenes;
import com.holzyn.actor.domain.companion.entity.CompanionMemory;
import com.holzyn.actor.domain.companion.entity.CompanionMessage;
import com.holzyn.actor.domain.companion.entity.CompanionProfile;
import com.holzyn.actor.domain.companion.entity.CompanionThread;
import com.holzyn.actor.domain.companion.json.CompanionJson;
import com.holzyn.actor.domain.companion.life.CompanionCommitmentService;
import com.holzyn.actor.domain.companion.life.CompanionLifeService;
import com.holzyn.actor.domain.companion.life.CompanionMoodJudge;
import com.holzyn.actor.domain.companion.life.CompanionPresence;
import com.holzyn.actor.domain.companion.persona.CompanionClaimGuard;
import com.holzyn.actor.domain.companion.persona.CompanionMemoryService;
import com.holzyn.actor.domain.companion.persona.CompanionPromptBuilder;
import com.holzyn.actor.domain.companion.persona.CompanionPrompts;
import com.holzyn.actor.domain.companion.rhythm.CompanionReply;
import com.holzyn.actor.domain.companion.rhythm.CompanionReplyParser;
import com.holzyn.actor.domain.companion.rhythm.CompanionRhythmSettings;
import com.holzyn.actor.domain.companion.rhythm.PresencePacer;
import com.holzyn.actor.domain.companion.space.CompanionProfileService;
import com.holzyn.actor.shared.dto.AiChatRequest;
import com.holzyn.actor.shared.dto.AiChatResult;
import com.holzyn.actor.shared.dto.AiUsageRecord;
import com.holzyn.actor.shared.dto.CompanionStatusView;
import com.holzyn.actor.shared.error.AiCallException;
import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.port.AiGateway;
import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.shared.port.PromptCatalog;
import com.holzyn.actor.shared.port.TraceContextPort;
import com.holzyn.actor.shared.port.UsageMeter;
import com.holzyn.actor.shared.util.CompanionPhase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * 陪伴对话编排：一轮「用户说一句 → 她回几句」的全部动作。
 *
 * <p><b>为什么这里没有 {@code @Transactional}</b>：本方法包着一次 AI 调用。H2 的行锁在事务提交前
 * 一直持有，把秒级（有时是几十秒）的模型往返包进事务，别的写请求会一直等到锁超时，而已经付费的
 * 结果又因为超时被丢弃。落库动作各自走短事务（{@code CompanionMessageService}），AI 在它们之间。</p>
 *
 * <p><b>顺序是设计的一部分</b>：先把用户这句话落库（即使模型失败，他说的那句也在），再回执；
 * 然后才是「她看到了」→「正在输入」→ 分段 → 完成。反过来先算再落库，一次模型超时会让用户那句话
 * 凭空消失——刷新之后他会怀疑自己到底发没发出去。</p>
 *
 * <p><b>节奏器不改内容</b>：分段、停顿、已读都只是"什么时候出现"，回复文本本身在
 * {@link CompanionReplyParser} 里就定下了。把"发多快"和"说什么"混在一起调，两边都调不好。</p>
 */
@Service
public class CompanionChatService {

    private static final Logger log = LoggerFactory.getLogger(CompanionChatService.class);

    /** 场景码（trace / 用量 / 提示词目录 / 模板登记共用同一个标识）。 */
    public static final String SCENE = CompanionScenes.CHAT;

    // ==================== SSE 事件名（陪伴对话自有的一套） ====================

    /** 收到这条消息（含消息 ID）。 */
    public static final String EVENT_ACK = "ack";

    /** 她看到了（已读回执）。 */
    public static final String EVENT_READ = "read";

    /** 她开始打字（含预计时长）。 */
    public static final String EVENT_TYPING = "typing";

    /** 一条分段（一行一条）。 */
    public static final String EVENT_SEGMENT = "segment";

    /** 这一轮结束。 */
    public static final String EVENT_DONE = "done";

    /** 出错（统一载荷 {message}）。 */
    public static final String EVENT_ERROR = "error";

    // 压缩摘要的引导语在 prompts/companion_chat/checkpoint.md（与 Agent 的 checkpoint 语义一致：
    // 当作已知背景，接着聊）。

    /** 本线程不足这么多条时，心情判定改看跨线程的最近几条（换会话/换日后的头几句）。 */
    private static final int MOOD_MIN_THREAD_MESSAGES = 4;

    /** 断言校验时往回看多少条消息（约十来轮：再早的原话她自己也不会引用）。 */
    private static final int CLAIM_EVIDENCE_MESSAGES = 24;

    /** 她说了一句无据可查的"你说过"、而其余分段也都被判掉时的兜底：承认记岔，不要把谎话发出去。 */
    static final String RECOVERED_LINE = "唔…我好像记岔了，你再说一遍？";

    private final CompanionProfileService profiles;
    private final CompanionMessageService messages;
    private final CompanionLifeService life;
    private final CompanionMemoryService memories;
    private final CompanionRhythmSettings settings;
    private final CompanionMoodJudge moodJudge;
    private final CompanionCommitmentService commitments;
    private final CompanionChatTimer timer;
    private final CompanionContextService context;
    private final ObjectProvider<AiGateway> aiGateway;
    private final PromptCatalog promptCatalog;
    private final TraceContextPort traceContext;
    private final UsageMeter usageMeter;
    private final IdentityPort identity;

    private final CompanionPromptBuilder promptBuilder = new CompanionPromptBuilder();
    private final PresencePacer pacer;

    public CompanionChatService(CompanionProfileService profiles,
                                CompanionMessageService messages,
                                CompanionLifeService life,
                                CompanionMemoryService memories,
                                CompanionRhythmSettings settings,
                                CompanionMoodJudge moodJudge,
                                CompanionCommitmentService commitments,
                                CompanionChatTimer timer,
                                CompanionContextService context,
                                ObjectProvider<AiGateway> aiGateway,
                                PromptCatalog promptCatalog,
                                TraceContextPort traceContext,
                                UsageMeter usageMeter,
                                IdentityPort identity) {
        this.profiles = profiles;
        this.messages = messages;
        this.life = life;
        this.memories = memories;
        this.settings = settings;
        this.moodJudge = moodJudge;
        this.commitments = commitments;
        this.timer = timer;
        this.context = context;
        this.aiGateway = aiGateway;
        this.promptCatalog = promptCatalog;
        this.traceContext = traceContext;
        this.usageMeter = usageMeter;
        this.identity = identity;
        this.pacer = new PresencePacer(settings);
    }

    /**
     * 一轮对话：把用户的输入变成她的一段回复，并按节奏推给界面。
     *
     * @param companionId 角色 ID
     *
     * @param text 用户输入（去空白后不得为空）
     *
     * @param sink 事件出口（返回 false 表示连接已断，停止推送）
     *
     * @return 本轮结果（非空）
     *
     * @throws BizException 输入为空、角色不存在或模型不可用
     */
    public CompanionTurn chat(long companionId, String text, ChatSink sink) {
        // 一轮对话 = 一条决策链：她的回复与随后的心情/关系判定共享同一个 trace_id，
        // 事后才可能把「这次她为什么这么说」与「这次关系为什么涨」并排看。
        String owned = traceContext.beginTraceIfAbsent();
        try {
            return chatTurn(companionId, text, sink);
        } finally {
            traceContext.endTrace(owned);
        }
    }

    private CompanionTurn chatTurn(long companionId, String text, ChatSink sink) {
        String content = text == null ? "" : text.trim();
        if (content.isEmpty()) {
            throw new BizException(400, "说点什么吧（消息不能为空）");
        }
        if (content.length() > 2000) {
            throw new BizException(400, "一次最多 2000 字");
        }
        CompanionProfile profile = profiles.require(companionId);
        long nowMs = life.now();
        ZoneId zone = ZoneId.of(profile.getTimezone() == null
                ? CompanionProfileService.DEFAULT_TIMEZONE : profile.getTimezone());
        LocalDateTime nowLocal = LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(nowMs), zone);
        ZonedDateTime nowZoned = ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(nowMs), zone);

        CompanionThread thread = messages.ensureThread(companionId, life.localDayOf(profile, nowMs), nowLocal);
        messages.closeThreadsBefore(companionId, thread.getLocalDate(), nowLocal);
        // 先压后说：这一轮的输入不参与压缩，压掉的是"上一轮之前"的老账。
        Optional<CompanionContextService.Compaction> compaction = context.compactIfNeeded(profile, thread, nowMs);
        String summary = compaction.map(CompanionContextService.Compaction::summary).orElse(thread.getSummaryText());
        Long summaryUpto = compaction.map(CompanionContextService.Compaction::uptoMessageId)
                .orElse(thread.getSummaryUptoMessageId());
        CompanionMessage userMessage = messages.appendUser(companionId, thread, content, nowLocal);

        sink.send(EVENT_ACK, Map.of("messageId", userMessage.getId(), "threadId", thread.getId(),
                "atEpochMilli", nowMs));
        // 她确实看到了：已读回执先于「正在输入」，因为先看到才可能开始回
        sink.send(EVENT_READ, Map.of("messageId", userMessage.getId(), "atEpochMilli", nowMs));

        CompanionStatusView status = life.status(companionId, nowMs);
        CompanionPresence presence = life.presenceOf(companionId, nowMs);
        String reply = callModel(profile, status, presence, nowZoned, content, true, null,
                thread.getId(), summary, summaryUpto);
        CompanionReply parsed = withEvidenceOnly(profile, thread.getId(), content,
                CompanionReplyParser.parse(reply, settings.maxSegments(), settings.silentReplyEnabled()));

        rememberFacts(companionId, content);
        rememberCommitments(profile, content, userMessage.getId(), nowMs, zone);

        CompanionTurn turn;
        if (parsed.isEmpty()) {
            sink.send(EVENT_DONE, Map.of("silent", true, "threadId", thread.getId(),
                    "thoughts", parsed.thoughts()));
            turn = new CompanionTurn(thread.getId(), userMessage.getId(), null, List.of(), true);
        } else {
            turn = stream(profile, thread, parsed, presence, nowMs, zone, sink);
        }
        // 心情与关系判定放在回复之后：它要多调一次模型，而用户此刻已经在读她的回复了。
        judgeMood(profile, nowMs, content, parsed.joined(), thread.getId(), userMessage.getId());
        return turn;
    }

    /**
     * 主动说一句：把「心里冒出来的念头」送进同一轮生成，由她自己决定说还是不说。
     *
     * <p>与 {@link #chat} 的区别有两处：没有用户消息（所以不落用户行、不发 ack/read），
     * 以及不按节奏推送——此刻没有人在看，按字数等她"打完"只是白等。落库即未读，
     * 下次打开界面时与历史一起出现。</p>
     *
     * @param companionId 角色 ID
     *
     * @param nudge 念头（提示她为什么想找他）
     *
     * @param kind 主动类型（{@code owner}/{@code care}/{@code miss}/{@code meal}/{@code share}/{@code idle}）
     *
     * @return 本轮结果（{@code silent=true} 表示她决定不打扰）
     */
    public CompanionTurn proactive(long companionId, String nudge, String kind) {
        String owned = traceContext.beginTraceIfAbsent();
        try {
            return proactiveTurn(companionId, nudge, kind);
        } finally {
            traceContext.endTrace(owned);
        }
    }

    private CompanionTurn proactiveTurn(long companionId, String nudge, String kind) {
        CompanionProfile profile = profiles.require(companionId);
        long nowMs = life.now();
        ZoneId zone = ZoneId.of(profile.getTimezone() == null
                ? CompanionProfileService.DEFAULT_TIMEZONE : profile.getTimezone());
        LocalDateTime nowLocal = LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(nowMs), zone);
        CompanionThread thread = messages.ensureThread(companionId, life.localDayOf(profile, nowMs), nowLocal);
        messages.closeThreadsBefore(companionId, thread.getLocalDate(), nowLocal);

        CompanionStatusView status = life.status(companionId, nowMs);
        CompanionPresence presence = life.presenceOf(companionId, nowMs);
        String reply = callModel(profile, status, presence,
                ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(nowMs), zone), null, false, nudge,
                thread.getId(), thread.getSummaryText(), thread.getSummaryUptoMessageId());
        CompanionReply parsed = withEvidenceOnly(profile, thread.getId(), nudge,
                CompanionReplyParser.parse(reply, settings.maxSegments(), settings.silentReplyEnabled()));
        if (parsed.isEmpty()) {
            return new CompanionTurn(thread.getId(), 0L, null, List.of(), true);
        }
        List<CompanionJson.Segment> planned = new ArrayList<>(parsed.segments().size());
        for (String segment : parsed.segments()) {
            planned.add(new CompanionJson.Segment(segment, nowMs));
        }
        // 落库时刻用生成真正结束的那一刻：整轮起止跨了几十秒，两个时间戳都取开始时间的话，
        // 事后无法判断她到底是立刻回的，还是隔了很久才说出这句话。
        LocalDateTime savedAt = LocalDateTime.ofInstant(
                java.time.Instant.ofEpochMilli(life.now()), zone);
        CompanionMessage saved = messages.appendCompanion(companionId, thread, parsed.joined(),
                CompanionJson.writeSegments(planned), true, kind,
                life.moodSnapshot(companionId, nowMs), savedAt);
        return new CompanionTurn(thread.getId(), 0L, saved.getId(), parsed.segments(), false);
    }

    /**
     * 今天她自己主动说过几次（不含用户要求的提醒）。
     *
     * @param companionId 角色 ID
     *
     * @param nowLocal 她的本地时间
     *
     * @return 条数
     */
    public long proactiveCountToday(long companionId, LocalDateTime nowLocal) {
        return messages.countProactiveSince(companionId, nowLocal.toLocalDate().atStartOfDay());
    }

    /**
     * 重说：丢弃这一轮里她最后一条回复，用同样的上下文再生成一次。
     *
     * <p><b>为什么跳过节奏器</b>：重说的用户已经在等一个结果，再让他按字数等一遍是纯粹的折磨。
     * 重说是"订正"，不是"装作刚看到"。</p>
     *
     * @param companionId 角色 ID
     *
     * @param sink 事件出口
     *
     * @return 本轮结果（非空）
     */
    public CompanionTurn regenerate(long companionId, ChatSink sink) {
        String owned = traceContext.beginTraceIfAbsent();
        try {
            return regenerateTurn(companionId, sink);
        } finally {
            traceContext.endTrace(owned);
        }
    }

    private CompanionTurn regenerateTurn(long companionId, ChatSink sink) {
        CompanionProfile profile = profiles.require(companionId);
        long nowMs = life.now();
        ZoneId zone = ZoneId.of(profile.getTimezone() == null
                ? CompanionProfileService.DEFAULT_TIMEZONE : profile.getTimezone());
        CompanionThread thread = messages.ensureThread(companionId, life.localDayOf(profile, nowMs),
                LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(nowMs), zone));
        CompanionMessage previous = messages.lastCompanionMessage(thread.getId()).orElse(null);
        if (previous != null) {
            messages.remove(previous);
        }
        List<CompanionMessage> history = messages.threadMessages(thread.getId());
        String lastUser = null;
        for (int i = history.size() - 1; i >= 0; i--) {
            if (CompanionMessage.ROLE_USER.equals(history.get(i).getRole())) {
                lastUser = history.get(i).getContent();
                break;
            }
        }
        if (lastUser == null) {
            throw new BizException(400, "还没有可以重说的话");
        }
        CompanionStatusView status = life.status(companionId, nowMs);
        CompanionPresence presence = life.presenceOf(companionId, nowMs);
        ZonedDateTime nowZoned = ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(nowMs), zone);
        String reply = callModel(profile, status, presence, nowZoned, null, false, null,
                thread.getId(), thread.getSummaryText(), thread.getSummaryUptoMessageId());
        CompanionReply parsed = withEvidenceOnly(profile, thread.getId(), lastUser,
                CompanionReplyParser.parse(reply, settings.maxSegments(), settings.silentReplyEnabled()));
        if (parsed.isEmpty()) {
            sink.send(EVENT_DONE, Map.of("silent", true, "threadId", thread.getId(),
                    "thoughts", parsed.thoughts()));
            return new CompanionTurn(thread.getId(), 0L, null, List.of(), true);
        }
        return stream(profile, thread, parsed, presence, nowMs, zone, sink);
    }

    /**
     * 发出的工具：按节奏推送分段并落库。
     */
    private CompanionTurn stream(CompanionProfile profile, CompanionThread thread, CompanionReply parsed,
                                 CompanionPresence presence, long nowMs, ZoneId zone, ChatSink sink) {
        List<String> segments = parsed.segments();
        CompanionPhase phase = presence.phase();
        boolean busy = false;

        List<CompanionJson.Segment> planned = new ArrayList<>(segments.size());
        List<Long> delays = new ArrayList<>(segments.size());
        long cursor = nowMs;
        for (int i = 0; i < segments.size(); i++) {
            String segment = segments.get(i);
            long delay = i == 0
                    ? pacer.delayMs(PresencePacer.charCount(segment), phase, busy, timer.nextDouble())
                    : pacer.segmentPauseMs(timer.nextDouble());
            delays.add(delay);
            cursor += delay;
            planned.add(new CompanionJson.Segment(segment, cursor));
        }

        // 她的消息用"生成真正结束"的时刻落库：用户那条是发出去的瞬间，她这条是几十秒之后才出现的，
        // 两行共用同一个时间戳会让时间线看起来像她秒回。
        LocalDateTime completedAt = LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(life.now()), zone);
        CompanionMessage replyMessage = messages.appendCompanion(profile.getId(), thread, parsed.joined(),
                CompanionJson.writeSegments(planned), false, null, life.moodSnapshot(profile.getId(), nowMs),
                completedAt);

        sink.send(EVENT_TYPING, Map.of("ms", delays.get(0), "segments", segments.size(),
                "messageId", replyMessage.getId(), "phase", phase.token(),
                // 合并窗口随事件下发：前端在她说话期间收到的下一条消息，等这一轮结束再发出去。
                // 由后端给出而不是前端写死，改配置时两边不会分叉。
                "mergeWindowMs", settings.mergeWindowMs()));
        boolean alive = true;
        for (int i = 0; i < segments.size(); i++) {
            if (!alive) {
                break;
            }
            timer.sleep(delays.get(i));
            alive = sink.send(EVENT_SEGMENT, Map.of("index", i + 1, "total", segments.size(),
                    "content", segments.get(i), "messageId", replyMessage.getId(),
                    "atEpochMilli", planned.get(i).atEpochMilli()));
        }
        if (alive) {
            sink.send(EVENT_DONE, Map.of("messageId", replyMessage.getId(), "threadId", thread.getId(),
                    "segments", segments.size(), "silent", false));
        }
        return new CompanionTurn(thread.getId(), 0L, replyMessage.getId(), segments, false);
    }

    /**
     * 调模型拿回复文本（失败降级为空串，由调用方按"没说出话"处理）。
     *
     * <p>消息顺序是缓存与注意力共同决定的：设定卡（逐字稳定）→ 长期记忆（变化很慢）→
     * 更早对话的摘要（压缩时才变）→ 近期原文（逐轮增长）→「此刻」与这一句（每轮必变）。
     * 越靠前越稳定，前缀缓存就能从头一直命中；越靠后越新鲜，模型也越容易把它当"现在"。</p>
     *
     * @param nudge 非空时表示这是一次"主动开口"：念头以心里话的形式进用户段，而不是假装用户说了什么
     *
     * @param threadId 线程 ID（取摘要水位之后的消息）
     *
     * @param summary 更早对话的摘要（可空）
     *
     * @param summaryUpto 摘要覆盖到的最后一条消息 ID（可空=没有压缩过）
     */
    private String callModel(CompanionProfile profile, CompanionStatusView status, CompanionPresence presence,
                             ZonedDateTime now, String userText, boolean dropLastUserFromHistory, String nudge,
                             long threadId, String summary, Long summaryUpto) {
        AiGateway gateway = aiGateway.getIfAvailable();
        if (gateway == null) {
            throw new BizException(501, "AI 网关未装配：陪伴对话需要模型支持");
        }
        List<AiChatRequest.ChatMessage> chatMessages = new ArrayList<>();
        // 设定卡放在第一条 user：网关只保留一条统一 system，调用方自带的 system 会被改挂到末尾。
        chatMessages.add(new AiChatRequest.ChatMessage("user", promptBuilder.settingCard(profile, settings)));
        String memory = promptBuilder.memoryBlock(memories.recent(profile.getId()), now);
        if (!memory.isEmpty()) {
            chatMessages.add(new AiChatRequest.ChatMessage("user", memory));
        }
        if (summary != null && !summary.isBlank()) {
            chatMessages.add(new AiChatRequest.ChatMessage("user",
                    CompanionPrompts.part(CompanionScenes.CHAT, "checkpoint") + "\n" + summary.trim()));
        }

        List<CompanionMessage> history = messages.messagesAfter(threadId, summaryUpto);
        if (dropLastUserFromHistory) {
            history = dropTrailingUser(history);
        }
        for (CompanionMessage message : history) {
            String role = CompanionMessage.ROLE_USER.equals(message.getRole()) ? "user" : "assistant";
            chatMessages.add(new AiChatRequest.ChatMessage(role, message.getContent()));
        }

        List<String> topDims = new ArrayList<>();
        for (var dim : status.dims()) {
            topDims.add(dim.label());
        }
        StringBuilder user = new StringBuilder();
        user.append("<此刻>\n")
                .append(promptBuilder.momentBlock(presence, status.mood(), status.moodLabel(), topDims, now,
                        countToday(profile.getId(), now)))
                .append("\n</此刻>\n");
        String bond = promptBuilder.bondBlock(life.bondSnapshot(profile.getId()));
        if (!bond.isEmpty()) {
            user.append(bond).append('\n');
        }
        if (nudge != null && !nudge.isBlank()) {
            // 主动开口：念头是"她心里想的"，不是"用户说的"，所以单独包一段，且不附加用户台词。
            user.append("<心里>\n").append(nudge.trim()).append("\n</心里>\n");
        }
        if (userText != null && !userText.isBlank()) {
            user.append(promptBuilder.userLine(profile, now, userText));
        }
        chatMessages.add(new AiChatRequest.ChatMessage("user", user.toString().trim()));

        List<String> promptTexts = new ArrayList<>(chatMessages.size());
        for (AiChatRequest.ChatMessage message : chatMessages) {
            promptTexts.add(message.content() == null ? "" : message.content());
        }
        AiChatRequest request = new AiChatRequest(null, chatMessages,
                promptCatalog.temperatureOf(SCENE), promptCatalog.maxOutputTokensOf(SCENE), false);
        AiChatResult result;
        try {
            Long userId = identity.currentUserId();
            result = traceContext.traceAiCall(SCENE, profile.getId(),
                    () -> gateway.chatCompletion(userId, profile.getProjectId(), null, request));
        } catch (AiCallException e) {
            log.warn("[companion] 陪伴对话模型调用失败：companion={} : {}", profile.getId(), e.getMessage());
            throw new BizException(503, "她现在没回上来（模型调用失败），稍后再试：" + e.getMessage());
        } catch (BizException e) {
            throw e;
        } catch (RuntimeException e) {
            log.warn("[companion] 陪伴对话模型调用异常：companion={} : {}", profile.getId(), e.getMessage());
            throw new BizException(503, "她现在没回上来（模型调用异常），稍后再试");
        }
        recordUsage(profile, result);
        // 用量回执不是每家线路都给：拿不到就按字符估算水位。不估算的话水位永远是空，
        // 「占满四成就压缩」这条判断一次都不会成立，上下文会一路涨到请求被截断。
        Integer reported = result == null ? null : result.promptTokens();
        int promptTokens = reported != null && reported > 0
                ? reported
                : CompanionContextService.estimateTokens(promptTexts);
        messages.notePromptTokens(threadId, promptTokens, now.toLocalDateTime());
        String text = result == null || result.content() == null ? "" : result.content().trim();
        if (text.isEmpty()) {
            throw new BizException(503, "她没有说出话（模型返回为空），换一句试试");
        }
        return text;
    }

    /**
     * 去掉末尾那条"就是本轮输入"的用户消息。
     *
     * <p>不去掉的话，同一句话会在请求里出现两次：一次作为历史，一次作为本轮的
     * {@code <主人 时间=…>} 行。</p>
     *
     * @param history 历史消息（按时间正序）
     *
     * @return 去掉末尾用户消息后的列表（不修改原列表）
     */
    private static List<CompanionMessage> dropTrailingUser(List<CompanionMessage> history) {
        if (history == null || history.isEmpty()) {
            return List.of();
        }
        CompanionMessage last = history.get(history.size() - 1);
        if (!CompanionMessage.ROLE_USER.equals(last.getRole())) {
            return history;
        }
        return new ArrayList<>(history.subList(0, history.size() - 1));
    }

    /** 今天已经聊过的条数（「此刻」里的一句话）。 */
    private int countToday(long companionId, ZonedDateTime now) {
        LocalDateTime start = now.toLocalDate().atStartOfDay();
        return messages.between(companionId, start, start.plusDays(1)).size();
    }

    /** 用量记账（失败只告警，不影响对话）。 */
    private void recordUsage(CompanionProfile profile, AiChatResult result) {
        if (result == null) {
            return;
        }
        try {
            usageMeter.record(new AiUsageRecord(identity.currentUserId(), profile.getProjectId(), null,
                    result.providerId(), result.model(), SCENE, result.promptTokens(), result.completionTokens(),
                    result.cacheHitTokens(), result.cacheMissTokens(), null));
        } catch (RuntimeException e) {
            log.warn("[companion] 用量记账失败（忽略）：{}", e.getMessage());
        }
    }

    /**
     * 只留下有据可查的内容：逐段核对「你说过……」这类断言。
     *
     * <p>证据取三处：他这一轮说的话、本线程最近几条、她记得的事。三处都找不到落脚点的断言会被整段
     * 丢掉——她可以不记得、可以记岔，但不能把没发生过的往事说成他讲过的。断言全被丢掉时用一句
     * 承认记岔的话兜底，而不是发一份空白。</p>
     *
     * @param profile 角色主档（非空）
     *
     * @param threadId 线程 ID
     *
     * @param hint 这一轮对方的原话（主动开口时是她的念头，仅作参照）
     *
     * @param parsed 解析后的回复
     *
     * @return 过滤后的回复（可能被替换为兜底一句）
     */
    private CompanionReply withEvidenceOnly(CompanionProfile profile, Long threadId, String hint,
                                            CompanionReply parsed) {
        if (parsed == null || parsed.isEmpty()) {
            return parsed;
        }
        List<String> parts = new ArrayList<>();
        parts.add(hint);
        for (CompanionMessage message : messages.threadHistory(threadId, null, CLAIM_EVIDENCE_MESSAGES)) {
            if (CompanionMessage.ROLE_USER.equals(message.getRole())) {
                // 只认他自己说过的话：她上一轮的回复不能成为这一轮的"根据"，否则一次编造会被自己反复确认。
                parts.add(message.getContent());
            }
        }
        for (CompanionMemory memory : memories.recent(profile.getId())) {
            if (CompanionMemory.KIND_ABOUT_USER.equals(memory.getKind())) {
                parts.add(memory.getContent());
            }
        }
        CompanionClaimGuard.Filtered filtered = CompanionClaimGuard.filter(parsed.segments(),
                CompanionClaimGuard.evidenceOf(parts));
        if (filtered.dropped().isEmpty()) {
            return parsed;
        }
        log.warn("[companion] 丢掉无据可查的断言：companion={} 共 {} 句：{}",
                profile.getId(), filtered.dropped().size(), filtered.dropped());
        if (filtered.empty()) {
            return new CompanionReply(List.of(RECOVERED_LINE), parsed.thoughts(), false);
        }
        return new CompanionReply(filtered.kept(), parsed.thoughts(), false);
    }

    /** 从用户这句话里认出关于他的事实（规则抽取，去重）。 */
    private void rememberFacts(long companionId, String content) {        try {
            int written = memories.learnFromUserMessage(companionId, content);
            if (written > 0) {
                log.debug("[companion] 记下 {} 条关于他的事", written);
            }
        } catch (RuntimeException e) {
            log.warn("[companion] 记记忆失败（忽略）：{}", e.getMessage());
        }
    }

    /**
     * 认出这句话里的「该记住的事」（提醒与惦记）。
     *
     * <p>失败只告警：记不住一件事不该让她不能回话。</p>
     */
    private void rememberCommitments(CompanionProfile profile, String content, Long userMessageId,
                                     long nowMs, ZoneId zone) {
        try {
            commitments.detectAndStore(profile, content,
                    LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(nowMs), zone), userMessageId);
        } catch (RuntimeException e) {
            log.warn("[companion] 记惦记失败（忽略）：{}", e.getMessage());
        }
    }

    /**
     * 判断并施加这一轮带来的心情变化（失败只告警：心情是锦上添花，不是回复的前置条件）。
     *
     * <p>判定要带上最近几轮：只看最后一问一答时，"嗯"到底是放松还是敷衍判不出来，
     * 心情曲线就会退化成对单句关键词的反应。</p>
     *
     * <p>本线程太短（换会话、换日后的头几句）时往前拨到跨线程的最近几条：否则每天第一句
     * 永远"判不出来"，而那一句常常正是情绪最强的一句。</p>
     */
    private void judgeMood(CompanionProfile profile, long nowMs, String userText, String replyText,
                           Long threadId, Long messageId) {
        try {
            List<CompanionMessage> recent = threadId == null
                    ? List.of()
                    : messages.threadHistory(threadId, null, CompanionMoodJudge.CONTEXT_MESSAGES);
            if (recent.size() < MOOD_MIN_THREAD_MESSAGES) {
                recent = messages.recent(profile.getId(), CompanionMoodJudge.CONTEXT_MESSAGES);
            }
            moodJudge.judge(profile, nowMs, recent, userText, replyText, messageId);
        } catch (RuntimeException e) {
            log.warn("[companion] 心情判定失败（忽略）：{}", e.getMessage());
        }
    }

    /**
     * 一轮对话的结果（供测试与控制器判别）。
     *
     * @param threadId 线程 ID
     *
     * @param userMessageId 用户消息 ID（重说时为 0）
     *
     * @param replyMessageId 她的消息 ID（选择不回时为空）
     *
     * @param segments 实际发出的分段
     *
     * @param silent 是否选择不回
     */
    public record CompanionTurn(long threadId, long userMessageId, Long replyMessageId,
                                List<String> segments, boolean silent) {
    }

    /**
     * SSE 事件出口。
     */
    @FunctionalInterface
    public interface ChatSink {

        /**
         * 发送一个事件。
         *
         * @param event 事件名
         *
         * @param data 载荷
         *
         * @return true=发送成功（false 表示连接已断）
         */
        boolean send(String event, Object data);
    }
}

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

import com.holzyn.actor.domain.companion.ai.CompanionAiClient;
import com.holzyn.actor.domain.companion.ai.CompanionScenes;
import com.holzyn.actor.domain.companion.entity.CompanionMessage;
import com.holzyn.actor.domain.companion.entity.CompanionMemory;
import com.holzyn.actor.domain.companion.entity.CompanionProfile;
import com.holzyn.actor.domain.companion.entity.CompanionThread;
import com.holzyn.actor.domain.companion.persona.CompanionMemoryService;
import com.holzyn.actor.domain.companion.persona.CompanionPrompts;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * 对话上下文的压缩：把「更早的对话」压成一段 checkpoint，近期消息原样保留。
 *
 * <p><b>为什么是压缩而不是按月/按条数丢弃</b>：她记得的东西必须能接上——「上次说的那盆薄荷」
 * 如果只留最近十二条，过两天就只剩一句「什么薄荷？」。压缩把被挤出去的那一段变成她自己的复述，
 * 之后每轮都以「以下是此前交流的摘要」出现，既不占原来的长度，也不丢内容。</p>
 *
 * <p><b>什么时候压</b>：两个入口——上一轮实测输入 token 超过窗口的四成（默认），或者距上次调用
 * 已经隔了很久（默认 8 小时，隔夜再聊）。前者防超限，后者防「昨天的语气和今天的接不上」。
 * 水位优先用模型回的 {@code usage}；线路不回用量时按字符估算（见 {@link #estimateTokens}），
 * 否则「占满四成」这条判断在那些线路上永远不会成立。</p>
 *
 * <p><b>为什么压缩要顺手写记忆</b>：被压掉的原文不会再逐条进入上下文，只留在摘要里；
 * 把其中关于他的事实写进长期记忆，等于给摘要加了一份可被单独召回的副本——摘要丢了或换会话了，
 * 那些事实还在。</p>
 *
 * <p><b>为什么本类不加 {@code @Transactional}</b>：里面的模型调用时长不可控，长事务会拿住 H2 行锁；
 * 摘要是先拿到结果、再由 {@link CompanionMessageService} 的短事务落库。</p>
 */
@Service
public class CompanionContextService {

    private static final Logger log = LoggerFactory.getLogger(CompanionContextService.class);

    // 摘要请求的系统段与正文段在 prompts/companion_compress/{system,user}.md：只交代身份与输出形态，
    // 不带人设细节（避免把摘要写成台词）；要压的对话与已有摘要由 promptOf 组装。

    /** 记忆条目的前缀：摘要本身也落一条主题记忆。 */
    private static final String SUMMARY_MEMORY_PREFIX = "我们之前聊过：";

    /** 摘要记忆的最大长度。 */
    private static final int SUMMARY_MEMORY_MAX_CHARS = 300;

    private final CompanionMessageService messages;
    private final CompanionMemoryService memories;
    private final CompanionAiClient ai;
    private final CompanionContextSettings settings;

    public CompanionContextService(CompanionMessageService messages,
                                   CompanionMemoryService memories,
                                   CompanionAiClient ai,
                                   CompanionContextSettings settings) {
        this.messages = messages;
        this.memories = memories;
        this.ai = ai;
        this.settings = settings;
    }

    /**
     * 到水位或隔太久时压一次（不需要压缩时什么都不做）。
     *
     * @param profile 角色主档（非空）
     *
     * @param thread 当前线程（非空）
     *
     * @param nowEpochMs 当前时刻（Unix 毫秒）
     *
     * @return 本次压出来的摘要；没压时为空
     */
    public Optional<Compaction> compactIfNeeded(CompanionProfile profile, CompanionThread thread, long nowEpochMs) {
        if (profile == null || thread == null || thread.getId() == null) {
            return Optional.empty();
        }
        ZoneId zone = ZoneId.of(profile.getTimezone() == null ? "Asia/Shanghai" : profile.getTimezone());
        if (!shouldCompact(thread, nowEpochMs, zone)) {
            return Optional.empty();
        }
        List<CompanionMessage> all = messages.threadMessages(thread.getId());
        int keepTail = Math.min(settings.keepTail(), Math.max(0, all.size() - 1));
        int cutoffIndex = all.size() - keepTail;
        Long covered = thread.getSummaryUptoMessageId();
        List<CompanionMessage> span = new ArrayList<>();
        for (int i = 0; i < cutoffIndex; i++) {
            CompanionMessage message = all.get(i);
            if (message == null || message.getId() == null) {
                continue;
            }
            if (covered != null && message.getId() <= covered) {
                continue;
            }
            span.add(message);
        }
        if (span.size() < settings.minSpanMessages()) {
            return Optional.empty();
        }
        String summary = ai.complete(profile, CompanionScenes.COMPRESS,
                CompanionPrompts.system(CompanionScenes.COMPRESS), promptOf(thread, span));
        if (summary == null || summary.isBlank()) {
            log.warn("[companion] 上下文压缩失败（模型返回空）：companion={} thread={}",
                    profile.getId(), thread.getId());
            return Optional.empty();
        }
        Long upto = span.get(span.size() - 1).getId();
        LocalDateTime at = LocalDateTime.ofInstant(Instant.ofEpochMilli(nowEpochMs), zone);
        messages.saveSummary(thread.getId(), summary, upto, at);
        writeMemories(profile.getId(), span, summary);
        log.info("[companion] 上下文已压缩：companion={} thread={} 压掉 {} 条（水位 {}），摘要 {} 字",
                profile.getId(), thread.getId(), span.size(), thread.getLastPromptTokens(), summary.length());
        return Optional.of(new Compaction(summary.trim(), upto, span.size()));
    }

    /**
     * 压缩水位之后的消息（要原样发给模型的尾巴）。
     *
     * @param thread 线程（非空）
     *
     * @return 消息列表（正序；没有水位时是整条线程）
     */
    public List<CompanionMessage> tailOf(CompanionThread thread) {
        if (thread == null || thread.getId() == null) {
            return List.of();
        }
        return messages.messagesAfter(thread.getId(), thread.getSummaryUptoMessageId());
    }

    /**
     * 估算一批文本的 token 数（模型不回用量时的兜底水位）。
     *
     * <p><b>为什么要估算</b>：自建/中转线路普遍不回 {@code usage}，拿不到就永远到不了水位——
     * 压缩逻辑写得再对也一次都不会触发，表现为"上下文一直涨，直到某天请求超限"。
     * 中日韩字符按 0.7 token/字、其余按 4 字符/token 估，偏向高估：宁可早压一次，
     * 也不要等请求被截断。</p>
     *
     * @param texts 待发文本（可空）
     *
     * @return 估算 token 数（非负）
     */
    public static int estimateTokens(List<String> texts) {
        if (texts == null || texts.isEmpty()) {
            return 0;
        }
        long cjk = 0;
        long other = 0;
        for (String text : texts) {
            if (text == null) {
                continue;
            }
            for (int i = 0; i < text.length(); i++) {
                if (isWide(text.charAt(i))) {
                    cjk++;
                } else {
                    other++;
                }
            }
        }
        return (int) Math.ceil(cjk * 0.7 + other / 4.0);
    }

    /** 是否按"一个字符一个 token 量级"计（中日韩与全角标点）。 */
    private static boolean isWide(char c) {
        return (c >= 0x2E80 && c <= 0x9FFF) || (c >= 0xF900 && c <= 0xFAFF) || (c >= 0xFF00 && c <= 0xFFEF);
    }

    /**
     * 是否该压：上一轮输入超过窗口的占比，或距上次调用已经超过空闲阈值。
     *
     * @param thread 线程
     *
     * @param nowEpochMs 当前时刻
     *
     * @param zone 她的时区（线程时间是她的本地时间）
     *
     * @return true=该压
     */
    boolean shouldCompact(CompanionThread thread, long nowEpochMs, ZoneId zone) {
        Integer tokens = thread.getLastPromptTokens();
        if (tokens != null && tokens >= settings.thresholdTokens()) {
            return true;
        }
        if (settings.idleHours() <= 0) {
            return false;
        }
        LocalDateTime last = thread.getLastPromptTokensAt();
        if (last == null) {
            return false;
        }
        long idleMs = nowEpochMs - last.atZone(zone).toInstant().toEpochMilli();
        return idleMs >= settings.idleHours() * 3_600_000L;
    }

    /** 拼压缩请求：已有摘要 + 这一段原文。 */
    private String promptOf(CompanionThread thread, List<CompanionMessage> span) {
        StringBuilder out = new StringBuilder();
        out.append(CompanionPrompts.user(CompanionScenes.COMPRESS)).append("\n\n");
        String previous = thread.getSummaryText();
        if (previous != null && !previous.isBlank()) {
            out.append("【已有摘要】\n").append(previous.trim()).append("\n\n");
        }
        out.append("【要压缩的对话】\n");
        for (CompanionMessage message : span) {
            String speaker = CompanionMessage.ROLE_USER.equals(message.getRole()) ? "他" : "我";
            String content = message.getContent() == null ? "" : message.getContent().trim();
            if (content.isEmpty()) {
                continue;
            }
            out.append(speaker).append("：").append(content).append('\n');
        }
        return out.toString().trim();
    }

    /** 压缩顺带写记忆：他的事实逐条抽取，摘要本身落一条主题记忆。 */
    private void writeMemories(long companionId, List<CompanionMessage> span, String summary) {
        int facts = 0;
        for (CompanionMessage message : span) {
            if (!CompanionMessage.ROLE_USER.equals(message.getRole())) {
                continue;
            }
            try {
                facts += memories.learnFromUserMessage(companionId, message.getContent());
            } catch (RuntimeException e) {
                log.warn("[companion] 压缩时写记忆失败（忽略）：companion={} : {}", companionId, e.getMessage());
            }
        }
        try {
            memories.remember(companionId, CompanionMemory.KIND_TOPIC,
                    SUMMARY_MEMORY_PREFIX + clip(summary, SUMMARY_MEMORY_MAX_CHARS), 3, "compact");
        } catch (RuntimeException e) {
            log.warn("[companion] 压缩摘要落记忆失败（忽略）：companion={} : {}", companionId, e.getMessage());
        }
        log.debug("[companion] 压缩顺带写记忆：companion={} 新事实={} 摘要=1", companionId, facts);
    }

    private static String clip(String text, int max) {
        String value = text == null ? "" : text.replaceAll("\\s+", " ").trim();
        return value.length() <= max ? value : value.substring(0, max) + "…";
    }

    /**
     * 一次压缩的结果。
     *
     * @param summary 摘要正文
     *
     * @param uptoMessageId 覆盖到的最后一条消息 ID
     *
     * @param compactedMessages 被压掉的消息条数
     */
    public record Compaction(String summary, long uptoMessageId, int compactedMessages) {
    }
}

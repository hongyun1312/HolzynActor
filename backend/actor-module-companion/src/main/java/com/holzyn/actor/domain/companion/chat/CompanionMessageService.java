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

import com.holzyn.actor.domain.companion.entity.CompanionMessage;
import com.holzyn.actor.domain.companion.entity.CompanionThread;
import com.holzyn.actor.domain.companion.repository.CompanionMessageRepository;
import com.holzyn.actor.domain.companion.repository.CompanionThreadRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

/**
 * 陪伴线程与消息的唯一写入口。
 *
 * <p><b>为什么线程按「本地日」建，而不是按会话 id</b>：她想"每天换一个新的聊天本子"——越聊越长
 * 的会话会让每一轮都更贵，也会让昨天的事和今天的事在上下文里同等新鲜。换掉本子之后，昨天的事
 * 靠长期记忆与日记带过来，那才是"她记得"该有的样子。</p>
 *
 * <p><b>为什么写方法都带 {@code @Transactional}</b>：这些方法只碰库、不调 AI，事务很短。
 * 反过来，调用方（对话编排）必须在事务外拿到 AI 结果再进来落库——AI 时长不可控，
 * 跨 AI 的事务会一直持有 H2 行锁，把别处的写请求挤到超时。</p>
 *
 * <p><b>为什么未读只算「她发来的」</b>：未读是"我还没看她说的话"。把自己发出去的消息也算进去，
 * 用户每发一条都会给自己造一个未读。</p>
 */
@Service
public class CompanionMessageService {

    private static final Logger log = LoggerFactory.getLogger(CompanionMessageService.class);

    private final CompanionThreadRepository threads;
    private final CompanionMessageRepository messages;

    public CompanionMessageService(CompanionThreadRepository threads, CompanionMessageRepository messages) {
        this.threads = threads;
        this.messages = messages;
    }

    /**
     * 取或创建某天的线程（当天的最后一条仍开着的线程）。
     *
     * @param companionId 角色 ID
     *
     * @param localDate 她的本地日（由 {@code PresenceClockPort.localDayOf} 给出）
     *
     * @param now 当前时刻
     *
     * @return 线程（非空）
     */
    @Transactional
    public CompanionThread ensureThread(long companionId, LocalDate localDate, LocalDateTime now) {
        return threads.findFirstByCompanionIdAndLocalDateAndClosedAtIsNullOrderByIdDesc(companionId, localDate)
                .orElseGet(() -> createThread(companionId, localDate, now));
    }

    /**
     * 手动换一个新会话：关掉当天仍开着的线程，再开一条新的。
     *
     * @param companionId 角色 ID
     *
     * @param localDate 她的本地日
     *
     * @param now 当前时刻
     *
     * @return 新线程（非空）
     */
    @Transactional
    public CompanionThread newThread(long companionId, LocalDate localDate, LocalDateTime now) {
        for (CompanionThread thread : threads.findByCompanionIdAndLocalDateOrderByIdDesc(companionId, localDate)) {
            if (thread.getClosedAt() == null) {
                thread.setClosedAt(now);
                threads.save(thread);
            }
        }
        return createThread(companionId, localDate, now);
    }

    private CompanionThread createThread(long companionId, LocalDate localDate, LocalDateTime now) {
        CompanionThread thread = new CompanionThread();
        thread.setCompanionId(companionId);
        thread.setLocalDate(localDate);
        thread.setMessageCount(0);
        thread.setCreatedAt(now);
        return threads.save(thread);
    }

    /**
     * 关闭当天之前仍开着的线程（跨日后的收尾）。
     *
     * @param companionId 角色 ID
     *
     * @param localDate 今天
     *
     * @param now 当前时刻
     *
     * @return 被关闭的线程数
     */
    @Transactional
    public int closeThreadsBefore(long companionId, LocalDate localDate, LocalDateTime now) {
        int closed = 0;
        for (CompanionThread thread : threads.findByCompanionIdOrderByLocalDateDesc(companionId)) {
            if (thread.getClosedAt() == null && thread.getLocalDate() != null
                    && thread.getLocalDate().isBefore(localDate)) {
                thread.setClosedAt(now);
                threads.save(thread);
                closed++;
            }
        }
        return closed;
    }

    /**
     * 追加一条用户消息。
     *
     * @param companionId 角色 ID
     *
     * @param thread 线程（非空）
     *
     * @param text 正文
     *
     * @param now 当前时刻
     *
     * @return 落库后的消息
     */
    @Transactional
    public CompanionMessage appendUser(long companionId, CompanionThread thread, String text, LocalDateTime now) {
        return append(companionId, thread, CompanionMessage.ROLE_USER, text, null, false, null, null, now);
    }

    /**
     * 追加一条她的消息。
     *
     * @param companionId 角色 ID
     *
     * @param thread 线程（非空）
     *
     * @param content 正文（分段拼好）
     *
     * @param segmentsJson 分段与时间戳
     *
     * @param proactive 是否主动发出
     *
     * @param proactiveKind 主动类型（非主动时为空）
     *
     * @param moodSnapshot 心情快照
     *
     * @param now 当前时刻
     *
     * @return 落库后的消息
     */
    @Transactional
    public CompanionMessage appendCompanion(long companionId, CompanionThread thread, String content,
                                            String segmentsJson, boolean proactive, String proactiveKind,
                                            String moodSnapshot, LocalDateTime now) {
        CompanionMessage saved = append(companionId, thread, CompanionMessage.ROLE_COMPANION, content, segmentsJson,
                proactive, proactiveKind, moodSnapshot, now);
        return saved;
    }

    private CompanionMessage append(long companionId, CompanionThread thread, String role, String content,
                                    String segmentsJson, boolean proactive, String proactiveKind,
                                    String moodSnapshot, LocalDateTime now) {
        CompanionMessage message = new CompanionMessage();
        message.setCompanionId(companionId);
        message.setThreadId(thread.getId());
        message.setRole(role);
        message.setContent(content);
        message.setSegmentsJson(segmentsJson);
        message.setProactive(proactive);
        message.setProactiveKind(proactive ? proactiveKind : null);
        message.setMoodSnapshot(moodSnapshot);
        message.setCreatedAt(now);
        if (CompanionMessage.ROLE_COMPANION.equals(role)) {
            // 她的消息默认未读；用户真的看到时由 read 接口回填
            message.setReadAt(null);
        } else {
            message.setReadAt(now);
        }
        CompanionMessage saved = messages.save(message);
        // 只更新计数与时间两列：调用方手里的 thread 是本轮开始时的快照，
        // 整行 save 会把压缩水位等它没读到的列写回旧值。
        thread.setMessageCount((thread.getMessageCount() == null ? 0 : thread.getMessageCount()) + 1);
        thread.setLastMessageAt(now);
        threads.touchMessage(thread.getId(), now);
        return saved;
    }

    /**
     * 某线程的全部消息（按时间正序）。
     *
     * @param threadId 线程 ID
     *
     * @return 消息列表
     */
    public List<CompanionMessage> threadMessages(Long threadId) {
        return messages.findByThreadIdOrderByIdAsc(threadId);
    }

    /**
     * 压缩水位之后的消息（没有水位时就是整条线程）。
     *
     * @param threadId 线程 ID
     *
     * @param afterId 摘要覆盖到的最后一条消息 ID（可空）
     *
     * @return 消息列表（正序）
     */
    public List<CompanionMessage> messagesAfter(Long threadId, Long afterId) {
        if (afterId == null || afterId <= 0) {
            return messages.findByThreadIdOrderByIdAsc(threadId);
        }
        return messages.findByThreadIdAndIdGreaterThanOrderByIdAsc(threadId, afterId);
    }

    /**
     * 记下这一轮实际消耗的输入 token（上下文压缩的水位线）。
     *
     * <p>只记实测量：网关返回的 {@code promptTokens} 才是真的发出去多少，
     * 字符数折算在中文与标签混排时误差很大，水位会失真。</p>
     *
     * @param threadId 线程 ID
     *
     * @param tokens 输入 token 数（空或非正数忽略）
     *
     * @param at 采样时刻
     */
    @Transactional
    public void notePromptTokens(long threadId, Integer tokens, LocalDateTime at) {
        if (tokens == null || tokens <= 0) {
            return;
        }
        int updated = threads.updatePromptTokens(threadId, tokens, at);
        if (updated == 0) {
            log.warn("[companion] 记压缩水位失败：线程不存在 thread={} tokens={}", threadId, tokens);
        } else if (log.isDebugEnabled()) {
            log.debug("[companion] 压缩水位：thread={} tokens={}", threadId, tokens);
        }
    }

    /**
     * 落一次压缩结果：摘要正文 + 覆盖到的消息 ID。
     *
     * @param threadId 线程 ID
     *
     * @param summary 摘要正文
     *
     * @param uptoMessageId 覆盖到的最后一条消息 ID
     *
     * @param at 压缩时刻
     *
     * @return 更新后的线程；线程不存在或摘要为空时为空
     */
    @Transactional
    public Optional<CompanionThread> saveSummary(long threadId, String summary, Long uptoMessageId, LocalDateTime at) {
        if (summary == null || summary.isBlank()) {
            return Optional.empty();
        }
        return threads.findById(threadId).map(thread -> {
            thread.setSummaryText(summary.trim());
            thread.setSummaryUptoMessageId(uptoMessageId);
            thread.setSummaryAt(at);
            return threads.save(thread);
        });
    }

    /**
     * 某线程的历史分页（按时间正序返回，便于直接渲染）。
     *
     * @param threadId 线程 ID
     *
     * @param beforeId 只取这条之前的消息（可空）
     *
     * @param limit 条数上限
     *
     * @return 消息列表（正序）
     */
    public List<CompanionMessage> threadHistory(Long threadId, Long beforeId, int limit) {
        PageRequest page = PageRequest.of(0, Math.max(1, limit));
        List<CompanionMessage> desc = beforeId == null || beforeId <= 0
                ? messages.findByThreadIdOrderByIdDesc(threadId, page)
                : messages.findByThreadIdAndIdLessThanOrderByIdDesc(threadId, beforeId, page);
        List<CompanionMessage> ordered = new ArrayList<>(desc);
        Collections.reverse(ordered);
        return ordered;
    }

    /**
     * 最近若干条消息（跨线程，按时间正序），用于拼上下文。
     *
     * @param companionId 角色 ID
     *
     * @param limit 条数上限
     *
     * @return 消息列表（正序）
     */
    public List<CompanionMessage> recent(long companionId, int limit) {
        List<CompanionMessage> desc = messages.findByCompanionIdOrderByIdDesc(
                companionId, PageRequest.of(0, Math.max(1, limit)));
        List<CompanionMessage> ordered = new ArrayList<>(desc);
        Collections.reverse(ordered);
        return ordered;
    }

    /**
     * 某角色最后一条消息。
     *
     * @param companionId 角色 ID
     *
     * @return 消息；从未对话时为空
     */
    public Optional<CompanionMessage> last(long companionId) {
        return messages.findFirstByCompanionIdOrderByIdDesc(companionId);
    }

    /**
     * 某线程里她最后一条消息（重说时定位被替换的那条）。
     *
     * @param threadId 线程 ID
     *
     * @return 消息；没有时为空
     */
    public Optional<CompanionMessage> lastCompanionMessage(Long threadId) {
        return messages.findFirstByThreadIdAndRoleOrderByIdDesc(threadId, CompanionMessage.ROLE_COMPANION);
    }

    /**
     * 未读条数。
     *
     * @param companionId 角色 ID
     *
     * @return 未读数
     */
    public long unread(long companionId) {
        return messages.countByCompanionIdAndRoleAndReadAtIsNull(companionId, CompanionMessage.ROLE_COMPANION);
    }

    /**
     * 某时刻之后她自己主动说过几句（不含用户要求的提醒）。
     *
     * @param companionId 角色 ID
     *
     * @param from 起始时刻（含）
     *
     * @return 条数
     */
    public long countProactiveSince(long companionId, LocalDateTime from) {
        return messages.countByCompanionIdAndProactiveTrueAndProactiveKindNotAndCreatedAtGreaterThanEqual(
                companionId, "owner", from);
    }

    /**
     * 标记已读（把这条及之前的她的消息标成已读）。
     *
     * @param companionId 角色 ID
     *
     * @param messageId 已读到的消息 ID（可空＝全部标记）
     *
     * @param now 当前时刻
     *
     * @return 本次标记的条数
     */
    @Transactional
    public int markRead(long companionId, Long messageId, LocalDateTime now) {
        List<CompanionMessage> unread = messages
                .findByCompanionIdOrderByIdDesc(companionId, PageRequest.of(0, 200))
                .stream()
                .filter(m -> CompanionMessage.ROLE_COMPANION.equals(m.getRole()))
                .filter(m -> m.getReadAt() == null)
                .filter(m -> messageId == null || m.getId() <= messageId)
                .toList();
        for (CompanionMessage message : unread) {
            message.setReadAt(now);
            messages.save(message);
        }
        return unread.size();
    }

    /**
     * 某时间段内的消息（时间线用）。
     *
     * @param companionId 角色 ID
     *
     * @param from 起始（含）
     *
     * @param to 结束（不含）
     *
     * @return 消息列表（正序）
     */
    public List<CompanionMessage> between(long companionId, LocalDateTime from, LocalDateTime to) {
        return messages.findByCompanionIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByIdAsc(
                companionId, from, to);
    }

    /**
     * 删除一条消息（重说时丢弃旧回复）。
     *
     * @param message 消息（非空）
     */
    @Transactional
    public void remove(CompanionMessage message) {
        messages.delete(message);
        threads.findById(message.getThreadId()).ifPresent(thread -> {
            int count = thread.getMessageCount() == null ? 0 : thread.getMessageCount();
            thread.setMessageCount(Math.max(0, count - 1));
            threads.save(thread);
        });
    }
}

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

package com.holzyn.actor.domain.companion.life;

import com.holzyn.actor.domain.companion.ai.CompanionAiClient;
import com.holzyn.actor.domain.companion.ai.CompanionScenes;
import com.holzyn.actor.domain.companion.chat.CompanionChatTimer;
import com.holzyn.actor.domain.companion.entity.CompanionMemory;
import com.holzyn.actor.domain.companion.entity.CompanionNote;
import com.holzyn.actor.domain.companion.entity.CompanionProfile;
import com.holzyn.actor.domain.companion.json.CompanionJson;
import com.holzyn.actor.domain.companion.persona.CompanionMemoryService;
import com.holzyn.actor.domain.companion.persona.CompanionPrompts;
import com.holzyn.actor.domain.companion.repository.CompanionNoteRepository;
import com.holzyn.actor.shared.util.CompanionPhase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 「自己的时间」：她有自己的精神生活，看到什么、想到什么，写成一条第一人称的笔记。
 *
 * <p><b>为什么不出网</b>：真联网要处理抓取频率、内容合规与凭据，那是独立插件该管的事。这里做的是
 * 「她有自己在意的事」这一能力的最小可信版本：主题来自她的人设兴趣或聊过的话题，成文由模型写成
 * 第一人称。她"看到了什么"是生成出来的，但她"在意什么"是真的——材料全部来自这个角色自己的档案与记忆。</p>
 *
 * <p><b>为什么分享要另走一步</b>：笔记写完不等于要发给用户。分享要过主动找你的抑制清单与概率
 * （{@link CompanionProactiveService}），这样"看到有意思的东西"不会变成推送频率的漏洞。</p>
 *
 * <p><b>为什么独白和笔记同表</b>：回「（不回）」时那点心思和笔记是同一种东西——脑子里的记录。
 * 分两张表会让"她这段时间在想什么"要查两处，而两处的字段几乎一样。</p>
 */
@Service
public class CompanionNoteService {

    private static final Logger log = LoggerFactory.getLogger(CompanionNoteService.class);

    /** 笔记正文长度范围（生成结果裁到这个区间内）。 */
    static final int MIN_CHARS = 30;

    /** 笔记正文上限。 */
    static final int MAX_CHARS = 400;

    /** 写到笔记的允许起始小时（含）。 */
    static final int SELF_TIME_START_HOUR = 9;

    /** 写到笔记的允许结束小时（不含）。 */
    static final int SELF_TIME_END_HOUR = 23;

    /** 每个节拍写笔记的基础概率（节拍是分钟级，概率必须小）。 */
    static final double BASE_CHANCE = 0.02;

    /** 被分享前最多往回看多少条笔记。 */
    private static final int SHARE_SCAN = 20;

    // 笔记口径在 prompts/companion_note/system.md：主题由 topicOf 选，正文由模型写。

    private final CompanionNoteRepository notes;
    private final CompanionMemoryService memories;
    private final CompanionLifeService life;
    private final CompanionLifeSettings settings;
    private final CompanionChatTimer timer;
    private final CompanionAiClient ai;

    public CompanionNoteService(CompanionNoteRepository notes,
                                CompanionMemoryService memories,
                                CompanionLifeService life,
                                CompanionLifeSettings settings,
                                CompanionChatTimer timer,
                                CompanionAiClient ai) {
        this.notes = notes;
        this.memories = memories;
        this.life = life;
        this.settings = settings;
        this.timer = timer;
        this.ai = ai;
    }

    /**
     * 节拍里评估一次要不要写笔记（时间窗口 + 每日上限 + 概率）。
     *
     * @param profile 角色主档（非空）
     *
     * @param nowEpochMs 当前时刻（Unix 毫秒）
     *
     * @return 新写的笔记；不写时为空
     */
    public Optional<CompanionNote> maybeWrite(CompanionProfile profile, long nowEpochMs) {
        if (settings.selfTimeDailyMax() <= 0) {
            return Optional.empty();
        }
        CompanionPhase phase = life.status(profile.getId(), nowEpochMs).phase();
        if (phase != CompanionPhase.AWAKE) {
            return Optional.empty();
        }
        int hour = life.zonedNow(profile, nowEpochMs).getHour();
        if (hour < SELF_TIME_START_HOUR || hour >= SELF_TIME_END_HOUR) {
            return Optional.empty();
        }
        LocalDateTime now = localOf(profile, nowEpochMs);
        long todayCount = notes.countByCompanionIdAndSourceKindNotAndCreatedAtGreaterThanEqual(
                profile.getId(), CompanionNote.KIND_MONOLOGUE, now.toLocalDate().atStartOfDay());
        if (todayCount >= settings.selfTimeDailyMax()) {
            return Optional.empty();
        }
        if (timer.nextDouble() >= BASE_CHANCE) {
            return Optional.empty();
        }
        return Optional.of(write(profile, nowEpochMs));
    }

    /**
     * 立刻写一条笔记（用户主动要求看"她自己的时间"时）。
     *
     * @param profile 角色主档（非空）
     *
     * @param nowEpochMs 当前时刻（Unix 毫秒）
     *
     * @return 落库后的笔记（非空）
     */
    public CompanionNote write(CompanionProfile profile, long nowEpochMs) {
        Topic topic = topicOf(profile);
        String reply = ai.complete(profile, CompanionScenes.NOTE,
                CompanionPrompts.system(CompanionScenes.NOTE,
                        Map.of("name", profile.getName() == null ? "她" : profile.getName())),
                "此刻在琢磨的主题：" + topic.text());
        String summary = reply.isBlank() ? ruleBased(topic) : reply;
        CompanionNote row = new CompanionNote();
        row.setCompanionId(profile.getId());
        row.setTopic(clip(topic.text(), 120));
        row.setSummary(clip(summary, MAX_CHARS));
        row.setSourceKind(topic.kind());
        row.setCreatedAt(localOf(profile, nowEpochMs));
        return notes.save(row);
    }

    /**
     * 记一条没说出口的独白（主动找人时决定不打扰）。
     *
     * @param profile 角色主档（非空）
     *
     * @param thought 独白正文
     *
     * @param nowEpochMs 当前时刻（Unix 毫秒）
     *
     * @return 落库后的记录
     */
    public CompanionNote monologue(CompanionProfile profile, String thought, long nowEpochMs) {
        CompanionNote row = new CompanionNote();
        row.setCompanionId(profile.getId());
        row.setTopic(null);
        row.setSummary(clip(thought == null || thought.isBlank() ? "想找他，但没打扰。" : thought, MAX_CHARS));
        row.setSourceKind(CompanionNote.KIND_MONOLOGUE);
        row.setCreatedAt(localOf(profile, nowEpochMs));
        return notes.save(row);
    }

    /**
     * 最近的笔记（不含独白，按时间倒序）。
     *
     * @param companionId 角色 ID
     *
     * @param limit 条数上限
     *
     * @return 笔记列表
     */
    public List<CompanionNote> recent(long companionId, int limit) {
        int size = Math.max(1, Math.min(60, limit));
        return notes.findByCompanionIdAndSourceKindNotOrderByIdDesc(
                companionId, CompanionNote.KIND_MONOLOGUE, PageRequest.of(0, size));
    }

    /**
     * 最近一条还没分享的笔记（分享候选）。
     *
     * @param companionId 角色 ID
     *
     * @return 笔记；没有时为空
     */
    public Optional<CompanionNote> shareCandidate(long companionId) {
        return notes.findFirstByCompanionIdAndSharedFalseAndSourceKindNotOrderByIdDesc(
                companionId, CompanionNote.KIND_MONOLOGUE);
    }

    /**
     * 标记已分享。
     *
     * @param note 笔记（非空）
     */
    public void markShared(CompanionNote note) {
        if (note == null || note.isShared()) {
            return;
        }
        note.setShared(true);
        notes.save(note);
    }

    /** 主题：优先他聊过的话题，其次她的兴趣，最后兜底。 */
    private Topic topicOf(CompanionProfile profile) {
        List<CompanionMemory> topics = new ArrayList<>(memories.byKind(profile.getId(), CompanionMemory.KIND_TOPIC));
        if (!topics.isEmpty()) {
            // 取最近一条话题记忆，去掉日期前缀（日记记忆形如「2026-11-21 今天…」）
            String text = topics.get(0).getContent();
            return new Topic(trimDatePrefix(text), CompanionNote.KIND_MEMORY);
        }
        List<String> interests = interestsOf(profile);
        if (!interests.isEmpty()) {
            int index = (int) Math.floor(timer.nextDouble() * interests.size());
            return new Topic(interests.get(Math.min(index, interests.size() - 1)), CompanionNote.KIND_INTEREST);
        }
        return new Topic("今天这样平常的日子", CompanionNote.KIND_INTEREST);
    }

    private static List<String> interestsOf(CompanionProfile profile) {
        JsonNode root = CompanionJson.read(profile.getPersonaJson());
        if (root == null || !root.has("interests") || !root.get("interests").isArray()) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (JsonNode item : root.get("interests")) {
            if (item.isString() && !item.asText().isBlank()) {
                out.add(item.asText().trim());
            }
        }
        return out;
    }

    private static String ruleBased(Topic topic) {
        return "又在想" + topic.text() + "这件事，说不上为什么，就是觉得有意思。改天问问他怎么看。";
    }

    private static String trimDatePrefix(String text) {
        String value = text == null ? "" : text.trim();
        if (value.length() > 11 && value.charAt(4) == '-' && value.charAt(7) == '-') {
            return value.substring(11).trim();
        }
        return value;
    }

    private static LocalDateTime localOf(CompanionProfile profile, long nowEpochMs) {
        ZoneId zone = ZoneId.of(profile.getTimezone() == null ? "Asia/Shanghai" : profile.getTimezone());
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(nowEpochMs), zone);
    }

    private static String clip(String text, int max) {
        String value = text == null ? "" : text.trim();
        return value.length() <= max ? value : value.substring(0, max);
    }

    /**
     * 笔记主题。
     *
     * @param text 主题文本
     *
     * @param kind 来源（memory / interest）
     */
    private record Topic(String text, String kind) {
    }
}

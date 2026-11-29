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
import com.holzyn.actor.domain.companion.chat.CompanionMessageService;
import com.holzyn.actor.domain.companion.entity.CompanionDiary;
import com.holzyn.actor.domain.companion.entity.CompanionMemory;
import com.holzyn.actor.domain.companion.entity.CompanionMessage;
import com.holzyn.actor.domain.companion.entity.CompanionProfile;
import com.holzyn.actor.domain.companion.persona.CompanionClaimGuard;
import com.holzyn.actor.domain.companion.persona.CompanionMemoryService;
import com.holzyn.actor.domain.companion.persona.CompanionPrompts;
import com.holzyn.actor.domain.companion.repository.CompanionDiaryRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 日记：把一天过成一段第一人称的文字，并把值得记住的事写进长期记忆。
 *
 * <p><b>什么时候写</b>：换日之后的第一次节拍，写的是<b>刚过去那一天</b>。这条时序很容易做反——
 * 在当天零点写"今天"的日记，写出来的只有上午的几件事；而在换日时写昨天，才拿到完整的一天。
 * 手动生成则针对"今天到现在为止"，那是用户主动要看，语义不同。</p>
 *
 * <p><b>为什么模型不可用时也写</b>：日记的价值一半在"每天有一行"，另一半在文字。模型挂了就退化成
 * 规则化摘要（聊了几句、心情如何、聊到哪句），它不好看，但能让时间线不断档——断档之后，
 * 「她那几天怎么了」这个问题就再也答不出来了。</p>
 *
 * <p><b>为什么写完还要写记忆</b>：日记是日粒度摘要，长期记忆是事实条目。只写日记的话，
 * 她在之后的对话里"记得那件事"就只能靠日记全文进上下文，而那一段每次都要占掉几百字。</p>
 */
@Service
public class CompanionDiaryService {

    private static final Logger log = LoggerFactory.getLogger(CompanionDiaryService.class);

    /** 一篇日记最多引用多少句对话（再长的对话对摘要没有增量）。 */
    private static final int MAX_DIALOGUE_LINES = 120;

    /** 每句对话截断长度。 */
    private static final int LINE_CLIP = 120;

    /** 日记正文长度上限（落库前截断，避免模型写成长篇）。 */
    private static final int DIARY_MAX_CHARS = 1200;

    /** 写进长期记忆的正文截断长度。 */
    private static final int MEMORY_CLIP = 200;

    /** 列表一次最多返回多少篇。 */
    private static final int MAX_LIST = 60;

    // 日记口径在 prompts/companion_diary/system.md：只写"怎么写"，当天的材料由 contextOf 组装。

    private final CompanionDiaryRepository diaries;
    private final CompanionMessageService messages;
    private final CompanionMemoryService memories;
    private final CompanionLifeService life;
    private final CompanionHolidayCalendar holidays;
    private final CompanionLifeSettings settings;
    private final CompanionAiClient ai;

    public CompanionDiaryService(CompanionDiaryRepository diaries,
                                 CompanionMessageService messages,
                                 CompanionMemoryService memories,
                                 CompanionLifeService life,
                                 CompanionHolidayCalendar holidays,
                                 CompanionLifeSettings settings,
                                 CompanionAiClient ai) {
        this.diaries = diaries;
        this.messages = messages;
        this.memories = memories;
        this.life = life;
        this.holidays = holidays;
        this.settings = settings;
        this.ai = ai;
    }

    /**
     * 换日之后补写刚过去那一天（同一天只写一次；没有活动就不写）。
     *
     * @param profile 角色主档（非空）
     *
     * @param nowEpochMs 当前时刻（Unix 毫秒）
     *
     * @return 新写的日记；不需要写或已经写过时为空
     */
    public Optional<CompanionDiary> writeIfDue(CompanionProfile profile, long nowEpochMs) {
        if (!settings.diaryEnabled()) {
            return Optional.empty();
        }
        LocalDate today = life.localDayOf(profile, nowEpochMs);
        LocalDate day = today.minusDays(1);
        if (diaries.existsByCompanionIdAndLocalDate(profile.getId(), today)
                || diaries.existsByCompanionIdAndLocalDate(profile.getId(), day)) {
            return Optional.empty();
        }
        ZoneId zone = zoneOf(profile);
        LocalDateTime from = day.atStartOfDay();
        LocalDateTime to = from.plusDays(1);
        List<CompanionMessage> dayMessages = messages.between(profile.getId(), from, to);
        if (dayMessages.isEmpty()) {
            return Optional.empty();
        }
        return Optional.ofNullable(write(profile, day, dayMessages, nowEpochMs, zone));
    }

    /**
     * 写指定日期的日记（已存在时直接返回那一篇）。
     *
     * @param profile 角色主档（非空）
     *
     * @param day 要写的本地日
     *
     * @param nowEpochMs 当前时刻（Unix 毫秒）
     *
     * @return 日记（非空）
     */
    public CompanionDiary write(CompanionProfile profile, LocalDate day, long nowEpochMs) {
        ZoneId zone = zoneOf(profile);
        LocalDateTime from = day.atStartOfDay();
        return write(profile, day, messages.between(profile.getId(), from, from.plusDays(1)), nowEpochMs, zone);
    }

    /**
     * 某角色最近的日记（按日期倒序）。
     *
     * @param companionId 角色 ID
     *
     * @param limit 条数上限
     *
     * @return 日记列表
     */
    public List<CompanionDiary> recent(long companionId, int limit) {
        int size = Math.max(1, Math.min(MAX_LIST, limit));
        return diaries.findByCompanionIdOrderByLocalDateDesc(companionId, PageRequest.of(0, size));
    }

    /**
     * 某天的日记。
     *
     * @param companionId 角色 ID
     *
     * @param day 本地日
     *
     * @return 日记；没写时为空
     */
    public Optional<CompanionDiary> of(long companionId, LocalDate day) {
        return diaries.findByCompanionIdAndLocalDate(companionId, day);
    }

    private CompanionDiary write(CompanionProfile profile, LocalDate day, List<CompanionMessage> dayMessages,
                                 long nowEpochMs, ZoneId zone) {
        Optional<CompanionDiary> existing = diaries.findByCompanionIdAndLocalDate(profile.getId(), day);
        if (existing.isPresent()) {
            return existing.get();
        }
        String moodSummary = moodSummaryOf(profile, day, nowEpochMs);
        String body = compose(profile, day, dayMessages, moodSummary);
        CompanionDiary row = new CompanionDiary();
        row.setCompanionId(profile.getId());
        row.setLocalDate(day);
        row.setContent(clip(body, DIARY_MAX_CHARS));
        row.setMoodSummary(clip(moodSummary, 64));
        row.setCreatedAt(LocalDateTime.ofInstant(Instant.ofEpochMilli(life.now()), zone));
        try {
            row = diaries.save(row);
        } catch (DataIntegrityViolationException e) {
            // 并发下另一条路径刚写过同一天：以库里那篇为准，不覆盖
            return diaries.findByCompanionIdAndLocalDate(profile.getId(), day).orElse(row);
        }
        rememberFrom(profile.getId(), day, row, dayMessages);
        return row;
    }

    /** 把日记里最值得记的一句写进长期记忆（幂等标记在日记行上）。 */
    private void rememberFrom(long companionId, LocalDate day, CompanionDiary diary,
                              List<CompanionMessage> dayMessages) {
        try {
            String content = firstSentence(diary.getContent());
            if (!content.isBlank()) {
                String claim = CompanionClaimGuard.firstUnsupportedClaim(content, evidenceOf(dayMessages));
                if (!claim.isEmpty()) {
                    // 日记里的转述本身就是编的：写进长期记忆等于把一次幻觉变成永久档案。
                    log.warn("[companion] 日记里的转述没有当天对话作根据，不写进记忆：companion={} day={} 原话={}",
                            companionId, day, claim);
                } else {
                    memories.remember(companionId, CompanionMemory.KIND_TOPIC,
                            clip(day + " " + content, MEMORY_CLIP), 2, "diary");
                }
            }
            diary.setMemoryWritten(true);
            diaries.save(diary);
        } catch (RuntimeException e) {
            log.warn("[companion] 日记写记忆失败（保留未写标记，稍后重试）：{}", e.getMessage());
        }
    }

    /** 生成正文：优先生成式，再退回规则化摘要。 */
    private String compose(CompanionProfile profile, LocalDate day, List<CompanionMessage> dayMessages,
                           String moodSummary) {
        String context = contextOf(profile, day, dayMessages, moodSummary);
        String reply = ai.complete(profile, CompanionScenes.DIARY,
                CompanionPrompts.system(CompanionScenes.DIARY,
                        Map.of("name", profile.getName() == null ? "她" : profile.getName(),
                                "call_sign", profile.getCallSign() == null ? "他" : profile.getCallSign())),
                context);
        if (!reply.isBlank() && personOk(reply, profile, dayMessages) && claimOk(reply, dayMessages)) {
            return reply;
        }
        if (!reply.isBlank()) {
            // 人称或转述不过关就整篇退回规则化摘要：宁可写一篇不好看的，也不要留一篇把他说成她的日记。
            log.warn("[companion] 日记不合格，退回规则化：companion={} day={} 原因={}",
                    profile.getId(), day, reasonOf(reply, profile, dayMessages));
        }
        return ruleBased(profile, day, dayMessages, moodSummary);
    }

    /**
     * 日记得是她自己写的：通篇有「我」，而且提到了他。
     *
     * <p><b>为什么用「有没有提到他」当人称的探针</b>：最常出的错不是第二人称，而是整篇用「我」写成
     * 他的一天（「今天加班到九点，领导还在群里@我」）。这种错在词法上没有破绽，但有一个稳定特征：
     * 她说的是他自己，却一次都没提到他。当天他明明说了好几句，日记里却一个「他」都没有——
     * 那基本就是坐错了椅子。反过来，只要她提了他一次，写的就是"我看着他/他说……"这一侧。</p>
     *
     * @param body        生成的正文
     *
     * @param profile     角色主档
     *
     * @param dayMessages 当天的对话
     *
     * @return true=像她的日记
     */
    static boolean personOk(String body, CompanionProfile profile, List<CompanionMessage> dayMessages) {
        String text = body == null ? "" : body;
        if (!text.contains("我")) {
            return false;
        }
        long his = dayMessages == null ? 0 : dayMessages.stream()
                .filter(message -> CompanionMessage.ROLE_USER.equals(message.getRole())).count();
        if (his < 3) {
            return true;
        }
        String callSign = profile.getCallSign() == null ? "" : profile.getCallSign().trim();
        return text.contains("他") || (!callSign.isEmpty() && text.contains(callSign));
    }

    /**
     * 日记里对「他说过什么」的转述要有当天对话作根据。
     *
     * @param body     生成的正文
     *
     * @param messages 当天的对话
     *
     * @return true=没有无据可查的转述
     */
    private static boolean claimOk(String body, List<CompanionMessage> messages) {
        return CompanionClaimGuard.firstUnsupportedClaim(body, evidenceOf(messages)).isEmpty();
    }

    private static String reasonOf(String body, CompanionProfile profile, List<CompanionMessage> messages) {
        if (!personOk(body, profile, messages)) {
            return body.contains("我") ? "通篇没有提到他（疑似写成他的日记）" : "缺少第一人称";
        }
        String claim = CompanionClaimGuard.firstUnsupportedClaim(body, evidenceOf(messages));
        return claim.isEmpty() ? "未知" : "无据可查的转述：" + claim;
    }

    private static String evidenceOf(List<CompanionMessage> messages) {
        List<String> parts = new ArrayList<>();
        for (CompanionMessage message : messages) {
            parts.add(message.getContent());
        }
        return CompanionClaimGuard.evidenceOf(parts);
    }

    /** 给模型的材料：日期、星期、当天对话、心情。 */
    private String contextOf(CompanionProfile profile, LocalDate day, List<CompanionMessage> dayMessages,
                             String moodSummary) {
        StringBuilder text = new StringBuilder();
        text.append("今天是 ").append(day).append("（").append(weekdayOf(day)).append("）");
        String holiday = holidays.labelOf(day);
        if (!holiday.isBlank()) {
            text.append("，").append(holiday);
        }
        text.append("。\n\n今天的对话（最多 ").append(MAX_DIALOGUE_LINES)
                .append(" 句；以「").append(profile.getCallSign() == null ? "他" : profile.getCallSign())
                .append("」开头的是他说的话，以「我」开头的是你自己说的话）：\n");
        String callSign = profile.getCallSign() == null ? "他" : profile.getCallSign();
        List<CompanionMessage> lines = tail(dayMessages, MAX_DIALOGUE_LINES);
        for (CompanionMessage message : lines) {
            String who = CompanionMessage.ROLE_USER.equals(message.getRole()) ? callSign : "我";
            text.append(who).append("：").append(clip(message.getContent(), LINE_CLIP)).append('\n');
        }
        text.append("\n今天的心情：").append(moodSummary).append('。');
        return text.toString();
    }

    /** 规则化摘要（模型不可用时仍留一行，时间线不断档）。 */
    private String ruleBased(CompanionProfile profile, LocalDate day, List<CompanionMessage> dayMessages,
                             String moodSummary) {
        String callSign = profile.getCallSign() == null ? "他" : profile.getCallSign();
        long mine = dayMessages.stream()
                .filter(m -> CompanionMessage.ROLE_COMPANION.equals(m.getRole())).count();
        long his = dayMessages.size() - mine;
        StringBuilder text = new StringBuilder();
        text.append(day).append("，").append(weekdayOf(day)).append("。");
        if (his == 0) {
            text.append("今天没怎么和").append(callSign).append("说话。");
        } else {
            text.append("和").append(callSign).append("说了 ").append(his).append(" 句，我回了 ")
                    .append(mine).append(" 句。");
            String lastMine = lastOfRole(dayMessages, CompanionMessage.ROLE_COMPANION);
            if (!lastMine.isBlank()) {
                text.append("最后我说的是「").append(clip(lastMine, 40)).append("」。");
            }
        }
        if (moodSummary != null && !moodSummary.isBlank()) {
            text.append("心里大概是").append(moodSummary).append("的样子。");
        }
        return text.toString();
    }

    /** 当天心情摘要：取那一天结束时刻的基调（回归是时间的函数，回溯读与当时读等价）。 */
    private String moodSummaryOf(CompanionProfile profile, LocalDate day, long nowEpochMs) {
        ZoneId zone = zoneOf(profile);
        long endOfDay = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1;
        var status = life.status(profile.getId(), Math.min(nowEpochMs, endOfDay));
        return status.moodLabel() + "（" + status.mood() + "）";
    }

    private static String lastOfRole(List<CompanionMessage> messages, String role) {
        for (int i = messages.size() - 1; i >= 0; i--) {
            if (role.equals(messages.get(i).getRole())) {
                return messages.get(i).getContent() == null ? "" : messages.get(i).getContent().trim();
            }
        }
        return "";
    }

    private static List<CompanionMessage> tail(List<CompanionMessage> messages, int limit) {
        if (messages.size() <= limit) {
            return messages;
        }
        return new ArrayList<>(messages.subList(messages.size() - limit, messages.size()));
    }

    private static String firstSentence(String text) {
        if (text == null) {
            return "";
        }
        String value = text.replaceAll("\\s+", " ").trim();
        int cut = value.length();
        for (String mark : new String[]{"。", "！", "？", ".", "!", "?"}) {
            int at = value.indexOf(mark);
            if (at > 0 && at < cut) {
                cut = at + 1;
            }
        }
        return value.substring(0, Math.min(cut, value.length()));
    }

    private static String weekdayOf(LocalDate day) {
        return switch (day.getDayOfWeek()) {
            case MONDAY -> "周一";
            case TUESDAY -> "周二";
            case WEDNESDAY -> "周三";
            case THURSDAY -> "周四";
            case FRIDAY -> "周五";
            case SATURDAY -> "周六";
            case SUNDAY -> "周日";
        };
    }

    private static ZoneId zoneOf(CompanionProfile profile) {
        return ZoneId.of(profile.getTimezone() == null ? "Asia/Shanghai" : profile.getTimezone());
    }

    private static String clip(String text, int max) {
        String value = text == null ? "" : text.trim();
        return value.length() <= max ? value : value.substring(0, max);
    }
}

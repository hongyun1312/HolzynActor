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

import com.holzyn.actor.domain.companion.bond.CompanionBondStages;
import com.holzyn.actor.domain.companion.chat.CompanionChatService;
import com.holzyn.actor.domain.companion.chat.CompanionChatTimer;
import com.holzyn.actor.domain.companion.chat.CompanionMessageService;
import com.holzyn.actor.domain.companion.entity.CompanionMessage;
import com.holzyn.actor.domain.companion.entity.CompanionNote;
import com.holzyn.actor.domain.companion.entity.CompanionProfile;
import com.holzyn.actor.shared.dto.CompanionStatusView;
import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.util.CompanionPhase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 主动找你：先过抑制清单，再掷骰子，掷中了也不是直接发消息。
 *
 * <p><b>为什么是"概率"而不是"打分求和"</b>：打分模型要给每个信号定权重，任何一次调参都要重新解释
 * 全部历史行为；而概率只有"基础概率 × 沉默倍数 + 情绪加成 + 饭点"，用户能直接感觉到"她找我的频率变了"。</p>
 *
 * <p><b>为什么抑制清单按顺序短路</b>：睡着、安静时段、今日已够、刚聊过——这四条里任意一条成立，
 * 后面的概率就毫无意义。先算概率再筛掉，等于每次节拍都白算一遍，还容易在筛选里漏掉一条。</p>
 *
 * <p><b>为什么掷中不等于发消息</b>：这是产品上的关键差别。她可以想你但没打扰你——念头交给角色，
 * 由她在同一轮生成里决定说不说；说不就落一条独白，不产生用户可见的消息。</p>
 */
@Service
public class CompanionProactiveService {

    private static final Logger log = LoggerFactory.getLogger(CompanionProactiveService.class);

    /** 沉默越久，概率越大的分档（分钟）。 */
    static final long SILENCE_STEP_1_MIN = 120;

    /** 第二档。 */
    static final long SILENCE_STEP_2_MIN = 240;

    /** 第三档。 */
    static final long SILENCE_STEP_3_MIN = 480;

    /** 各档的倍数。 */
    static final double SILENCE_FACTOR_1 = 1.2;
    static final double SILENCE_FACTOR_2 = 1.6;
    static final double SILENCE_FACTOR_3 = 2.2;

    /** 想念与无聊对概率的加成系数。 */
    static final double MISS_WEIGHT = 200.0;

    /** 无聊的加成系数。 */
    static final double BORED_WEIGHT = 300.0;

    /** 饭点加成。 */
    static final double MEAL_BONUS = 0.25;

    /** 午饭窗口（11:30–12:30）。 */
    static final int LUNCH_START = 11 * 60 + 30;
    static final int LUNCH_END = 12 * 60 + 30;

    /** 晚饭窗口（18:00–19:00）。 */
    static final int DINNER_START = 18 * 60;
    static final int DINNER_END = 19 * 60;

    /** 分享笔记的选中概率（有可分享的笔记时）。 */
    private static final double SHARE_PICK_CHANCE = 0.5;

    private final CompanionMessageService messages;
    private final CompanionNoteService notes;
    private final CompanionChatService chat;
    private final CompanionLifeService life;
    private final CompanionProactiveSettings settings;
    private final CompanionChatTimer timer;

    /** 上次掷骰时刻（进程内；重启后最多多掷一次，不影响每日上限）。 */
    private final Map<Long, Long> lastRollAt = new ConcurrentHashMap<>();

    /** 饭点是否已经问过（按「角色 + 日期 + 时段」记，避免午晚饭互相顶掉）。 */
    private final Map<Long, String> mealAsked = new ConcurrentHashMap<>();

    public CompanionProactiveService(CompanionMessageService messages,
                                     CompanionNoteService notes,
                                     CompanionChatService chat,
                                     CompanionLifeService life,
                                     CompanionProactiveSettings settings,
                                     CompanionChatTimer timer) {
        this.messages = messages;
        this.notes = notes;
        this.chat = chat;
        this.life = life;
        this.settings = settings;
        this.timer = timer;
    }

    /**
     * 一次主动评估（含抑制清单与掷骰）。
     *
     * @param profile 角色主档（非空）
     *
     * @param nowEpochMs 当前时刻（Unix 毫秒）
     *
     * @return 本轮结果；没有掷中或不该找时为空
     */
    public Optional<Outcome> maybeNudge(CompanionProfile profile, long nowEpochMs) {
        if (!settings.enabled() || profile.getCallSign() == null || profile.getCallSign().isBlank()) {
            return Optional.empty();
        }
        ZoneId zone = ZoneId.of(profile.getTimezone() == null ? "Asia/Shanghai" : profile.getTimezone());
        ZonedDateTime now = ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(nowEpochMs), zone);
        LocalDateTime nowLocal = now.toLocalDateTime();
        Map<Long, Long> rolls = lastRollAt;
        Long last = rolls.get(profile.getId());
        if (last != null && nowEpochMs - last < settings.rollIntervalMin() * 60_000L) {
            return Optional.empty();
        }
        rolls.put(profile.getId(), nowEpochMs);

        CompanionStatusView status = life.status(profile.getId(), nowEpochMs);
        Optional<CompanionNote> candidate = notes.shareCandidate(profile.getId());
        Inputs inputs = inputsOf(profile, status, now, nowLocal, candidate.isPresent());
        String blocked = suppressedBy(inputs);
        if (blocked != null) {
            log.debug("[companion] 这次不找：companion={} 原因={}", profile.getId(), blocked);
            return Optional.empty();
        }
        // 关系越近越会主动：倍率只放大「想找他」的意愿，上限仍由 maxChance 与每日上限守住。
        double bondMultiplier = CompanionBondStages.proactiveMultiplier(
                life.bondSnapshot(profile.getId()).stage());
        double probability = Math.min(settings.maxChance(), probability(inputs) * bondMultiplier);
        if (timer.nextDouble() >= probability) {
            log.debug("[companion] 这次没掷中：companion={} p={}", profile.getId(), round(probability));
            return Optional.empty();
        }
        Pick pick = pick(inputs, candidate, now);
        if (pick.kind().equals(CompanionMessage.PROACTIVE_MEAL)) {
            mealAsked.put(profile.getId(), mealKey(nowLocal, now));
        }
        CompanionChatService.CompanionTurn turn;
        try {
            turn = chat.proactive(profile.getId(), pick.nudge(), pick.kind());
        } catch (BizException e) {
            // 她说不出话时保持沉默，而不是把 503 抛给界面与节拍器：主动是背景行为，
            // 没有模型的时候"不打扰"比"报错"更接近她的行为。用户主动说话那条路仍然如实报错。
            log.warn("[companion] 想说但没能说出口：companion={} kind={} 原因={}",
                    profile.getId(), pick.kind(), e.getMessage());
            return Optional.of(new Outcome(pick.kind(), probability, false, null, true));
        }
        if (turn.silent()) {
            notes.monologue(profile, "想找他（" + pick.kind() + "），但没打扰。", nowEpochMs);
            log.info("[companion] 掷中但没打扰：companion={} p={} kind={}",
                    profile.getId(), round(probability), pick.kind());
            return Optional.of(new Outcome(pick.kind(), probability, false, null, false));
        }
        pick.note().ifPresent(notes::markShared);
        log.info("[companion] 主动说了：companion={} p={} kind={} messageId={}",
                profile.getId(), round(probability), pick.kind(), turn.replyMessageId());
        return Optional.of(new Outcome(pick.kind(), probability, true, turn.replyMessageId(), false));
    }

    /**
     * 立刻评估一次（调试端点用；同样受抑制清单与掷骰约束）。
     *
     * @param profile 角色主档（非空）
     *
     * @param nowEpochMs 当前时刻（Unix 毫秒）
     *
     * @return 本轮结果；被抑制或没掷中时为空
     */
    public Optional<Outcome> trigger(CompanionProfile profile, long nowEpochMs) {
        lastRollAt.remove(profile.getId());
        return maybeNudge(profile, nowEpochMs);
    }

    /**
     * 抑制清单：返回第一个命中的原因；全部通过时返回 {@code null}。
     *
     * @param inputs 评估输入
     *
     * @return 原因文本或 {@code null}
     */
    static String suppressedBy(Inputs inputs) {
        if (!inputs.enabled()) {
            return "总开关关着";
        }
        if (!inputs.hasCallSign()) {
            return "还没设置称呼";
        }
        if (inputs.asleep()) {
            // 睡眠是相位，不是时钟： naps、早睡、倒班都不落在 23–8 的安静时段里，
            // 只靠 quiet 拦不住"她睡着还来找你"。
            return "她睡着了";
        }
        if (inputs.quiet()) {
            return "安静时段";
        }
        if (inputs.dailyUsed() >= inputs.dailyCap()) {
            return "今天找够了";
        }
        if (inputs.silentMinutes() < inputs.minSilenceMin()) {
            return "刚聊过";
        }
        if (inputs.busy()) {
            return "她在自己的时间里";
        }
        return null;
    }

    /**
     * 这一次找他的概率。
     *
     * @param inputs 评估输入
     *
     * @return 0–cap 之间的概率
     */
    static double probability(Inputs inputs) {
        if (suppressedBy(inputs) != null) {
            return 0;
        }
        double p = inputs.baseChance();
        long silent = inputs.silentMinutes();
        if (silent > SILENCE_STEP_3_MIN) {
            p *= SILENCE_FACTOR_3;
        } else if (silent > SILENCE_STEP_2_MIN) {
            p *= SILENCE_FACTOR_2;
        } else if (silent > SILENCE_STEP_1_MIN) {
            p *= SILENCE_FACTOR_1;
        }
        p += inputs.miss() / MISS_WEIGHT + inputs.bored() / BORED_WEIGHT;
        if (inputs.sleepy()) {
            p *= 0.5;
        }
        if (inputs.mealSlot() && !inputs.mealAsked()) {
            p += MEAL_BONUS;
        }
        return Math.min(inputs.maxChance(), p);
    }

    /** 组装评估输入（把"库里的状态"翻译成纯函数参数）。 */
    private Inputs inputsOf(CompanionProfile profile, CompanionStatusView status, ZonedDateTime now,
                            LocalDateTime nowLocal, boolean noteAvailable) {
        int minuteOfDay = now.getHour() * 60 + now.getMinute();
        boolean mealSlot = (minuteOfDay >= LUNCH_START && minuteOfDay <= LUNCH_END)
                || (minuteOfDay >= DINNER_START && minuteOfDay <= DINNER_END);
        boolean asked = mealSlot && mealKey(nowLocal, now).equals(mealAsked.get(profile.getId()));
        long silentMinutes = messages.last(profile.getId())
                .map(CompanionMessage::getCreatedAt)
                .map(last -> Math.max(0, java.time.Duration.between(last, nowLocal).toMinutes()))
                .orElse(60L * 24);
        long dailyUsed = messages.countProactiveSince(profile.getId(), nowLocal.toLocalDate().atStartOfDay());
        int miss = 0;
        int bored = 0;
        for (var dim : status.dims()) {
            if ("miss".equals(dim.key())) {
                miss = dim.value();
            } else if ("bored".equals(dim.key())) {
                bored = dim.value();
            }
        }
        boolean sleepy = status.phase() == CompanionPhase.SLEEPY;
        boolean asleep = status.phase() == CompanionPhase.ASLEEP;
        boolean quiet = settings.quietAt(now.getHour());
        return new Inputs(settings.enabled(), profile.getCallSign() != null && !profile.getCallSign().isBlank(),
                asleep, quiet, (int) dailyUsed, settings.dailyCap(), silentMinutes, settings.minSilenceMin(),
                miss, bored, sleepy, mealSlot, asked, noteAvailable, false,
                settings.baseChance(), settings.maxChance());
    }

    /** 选一种由头，并把念头写出来（由角色决定说不说）。 */
    private Pick pick(Inputs inputs, Optional<CompanionNote> candidate, ZonedDateTime now) {
        if (candidate.isPresent() && timer.nextDouble() < SHARE_PICK_CHANCE) {
            CompanionNote note = candidate.get();
            String topic = note.getTopic() == null || note.getTopic().isBlank() ? "刚看到的东西" : note.getTopic();
            return new Pick(CompanionMessage.PROACTIVE_SHARE,
                    "我刚在琢磨" + topic + "，想到" + excerpt(note.getSummary())
                            + "。想跟他说说这个。想找他就直接写要发给他的话；觉得现在不合适（他在忙、太晚了），"
                            + "就写（不回）。",
                    Optional.of(note));
        }
        String callSign = "他";
        if (inputs.mealSlot() && !inputs.mealAsked()) {
            return new Pick(CompanionMessage.PROACTIVE_MEAL,
                    "到饭点了，想问问" + callSign + "吃饭没、吃的什么。想找他就直接写要发给他的话；"
                            + "觉得现在不合适就写（不回）。", Optional.empty());
        }
        if (inputs.silentMinutes() > SILENCE_STEP_1_MIN) {
            return new Pick(CompanionMessage.PROACTIVE_MISS,
                    "有一阵没说话了（上次是 " + humanize(inputs.silentMinutes()) + "前），有点想他。"
                            + "想找他就直接写要发给他的话；觉得现在不合适就写（不回）。", Optional.empty());
        }
        List<String> options = new ArrayList<>();
        options.add("有点无聊，想找他说两句，说什么都行。");
        options.add("想问问他在干嘛，今天过得怎么样。");
        if (inputs.noteAvailable()) {
            options.add("想起刚才琢磨的事，想跟他说说。");
        }
        int index = Math.min(options.size() - 1, (int) Math.floor(timer.nextDouble() * options.size()));
        return new Pick(CompanionMessage.PROACTIVE_IDLE,
                options.get(index) + "想找他就直接写要发给他的话；觉得现在不合适就写（不回）。", Optional.empty());
    }

    private static String mealKey(LocalDateTime nowLocal, ZonedDateTime now) {
        boolean lunch = now.getHour() * 60 + now.getMinute() <= LUNCH_END;
        return nowLocal.toLocalDate() + (lunch ? ":lunch" : ":dinner");
    }

    private static String excerpt(String text) {
        String value = text == null ? "" : text.replaceAll("\\s+", " ").trim();
        return value.length() <= 60 ? value : value.substring(0, 60) + "…";
    }

    private static String humanize(long minutes) {
        if (minutes < 60) {
            return minutes + " 分钟";
        }
        if (minutes < 24 * 60) {
            return (minutes / 60) + " 小时";
        }
        return (minutes / (24 * 60)) + " 天";
    }

    private static double round(double value) {
        return Math.round(value * 100) / 100.0;
    }

    /**
     * 一次评估的输入（纯数据，便于单测）。
     *
     * @param enabled 允许主动
     *
     * @param hasCallSign 设置了称呼
     *
     * @param asleep 睡着了
     *
     * @param quiet 安静时段
     *
     * @param dailyUsed 今天已经主动几次
     *
     * @param dailyCap 每日上限
     *
     * @param silentMinutes 距上次对话多少分钟
     *
     * @param minSilenceMin 刚聊过的阈值
     *
     * @param miss 想念强度
     *
     * @param bored 无聊强度
     *
     * @param sleepy 犯困
     *
     * @param mealSlot 此刻是饭点窗口
     *
     * @param mealAsked 这个时段已经问过
     *
     * @param noteAvailable 有可分享的笔记
     *
     * @param busy 她在自己的时间里
     *
     * @param baseChance 基础概率
     *
     * @param maxChance 概率上限
     */
    public record Inputs(boolean enabled, boolean hasCallSign, boolean asleep, boolean quiet,
                         int dailyUsed, int dailyCap, long silentMinutes, int minSilenceMin,
                         int miss, int bored, boolean sleepy, boolean mealSlot, boolean mealAsked,
                         boolean noteAvailable, boolean busy, double baseChance, double maxChance) {
    }

    /**
     * 一次主动的结果。
     *
     * @param kind 由头类型
     *
     * @param probability 本次概率（日志与调试用）
     *
     * @param spoken 是否真的发出了消息（false=只记了独白或没能说出口）
     *
     * @param messageId 消息 ID（没发时为空）
     *
     * @param degraded true=她想说但这轮没能说出口（模型/网关不可用），与「主动选择不说」是两件事：
     * 前者是环境问题，界面要能说清"不是她不想说"
     */
    public record Outcome(String kind, double probability, boolean spoken, Long messageId, boolean degraded) {
    }

    /** 选中的由头与念头。 */
    private record Pick(String kind, String nudge, Optional<CompanionNote> note) {
    }
}

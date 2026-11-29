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

package com.holzyn.actor.domain.companion.plugin;

import com.holzyn.actor.domain.companion.ai.CompanionScenes;
import com.holzyn.actor.domain.companion.chat.CompanionContextSettings;
import com.holzyn.actor.domain.companion.life.CompanionHolidayCalendar;
import com.holzyn.actor.domain.companion.life.CompanionLifeScheduler;
import com.holzyn.actor.domain.companion.life.CompanionLifeSettings;
import com.holzyn.actor.domain.companion.life.CompanionLifeTicker;
import com.holzyn.actor.domain.companion.life.CompanionMoodModel;
import com.holzyn.actor.domain.companion.life.CompanionProactiveSettings;
import com.holzyn.actor.domain.companion.rhythm.CompanionRhythmSettings;
import com.holzyn.actor.domain.companion.space.CompanionProfileService;
import com.holzyn.actor.shared.port.PresenceClockPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 陪伴插件的装配：开关、默认模板、真实时间口径、对话节奏参数。
 *
 * <p><b>插件自己装配自己</b>：本类不 import 任何 app / legacy 类型，由组件扫描顺带发现。
 * 这就是"插件只依赖契约"的可执行含义——拿掉 {@code actor-module-companion} 这个 jar，
 * 应用照样能起，只是陪伴相关的入口全部不可用。</p>
 *
 * <p><b>关闭时为什么不报错</b>：陪伴是可选能力，用户不用它不该让服务起不来。关闭的可见后果是
 * 启动日志一行 WARN，加上所有陪伴入口不可达；这比"启动失败，让用户改配置"友好，
 * 也比"静默不装配、调用方拿到 null"安全——后者会让关闭状态伪装成"功能坏了"。</p>
 */
@Configuration(proxyBeanMethods = false)
public class CompanionPluginConfiguration {

    private static final Logger log = LoggerFactory.getLogger(CompanionPluginConfiguration.class);

    /** 插件总开关。 */
    public static final String ENABLED_PROPERTY = "holzyn.actor.plugins.companion.enabled";

    /** 默认人设模板键。 */
    public static final String TEMPLATE_PROPERTY = "holzyn.actor.plugins.companion.default-template";

    /** 内置的默认模板键（陪伴角色的完整默认人设与参数集）。 */
    public static final String TEMPLATE_JINGJING = "jingjing";

    /** 换日时刻（几点之后算新的一天）。 */
    public static final String DAY_ROTATE_HOUR_PROPERTY = "holzyn.actor.companion.day.rotate-hour";

    /** 换日时刻默认值：凌晨 5 点前还算前一天夜里。 */
    public static final int DEFAULT_DAY_ROTATE_HOUR = 5;

    /** 陪伴域时间偏移（毫秒；0=真实时间）。回放测试用，非产品功能。 */
    public static final String CLOCK_OFFSET_PROPERTY = "holzyn.actor.companion.clock.offset-ms";

    // ==================== 对话节奏参数 ====================

    /** 打字速度（字/秒）。 */
    public static final String TYPING_CPS_PROPERTY = "holzyn.actor.companion.rhythm.typing-cps";

    /** 「正在输入」最短时长（毫秒）。 */
    public static final String TYPING_MIN_MS_PROPERTY = "holzyn.actor.companion.rhythm.typing-min-ms";

    /** 「正在输入」最长时长（毫秒）。 */
    public static final String TYPING_MAX_MS_PROPERTY = "holzyn.actor.companion.rhythm.typing-max-ms";

    /** 发送前抖动比例。 */
    public static final String JITTER_PROPERTY = "holzyn.actor.companion.rhythm.pre-send-jitter-ratio";

    /** 分段之间最短停顿（毫秒）。 */
    public static final String SEGMENT_PAUSE_MIN_PROPERTY = "holzyn.actor.companion.rhythm.segment-pause-min-ms";

    /** 分段之间最长停顿（毫秒）。 */
    public static final String SEGMENT_PAUSE_MAX_PROPERTY = "holzyn.actor.companion.rhythm.segment-pause-max-ms";

    /** 单条消息等待上限（毫秒）。 */
    public static final String MAX_DELAY_PROPERTY = "holzyn.actor.companion.rhythm.max-delay-ms";

    /** 「在忙」倍率。 */
    public static final String BUSY_MULTIPLIER_PROPERTY = "holzyn.actor.companion.rhythm.busy-multiplier";

    /** 睡着倍率。 */
    public static final String ASLEEP_MULTIPLIER_PROPERTY = "holzyn.actor.companion.rhythm.asleep-multiplier";

    /** 连发合并窗口（毫秒）。 */
    public static final String MERGE_WINDOW_PROPERTY = "holzyn.actor.companion.rhythm.merge-window-ms";

    /** 一次回复最多几条。 */
    public static final String MAX_SEGMENTS_PROPERTY = "holzyn.actor.companion.rhythm.max-segments";

    /** 是否允许「（不回）」。 */
    public static final String SILENT_REPLY_PROPERTY = "holzyn.actor.companion.rhythm.silent-reply";

    /** 已读策略。 */
    public static final String READ_MODE_PROPERTY = "holzyn.actor.companion.rhythm.read-mode";

    /** 陪伴对话场景码（trace / 用量 / 模板版本留痕）。 */
    public static final String SCENE_CHAT = CompanionScenes.CHAT;

    // ==================== 上下文压缩 ====================

    /** 模型上下文窗口（token）：压缩水位按它算。 */
    public static final String CONTEXT_WINDOW_TOKENS_PROPERTY = "holzyn.actor.companion.context.window-tokens";

    /** 触发压缩的占比（默认四成）。 */
    public static final String CONTEXT_THRESHOLD_RATIO_PROPERTY = "holzyn.actor.companion.context.threshold-ratio";

    /** 压缩后原样保留的最近消息条数。 */
    public static final String CONTEXT_KEEP_TAIL_PROPERTY = "holzyn.actor.companion.context.keep-tail";

    /** 空闲多少小时后下一次对话先压缩（0=关）。 */
    public static final String CONTEXT_IDLE_HOURS_PROPERTY = "holzyn.actor.companion.context.idle-hours";

    /** 至少压掉多少条才值得压。 */
    public static final String CONTEXT_MIN_SPAN_MESSAGES_PROPERTY =
            "holzyn.actor.companion.context.min-span-messages";

    // ==================== 个人层节拍 ====================

    /** 节拍间隔（毫秒）。 */
    public static final String LIFE_TICK_MS_PROPERTY = "holzyn.actor.companion.life.tick-ms";

    /** 离线结算条数上限。 */
    public static final String LIFE_MAX_OFFLINE_EVENTS_PROPERTY =
            "holzyn.actor.companion.life.max-offline-events";

    /** 离线补算的小时上限。 */
    public static final String LIFE_MAX_SETTLE_HOURS_PROPERTY = "holzyn.actor.companion.life.max-settle-hours";

    /** 心情基线。 */
    public static final String LIFE_MOOD_BASE_PROPERTY = "holzyn.actor.companion.life.mood-base";

    /** 基调半衰期（小时）。 */
    public static final String LIFE_MOOD_HALF_LIFE_PROPERTY =
            "holzyn.actor.companion.life.mood-half-life-hours";

    /** 每天最多写几条自己的时间。 */
    public static final String LIFE_SELF_TIME_DAILY_MAX_PROPERTY =
            "holzyn.actor.companion.life.self-time.daily-max";

    /** 是否自动写日记。 */
    public static final String LIFE_DIARY_ENABLED_PROPERTY = "holzyn.actor.companion.life.diary-enabled";

    // ==================== 主动找你 ====================

    /** 是否允许主动。 */
    public static final String PROACTIVE_ENABLED_PROPERTY = "holzyn.actor.companion.proactive.enabled";

    /** 每日上限。 */
    public static final String PROACTIVE_DAILY_CAP_PROPERTY = "holzyn.actor.companion.proactive.daily-cap";

    /** 基础概率。 */
    public static final String PROACTIVE_BASE_CHANCE_PROPERTY = "holzyn.actor.companion.proactive.base-chance";

    /** 概率上限。 */
    public static final String PROACTIVE_CAP_PROPERTY = "holzyn.actor.companion.proactive.cap";

    /** 掷骰间隔（分钟）。 */
    public static final String PROACTIVE_ROLL_INTERVAL_PROPERTY =
            "holzyn.actor.companion.proactive.roll-interval-min";

    /** 刚聊过的阈值（分钟）。 */
    public static final String PROACTIVE_MIN_SILENCE_PROPERTY =
            "holzyn.actor.companion.proactive.min-silence-min";

    /** 安静时段开始（小时）。 */
    public static final String PROACTIVE_QUIET_START_PROPERTY =
            "holzyn.actor.companion.proactive.quiet-start";

    /** 安静时段结束（小时）。 */
    public static final String PROACTIVE_QUIET_END_PROPERTY = "holzyn.actor.companion.proactive.quiet-end";

    /** 分享笔记的额外概率。 */
    public static final String PROACTIVE_NOTE_SHARE_CHANCE_PROPERTY =
            "holzyn.actor.companion.proactive.note-share-chance";

    /**
     * 插件开关与默认模板。
     *
     * <p>模板键为空时<b>直接拒绝启动</b>：空模板意味着"创建角色时没有人设骨架"，而人设骨架缺失不会
     * 在任何一次请求里报错，只会让角色在第一次对话时表现得像一个通用助手——这类"静默降级成
     * 通用助手"正是陪伴模式最不能接受的失败方式。</p>
     *
     * @param enabled 是否启用
     *
     * @param defaultTemplate 默认模板键
     *
     * @return 插件设置（非空）
     *
     * @throws IllegalStateException 默认模板键为空
     */
    @Bean
    public CompanionPluginSettings companionPluginSettings(
            @Value("${" + ENABLED_PROPERTY + ":true}") boolean enabled,
            @Value("${" + TEMPLATE_PROPERTY + ":" + TEMPLATE_JINGJING + "}") String defaultTemplate) {
        String template = defaultTemplate == null ? "" : defaultTemplate.trim();
        if (template.isEmpty()) {
            throw new IllegalStateException(TEMPLATE_PROPERTY + " 不能为空："
                    + "空模板会让新建的陪伴角色没有人设骨架，进而在对话中退化成通用助手。"
                    + "要恢复内置人设请填 " + TEMPLATE_JINGJING);
        }
        if (enabled) {
            log.info("[plugin][companion] 已启用（默认模板 = {}）", template);
        } else {
            log.warn("[plugin][companion] 已关闭：陪伴入口隐藏、陪伴接口返回不可用、陪伴入场不可用；"
                    + "已存在的陪伴角色与消息不会被删除");
        }
        return new CompanionPluginSettings(enabled, template);
    }

    /**
     * 真实时间口径（陪伴域唯一时间来源）。
     *
     * <p><b>为什么它不随插件开关条件装配</b>：陪伴域的每个服务都以它为时间入参，插件关闭时这些服务
     * 仍然要能装配起来——关闭的表达是「入口隐藏、接口返回不可用」，不是「容器起不来」。一个没有消费者的
     * 时钟本身不产生任何副作用，比「关掉插件就连带把装配弄崩」安全得多。</p>
     *
     * @param rotateHour 换日时刻（0–23）
     *
     * @param offsetMillis 时间偏移（毫秒；0=真实时间）
     *
     * @return 真实时间端口实现（非空）
     */
    @Bean
    public PresenceClockPort presenceClockPort(
            @Value("${" + DAY_ROTATE_HOUR_PROPERTY + ":" + DEFAULT_DAY_ROTATE_HOUR + "}") int rotateHour,
            @Value("${" + CLOCK_OFFSET_PROPERTY + ":0}") long offsetMillis) {
        if (offsetMillis != 0L) {
            // 非 0 = 回放模式：陪伴域现在起的所有时间（含提示词里的「此刻」与落库时间）都整体偏移。
            log.warn("[plugin][companion] 时间偏移已启用：{} ms（{}）。这不是产品功能，"
                    + "回放结束后请把 {} 改回 0", offsetMillis, CLOCK_OFFSET_PROPERTY, CLOCK_OFFSET_PROPERTY);
        }
        return new PresenceClockAdapter(rotateHour, offsetMillis);
    }

    /**
     * 对话节奏参数（校验在 record 的构造器里，非法组合启动即失败）。
     *
     * @param typingCps 打字速度（字/秒）
     *
     * @param typingMinMs 「正在输入」最短时长
     *
     * @param typingMaxMs 「正在输入」最长时长
     *
     * @param jitterRatio 抖动比例
     *
     * @param segmentPauseMinMs 分段停顿下界
     *
     * @param segmentPauseMaxMs 分段停顿上界
     *
     * @param maxDelayMs 单条等待上限
     *
     * @param busyMultiplier 「在忙」倍率
     *
     * @param asleepMultiplier 睡着倍率
     *
     * @param mergeWindowMs 连发合并窗口
     *
     * @param maxSegments 一次回复最多几条
     *
     * @param silentReply 是否允许「（不回）」
     *
     * @param readMode 已读策略
     *
     * @return 节奏参数（非空）
     */
    @Bean
    public CompanionRhythmSettings companionRhythmSettings(
            @Value("${" + TYPING_CPS_PROPERTY + ":5}") double typingCps,
            @Value("${" + TYPING_MIN_MS_PROPERTY + ":900}") long typingMinMs,
            @Value("${" + TYPING_MAX_MS_PROPERTY + ":9000}") long typingMaxMs,
            @Value("${" + JITTER_PROPERTY + ":0.25}") double jitterRatio,
            @Value("${" + SEGMENT_PAUSE_MIN_PROPERTY + ":600}") long segmentPauseMinMs,
            @Value("${" + SEGMENT_PAUSE_MAX_PROPERTY + ":1600}") long segmentPauseMaxMs,
            @Value("${" + MAX_DELAY_PROPERTY + ":15000}") long maxDelayMs,
            @Value("${" + BUSY_MULTIPLIER_PROPERTY + ":2.5}") double busyMultiplier,
            @Value("${" + ASLEEP_MULTIPLIER_PROPERTY + ":8.0}") double asleepMultiplier,
            @Value("${" + MERGE_WINDOW_PROPERTY + ":1200}") long mergeWindowMs,
            @Value("${" + MAX_SEGMENTS_PROPERTY + ":3}") int maxSegments,
            @Value("${" + SILENT_REPLY_PROPERTY + ":true}") boolean silentReply,
            @Value("${" + READ_MODE_PROPERTY + ":" + CompanionRhythmSettings.READ_ON_SEEN + "}") String readMode) {
        return new CompanionRhythmSettings(typingCps, typingMinMs, typingMaxMs, jitterRatio,
                segmentPauseMinMs, segmentPauseMaxMs, maxDelayMs, busyMultiplier, asleepMultiplier,
                mergeWindowMs, maxSegments, silentReply, readMode);
    }

    /**
     * 个人层节拍参数（越界在构造器里拒绝）。
     *
     * @param tickMs 节拍间隔（毫秒）
     *
     * @param maxOfflineEvents 离线结算条数上限
     *
     * @param maxSettleHours 离线补算的小时上限
     *
     * @param moodBase 心情基线
     *
     * @param moodHalfLifeHours 基调半衰期（小时）
     *
     * @param selfTimeDailyMax 每天最多写几条自己的时间
     *
     * @param diaryEnabled 是否自动写日记
     *
     * @return 节拍参数（非空）
     */
    @Bean
    public CompanionLifeSettings companionLifeSettings(
            @Value("${" + LIFE_TICK_MS_PROPERTY + ":60000}") long tickMs,
            @Value("${" + LIFE_MAX_OFFLINE_EVENTS_PROPERTY + ":3}") int maxOfflineEvents,
            @Value("${" + LIFE_MAX_SETTLE_HOURS_PROPERTY + ":72}") int maxSettleHours,
            @Value("${" + LIFE_MOOD_BASE_PROPERTY + ":" + CompanionMoodModel.DEFAULT_BASE + "}") int moodBase,
            @Value("${" + LIFE_MOOD_HALF_LIFE_PROPERTY + ":" + CompanionMoodModel.DEFAULT_HALF_LIFE_HOURS + "}")
            double moodHalfLifeHours,
            @Value("${" + LIFE_SELF_TIME_DAILY_MAX_PROPERTY + ":2}") int selfTimeDailyMax,
            @Value("${" + LIFE_DIARY_ENABLED_PROPERTY + ":true}") boolean diaryEnabled) {
        return new CompanionLifeSettings(tickMs, maxOfflineEvents, maxSettleHours, moodBase,
                moodHalfLifeHours, selfTimeDailyMax, diaryEnabled);
    }

    /**
     * 对话上下文的压缩参数（越界在构造器里拒绝）。
     *
     * <p>窗口值要显式配置：模型目录允许 {@code contextWindow} 为空（本地自建网关普遍不报），
     * 拿不到就没法算「已占四成」。默认 64000 取的是常见线路的保守值——宁可早压一次，
     * 也不要在超限之后才发现上下文早就满了。</p>
     *
     * @param windowTokens 模型上下文窗口（token）
     *
     * @param thresholdRatio 触发压缩的占比
     *
     * @param keepTail 压缩后原样保留的最近消息条数
     *
     * @param idleHours 空闲多少小时后下一次对话先压缩（0=关）
     *
     * @param minSpanMessages 至少压掉多少条才值得压
     *
     * @return 压缩参数（非空）
     */
    @Bean
    public CompanionContextSettings companionContextSettings(
            @Value("${" + CONTEXT_WINDOW_TOKENS_PROPERTY + ":" + CompanionContextSettings.DEFAULT_WINDOW_TOKENS + "}")
            int windowTokens,
            @Value("${" + CONTEXT_THRESHOLD_RATIO_PROPERTY + ":" + CompanionContextSettings.DEFAULT_THRESHOLD_RATIO + "}")
            double thresholdRatio,
            @Value("${" + CONTEXT_KEEP_TAIL_PROPERTY + ":" + CompanionContextSettings.DEFAULT_KEEP_TAIL + "}")
            int keepTail,
            @Value("${" + CONTEXT_IDLE_HOURS_PROPERTY + ":" + CompanionContextSettings.DEFAULT_IDLE_HOURS + "}")
            int idleHours,
            @Value("${" + CONTEXT_MIN_SPAN_MESSAGES_PROPERTY + ":" + CompanionContextSettings.DEFAULT_MIN_SPAN_MESSAGES + "}")
            int minSpanMessages) {
        return new CompanionContextSettings(windowTokens, thresholdRatio, keepTail, idleHours, minSpanMessages);
    }

    /**
     * 主动找你的参数（越界在构造器里拒绝）。
     *
     * @param enabled 是否允许主动
     *
     * @param dailyCap 每日上限
     *
     * @param baseChance 基础概率
     *
     * @param maxChance 概率上限
     *
     * @param rollIntervalMin 掷骰间隔（分钟）
     *
     * @param minSilenceMin 刚聊过的阈值（分钟）
     *
     * @param quietStart 安静时段开始（小时）
     *
     * @param quietEnd 安静时段结束（小时）
     *
     * @param noteShareChance 分享笔记的额外概率
     *
     * @return 主动参数（非空）
     */
    @Bean
    public CompanionProactiveSettings companionProactiveSettings(
            @Value("${" + PROACTIVE_ENABLED_PROPERTY + ":true}") boolean enabled,
            @Value("${" + PROACTIVE_DAILY_CAP_PROPERTY + ":4}") int dailyCap,
            @Value("${" + PROACTIVE_BASE_CHANCE_PROPERTY + ":0.3}") double baseChance,
            @Value("${" + PROACTIVE_CAP_PROPERTY + ":0.9}") double maxChance,
            @Value("${" + PROACTIVE_ROLL_INTERVAL_PROPERTY + ":45}") int rollIntervalMin,
            @Value("${" + PROACTIVE_MIN_SILENCE_PROPERTY + ":30}") int minSilenceMin,
            @Value("${" + PROACTIVE_QUIET_START_PROPERTY + ":23}") int quietStart,
            @Value("${" + PROACTIVE_QUIET_END_PROPERTY + ":8}") int quietEnd,
            @Value("${" + PROACTIVE_NOTE_SHARE_CHANCE_PROPERTY + ":0.5}") double noteShareChance) {
        return new CompanionProactiveSettings(enabled, dailyCap, baseChance, maxChance, rollIntervalMin,
                minSilenceMin, quietStart, quietEnd, noteShareChance);
    }

    /**
     * 法定节假日表（随包发布；缺某年时那一年按周末判断）。
     *
     * <p>加载"去年到明年"三年：跨年那几天（12 月 31 日 23:59）也要判对第二天上不上班，
     * 而老年份用于回溯日记与时间线时判断那一天是不是假日。</p>
     *
     * @return 日历（非空）
     */
    @Bean
    public CompanionHolidayCalendar companionHolidayCalendar() {
        int year = java.time.LocalDate.now().getYear();
        return CompanionHolidayCalendar.loading(year - 1, year, year + 1);
    }

    /**
     * 个人层调度器（跟随 Spring 生命周期启停；插件关闭时不启动）。
     *
     * @param profiles 角色主档服务
     *
     * @param ticker 节拍编排
     *
     * @param settings 节拍参数
     *
     * @param pluginSettings 插件设置（总开关）
     *
     * @param worldContext 目录库上下文切换（陪伴数据只在目录库，后台线程没有路径规则兜底）
     *
     * @return 调度器（非空）
     */
    @Bean
    public CompanionLifeScheduler companionLifeScheduler(CompanionProfileService profiles,
                                                         CompanionLifeTicker ticker,
                                                         CompanionLifeSettings settings,
                                                         CompanionPluginSettings pluginSettings,
                                                         com.holzyn.actor.shared.port.WorldContextPort worldContext) {
        return new CompanionLifeScheduler(profiles, ticker, settings, pluginSettings.enabled(), worldContext);
    }
}

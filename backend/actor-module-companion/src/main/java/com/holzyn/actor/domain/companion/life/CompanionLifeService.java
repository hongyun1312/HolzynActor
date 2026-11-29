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

import com.holzyn.actor.domain.companion.bond.CompanionBondService;
import com.holzyn.actor.domain.companion.chat.CompanionMessageService;
import com.holzyn.actor.domain.companion.entity.CompanionProfile;
import com.holzyn.actor.domain.companion.entity.CompanionSchedule;
import com.holzyn.actor.domain.companion.entity.CompanionState;
import com.holzyn.actor.domain.companion.json.CompanionJson;
import com.holzyn.actor.domain.companion.repository.CompanionScheduleRepository;
import com.holzyn.actor.domain.companion.repository.CompanionStateRepository;
import com.holzyn.actor.domain.companion.space.CompanionProfileService;
import com.holzyn.actor.shared.dto.CompanionEventView;
import com.holzyn.actor.shared.dto.CompanionMoodDimView;
import com.holzyn.actor.shared.dto.CompanionStatusView;
import com.holzyn.actor.shared.port.PresenceClockPort;
import com.holzyn.actor.shared.util.CompanionPhase;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;

/**
 * 陪伴「个人层」的领域服务：心情回归、作息相位、节拍与离线结算。
 *
 * <p><b>为什么这一层的节拍来自真实时间</b>：世界模式的推进由项目时钟决定（可以暂停、加速、重定基），
 * 而"她这一天过得怎么样"是真实发生的事。挂在世界 tick 上会得到两个荒谬结论：世界冻结 8 小时，
 * 她的心情一点没变；世界快进 3 天，她写了 3 篇日记。</p>
 *
 * <p><b>为什么回归只算不写、节拍才写</b>：状态接口会被界面反复轮询。每次轮询都写库，等于把
 * "看一眼她怎么样"变成写事务；而回归是时间的纯函数。{@link #tick} 才落库，并且用
 * {@code lastTickEpochMs} 做幂等键——同一毫秒重复推进只生效一次。</p>
 *
 * <p><b>离线结算为什么不能只返回空表</b>："没发生过任何事"与"这段时间她睡了又醒"是两回事。
 * 结算按小时采样相位变化，至少能答出"她几点睡的、几点起的"；条数有上限，避免离线一周回来
 * 收到 200 条记录。</p>
 */
@Service
public class CompanionLifeService {

    private final CompanionProfileService profiles;
    private final CompanionMessageService messages;
    private final CompanionStateRepository states;
    private final CompanionScheduleRepository schedules;
    private final CompanionMoodLogService moodLogs;
    private final CompanionHolidayCalendar holidays;
    private final CompanionLifeSettings settings;
    private final PresenceClockPort clock;
    private final CompanionBondService bonds;

    public CompanionLifeService(CompanionProfileService profiles,
                                CompanionMessageService messages,
                                CompanionStateRepository states,
                                CompanionScheduleRepository schedules,
                                CompanionMoodLogService moodLogs,
                                CompanionHolidayCalendar holidays,
                                CompanionLifeSettings settings,
                                PresenceClockPort clock,
                                CompanionBondService bonds) {
        this.profiles = profiles;
        this.messages = messages;
        this.states = states;
        this.schedules = schedules;
        this.moodLogs = moodLogs;
        this.holidays = holidays;
        this.settings = settings;
        this.clock = clock;
        this.bonds = bonds;
    }

    /**
     * 关系快照（阶段 / 双轴 / 认识天数 / 最近里程碑），供提示词与主动频率使用。
     *
     * <p>放在这里而不是让调用方各自注入养成服务：对话与主动都要读它，多一条注入线就多一处
     * 可能读到不同的角色上下文（时区、建档时间）。</p>
     *
     * @param companionId 角色 ID
     *
     * @return 快照（非空）
     */
    public CompanionBondService.Snapshot bondSnapshot(long companionId) {
        return bonds.snapshot(companionId);
    }

    /**
     * 「此刻」她在什么相位。
     *
     * @param companionId 角色 ID
     *
     * @param nowEpochMs 当前时刻（Unix 毫秒）
     *
     * @return 相位与描述（非空）
     */
    public CompanionPresence presenceOf(long companionId, long nowEpochMs) {
        CompanionProfile profile = profiles.require(companionId);
        CompanionState state = states.findByCompanionId(companionId).orElse(null);
        return presence(profile, state, nowEpochMs);
    }

    /**
     * 当前状态（只读：不写库，缺行时按默认值现算）。
     *
     * @param companionId 角色 ID
     *
     * @param nowEpochMs 当前时刻（Unix 毫秒）
     *
     * @return 状态视图（非空）
     */
    public CompanionStatusView status(long companionId, long nowEpochMs) {
        CompanionProfile profile = profiles.require(companionId);
        CompanionState state = states.findByCompanionId(companionId).orElse(null);
        return statusOf(profile, state, nowEpochMs);
    }

    /**
     * 推进一次个人层节拍（幂等：同一毫秒重复调用只生效一次）。
     *
     * @param companionId 角色 ID
     *
     * @param nowEpochMs 本次节拍的真实时刻（Unix 毫秒）
     *
     * @return 节拍后的状态（非空）
     */
    @Transactional
    public CompanionStatusView tick(long companionId, long nowEpochMs) {
        CompanionProfile profile = profiles.require(companionId);
        CompanionState state = profiles.stateOf(companionId);
        if (state.getLastTickEpochMs() == nowEpochMs && nowEpochMs > 0) {
            // 幂等：同一时刻重复推进不再计算（否则同一次节拍会被计两次回归）
            return statusOf(profile, state, nowEpochMs);
        }
        CompanionMoodModel.Mood mood = decayed(state, nowEpochMs);
        CompanionPresence presence = presence(profile, state, nowEpochMs);
        state.setMood(mood.value());
        state.setDimsJson(CompanionJson.write(mood.dims()));
        state.setPhase(presence.phase().token());
        state.setLastTickEpochMs(nowEpochMs);
        state.setLastDecayEpochMs(nowEpochMs);
        state.setUpdatedAt(localOf(profile, nowEpochMs));
        states.save(state);
        return statusOf(profile, state, nowEpochMs);
    }

    /**
     * 施加一次心情变化（对话结束后调用；先回归再变化）。
     *
     * @param companionId 角色 ID
     *
     * @param nowEpochMs 当前时刻（Unix 毫秒）
     *
     * @param delta 基调变化（±25，聊天来源再减半）
     *
     * @param deltaDims 瞬态变化
     *
     * @param source 来源（chat / event）
     *
     * @param reason 她心里的一句话（可空）
     *
     * @param confidence 判定置信度（规则化判定传空）
     *
     * @return 变化后的心情快照（非空）
     */
    @Transactional
    public CompanionMoodModel.Mood applyMood(long companionId, long nowEpochMs, int delta,
                                             Map<String, Integer> deltaDims, String source,
                                             String reason, Integer confidence) {
        CompanionProfile profile = profiles.require(companionId);
        CompanionState state = profiles.stateOf(companionId);
        CompanionMoodModel.Mood before = decayed(state, nowEpochMs);
        CompanionMoodModel.Mood after = CompanionMoodModel.apply(before, delta, deltaDims, source);
        state.setMood(after.value());
        state.setDimsJson(CompanionJson.write(after.dims()));
        state.setLastDecayEpochMs(nowEpochMs);
        state.setUpdatedAt(localOf(profile, nowEpochMs));
        states.save(state);
        moodLogs.record(profile, nowEpochMs, after.value(), after.value() - before.value(),
                deltaDims, reason, source, confidence);
        return after;
    }

    /**
     * 消息行上记录的心情快照（如 {@code 68:开心,想念}）。
     *
     * @param companionId 角色 ID
     *
     * @param nowEpochMs 当前时刻（Unix 毫秒）
     *
     * @return 快照文本（非空）
     */
    public String moodSnapshot(long companionId, long nowEpochMs) {
        CompanionState state = states.findByCompanionId(companionId).orElse(null);
        CompanionMoodModel.Mood mood = decayed(state, nowEpochMs);
        List<CompanionMoodModel.DimView> top = CompanionMoodModel.top(mood, 2);
        if (top.isEmpty()) {
            return mood.value() + ":";
        }
        List<String> labels = new ArrayList<>();
        for (CompanionMoodModel.DimView dim : top) {
            labels.add(dim.label());
        }
        return mood.value() + ":" + String.join(",", labels);
    }

    /**
     * 离线结算：把 {@code [from, to)} 之间错过的相位变化补出来。
     *
     * @param companionId 角色 ID
     *
     * @param fromEpochMilli 起始时刻（含）
     *
     * @param toEpochMilli 结束时刻（不含）
     *
     * @return 事件列表（按时间升序，条数有上限）
     */
    public List<CompanionEventView> settleOffline(long companionId, long fromEpochMilli, long toEpochMilli) {
        CompanionProfile profile = profiles.require(companionId);
        if (fromEpochMilli > toEpochMilli) {
            throw new IllegalArgumentException("离线结算的起始时刻不能晚于结束时刻");
        }
        CompanionState state = states.findByCompanionId(companionId).orElse(null);
        List<CompanionEventView> events = new ArrayList<>();
        EnumSet<CompanionPhase> asleep = EnumSet.of(CompanionPhase.ASLEEP);
        long step = 60L * 60L * 1000L;
        CompanionPhase previous = presence(profile, state, fromEpochMilli).phase();
        long at = fromEpochMilli + step;
        while (at <= toEpochMilli) {
            CompanionPhase current = presence(profile, state, at).phase();
            if (previous != CompanionPhase.ASLEEP && current == CompanionPhase.ASLEEP) {
                events.add(new CompanionEventView("sleep", at, "去睡了"));
            } else if (asleep.contains(previous) && current != CompanionPhase.ASLEEP) {
                events.add(new CompanionEventView("wake", at, "醒了"));
            }
            previous = current;
            at += step;
        }
        return cap(events, settings.maxOfflineEvents());
    }

    /** 保留最早与最晚，中间折叠（离线结算的条数上限）。 */
    private static List<CompanionEventView> cap(List<CompanionEventView> events, int maxOfflineEvents) {
        if (events.size() <= maxOfflineEvents) {
            return events;
        }
        List<CompanionEventView> out = new ArrayList<>(maxOfflineEvents);
        out.add(events.get(0));
        out.add(events.get(events.size() - 1));
        int dropped = events.size() - 2;
        out.add(1, new CompanionEventView("offline", events.get(1).atEpochMilli(),
                "这段时间里还有 " + dropped + " 次作息变化"));
        return out;
    }

    /**
     * 按角色时区取「现在」。
     *
     * @param profile 角色主档（非空）
     *
     * @param nowEpochMs 时刻（Unix 毫秒）
     *
     * @return 她的本地时间（非空）
     */
    public ZonedDateTime zonedNow(CompanionProfile profile, long nowEpochMs) {
        ZoneId zone = ZoneId.of(profile.getTimezone() == null ? CompanionProfileService.DEFAULT_TIMEZONE
                : profile.getTimezone());
        return ZonedDateTime.ofInstant(Instant.ofEpochMilli(nowEpochMs), zone);
    }

    /**
     * 当前时刻（Unix 毫秒）——本模块时间入口的唯一转调。
     *
     * @return Unix 毫秒
     */
    public long now() {
        return clock.nowEpochMilli();
    }

    /**
     * 她的本地日（换日规则由 {@link PresenceClockPort} 回答）。
     *
     * @param profile 角色主档（非空）
     *
     * @param nowEpochMs 时刻（Unix 毫秒）
     *
     * @return 本地日
     */
    public java.time.LocalDate localDayOf(CompanionProfile profile, long nowEpochMs) {
        return clock.localDayOf(profile.getTimezone(), nowEpochMs);
    }

    /** 组装状态视图。 */
    private CompanionStatusView statusOf(CompanionProfile profile, CompanionState state, long nowEpochMs) {
        CompanionMoodModel.Mood mood = decayed(state, nowEpochMs);
        CompanionPresence presence = presence(profile, state, nowEpochMs);
        List<CompanionMoodDimView> dims = CompanionMoodModel.top(mood, 4).stream()
                .map(dim -> new CompanionMoodDimView(dim.key(), dim.label(), dim.value()))
                .toList();
        long unread;
        try {
            unread = messages.unread(profile.getId());
        } catch (RuntimeException e) {
            unread = 0;
        }
        long lastTick = state == null ? 0 : state.getLastTickEpochMs();
        long moodUpdated = state == null ? 0 : state.getLastDecayEpochMs();
        double energy = state == null ? 0.7 : state.getEnergy();
        double intimacyRatio = bonds.intimacyRatio(profile.getId());
        return new CompanionStatusView(profile.getId(), presence.phase(), presence.woken(),
                mood.value(), CompanionMoodModel.label(mood.value()), CompanionMoodModel.emoji(mood.value()),
                dims, "", moodUpdated, energy, intimacyRatio, (int) Math.min(Integer.MAX_VALUE, unread),
                false, lastTick);
    }

    /** 相位推导（作息缺失时按实体默认值，只读不建行）。 */
    private CompanionPresence presence(CompanionProfile profile, CompanionState state, long nowEpochMs) {
        CompanionSchedule schedule = schedules.findByCompanionId(profile.getId()).orElseGet(CompanionSchedule::new);
        // 休班日判定：角色勾了「按法定节假日排作息」才把年度表接进来，否则只按周末（缺表也不至于算错）。
        CompanionScheduleSpec spec = CompanionScheduleSpec.from(schedule,
                schedule.isHolidayAware() ? holidays : null);
        Instant wokenAt = state == null || state.getWokenAt() == null
                ? null
                : state.getWokenAt().atZone(ZoneId.of(profile.getTimezone() == null
                        ? CompanionProfileService.DEFAULT_TIMEZONE : profile.getTimezone())).toInstant();
        return CompanionRhythm.presenceOf(spec, zonedNow(profile, nowEpochMs), wokenAt);
    }

    /** 按时间回归后的心情。 */
    private CompanionMoodModel.Mood decayed(CompanionState state, long nowEpochMs) {
        if (state == null) {
            return new CompanionMoodModel.Mood(settings.moodBase(), Map.of());
        }
        Map<String, Double> dims = CompanionJson.readDoubleMap(state.getDimsJson());
        int mood = state.getMood() == null ? settings.moodBase() : state.getMood();
        return CompanionMoodModel.decayed(mood, dims, state.getLastDecayEpochMs(), nowEpochMs,
                settings.moodBase(), settings.moodHalfLifeHours());
    }

    private static LocalDateTime localOf(CompanionProfile profile, long nowEpochMs) {
        ZoneId zone = ZoneId.of(profile.getTimezone() == null ? CompanionProfileService.DEFAULT_TIMEZONE
                : profile.getTimezone());
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(nowEpochMs), zone);
    }
}

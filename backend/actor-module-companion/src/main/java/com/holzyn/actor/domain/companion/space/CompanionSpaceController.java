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

package com.holzyn.actor.domain.companion.space;

import com.holzyn.actor.domain.companion.chat.CompanionMessageService;
import com.holzyn.actor.domain.companion.entity.CompanionMessage;
import com.holzyn.actor.domain.companion.entity.CompanionProfile;
import com.holzyn.actor.domain.companion.entity.CompanionSchedule;
import com.holzyn.actor.domain.companion.entity.CompanionThread;
import com.holzyn.actor.domain.companion.life.CompanionLifeService;
import com.holzyn.actor.domain.companion.persona.CompanionMemoryService;
import com.holzyn.actor.domain.companion.plugin.CompanionAvailability;
import com.holzyn.actor.domain.companion.plugin.CompanionPortAdapter;
import com.holzyn.actor.shared.dto.CompanionBriefView;
import com.holzyn.actor.shared.dto.CompanionDraft;
import com.holzyn.actor.shared.dto.CompanionEventView;
import com.holzyn.actor.shared.dto.CompanionPatch;
import com.holzyn.actor.shared.dto.CompanionStatusView;
import com.holzyn.actor.shared.dto.CompanionView;
import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.error.R;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 陪伴空间与角色主档的接口。
 *
 * <p><b>为什么没有 {@code projectId} 路径段</b>：陪伴角色可以不属于任何世界。把项目塞进 URL，
 * 就等于宣称"必须先有一个世界才能陪她说话"——那正是这个功能要打破的前提。</p>
 *
 * <p><b>为什么这些接口不受运行模式闸门约束</b>：模式闸门回答的是"这个世界现在跑不跑"。
 * 陪伴空间没有世界可跑；她按真实时间生活，与项目的 {@code operating_mode} 无关。</p>
 */
@RestController
@RequestMapping("/api/companions")
public class CompanionSpaceController {

    private final CompanionAvailability availability;
    private final CompanionPortAdapter companions;
    private final CompanionProfileService profiles;
    private final CompanionLifeService life;
    private final CompanionMessageService messages;
    private final CompanionMemoryService memories;

    public CompanionSpaceController(CompanionAvailability availability,
                                    CompanionPortAdapter companions,
                                    CompanionProfileService profiles,
                                    CompanionLifeService life,
                                    CompanionMessageService messages,
                                    CompanionMemoryService memories) {
        this.availability = availability;
        this.companions = companions;
        this.profiles = profiles;
        this.life = life;
        this.messages = messages;
        this.memories = memories;
    }

    /**
     * 列表（含最近一条消息与未读数）。
     *
     * @return 列表（按最近说话时间倒序）
     */
    @GetMapping
    public R<List<CompanionBriefView>> list() {
        availability.requireEnabled();
        return R.ok(companions.list());
    }

    /**
     * 创建陪伴角色（模板缺省时套默认人设）。
     *
     * @param draft 创建请求
     *
     * @return 新角色主档
     */
    @PostMapping
    public R<CompanionView> create(@RequestBody(required = false) CompanionDraft draft) {
        availability.requireEnabled();
        return R.ok(companions.create(draft));
    }

    /**
     * 角色详情（主档 + 状态 + 当前线程）。
     *
     * @param companionId 角色 ID
     *
     * @return 详情
     */
    @GetMapping("/{companionId}")
    public R<CompanionSpaceViews.Detail> detail(@PathVariable Long companionId) {
        availability.requireEnabled();
        CompanionProfile profile = profiles.require(companionId);
        long nowMs = life.now();
        CompanionStatusView status = life.status(companionId, nowMs);
        LocalDate today = life.localDayOf(profile, nowMs);
        CompanionThread thread = messages.ensureThread(companionId, today,
                CompanionViewMapper.localOf(profile, nowMs));
        return R.ok(new CompanionSpaceViews.Detail(CompanionViewMapper.toView(profile), status,
                thread.getId(), memories.count(companionId)));
    }

    /**
     * 更新主档（补丁语义：不传的字段不改）。
     *
     * @param companionId 角色 ID
     *
     * @param patch 补丁
     *
     * @return 更新后的主档
     */
    @PutMapping("/{companionId}")
    public R<CompanionView> update(@PathVariable Long companionId,
                                   @RequestBody(required = false) CompanionPatch patch) {
        availability.requireEnabled();
        return R.ok(companions.update(companionId, patch));
    }

    /**
     * 软删角色（消息与记忆保留）。
     *
     * @param companionId 角色 ID
     *
     * @return {deleted:true}
     */
    @DeleteMapping("/{companionId}")
    public R<Map<String, Object>> delete(@PathVariable Long companionId) {
        availability.requireEnabled();
        companions.delete(companionId);
        return R.ok(Map.of("deleted", true, "companionId", companionId));
    }

    /**
     * 当前状态（心情 / 相位 / 未读）。
     *
     * @param companionId 角色 ID
     *
     * @return 状态
     */
    @GetMapping("/{companionId}/status")
    public R<CompanionStatusView> status(@PathVariable Long companionId) {
        availability.requireEnabled();
        return R.ok(life.status(companionId, life.now()));
    }

    /**
     * 个人时间线（当天她做了什么）。
     *
     * @param companionId 角色 ID
     *
     * @param date 本地日（YYYY-MM-DD，缺省为她的今天）
     *
     * @return 时间线条目（按时间升序）
     */
    @GetMapping("/{companionId}/timeline")
    public R<List<CompanionSpaceViews.TimelineEntry>> timeline(@PathVariable Long companionId,
                                                              @RequestParam(required = false) String date) {
        availability.requireEnabled();
        CompanionProfile profile = profiles.require(companionId);
        long nowMs = life.now();
        LocalDate day;
        if (date == null || date.isBlank()) {
            day = life.localDayOf(profile, nowMs);
        } else {
            try {
                day = LocalDate.parse(date.trim());
            } catch (DateTimeParseException e) {
                throw new BizException(400, "日期格式必须是 YYYY-MM-DD，实际=" + date);
            }
        }
        LocalDateTime from = day.atStartOfDay();
        LocalDateTime to = from.plusDays(1);
        long fromMs = CompanionViewMapper.epochOf(profile, from);
        long toMs = CompanionViewMapper.epochOf(profile, to);

        List<CompanionSpaceViews.TimelineEntry> entries = new ArrayList<>();
        for (CompanionMessage message : messages.between(companionId, from, to)) {
            String summary = message.getContent() == null ? "" : message.getContent().replaceAll("\\s+", " ");
            if (summary.length() > 80) {
                summary = summary.substring(0, 80) + "…";
            }
            entries.add(new CompanionSpaceViews.TimelineEntry("message",
                    CompanionViewMapper.epochOf(profile, message.getCreatedAt()), summary, message.getRole()));
        }
        for (CompanionEventView event : life.settleOffline(companionId, fromMs, toMs)) {
            entries.add(new CompanionSpaceViews.TimelineEntry(event.kind(), event.atEpochMilli(),
                    event.summary(), null));
        }
        entries.sort((a, b) -> Long.compare(a.atEpochMilli(), b.atEpochMilli()));
        return R.ok(entries);
    }

    /**
     * 读作息。
     *
     * @param companionId 角色 ID
     *
     * @return 作息视图
     */
    @GetMapping("/{companionId}/schedule")
    public R<CompanionSpaceViews.Schedule> schedule(@PathVariable Long companionId) {
        availability.requireEnabled();
        CompanionSchedule schedule = profiles.scheduleOf(companionId);
        return R.ok(new CompanionSpaceViews.Schedule(schedule.getWeekdayWake(), schedule.getWeekdaySleep(),
                schedule.getWeekendWake(), schedule.getWeekendSleep(), schedule.isHolidayAware(),
                schedule.getSleepPolicy()));
    }

    /**
     * 改作息。
     *
     * @param companionId 角色 ID
     *
     * @param body 新作息
     *
     * @return 保存后的作息
     */
    @PutMapping("/{companionId}/schedule")
    public R<CompanionSpaceViews.Schedule> updateSchedule(@PathVariable Long companionId,
                                                          @RequestBody(required = false)
                                                          CompanionSpaceViews.ScheduleUpdate body) {
        availability.requireEnabled();
        if (body == null) {
            throw new BizException(400, "改作息需要请求体");
        }
        CompanionSchedule schedule = profiles.updateSchedule(companionId,
                body.weekdayWake(), body.weekdaySleep(), body.weekendWake(), body.weekendSleep(),
                body.holidayAware() == null || body.holidayAware(),
                body.sleepPolicy());
        return R.ok(new CompanionSpaceViews.Schedule(schedule.getWeekdayWake(), schedule.getWeekdaySleep(),
                schedule.getWeekendWake(), schedule.getWeekendSleep(), schedule.isHolidayAware(),
                schedule.getSleepPolicy()));
    }
}

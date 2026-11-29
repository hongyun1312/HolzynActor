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

import com.holzyn.actor.domain.companion.bond.CompanionBondService;
import com.holzyn.actor.domain.companion.entity.CompanionProfile;
import com.holzyn.actor.domain.companion.entity.CompanionSchedule;
import com.holzyn.actor.domain.companion.entity.CompanionState;
import com.holzyn.actor.domain.companion.persona.CompanionPersonaText;
import com.holzyn.actor.domain.companion.persona.CompanionTemplate;
import com.holzyn.actor.domain.companion.persona.CompanionTemplateCatalog;
import com.holzyn.actor.domain.companion.plugin.CompanionPluginSettings;
import com.holzyn.actor.domain.companion.repository.CompanionProfileRepository;
import com.holzyn.actor.domain.companion.repository.CompanionScheduleRepository;
import com.holzyn.actor.domain.companion.repository.CompanionStateRepository;
import com.holzyn.actor.shared.dto.CompanionDraft;
import com.holzyn.actor.shared.dto.CompanionPatch;
import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.port.PresenceClockPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

/**
 * 陪伴角色主档与陪伴空间的领域服务（{@code cmp.companion} / {@code cmp.companion_schedule} /
 * {@code cmp.companion_state} 的唯一写入口）。
 *
 * <p><b>建档为什么顺带建作息与状态</b>：三者是"她存在"的三件套。只建主档、作息与状态留到第一次
 * 读取时补建，会出现"刚创建的角色在状态接口上 404"和"第一次对话时相位算不出来"两种中间态。
 * 建档是一次事务，把三行一起写进去，任何时刻读到的都是一个完整的人。</p>
 *
 * <p><b>补丁语义：null 表示不改</b>。前端只提交改动过的字段，漏传一项不会把用户的设定抹掉——
 * 「保存后称呼没了」这类事故，根因都是把部分更新当成了整体替换。</p>
 *
 * <p><b>删除是软删</b>：消息、记忆、日記保留。它们是用户已经发生过的经历，硬删无法重建；
 * 而"还出现在列表里、还能对话"只需要 {@link CompanionProfile#getStatus()} 一个字段。</p>
 */
@Service
public class CompanionProfileService {

    private static final Logger log = LoggerFactory.getLogger(CompanionProfileService.class);

    /** 未指定时区时的默认值（设计口径：她的作息按东八区切日）。 */
    public static final String DEFAULT_TIMEZONE = "Asia/Shanghai";

    /** 在读状态。 */
    private static final int STATUS_ACTIVE = 1;

    /** 已软删状态。 */
    private static final int STATUS_DELETED = 0;

    private final CompanionProfileRepository profiles;
    private final CompanionScheduleRepository schedules;
    private final CompanionStateRepository states;
    private final CompanionPluginSettings settings;
    private final PresenceClockPort clock;
    private final CompanionBondService bonds;

    public CompanionProfileService(CompanionProfileRepository profiles,
                                   CompanionScheduleRepository schedules,
                                   CompanionStateRepository states,
                                   CompanionPluginSettings settings,
                                   PresenceClockPort clock,
                                   CompanionBondService bonds) {
        this.profiles = profiles;
        this.schedules = schedules;
        this.states = states;
        this.settings = settings;
        this.clock = clock;
        this.bonds = bonds;
    }

    /**
     * 创建陪伴角色（同时建作息与状态）。
     *
     * @param draft 创建请求（{@code name} 必填）
     *
     * @return 新角色（非空）
     *
     * @throws BizException 名字为空、模板未知或时区无法识别
     */
    @Transactional
    public CompanionProfile create(CompanionDraft draft) {
        if (draft == null) {
            throw new BizException(400, "创建陪伴角色需要请求体");
        }
        String name = draft.name() == null ? "" : draft.name().trim();
        if (name.isEmpty()) {
            throw new BizException(400, "她的名字不能为空");
        }
        if (name.length() > 64) {
            throw new BizException(400, "她的名字最多 64 个字");
        }
        // 同名拦截：两张一模一样的卡片摆在「陪伴空间」里，用户分不清谁是谁（实测出现过
        // id=1 与 id=33 都叫「鲸鲸」）。这里挡在创建时，已有同名角色时提示换个名字。
        if (profiles.findByStatusOrderByUpdatedAtDesc(STATUS_ACTIVE).stream()
                .anyMatch(p -> p.getName() != null && name.equalsIgnoreCase(p.getName().trim()))) {
            throw new BizException(409, "已经有一个叫「" + name + "」的陪伴角色了，换个名字就能建");
        }
        String templateKey = draft.templateKey() == null || draft.templateKey().isBlank()
                ? settings.defaultTemplate() : draft.templateKey().trim();
        CompanionTemplate template;
        try {
            template = CompanionTemplateCatalog.require(templateKey);
        } catch (IllegalArgumentException e) {
            throw new BizException(400, e.getMessage());
        }
        LocalDateTime now = nowAt(timezoneOf(draft.timeZone()));
        CompanionProfile profile = new CompanionProfile();
        profile.setCompanionUid(java.util.UUID.randomUUID().toString());
        profile.setProjectId(draft.projectId());
        profile.setName(name);
        profile.setCallSign(blankToNull(draft.callSign()) == null ? template.defaultCallSign() : draft.callSign().trim());
        profile.setAvatarUrl(blankToNull(draft.avatarUrl()));
        profile.setTemplateKey(template.key());
        // 用户填的那几维覆盖到模板上，而不是整份替换：新建时通常只写一句"她是谁"，
        // 整份替换会连模板的性格、说话方式、日常一起抹掉，她就只剩一句自我介绍。
        profile.setPersonaJson(blankToNull(draft.personaJson()) == null
                ? template.personaJson()
                : CompanionPersonaText.merge(template.personaJson(), draft.personaJson()));
        profile.setSystemPrompt(blankToNull(draft.systemPrompt()));
        profile.setTimezone(timezoneOf(draft.timeZone()));
        profile.setStatus(STATUS_ACTIVE);
        profile.setCreatedAt(now);
        profile.setUpdatedAt(now);
        CompanionProfile saved = profiles.save(profile);

        CompanionSchedule schedule = new CompanionSchedule();
        schedule.setCompanionId(saved.getId());
        schedules.save(schedule);

        CompanionState state = new CompanionState();
        state.setCompanionId(saved.getId());
        state.setMood(65);
        state.setEnergy(0.7);
        state.setPhase("awake");
        state.setLastTickEpochMs(0);
        state.setLastDecayEpochMs(clock.nowEpochMilli());
        state.setUpdatedAt(now);
        states.save(state);
        // 「第一次见面」从现在开始算，面板第一眼就能看到关系从哪起步。
        bonds.createFor(saved.getId(), clock.nowEpochMilli());
        return saved;
    }

    /**
     * 按 ID 取在读角色。
     *
     * @param companionId 角色 ID
     *
     * @return 角色；不存在或已软删时为空
     */
    public Optional<CompanionProfile> find(long companionId) {
        return profiles.findByIdAndStatus(companionId, STATUS_ACTIVE);
    }

    /**
     * 按 ID 取在读角色，不存在直接拒绝。
     *
     * @param companionId 角色 ID
     *
     * @return 角色（非空）
     *
     * @throws BizException 角色不存在或已删除
     */
    public CompanionProfile require(long companionId) {
        return find(companionId).orElseThrow(() -> new BizException(404, "陪伴角色不存在或已删除：" + companionId));
    }

    /**
     * 全部在读角色（按最近修改倒序）。
     *
     * @return 角色列表（非空）
     */
    public List<CompanionProfile> listActive() {
        return profiles.findByStatusOrderByUpdatedAtDesc(STATUS_ACTIVE);
    }

    /**
     * 把"从没改过"的模板人设升级到当前模板版本。
     *
     * <p><b>只认逐字节等于旧版默认值的档案</b>：命中说明用户从没动过这份人设，升级不会覆盖任何人的
     * 创作；用户改过的档案一个字都不动。没有这一步，模板每加一维，老角色就永远缺那一维——
     * 而用户看到的症状是"她的设定怎么还是那么少"。</p>
     *
     * @return 实际升级的角色数（0 表示无需升级）
     */
    @Transactional
    public int upgradeTemplatePersonas() {
        int upgraded = 0;
        for (CompanionProfile profile : profiles.findByStatusOrderByUpdatedAtDesc(STATUS_ACTIVE)) {
            CompanionTemplate template = CompanionTemplateCatalog.find(profile.getTemplateKey()).orElse(null);
            if (template == null
                    || !CompanionTemplateCatalog.isLegacyPersona(profile.getTemplateKey(), profile.getPersonaJson())) {
                continue;
            }
            profile.setPersonaJson(template.personaJson());
            profile.setUpdatedAt(nowAt(profile.getTimezone()));
            profiles.save(profile);
            upgraded++;
        }
        if (upgraded > 0) {
            log.info("[companion] 已把 {} 个角色的人设升级到当前模板版本", upgraded);
        }
        return upgraded;
    }

    /**
     * 更新主档（补丁语义：null 不改，空串表示恢复默认）。
     *
     * @param companionId 角色 ID
     *
     * @param patch 补丁（可空）
     *
     * @return 更新后的角色（非空）
     *
     * @throws BizException 角色不存在或字段非法
     */
    @Transactional
    public CompanionProfile update(long companionId, CompanionPatch patch) {
        CompanionProfile profile = require(companionId);
        if (patch == null) {
            return profile;
        }
        if (patch.name() != null) {
            String name = patch.name().trim();
            if (name.isEmpty()) {
                throw new BizException(400, "她的名字不能为空（如不想改名，请不传该字段）");
            }
            if (name.length() > 64) {
                throw new BizException(400, "她的名字最多 64 个字");
            }
            profile.setName(name);
        }
        if (patch.callSign() != null) {
            String callSign = patch.callSign().trim();
            profile.setCallSign(callSign.isEmpty()
                    ? CompanionTemplateCatalog.require(profile.getTemplateKey()).defaultCallSign()
                    : callSign);
        }
        if (patch.avatarUrl() != null) {
            profile.setAvatarUrl(patch.avatarUrl().trim().isEmpty() ? null : patch.avatarUrl().trim());
        }
        if (patch.personaJson() != null) {
            String persona = patch.personaJson().trim();
            profile.setPersonaJson(persona.isEmpty()
                    ? CompanionTemplateCatalog.require(profile.getTemplateKey()).personaJson()
                    : patch.personaJson());
        }
        if (patch.systemPrompt() != null) {
            String prompt = patch.systemPrompt().trim();
            profile.setSystemPrompt(prompt.isEmpty() ? null : patch.systemPrompt());
        }
        if (patch.timeZone() != null) {
            profile.setTimezone(timezoneOf(patch.timeZone()));
        }
        profile.setUpdatedAt(nowAt(profile.getTimezone()));
        return profiles.save(profile);
    }

    /**
     * 软删角色（幂等）。
     *
     * @param companionId 角色 ID
     */
    @Transactional
    public void delete(long companionId) {
        profiles.findById(companionId).ifPresent(profile -> {
            if (profile.getStatus() != null && profile.getStatus() == STATUS_DELETED) {
                return;
            }
            profile.setStatus(STATUS_DELETED);
            profile.setUpdatedAt(nowAt(profile.getTimezone()));
            profiles.save(profile);
        });
    }

    /**
     * 取作息（缺失时按默认值建一行）。
     *
     * @param companionId 角色 ID
     *
     * @return 作息（非空）
     */
    @Transactional
    public CompanionSchedule scheduleOf(long companionId) {
        return schedules.findByCompanionId(companionId).orElseGet(() -> {
            require(companionId);
            CompanionSchedule schedule = new CompanionSchedule();
            schedule.setCompanionId(companionId);
            return schedules.save(schedule);
        });
    }

    /**
     * 保存作息。
     *
     * @param companionId 角色 ID
     *
     * @param weekdayWake 工作日起床（HH:mm）
     *
     * @param weekdaySleep 工作日入睡（HH:mm）
     *
     * @param weekendWake 周末起床（HH:mm）
     *
     * @param weekendSleep 周末入睡（HH:mm）
     *
     * @param holidayAware 是否按节假日调整
     *
     * @param sleepPolicy 睡着策略
     *
     * @return 保存后的作息
     *
     * @throws BizException 时间格式非法或策略未知
     */
    @Transactional
    public CompanionSchedule updateSchedule(long companionId, String weekdayWake, String weekdaySleep,
                                            String weekendWake, String weekendSleep,
                                            boolean holidayAware, String sleepPolicy) {
        require(companionId);
        validateClock(weekdayWake, "工作日起床时刻");
        validateClock(weekdaySleep, "工作日入睡时刻");
        validateClock(weekendWake, "周末起床时刻");
        validateClock(weekendSleep, "周末入睡时刻");
        String policy = sleepPolicy == null || sleepPolicy.isBlank() ? "wake_groggy" : sleepPolicy.trim();
        if (!List.of("wake_groggy", "morning_reply", "wake_up").contains(policy)) {
            throw new BizException(400, "睡眠策略只支持 wake_groggy / morning_reply / wake_up，实际=" + policy);
        }
        CompanionSchedule schedule = scheduleOf(companionId);
        schedule.setWeekdayWake(weekdayWake.trim());
        schedule.setWeekdaySleep(weekdaySleep.trim());
        schedule.setWeekendWake(weekendWake.trim());
        schedule.setWeekendSleep(weekendSleep.trim());
        schedule.setHolidayAware(holidayAware);
        schedule.setSleepPolicy(policy);
        return schedules.save(schedule);
    }

    /**
     * 取状态（缺失时按默认值建一行）。
     *
     * @param companionId 角色 ID
     *
     * @return 状态（非空）
     */
    @Transactional
    public CompanionState stateOf(long companionId) {
        return states.findByCompanionId(companionId).orElseGet(() -> {
            require(companionId);
            CompanionState state = new CompanionState();
            state.setCompanionId(companionId);
            state.setUpdatedAt(nowAt(require(companionId).getTimezone()));
            return states.save(state);
        });
    }

    /**
     * 角色本地时区里的「现在」。
     *
     * <p>时间一律从 {@link PresenceClockPort} 读：陪伴域不允许第二套时间来源，
     * 否则会出现「日记按系统时区切日、作息按她的时区切日」这类跨日错位。</p>
     *
     * @param timezone 时区 ID
     *
     * @return 她的本地时间
     */
    private LocalDateTime nowAt(String timezone) {
        ZoneId zone = ZoneId.of(timezone == null || timezone.isBlank() ? DEFAULT_TIMEZONE : timezone);
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(clock.nowEpochMilli()), zone);
    }

    private static void validateClock(String value, String field) {
        try {
            com.holzyn.actor.domain.companion.life.CompanionScheduleSpec.parse(value, field);
        } catch (IllegalArgumentException e) {
            throw new BizException(400, e.getMessage());
        }
    }

    private static String timezoneOf(String value) {
        if (value == null || value.isBlank()) {
            return DEFAULT_TIMEZONE;
        }
        String zone = value.trim();
        try {
            ZoneId.of(zone);
        } catch (RuntimeException e) {
            throw new BizException(400, "无法识别的时区：" + zone);
        }
        return zone;
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}

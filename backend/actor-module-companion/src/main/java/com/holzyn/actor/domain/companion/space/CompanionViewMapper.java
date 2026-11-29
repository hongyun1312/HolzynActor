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

import com.holzyn.actor.domain.companion.entity.CompanionProfile;
import com.holzyn.actor.shared.dto.CompanionView;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

/**
 * 陪伴主档与视图/时间之间的映射（一族静态方法，供适配层与控制器共用）。
 *
 * <p><b>为什么要集中</b>：时间在库里是"她本地时区的 {@code LocalDateTime}"，在契约里是 Unix 毫秒。
 * 两处各换算一次，就会出现"列表里的最后一条消息时间比详情里的早 8 小时"——而两边都没错，
 * 只是换算时用了不同的时区。换算只允许有一个实现。</p>
 *
 * <p><b>为什么默认时区是常量而不是系统默认</b>：她的作息与日记按她的时区切日。用系统默认时区，
 * 换一台机器（或改一下操作系统的时区）她的"今天"就变了，历史消息会落到别的日期下。</p>
 */
public final class CompanionViewMapper {

    private CompanionViewMapper() {
    }

    /**
     * 主档实体 → 契约视图。
     *
     * @param profile 主档（非空）
     *
     * @return 视图（非空）
     */
    public static CompanionView toView(CompanionProfile profile) {
        return new CompanionView(profile.getId(), profile.getProjectId(), profile.getName(),
                profile.getCallSign(), profile.getAvatarUrl(), profile.getTemplateKey(),
                profile.getPersonaJson(), profile.getSystemPrompt(), profile.getTimezone(),
                profile.getStatus() != null && profile.getStatus() == 1,
                epochOf(profile, profile.getCreatedAt()), epochOf(profile, profile.getUpdatedAt()));
    }

    /**
     * 她的本地时间 → Unix 毫秒。
     *
     * @param profile 主档（提供时区）
     *
     * @param time 本地时间（可空）
     *
     * @return 毫秒；空值返回 0
     */
    public static long epochOf(CompanionProfile profile, LocalDateTime time) {
        if (time == null) {
            return 0L;
        }
        return time.atZone(zoneOf(profile)).toInstant().toEpochMilli();
    }

    /**
     * Unix 毫秒 → 她的本地时间。
     *
     * @param profile 主档（提供时区）
     *
     * @param epochMilli 毫秒
     *
     * @return 本地时间（非空）
     */
    public static LocalDateTime localOf(CompanionProfile profile, long epochMilli) {
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(epochMilli), zoneOf(profile));
    }

    /**
     * 她的时区。
     *
     * @param profile 主档（时区可空）
     *
     * @return 时区（非空）
     */
    public static ZoneId zoneOf(CompanionProfile profile) {
        String timezone = profile == null ? null : profile.getTimezone();
        return ZoneId.of(timezone == null || timezone.isBlank() ? CompanionProfileService.DEFAULT_TIMEZONE
                : timezone);
    }
}

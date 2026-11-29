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

import com.holzyn.actor.shared.port.PresenceClockPort;

import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/**
 * 真实时间口径的实现（系统时钟 + 换日规则）。
 *
 * <p><b>换日为什么用「时刻相减」而不是「本地时间相减」</b>：{@code 03:00 - 5h = 22:00 前一天} 与
 * {@code instant - 5h → 本地日} 在绝大多数日子里等价，但在夏令时切换日不等价——本地时间相减会
 * 遇到不存在或重复的那一小时，算出来的"日"可能偏一天。陪伴角色的日记与线程按日唯一，
 * 偏一天意味着同一天两份日记或一天没有日记，因此这里统一在<b>时刻轴</b>上减，再投影到本地时区。</p>
 *
 * <p><b>时区为什么允许为空</b>：空时区表示"用服务器所在时区"。这不是宽容，而是本地单机部署的
 * 常见状态——绝大多数用户从不设置时区，此时按机器时区算"今天"，比强行要求填一个时区可用得多。
 * 非法时区则必须报错：静默回落到服务器时区会让"我设了东京时间，作息却按北京算"变成无从排查的怪事。</p>
 */
public class PresenceClockAdapter implements PresenceClockPort {

    /** 换日时刻（本地时间的小时数，0–23）。 */
    private final int dayRotateHour;

    /** 时间偏移（毫秒；0=不偏移）。 */
    private final long offsetMillis;

    /**
     * 构造（不偏移）。
     *
     * @param dayRotateHour 换日时刻（0–23）
     *
     * @throws IllegalArgumentException 落在 0–23 之外
     */
    public PresenceClockAdapter(int dayRotateHour) {
        this(dayRotateHour, 0L);
    }

    /**
     * 构造。
     *
     * <p><b>为什么要能偏移</b>：跨日行为（换日线程、日记、认识天数）只能靠真实时间推进验证，而
     * "等七天"不现实。上一轮的做法是直接把库里的时间戳改早，结果是库里写着 11 月 21 日、
     * 她看到的「此刻」仍然是 11 月 28 日，模型同时收到两套时间——测出来的东西没法对外说。
     * 偏移让<b>整个陪伴域</b>（含提示词与所有落库时间）一起搬到同一天，这才是可复核的"第七天"。</p>
     *
     * <p><b>为什么默认 0 且启动要告警</b>：它不是产品功能，是回放工具。非 0 时所有陪伴时间线都会
     * 偏移，所以启动时必须打一条 WARN，避免"上次测完忘了改回来"变成一起查不出来的怪事。</p>
     *
     * @param dayRotateHour 换日时刻（0–23）
     *
     * @param offsetMillis 时间偏移（毫秒；正数往未来，负数往过去）
     *
     * @throws IllegalArgumentException 落在 0–23 之外
     */
    public PresenceClockAdapter(int dayRotateHour, long offsetMillis) {
        if (dayRotateHour < 0 || dayRotateHour > 23) {
            throw new IllegalArgumentException("换日时刻必须在 0–23 之间，实际 " + dayRotateHour
                    + "（" + CompanionPluginConfiguration.DAY_ROTATE_HOUR_PROPERTY + "）");
        }
        this.dayRotateHour = dayRotateHour;
        this.offsetMillis = offsetMillis;
    }

    /**
     * 换日时刻。
     *
     * @return 0–23 的小时数
     */
    public int dayRotateHour() {
        return dayRotateHour;
    }

    /**
     * 时间偏移。
     *
     * @return 毫秒（0=不偏移）
     */
    public long offsetMillis() {
        return offsetMillis;
    }

    @Override
    public long nowEpochMilli() {
        return System.currentTimeMillis() + offsetMillis;
    }

    @Override
    public LocalDate localDayOf(String timeZoneId, long epochMilli) {
        ZoneId zone = resolveZone(timeZoneId);
        return Instant.ofEpochMilli(epochMilli)
                .minus(Duration.ofHours(dayRotateHour))
                .atZone(zone)
                .toLocalDate();
    }

    /**
     * 解析时区；空值回落服务器时区。
     *
     * @param timeZoneId 时区 ID（可空）
     *
     * @return 时区（非空）
     *
     * @throws IllegalArgumentException 时区 ID 无法识别
     */
    private ZoneId resolveZone(String timeZoneId) {
        if (timeZoneId == null || timeZoneId.isBlank()) {
            return ZoneId.systemDefault();
        }
        try {
            return ZoneId.of(timeZoneId.trim());
        } catch (DateTimeException error) {
            throw new IllegalArgumentException("无法识别的时区：" + timeZoneId, error);
        }
    }
}

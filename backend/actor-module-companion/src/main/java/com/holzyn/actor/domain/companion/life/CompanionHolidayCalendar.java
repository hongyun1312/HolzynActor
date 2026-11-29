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

import com.holzyn.actor.domain.companion.json.CompanionJson;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

/**
 * 法定节假日与调休表（决定「明天上不上班」，进而决定今晚几点睡、明早几点起）。
 *
 * <p><b>为什么必须是一张外部数据表，而不是算出来的</b>：调休把周末变成工作日、把工作日变成假期，
 * 「元旦放三天、前后各补一天班」这类安排没有任何周末规律可循。用「周末即休息」去近似，
 * 她在调休日的作息会整体错一天——那一天恰好是用户最容易察觉的日子。</p>
 *
 * <p><b>数据从哪来</b>：每年国务院办公厅公布的放假安排，逐日只有三种情况（放假 / 调休上班 / 不涉及）。
 * 资源文件 {@code holidays/cn-<年份>.json} 只记前两种；表里没有的日期按星期几判断。这样文件很小，
 * 缺某一年也不会算错，只会退化成「周末即休息」。</p>
 *
 * <p><b>为什么不做联网更新</b>：年度表一年变一次，随版本发版即可；为了一年一次的更新让陪伴域
 * 在启动时依赖外网，是把可用性押在一个与功能无关的网络上。要更新就换资源文件。</p>
 */
public final class CompanionHolidayCalendar implements CompanionScheduleSpec.OffDayResolver {

    private static final Logger log = LoggerFactory.getLogger(CompanionHolidayCalendar.class);

    /** 资源目录前缀。 */
    private static final String RESOURCE_PREFIX = "holidays/cn-";

    /** 某一天的安排。 */
    private record DayArrangement(String name, boolean offDay) {
    }

    /** 年份 → （日期 → 安排）；只装已经加载成功的年份。 */
    private final Map<Integer, Map<LocalDate, DayArrangement>> byYear = new HashMap<>();

    /**
     * 加载指定年份（缺资源或解析失败时该年退化为空表）。
     *
     * @param years 年份（可空）
     *
     * @return 日历（非空）
     */
    public static CompanionHolidayCalendar loading(Integer... years) {
        CompanionHolidayCalendar calendar = new CompanionHolidayCalendar();
        if (years != null) {
            for (Integer year : years) {
                if (year != null) {
                    calendar.load(year);
                }
            }
        }
        return calendar;
    }

    /**
     * 某天是否休班。
     *
     * @param date 日期（非空）
     *
     * @return true=放假 / false=调休上班 / null=这张表没有这一天（按周末判断）
     */
    @Override
    public Boolean isOffDay(LocalDate date) {
        DayArrangement arrangement = arrangementOf(date);
        return arrangement == null ? null : arrangement.offDay();
    }

    /**
     * 某天的节日名（没有时为空串）。
     *
     * @param date 日期（非空）
     *
     * @return 名称，如「春节」「国庆节调休上班」
     */
    public String labelOf(LocalDate date) {
        DayArrangement arrangement = arrangementOf(date);
        if (arrangement == null) {
            return "";
        }
        return arrangement.offDay() ? arrangement.name() : arrangement.name() + "调休上班";
    }

    /**
     * 某天是不是「周末或法定假日」（只看日历，不管调休上班）。
     *
     * @param date 日期（非空）
     *
     * @return true=周末或假日
     */
    public boolean isWeekendOrHoliday(LocalDate date) {
        Boolean off = isOffDay(date);
        if (off != null) {
            return off;
        }
        return date.getDayOfWeek().getValue() >= 6;
    }

    /**
     * 已加载的年份（诊断与单测用）。
     *
     * @return 年份集合（不可变）
     */
    public java.util.Set<Integer> loadedYears() {
        return java.util.Set.copyOf(byYear.keySet());
    }

    private DayArrangement arrangementOf(LocalDate date) {
        Map<LocalDate, DayArrangement> days = byYear.get(date.getYear());
        return days == null ? null : days.get(date);
    }

    /** 读一年的资源文件；没有文件或读不出来时保持空表。 */
    private void load(int year) {
        String resource = RESOURCE_PREFIX + year + ".json";
        try (InputStream in = Thread.currentThread().getContextClassLoader().getResourceAsStream(resource)) {
            if (in == null) {
                log.debug("[companion] 没有 {} 的放假安排，按周末判断", year);
                return;
            }
            JsonNode root = CompanionJson.read(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            if (root == null || !root.has("days") || !root.get("days").isArray()) {
                log.warn("[companion] 放假安排 {} 的格式不对，按周末判断", resource);
                return;
            }
            Map<LocalDate, DayArrangement> days = new HashMap<>();
            for (JsonNode item : root.get("days")) {
                JsonNode date = item.get("date");
                if (date == null || !date.isString()) {
                    continue;
                }
                LocalDate day;
                try {
                    day = LocalDate.parse(date.asText());
                } catch (RuntimeException e) {
                    continue;
                }
                JsonNode name = item.get("name");
                JsonNode off = item.get("off");
                days.put(day, new DayArrangement(name == null ? "" : name.asText(),
                        off != null && off.asBoolean(false)));
            }
            byYear.put(year, Map.copyOf(days));
        } catch (IOException | RuntimeException e) {
            log.warn("[companion] 读放假安排 {} 失败，按周末判断：{}", resource, e.getMessage());
        }
    }
}

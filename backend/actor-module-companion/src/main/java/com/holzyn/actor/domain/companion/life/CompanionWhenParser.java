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

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZonedDateTime;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 把「明早八点」「30 分钟后」「后天下午三点」这类说法变成时刻。
 *
 * <p><b>为什么只支持有限句式</b>：这是从用户一句话里认出"提醒我"的辅助，不是通用中文时间解析器。
 * 句子认不出来只会导致这条消息不生成惦记，代价是"她这次没记住"；而认错时间的代价更大——
 * 半夜三点把用户叫醒。因此宁可少认：句式必须同时包含明确的日期词或明确的时间词，两者都没有就直接放弃。</p>
 *
 * <p><b>为什么"没说日期"的时间要顺延</b>：用户说「八点提醒我」时，如果现在是九点，八点指的必然是明天
 * 早上八点，不是刚刚过去的那个。这条与人类理解一致，也是对"过点才醒"最自然的解释。</p>
 */
public final class CompanionWhenParser {

    /** 相对时间：N 分钟后 / N 小时后。 */
    private static final Pattern RELATIVE = Pattern.compile("(\\d+)\\s*(分钟|分|小时|个小时|钟头)\\s*(?:后|以后|之后)");

    /** 半小时后。 */
    private static final Pattern HALF_HOUR = Pattern.compile("半\\s*(?:个)?\\s*小时\\s*(?:后|以后|之后)");

    /** HH:mm。 */
    private static final Pattern CLOCK = Pattern.compile("(\\d{1,2})\\s*[:：]\\s*(\\d{2})");

    /** HH 点（可带「半」或「MM 分」）。 */
    private static final Pattern HOUR = Pattern.compile("(\\d{1,2})\\s*[点時时]\\s*(?:半|(\\d{1,2})\\s*分?)?");

    /** 中文数字（时间语境里只会出现这些）。 */
    private static final Map<Character, Integer> NUMERALS = Map.ofEntries(
            Map.entry('零', 0), Map.entry('〇', 0), Map.entry('一', 1), Map.entry('二', 2), Map.entry('两', 2),
            Map.entry('三', 3), Map.entry('四', 4), Map.entry('五', 5), Map.entry('六', 6),
            Map.entry('七', 7), Map.entry('八', 8), Map.entry('九', 9), Map.entry('十', 10));

    /** 连续的中文数字片段（最多三位：二十三、十二、八）。 */
    private static final Pattern NUMERAL_RUN = Pattern.compile("[零〇一二两三四五六七八九十]{1,3}");

    private CompanionWhenParser() {
    }

    /**
     * 从文本里解析出一个时刻。
     *
     * @param text 用户原话（可空）
     *
     * @param now 她的本地时间（非空）
     *
     * @return 时刻；认不出来时为空
     */
    public static Optional<LocalDateTime> parse(String text, ZonedDateTime now) {
        String raw = text == null ? "" : text.trim();
        if (raw.isEmpty()) {
            return Optional.empty();
        }
        // 「八点」「十二点半」里的数字是中文：先把数字片段换成阿拉伯数字，再走同一套正则。
        String value = normalizeNumerals(raw);
        LocalDateTime base = now.toLocalDateTime();
        if (HALF_HOUR.matcher(value).find()) {
            return Optional.of(base.plusMinutes(30));
        }
        Matcher relative = RELATIVE.matcher(value);
        if (relative.find()) {
            long amount = Long.parseLong(relative.group(1));
            boolean hours = relative.group(2).contains("小时") || relative.group(2).contains("钟头");
            return Optional.of(hours ? base.plusHours(amount) : base.plusMinutes(amount));
        }

        int dayOffset = dayOffsetOf(value);
        Integer minuteOfDay = minuteOfDayOf(value);
        if (dayOffset == 0 && minuteOfDay == null) {
            return Optional.empty();
        }
        if (dayOffset != 0 && minuteOfDay == null) {
            minuteOfDay = defaultMinuteOf(value);
        }
        LocalDate day = base.toLocalDate().plusDays(Math.max(0, dayOffset));
        LocalDateTime target = day.atStartOfDay().plusMinutes(minuteOfDay == null ? 9 * 60 : minuteOfDay);
        if (dayOffset == 0 && !target.isAfter(base)) {
            target = target.plusDays(1);
        }
        return Optional.of(target);
    }

    /** 日期偏移：今天 0、明天 1、后天 2、大后天 3；没提日期返回 0。 */
    private static int dayOffsetOf(String value) {
        if (value.contains("大后天")) {
            return 3;
        }
        if (value.contains("后天")) {
            return 2;
        }
        if (value.contains("明天") || value.contains("明早") || value.contains("明晚")) {
            return 1;
        }
        return 0;
    }

    /** 是否有日期词（今天/今晚也算）。 */
    static boolean hasDayWord(String value) {
        return dayOffsetOf(value) != 0 || value.contains("今天") || value.contains("今晚") || value.contains("今早");
    }

    /** 时刻（一天中的分钟数）。 */
    private static Integer minuteOfDayOf(String value) {
        Matcher clock = CLOCK.matcher(value);
        if (clock.find()) {
            int hour = Integer.parseInt(clock.group(1));
            int minute = Integer.parseInt(clock.group(2));
            if (hour > 23 || minute > 59) {
                return null;
            }
            return hour * 60 + minute;
        }
        Matcher hourMatcher = HOUR.matcher(value);
        if (hourMatcher.find()) {
            int hour = Integer.parseInt(hourMatcher.group(1));
            int minute = hourMatcher.group(2) == null
                    ? (hourMatcher.group(0).contains("半") ? 30 : 0)
                    : Integer.parseInt(hourMatcher.group(2));
            if (hour > 23 || minute > 59) {
                return null;
            }
            if (needsAfternoonShift(value) && hour < 12) {
                hour += 12;
            }
            return hour * 60 + minute;
        }
        return null;
    }

    /** 「下午/晚上」+ 小时间 → 顺延到 12 小时制。 */
    private static boolean needsAfternoonShift(String value) {
        return value.contains("下午") || value.contains("傍晚") || value.contains("晚上")
                || value.contains("今晚") || value.contains("明晚");
    }

    /**
     * 把时间语境里的中文数字换成阿拉伯数字（八点 → 8点、十二点半 → 12点半、二十三分 → 23分）。
     *
     * <p>只处理 0–59 的常见写法：这套规则服务于"几点几分"与"几个小时后"，不追求覆盖全部中文数字。
     * 遇到认不出的写法时原样保留，后续正则自然匹配不到——宁可不认，也不猜。</p>
     *
     * @param text 原话
     *
     * @return 替换后的文本
     */
    static String normalizeNumerals(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        Matcher matcher = NUMERAL_RUN.matcher(text);
        StringBuilder out = new StringBuilder(text.length());
        while (matcher.find()) {
            String run = matcher.group();
            Integer value = numeralValue(run);
            matcher.appendReplacement(out, value == null ? Matcher.quoteReplacement(run) : value.toString());
        }
        matcher.appendTail(out);
        return out.toString();
    }

    /** 一个中文数字片段的值（认不出返回 {@code null}）。 */
    private static Integer numeralValue(String run) {
        String text = run.replace('〇', '零').replace('两', '二');
        if (text.equals("十")) {
            return 10;
        }
        int ten = text.indexOf('十');
        if (ten < 0) {
            Integer single = NUMERALS.get(text.charAt(0));
            return text.length() == 1 ? single : null;
        }
        Integer high = ten == 0 ? Integer.valueOf(1) : NUMERALS.get(text.charAt(0));
        Integer low = ten == text.length() - 1 ? Integer.valueOf(0) : NUMERALS.get(text.charAt(ten + 1));
        if (high == null || low == null || text.length() != ten + 2) {
            return null;
        }
        return high * 10 + low;
    }

    /** 只说了"明早/晚上"没给具体钟点时，按语段取一个像样的时刻。 */
    private static int defaultMinuteOf(String value) {
        if (value.contains("早上") || value.contains("早晨") || value.contains("明早") || value.contains("清晨")) {
            return 8 * 60;
        }
        if (value.contains("上午")) {
            return 10 * 60;
        }
        if (value.contains("中午") || value.contains("午间")) {
            return 12 * 60;
        }
        if (value.contains("下午")) {
            return 15 * 60;
        }
        if (value.contains("傍晚")) {
            return 18 * 60;
        }
        if (value.contains("晚上") || value.contains("明晚") || value.contains("今晚")) {
            return 20 * 60;
        }
        return 9 * 60;
    }
}

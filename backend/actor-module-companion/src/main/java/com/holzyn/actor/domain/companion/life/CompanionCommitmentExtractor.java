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

import com.holzyn.actor.domain.companion.entity.CompanionCommitment;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * 从用户的一句话里认出「该记住的事」。
 *
 * <p><b>认得出来的两种</b>：{@code owner}——用户明确要求提醒（「明早八点叫我」），到点必说；
 * {@code care}——明天有件事（「明天面试」），她自己记着到时候问一句。这两类在语义上完全不同，
 * 因此识别用的词表也不同：前者看"让我做"的祈使句，后者看"他有事"的陈述句。</p>
 *
 * <p><b>为什么宁可少认</b>：认错一次就要在错误的时间说话（甚至半夜把用户吵醒），而这比"少记一件事"
 * 的代价大得多。因此 {@code owner} 必须有可解析的时间；{@code care} 必须有明确的"明天/后天 + 事件词"。
 * 两样缺一样就不生成——她可以只是顺着聊，不必把每句话都变成任务。</p>
 */
public final class CompanionCommitmentExtractor {

    /** 祈使式提醒（用户让她做点什么）。 */
    private static final Pattern ASK_REMIND = Pattern.compile(
            "叫我|喊我|提醒我|记得提醒|别忘了提醒|到时候提醒|叫我起来|提醒一下");

    /** 事件词（care 类：他明天有事）。 */
    private static final Pattern EVENT = Pattern.compile(
            "面试|考试|笔试|答辩|开会|会议|体检|复检|出差|出差回来|搬家|签约|面签|入职|离职|汇报|评审|上台|演讲|比赛|约了|见客户|见家长");

    /** care 类事件默认在中午问（早了他在忙，晚了事情已经过去）。 */
    private static final int CARE_HOUR = 12;

    private CompanionCommitmentExtractor() {
    }

    /**
     * 认出这句话里的惦记。
     *
     * @param text 用户原话（可空）
     *
     * @param now 她的本地时间（非空）
     *
     * @return 惦记列表（非空；没有认出时为空列表）
     */
    public static List<Detected> detect(String text, ZonedDateTime now) {
        String value = text == null ? "" : text.trim();
        if (value.isEmpty()) {
            return List.of();
        }
        List<Detected> out = new ArrayList<>(2);
        boolean reminds = ASK_REMIND.matcher(value).find();
        boolean hasEvent = EVENT.matcher(value).find();
        Optional<LocalDateTime> at = CompanionWhenParser.parse(value, now);
        if (reminds && at.isPresent()) {
            out.add(new Detected(CompanionCommitment.KIND_OWNER, value, at.get()));
        }
        if (!reminds && hasEvent && hasTomorrowish(value)) {
            LocalDate day = now.toLocalDate().plusDays(value.contains("后天") ? 2 : 1);
            out.add(new Detected(CompanionCommitment.KIND_CARE, value,
                    day.atStartOfDay().plusHours(CARE_HOUR)));
        }
        return out;
    }

    private static boolean hasTomorrowish(String value) {
        return value.contains("明天") || value.contains("后天") || value.contains("明早") || value.contains("明晚");
    }

    /**
     * 认出来的一件事。
     *
     * @param kind 类型（owner / care）
     *
     * @param content 要说的那件事（用户原话）
     *
     * @param dueAt 到点时刻（她的本地时间）
     */
    public record Detected(String kind, String content, LocalDateTime dueAt) {
    }
}

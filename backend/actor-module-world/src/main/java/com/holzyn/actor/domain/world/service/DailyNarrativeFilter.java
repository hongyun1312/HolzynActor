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

package com.holzyn.actor.domain.world.service;

import com.holzyn.actor.shared.dto.world.WorldFrameSnapshot;

import java.util.ArrayList;
import java.util.List;

/**
 * 日常模式的叙事收口（宏观文本不进日常世界）。
 *
 * <p><b>要解决的问题</b>：日常世界的宏观三表确实是 0，但「宏观」会从<b>文本</b>里漏回来——
 * 世界帧的信息包、进行中事件、前日摘要都由 AI 自由生成，模型偶尔会写「某某势力要动兵」
 * 「盐价要涨，囤多少粮合算」。这类句子一旦落帧，就会经感知注入进决策，日常 NPC 于是开始
 * 揣摩粮价与囤货，而不是过日子。实测两处证据：日常事件流里出现「盐价要涨……囤多少粮合算」，
 * 以及角色行动理由引用势力动向。</p>
 *
 * <p><b>两级处置，不是一刀切</b>：</p>
 * <ul>
 *   <li><b>硬删</b>：势力/战争/政权一类的句子——日常世界根本没有这一层，留着就是错的；</li>
 *   <li><b>降级为氛围</b>：价格、行情的议论是市井里真会有的，但<b>不能带着可操作的数字与判断</b>
 *       进决策。所以保留「有人在议论价钱」这件事，去掉「涨多少、该囤多少」这类可据以投机的信息。</li>
 * </ul>
 *
 * <p>纯静态、无依赖、可单测；只作用在世界帧（生产侧），读取方不需要知道模式。</p>
 */
final class DailyNarrativeFilter {

    private DailyNarrativeFilter() {
    }

    /** 硬删判据：出现这些词说明句子在讲宏观层（日常世界不存在这一层）。 */
    private static final String[] MACRO_WORDS = {
            "势力", "宗门", "朝廷", "王朝", "政权", "割据", "战争", "开战", "战事", "兵变", "政变",
            "征兵", "赋税", "军饷", "暗杀", "夺权", "联军", "围城", "国库", "朝堂"
    };

    /** 价格投机判据：这些词同时出现时，句子是在诱导「囤/抛」的判断。 */
    private static final String[] PRICE_WORDS = {
            "粮价", "盐价", "市价", "物价", "价钱", "粮行价", "行情"
    };

    /** 投机动作词（与价格词同句 = 决策级信息，必须降级）。 */
    private static final String[] SPECULATION_WORDS = {
            "囤", "囤积", "囤货", "投机", "抄底", "抛售", "囤多少", "该不该买", "要不要买"
    };

    /** 降级后的氛围句（固定文案：不带数字、不带判断，只保留「有人在议论」）。 */
    static final String AMBIENCE = "街面上有些零碎的议论，说近来买卖的价钱不太稳当，谁也说不出个准数。";

    /**
     * 日常生活帧收口：清宏观事件 + 过滤/降级叙事文本。
     *
     * @param frame 帧快照（可空）
     *
     * @return 收口后的帧；{@code null} 原样返回
     */
    static WorldFrameSnapshot sanitize(WorldFrameSnapshot frame) {
        if (frame == null) {
            return null;
        }
        List<WorldFrameSnapshot.InfoPackage> packages = new ArrayList<>();
        if (frame.infoPackages() != null) {
            for (WorldFrameSnapshot.InfoPackage p : frame.infoPackages()) {
                String text = p == null ? null : p.content();
                String kept = keepOrSoften(text);
                if (kept == null) {
                    continue;
                }
                packages.add(kept.equals(text) ? p : new WorldFrameSnapshot.InfoPackage(
                        p.infoId(), p.origin(), kept, p.reliability(), p.spreadChannels(),
                        p.spreadSpeedDaysPerKm(), p.validUntilDay(), p.distortionRules(),
                        p.visibilityCondition()));
            }
        }
        List<WorldFrameSnapshot.OngoingEvent> ongoing = new ArrayList<>();
        if (frame.ongoingEvents() != null) {
            for (WorldFrameSnapshot.OngoingEvent e : frame.ongoingEvents()) {
                String text = e == null ? null : e.summary();
                String kept = keepOrSoften(text);
                if (kept == null) {
                    continue;
                }
                ongoing.add(kept.equals(text) ? e : new WorldFrameSnapshot.OngoingEvent(
                        e.type(), e.location(), kept, e.startDay()));
            }
        }
        String summary = keepOrSoften(frame.previousDaySummary());
        return new WorldFrameSnapshot(frame.gameDay(), frame.weather(), List.of(), packages,
                frame.environmentChanges(), summary, ongoing);
    }

    /**
     * 单句处置：null=整条删掉；原样=可以用；其它=降级后的替换文本。
     *
     * @param text 原文（可空）
     *
     * @return 保留的文本，或 {@code null} 表示删除
     */
    static String keepOrSoften(String text) {
        if (text == null || text.isBlank()) {
            return text;
        }
        if (isMacro(text)) {
            return null;
        }
        return isSpeculation(text) ? AMBIENCE : text;
    }

    /** 是否宏观层文本（命中任一宏观词）。 */
    static boolean isMacro(String text) {
        if (text == null || text.isBlank()) {
            return false;
        }
        for (String w : MACRO_WORDS) {
            if (text.contains(w)) {
                return true;
            }
        }
        return false;
    }

    /** 是否价格投机文本（价格词 + 投机词同句）。 */
    static boolean isSpeculation(String text) {
        if (text == null || text.isBlank()) {
            return false;
        }
        boolean price = false;
        for (String w : PRICE_WORDS) {
            if (text.contains(w)) {
                price = true;
                break;
            }
        }
        if (!price) {
            return false;
        }
        for (String w : SPECULATION_WORDS) {
            if (text.contains(w)) {
                return true;
            }
        }
        return false;
    }

    /** 供测试枚举硬删判据（不复制第二份清单）。 */
    static String[] macroWords() {
        return MACRO_WORDS.clone();
    }
}

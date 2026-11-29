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

package com.holzyn.actor.life.memory.recall;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 未完成结构抽取：从文本里认出"答应过、欠着、约了、瞒着、结了梁子"。
 *
 * <p><b>为什么需要它</b>：普通记忆是"发生过什么"，未完成结构是"这件事还没完"。
 * 角色在后续对话里主动提起、追问、兑现或回避，靠的就是这一类条目——它是"活人感"里
 * 最容易被玩家感知到的部分（答应了却忘了，比记不住寒暄更致命）。</p>
 *
 * <p><b>为什么只认明确的句式</b>：宁可漏抽，不可乱抽。把"我要去集市"当成承诺，会让角色
 * 整日追着玩家兑现日常行动；只有"答应/保证/我会/一定/说话算话"这类带承诺语义的词，
 * 且句子里出现了对方（"你/您"或已知人名），才允许开一条。</p>
 */
public final class LifeOpenLoopExtractor {

    /** 承诺句式（只认本人当下说出口的承诺，不认"我答应过的那件事"这类回顾）。 */
    private static final Pattern PROMISE = Pattern.compile(
            "(?:^我?(?:答应|保证|应承)(?:你|您|过)?|我(?:一定|会|必定)|说话算话|包在我身上|约好|说好了"
                    + "|我替你(?:送|办|做|跑|问|拿|取|带|买|捎|修|看|打听)"
                    + "|我(?:送|办|跑|带)(?:过去|去|一趟))");

    /** 回顾既有承诺而非新承诺的表述（"我沈砚秋答应的，自然是我应承过的事"）。 */
    private static final Pattern PROMISE_RECAP = Pattern.compile("(答应|应承|保证)(?:过)?的(?:事|话|那些)|我(?:答应|应承)过的");

    /** 债务句式。 */
    private static final Pattern DEBT = Pattern.compile("(欠你|欠您|欠他|欠她|还你|还您|还他|还她|借你|借您|借他|借她)");

    /** 邀请/约定句式。 */
    private static final Pattern INVITATION = Pattern.compile("(一起|请你|请您|来我|改天|下次|回头|等你|来找我)");

    /** 秘密句式。 */
    private static final Pattern SECRET = Pattern.compile("(别告诉|别说出|别说出去|保密|只有你知|别声张)");

    /** 结怨句式。 */
    private static final Pattern GRUDGE = Pattern.compile("(没完|等着瞧|你给我等着|记着这笔|这笔账|算账|走着瞧)");

    /** 单条未完成的描述长度上限。 */
    private static final int WHAT_LIMIT = 80;

    private LifeOpenLoopExtractor() {
        // 纯静态工具
    }

    /**
     * 抽取未完成草稿（同一句话只归一类，按"秘密 > 债务 > 承诺 > 结怨 > 邀请"的优先级）。
     *
     * @param text       文本（可空）
     *
     * @param knownNames 该项目已知的人名（用于识别"跟谁"）
     *
     * @param gameSecond 当前游戏秒（用于折算约定时刻）
     *
     * @return 草稿列表（按出现顺序去重；无命中返回空列表）
     */
    public static List<LifeOpenLoopDraft> extract(String text, List<String> knownNames, long gameSecond) {
        List<String> sentences = LifeTexts.sentences(text);
        if (sentences.isEmpty()) {
            return List.of();
        }
        Map<String, LifeOpenLoopDraft> drafts = new LinkedHashMap<>();
        for (String sentence : sentences) {
            String kind = classify(sentence, knownNames);
            if (kind == null) {
                continue;
            }
            String what = LifeTexts.truncate(sentence, WHAT_LIMIT);
            String key = kind + '|' + what;
            if (drafts.containsKey(key)) {
                continue;
            }
            String withName = resolveTarget(sentence, knownNames);
            Long due = LifeTexts.relativeDelaySeconds(sentence);
            drafts.put(key, new LifeOpenLoopDraft(kind, withName, what,
                    due == null ? null : gameSecond + due, salienceOf(kind, withName)));
        }
        return List.copyOf(drafts.values());
    }

    /**
     * 判定一句话属于哪类未完成（不属于返回 {@code null}）。
     *
     * @param sentence   句子
     *
     * @param knownNames 已知人名
     *
     * @return 类型或 {@code null}
     */
    static String classify(String sentence, List<String> knownNames) {
        if (SECRET.matcher(sentence).find()) {
            return "secret";
        }
        if (DEBT.matcher(sentence).find()) {
            return "debt";
        }
        if (PROMISE.matcher(sentence).find() && !PROMISE_RECAP.matcher(sentence).find()
                && hasCounterpart(sentence, knownNames)) {
            return "promise";
        }
        if (GRUDGE.matcher(sentence).find()) {
            return "grudge";
        }
        if (INVITATION.matcher(sentence).find() && hasCounterpart(sentence, knownNames)) {
            return "invitation";
        }
        return null;
    }

    private static boolean hasCounterpart(String sentence, List<String> knownNames) {
        if (LifeTexts.mentionsSecondPerson(sentence)) {
            return true;
        }
        return resolveTarget(sentence, knownNames) != null;
    }

    private static String resolveTarget(String sentence, List<String> knownNames) {
        if (LifeTexts.mentionsSecondPerson(sentence)) {
            // "你/您"优先：句子里同时出现第三方名字时（"我答应你，送到温叙那儿"），
            // 承诺的对象是面前这个人，温叙只是事由，不能记成"我答应温叙"。
            return null;
        }
        if (knownNames == null) {
            return null;
        }
        // 取离句首最近的那个名字："我答应青禾行者，送到温叙那儿"的对象是青禾行者，温叙只是事由。
        String best = null;
        int bestIndex = Integer.MAX_VALUE;
        for (String name : knownNames) {
            if (name == null || name.length() < 2) {
                continue;
            }
            int index = sentence.indexOf(name);
            if (index >= 0 && index < bestIndex) {
                best = name;
                bestIndex = index;
            }
        }
        return best;
    }

    private static double salienceOf(String kind, String withName) {
        double base = switch (kind) {
            case "debt" -> 0.82;
            case "grudge" -> 0.86;
            case "promise" -> 0.76;
            case "secret" -> 0.70;
            default -> 0.60;
        };
        return Math.min(1.0, withName == null ? base : base + 0.08);
    }
}

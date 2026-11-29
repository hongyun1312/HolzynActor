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

package com.holzyn.actor.shared.util;

import java.util.Collection;
import java.util.List;

/**
 * 跨说话人「回声」检测与清理（纯函数，零依赖）。
 *
 * <p>职责：判断某一句台词是不是把别人刚说过的话整段搬过来（换个人、换个称呼再说一遍），
 * 并把被搬运的片段从新台词里剪掉。群聊里最伤活人感的失败模式就是这个：模型没有新信息可给，
 * 于是把上一句原样复读给另一个人听，读者看到的是回声而不是对话。</p>
 *
 * <p><b>为什么按「连续重合长度」而不按整句包含</b>：实测搬运时模型常顺手改掉称呼
 * （「你给我捎句话」→「给大牛捎句话」），整句包含判据会漏；而只要有一截
 * ≥ {@value #DEFAULT_MIN_RUN} 字连续相同，就已经不是巧合了——中文 12 个字连续相同，
 * 基本只能是照抄。</p>
 *
 * <p><b>为什么住在 {@code shared.util}</b>：dialogue（玩家群聊）与 agent（NPC 自主群聊）
 * 两条链路都要用同一把尺子；各写一份必然漂移（一边 12 字、一边 20 字，审计口径就对不上）。
 * 与 {@link MemoryDedup} 同层同风格：纯静态、无状态、无 Bean。</p>
 */
public final class TextEcho {

    /** 判定「照抄」的最短连续重合字数（中文 12 字连续相同已不可能是巧合）。 */
    public static final int DEFAULT_MIN_RUN = 12;

    /** 清理后剩余实字少于此值 → 视为整句都是别人的话，返回空串（本轮不该发言）。 */
    private static final int MIN_KEEP_CHARS = 4;

    private TextEcho() {
    }

    /**
     * 两段文本的最长连续公共片段长度（忽略空白与标点，只比实字）。
     *
     * @param a 文本 a（可空）
     *
     * @param b 文本 b（可空）
     *
     * @return 最长连续公共片段字数（0=无重合）
     */
    public static int longestSharedRun(String a, String b) {
        String x = normalize(a);
        String y = normalize(b);
        if (x.isEmpty() || y.isEmpty()) {
            return 0;
        }
        int[] prev = new int[y.length() + 1];
        int best = 0;
        for (int i = 1; i <= x.length(); i++) {
            int[] cur = new int[y.length() + 1];
            char cx = x.charAt(i - 1);
            for (int j = 1; j <= y.length(); j++) {
                if (cx == y.charAt(j - 1)) {
                    cur[j] = prev[j - 1] + 1;
                    if (cur[j] > best) {
                        best = cur[j];
                    }
                }
            }
            prev = cur;
        }
        return best;
    }

    /**
     * 是否与给定文本集合中任一条存在 ≥ {@code minRun} 的连续重合。
     *
     * @param text   待判定文本（可空）
     *
     * @param others 其他说话人的台词（可空）
     *
     * @param minRun 最短连续重合字数（≤0 时用 {@link #DEFAULT_MIN_RUN}）
     *
     * @return true=存在照抄片段
     */
    public static boolean echoesAny(String text, Collection<String> others, int minRun) {
        return echoSourceOf(text, others, minRun) != null;
    }

    /**
     * 找出与新台词重合最多的那条旧台词（用于日志/重写提示）。
     *
     * @param text   待判定文本
     *
     * @param others 其他说话人的台词
     *
     * @param minRun 最短连续重合字数
     *
     * @return 命中的旧台词（无命中返回 null）
     */
    public static String echoSourceOf(String text, Collection<String> others, int minRun) {
        if (text == null || text.isBlank() || others == null || others.isEmpty()) {
            return null;
        }
        int need = minRun <= 0 ? DEFAULT_MIN_RUN : minRun;
        String best = null;
        int bestRun = need - 1;
        for (String other : others) {
            if (other == null || other.isBlank()) {
                continue;
            }
            int run = longestSharedRun(text, other);
            if (run > bestRun) {
                bestRun = run;
                best = other;
            }
        }
        return best;
    }

    /**
     * 剪掉新台词里照抄别人的子句。
     *
     * <p>按标点切子句后逐句判定：某子句与任一旧台词的连续重合 ≥ {@code minRun} 就整句删掉。
     * 只删被搬的那一句，保留角色自己说的话——比「整条丢掉」更不容易让对话断线，
     * 也避免把一句正常的回应误伤成空。</p>
     *
     * @param text   新台词
     *
     * @param others 其他说话人的台词
     *
     * @param minRun 最短连续重合字数（≤0 时用 {@link #DEFAULT_MIN_RUN}）
     *
     * @return 清理后的台词；若剩下不足 {@value #MIN_KEEP_CHARS} 个实字则返回空串
     */
    public static String stripEchoedClauses(String text, Collection<String> others, int minRun) {
        if (text == null || text.isBlank() || others == null || others.isEmpty()) {
            return text == null ? "" : text;
        }
        int need = minRun <= 0 ? DEFAULT_MIN_RUN : minRun;
        // 先按句子判：整句都是别人的话就直接丢（短句拼起来的搬运，按子句判会因为每截都不足 12 字而漏）
        StringBuilder kept = new StringBuilder();
        boolean dropped = false;
        for (String sentence : splitSentences(text)) {
            if (normalize(sentence).length() >= need && echoesAny(sentence, others, need)) {
                dropped = true;
                continue;
            }
            // 句内再按子句剪：半句照抄也去掉
            for (String clause : MemoryDedup.splitClauses(sentence)) {
                String norm = normalize(clause);
                if (norm.length() >= need && echoesAny(clause, others, need)) {
                    dropped = true;
                    continue;
                }
                kept.append(clause);
            }
        }
        // 一个字都没剪 → 原样返回（短回复「嗯」「我也在」不能被长度门槛误杀）
        if (!dropped) {
            return text;
        }
        String out = kept.toString().trim();
        if (normalize(out).length() < MIN_KEEP_CHARS) {
            return "";
        }
        return out;
    }

    /**
     * 按句末标点切句（保留标点）。
     *
     * @param text 文本（可空）
     *
     * @return 句子列表（空文本返回空列表）
     */
    private static List<String> splitSentences(String text) {
        List<String> out = new java.util.ArrayList<>();
        if (text == null || text.isBlank()) {
            return out;
        }
        StringBuilder cur = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            cur.append(c);
            if ("。！？!?".indexOf(c) >= 0) {
                out.add(cur.toString().trim());
                cur.setLength(0);
            }
        }
        if (cur.length() > 0) {
            out.add(cur.toString().trim());
        }
        return out;
    }

    /**
     * 归一化：只留实字（字母/数字/汉字），去掉空白与标点——避免标点差异绕过判重。
     *
     * @param text 文本（可空）
     *
     * @return 归一化文本（小写）
     */
    public static String normalize(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.isLetterOrDigit(c)) {
                sb.append(Character.toLowerCase(c));
            }
        }
        return sb.toString();
    }
}

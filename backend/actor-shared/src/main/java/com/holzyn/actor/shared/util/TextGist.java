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

/**
 * 台词大意抽取（事件摘要 / 记忆摘要共用）。
 *
 * <p><b>为什么需要它</b>：世界事件摘要与对话记忆只写「说了什么事」，不抄原话；但旧实现
 * 一律「取第一个分句」，遇到以短疑问/语气词开头的台词就会只剩碎片——实测
 * 「忙些啥？晨起在河埠码头蹲了半个时辰……」抽出「忙些啥」、「哎呀，今儿可没闲着」抽出「哎呀」，
 * 于是事件表与记忆里出现「沈伯年答：忙些啥」「林秀娘答：哎呀」这类无信息量的残句。</p>
 *
 * <p><b>口径</b>：跳过开头的语气/疑问碎句（≤{@value #SKIP_UNDER} 字），最少累计到
 * {@value #MIN_CHARS} 字才收手；超过上限再截断加省略号。纯函数、无状态。</p>
 */
public final class TextGist {

    /** 事件/记忆摘要默认上限（字符）。 */
    public static final int DEFAULT_MAX_CHARS = 24;

    /** 开头短于该长度的分句视为语气/疑问碎句，跳过。 */
    public static final int SKIP_UNDER = 5;

    /** 小于该长度就继续累积下一个分句。 */
    public static final int MIN_CHARS = 10;

    private TextGist() {
    }

    /**
     * 取一句大意（默认上限 {@value #DEFAULT_MAX_CHARS} 字）。
     *
     * @param text 原台词（可空）
     *
     * @return 大意（空串=无内容）
     */
    public static String of(String text) {
        return of(text, DEFAULT_MAX_CHARS);
    }

    /**
     * 取一句大意，按需指定上限。
     *
     * @param text     原台词（可空）
     *
     * @param maxChars 上限字符数（≤0 时用默认值）
     *
     * @return 大意（空串=无内容）
     */
    public static String of(String text, int maxChars) {
        if (text == null || text.isBlank()) {
            return "";
        }
        int limit = maxChars > 0 ? maxChars : DEFAULT_MAX_CHARS;
        String t = text.trim()
                .replaceAll("^（[^）]{0,30}）", "")
                .replaceAll("^[(][^)]{0,30}[)]", "")
                .trim();
        if (t.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (String clause : t.split("[，。；！？,.!?;]")) {
            String c = clause.trim();
            if (c.isEmpty()) {
                continue;
            }
            if (sb.length() == 0 && c.length() < SKIP_UNDER) {
                continue; // 开头的「忙些啥」「哎呀」这类碎句不入摘要
            }
            sb.append(c);
            if (sb.length() >= MIN_CHARS) {
                break;
            }
        }
        String gist = sb.length() > 0 ? sb.toString() : t;
        if (gist.length() > limit) {
            gist = gist.substring(0, limit) + "…";
        }
        return gist;
    }
}

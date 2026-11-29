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

package com.holzyn.actor.domain.companion.rhythm;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 把模型输出解析成「一条条消息 + 独白 + 是否不回」。
 *
 * <p><b>为什么要解析而不是直接发整段</b>：真人发消息是一行一条，偶尔连发两三条；整段发出去会得到
 * 一堵文字墙，多好的内容也像公告。解析做三件事：按行切分、去掉 Markdown 记号（站内是纯文本显示）、
 * 认出三类元标记——</p>
 * <ul>
 *   <li>{@code （独白：…）}：心里话，不发出；</li>
 *   <li>{@code （不回）}：这次不回复，只在界面上留下已读；</li>
 *   <li>整行被引号包着：模型习惯把要说的话加引号，去掉引号。</li>
 * </ul>
 *
 * <p><b>为什么超出条数要合并而不是截断</b>：截断会让最后一句（通常才是重点）消失。
 * 合并保留全部文字，只是分条少一次——条数上限是为了不刷屏，不是为了删内容。</p>
 */
public final class CompanionReplyParser {

    /** 整行就是「不回」的标记。 */
    private static final Pattern SILENT_LINE = Pattern.compile(
            "^[（(]\\s*(?:不回|不回复|不说话|不说|沉默|已读不回|没回|先不回)\\s*[。.]?\\s*[）)]$");

    /** 括号里的独白（含 OS / 心里话 / 碎碎念）。 */
    private static final Pattern THOUGHT = Pattern.compile(
            "[（(]\\s*(?:内心)?(?:独白|心里话|碎碎念|内心OS|OS)\\s*[：:]\\s*([^）)]*)[）)]",
            Pattern.CASE_INSENSITIVE);

    /** 整行被一对引号包着。 */
    private static final Pattern QUOTED_LINE = Pattern.compile("^[\"“「](.*)[\"”」]$");

    private CompanionReplyParser() {
    }

    /**
     * 解析一次回复。
     *
     * @param raw 模型原文（可空）
     *
     * @param maxSegments 最多分几条（&lt;1 按 1 处理）
     *
     * @param silentEnabled 是否允许「（不回）」；关闭时该标记被当成普通文本
     *
     * @return 解析结果（非空）
     */
    public static CompanionReply parse(String raw, int maxSegments, boolean silentEnabled) {
        List<String> thoughts = new ArrayList<>();
        if (raw == null || raw.isBlank()) {
            return new CompanionReply(List.of(), thoughts, false);
        }
        String text = extractThoughts(raw.replace("\r", ""), thoughts);
        int cap = Math.max(1, maxSegments);

        List<String> lines = new ArrayList<>();
        for (String line : text.split("\n")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            if (silentEnabled && SILENT_LINE.matcher(trimmed).matches()) {
                continue;
            }
            String cleaned = cleanLine(trimmed);
            if (!cleaned.isEmpty()) {
                lines.add(cleaned);
            }
        }
        if (lines.isEmpty()) {
            // 只有「（不回）」或只有独白：都是"这次不发出内容"，但含义不同——
            // 前者是她决定不回，后者是模型只写了心里话（也按不回处理，界面显示已读即可）。
            return new CompanionReply(List.of(), thoughts, silentEnabled);
        }
        if (lines.size() <= cap) {
            return new CompanionReply(lines, thoughts, false);
        }
        List<String> merged = new ArrayList<>(lines.subList(0, cap - 1));
        merged.add(String.join(" ", lines.subList(cap - 1, lines.size())));
        return new CompanionReply(merged, thoughts, false);
    }

    /** 摘出独白并从正文里删掉（独白里的括号不成对时按原文保留）。 */
    private static String extractThoughts(String text, List<String> thoughts) {
        Matcher matcher = THOUGHT.matcher(text);
        StringBuilder out = new StringBuilder();
        int last = 0;
        while (matcher.find()) {
            String thought = matcher.group(1) == null ? "" : matcher.group(1).trim();
            if (!thought.isEmpty()) {
                thoughts.add(thought);
            }
            out.append(text, last, matcher.start());
            last = matcher.end();
        }
        out.append(text.substring(last));
        return out.toString();
    }

    /** 单行清理：去 Markdown 记号、去整行引号。 */
    private static String cleanLine(String line) {
        String s = line
                .replaceAll("^\\s{0,3}#{1,6}\\s+", "")
                .replaceAll("^\\s*[-*•]\\s+", "")
                .replace("**", "")
                .replace("__", "")
                .replace("`", "")
                .trim();
        Matcher quoted = QUOTED_LINE.matcher(s);
        if (quoted.matches()) {
            String inner = quoted.group(1).trim();
            if (!inner.contains("\"") && !inner.contains("“") && !inner.isEmpty()) {
                s = inner;
            }
        }
        return s.trim();
    }
}

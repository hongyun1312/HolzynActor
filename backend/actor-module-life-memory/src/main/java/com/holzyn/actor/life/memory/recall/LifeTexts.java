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
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 文本切分与压缩的小工具。
 *
 * <p><b>为什么单独成类</b>：写入侧要按句切"时刻"、按长度截断存正文；渲染侧要按句压缩成
 * "一句话记忆"。两处若各写一份截断逻辑，就会出现"存进去 120 字、渲染出 300 字"的错位。</p>
 */
public final class LifeTexts {

    /** 情节摘要的默认长度上限。 */
    public static final int SUMMARY_LIMIT = 160;

    /** 时刻正文的默认长度上限。 */
    public static final int MOMENT_LIMIT = 240;

    /** 未完成事项一句话的长度上限。 */
    public static final int LOOP_LIMIT = 80;

    private static final Pattern SENTENCE_SPLIT = Pattern.compile("[。！？!?；;\\n]+");

    /** 上游事件回写套在正文外的运输前缀（{@code 【事件经历】标题：正文}）。 */
    private static final Pattern TRANSPORT_PREFIX = Pattern.compile("^【(?:事件经历|演化事件|世界事件)】");

    /** 对话事件标题前缀（{@code 对话 · 地点：}）。 */
    private static final Pattern DIALOG_TITLE_PREFIX = Pattern.compile("^对话\\s*·\\s*[^：:]{1,40}[：:]\\s*");

    /** 说话人行：{@code 名字：正文}（名字不含冒号、最多 16 字）。 */
    private static final Pattern SPEAKER_LINE = Pattern.compile("^([^：:\\n]{1,16})[：:]\\s*(.*)$");

    /** 玩家在对话事件里的固定说话人标记（{@code DialogueChatService} 写事件时使用）。 */
    public static final String PLAYER_SPEAKER = "玩家";

    private LifeTexts() {
        // 纯静态工具
    }

    /**
     * 按句切分（保留句子内容，丢弃分隔符）。
     *
     * @param text 文本（可空）
     *
     * @return 句子列表（无内容返回空列表）
     */
    public static List<String> sentences(String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        List<String> result = new ArrayList<>();
        String[] parts = SENTENCE_SPLIT.split(text);
        for (String part : parts) {
            String sentence = part.trim();
            if (!sentence.isEmpty()) {
                result.add(sentence);
            }
        }
        return result;
    }

    /**
     * 截断到指定长度，超出时补省略号。
     *
     * @param text  文本（可空）
     *
     * @param limit 长度上限
     *
     * @return 截断后的文本（永不为 {@code null}）
     */
    public static String truncate(String text, int limit) {
        if (text == null) {
            return "";
        }
        String trimmed = text.trim();
        if (limit <= 0 || trimmed.length() <= limit) {
            return trimmed;
        }
        if (limit == 1) {
            return "…";
        }
        return trimmed.substring(0, limit - 1) + "…";
    }

    /**
     * 压缩成一句话：取前两句，再按摘要上限截断。
     *
     * @param text 文本
     *
     * @return 一句话摘要（永不为 {@code null}）
     */
    public static String brief(String text) {
        List<String> sentences = sentences(text);
        if (sentences.isEmpty()) {
            return truncate(text, SUMMARY_LIMIT);
        }
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < Math.min(2, sentences.size()); i++) {
            if (builder.length() > 0) {
                builder.append('，');
            }
            builder.append(sentences.get(i));
        }
        return truncate(builder.toString(), SUMMARY_LIMIT);
    }

    /**
     * 是否包含第二人称（用于判定承诺的对方）。
     *
     * @param text 文本
     *
     * @return true=提到"你/您"
     */
    public static boolean mentionsSecondPerson(String text) {
        return text != null && (text.contains("你") || text.contains("您"));
    }

    /**
     * 剥掉上游事件回写套在正文外的运输前缀，还原成"人话"。
     *
     * <p><b>为什么必须剥</b>：{@code AgentMemoryEventSubscriber} 为事件记忆拼的是
     * {@code 【事件经历】对话 · 沈氏祠堂：玩家：…}——那是给旧检索库做来源标记的包装，
     * 直接进生活记忆会被渲染成"我答应过你：【事件经历】对话 · 沈氏祠堂：玩家：…"，
     * 读起来像日志而不像回忆。</p>
     *
     * @param text 原始文本（可空）
     *
     * @return 去掉运输前缀后的正文（永不为 {@code null}）
     */
    public static String stripTransport(String text) {
        if (text == null) {
            return "";
        }
        String value = text.trim();
        value = TRANSPORT_PREFIX.matcher(value).replaceFirst("");
        value = DIALOG_TITLE_PREFIX.matcher(value).replaceFirst("");
        return value.trim();
    }

    /**
     * 是否是对话事件回写的运输文本（{@code 【事件经历】对话 · …}）。
     *
     * <p>对话记忆由 {@code LifeDialogueListener} 按事件完整正文另写一份（含双方台词），
     * 写入侧要把这份"只剩玩家首行"的旧包装跳过，否则同一轮会记两遍、且只记住玩家的话。</p>
     *
     * @param text 文本
     *
     * @return true=对话事件包装
     */
    public static boolean isDialogueTransport(String text) {
        if (text == null) {
            return false;
        }
        String value = text.trim();
        if (!TRANSPORT_PREFIX.matcher(value).find()) {
            return false;
        }
        return value.replaceFirst("^【(?:事件经历|演化事件|世界事件)】", "").trim().startsWith("对话");
    }

    /**
     * 是否是"与某人：…"这类第三方转述（旧沉淀/摘要写入的口吻）。
     *
     * <p>这种句子里的"答应"是转述别人答应过什么，不是记忆持有者自己的承诺；
     * 拿它开未完成事项会造出"我答应过你一件我根本没答应的事"。</p>
     *
     * @param text 文本
     *
     * @return true=第三人称转述
     */
    public static boolean isThirdPartySummary(String text) {
        if (text == null) {
            return false;
        }
        String value = text.trim();
        return value.matches("^与[^：:\\n]{1,16}[：:].*");
    }

    /**
     * 把对话事件正文拆成"谁说了什么"。
     *
     * <p>没有说话人前缀的行（常见于括号里的动作描写）并入上一句：动作属于上一个开口的人，
     * 单独成一条会让"（叹了口气）"变成一句独立的记忆。</p>
     *
     * @param text 事件正文（可空）
     *
     * @return 台词行（无内容返回空列表）
     */
    public static List<DialogueLine> parseDialogue(String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        List<DialogueLine> lines = new ArrayList<>();
        for (String raw : text.split("\\n")) {
            String line = raw.trim();
            if (line.isEmpty()) {
                continue;
            }
            Matcher matcher = SPEAKER_LINE.matcher(line);
            if (matcher.matches()) {
                lines.add(new DialogueLine(matcher.group(1).trim(), matcher.group(2).trim()));
                continue;
            }
            if (lines.isEmpty()) {
                lines.add(new DialogueLine("", line));
            } else {
                DialogueLine last = lines.remove(lines.size() - 1);
                lines.add(new DialogueLine(last.speaker(), last.text() + " " + line));
            }
        }
        return List.copyOf(lines);
    }

    /**
     * 去掉承诺句开头的"我答应你"之类，避免渲染成"我答应过你：我答应你，明日…"。
     *
     * @param text 句子（可空）
     *
     * @return 去掉自述标记后的句子
     */
    public static String stripSelfCommitment(String text) {
        if (text == null) {
            return "";
        }
        String value = text.trim();
        value = value.replaceFirst("^我(?:答应|保证|应承)(?:过)?(?:你|您)?[，,：:]?", "");
        value = value.replaceFirst("^(?:我)?(?:一定|必定|肯定)[，,：:]?", "");
        return value.trim();
    }

    /**
     * 一句对话：说话人 + 正文。
     *
     * @param speaker 说话人（空=动作描写并入上一句）
     *
     * @param text    正文
     */
    public record DialogueLine(String speaker, String text) {
    }

    /**
     * 文本中是否出现"明天/后天/N天后"这类相对时间；返回折算的游戏秒增量。
     *
     * @param text 文本
     *
     * @return 增量秒数；无法识别返回 {@code null}
     */
    public static Long relativeDelaySeconds(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        if (text.contains("后天")) {
            return 2 * 86400L;
        }
        if (text.contains("明天") || text.contains("明日")) {
            return 86400L;
        }
        Matcher matcher = Pattern.compile("([0-9一二三四五六七八九十两]+)\\s*天(?:之?后|以后)").matcher(text);
        if (matcher.find()) {
            Integer days = parseNumber(matcher.group(1));
            if (days != null && days > 0 && days <= 30) {
                return days * 86400L;
            }
        }
        return null;
    }

    private static Integer parseNumber(String raw) {
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException ignored) {
            // 落到中文数字
        }
        return switch (raw) {
            case "一" -> 1;
            case "两", "二" -> 2;
            case "三" -> 3;
            case "四" -> 4;
            case "五" -> 5;
            case "六" -> 6;
            case "七" -> 7;
            case "八" -> 8;
            case "九" -> 9;
            case "十" -> 10;
            default -> null;
        };
    }
}

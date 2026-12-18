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

import java.util.regex.Pattern;

/**
 * 叙事文本卫生（实现层文案与角色视角的唯一边界）。
 *
 * <p><b>为什么需要</b>：引擎的兜底/降级路径会把「它是怎么算出来的」写进
 * {@code reason}/{@code content} 字段，而这些字段同时又是玩家可见的文本。真实世界跑里
 * 时间线与编年史出现了 {@code 理由：确定性兜底：改道去粮行}、{@code 共性框架兜底：无打断记录}、
 * {@code 程序化骨架（0 AI）} 这样一行行工程实现说明——读的人不知道这些词是什么意思，
 * 只知道「这是个程序在演」。同时角色记忆以第三人称写自己（「他去了集市」「赵老六有了身孕」），
 * 角色读到自己的记忆像在别人的传记里。</p>
 *
 * <p><b>为什么不各写一份</b>：这批文案分散在 agent（行动协调/打断恢复/发育门控）、
 * memory（经历沉淀）、world（编年史）三处，任何一处漏改都会重新漏到界面上；而判据必须同源——
 * 「什么算实现层文案」只能有一份定义。本类只做<b>识别与清理</b>，不生成内容、不改语义。</p>
 *
 * <p><b>迁移边界</b>：实现层信息不是被删掉，而是从<b>叙事字段</b>里退出——调用方要把技术原因
 * 写进日志或 {@code decision_source} 一类不可见列，而不是塞进 {@code reason}。本类的作用是
 * 兜住「忘了改」的那一半：写进叙事字段的工程词会被清掉，且能被守卫测试断言出来。</p>
 *
 * <p>纯静态、无依赖、可单测。</p>
 */
public final class NarrativeTexts {

    private NarrativeTexts() {
    }

    /**
     * 实现层标记词：命中即说明这句话是「引擎怎么做的」，不是「角色经历了什么」。
     *
     * <p>清单来自实跑原文（两模式各一轮、三处字段），不是凭想象枚举：</p>
     * <ul>
     *   <li>{@code 确定性兜底} / {@code 共性框架兜底}：{@code ActionCoordinatorService}、
     *       {@code InterruptRecoveryService} 的降级分支；</li>
     *   <li>{@code 程序化骨架} / {@code 程序化兜底} / {@code 0 AI} / {@code AI 润色}：{@code DevelopmentalGatingStrategy}
     *       与各降级分支；</li>
     *   <li>{@code 发育阶段行为}（含括号里的阶段×时段标签）：发育门控的源码标注，被当成理由显示过；</li>
     *   <li>{@code engine_tick} / {@code fallback} / {@code FALLBACK}：决策来源与事件 source 值；</li>
     *   <li>{@code TARGET_NOT_FOUND} 一类系统错误码：裁决失败原因被拼进正文。</li>
     * </ul>
     */
    private static final String[] ENGINEERING_MARKERS = {
            "确定性兜底", "共性框架兜底", "共性框架", "程序化骨架", "程序化兜底", "0 AI", "0AI",
            "AI 润色", "AI润色", "发育阶段行为", "engine_tick", "fallback", "FALLBACK",
            "TARGET_NOT_FOUND", "DECISION_MISSING", "BUDGET_EXHAUSTED",
            "决策源", "决策来源", "（系统）", "(系统)"
    };

    /** 括号包裹的实现层注记（整段删除，含括号）：`（0 AI）`、`(AI 润色)`、`（确定性兜底）`。 */
    private static final Pattern BRACKETED_NOTE = Pattern.compile(
            "[（(](?:0\\s*AI|AI\\s*润色|确定性兜底|程序化骨架|共性框架[^（）()]{0,6})[^（）()]{0,12}[)）]");

    /** 句尾的工程尾注：`原因：TARGET_NOT_FOUND`、`原因: 解析失败`。 */
    private static final Pattern CAUSE_TAIL = Pattern.compile(
            "[，,；;。.、\\s]*(?:原因|错误|失败原因)\\s*[：:]\\s*[A-Za-z_]{3,}[A-Za-z0-9_]*");

    /** 句尾的中文工程尾注：`原因：解析失败`（错误码之外的形态，单独一条防误伤正文）。 */
    private static final Pattern CAUSE_TAIL_CN = Pattern.compile(
            "[，,；;。.、\\s]*(?:原因|失败原因)\\s*[：:]\\s*(?:解析失败|预算耗尽|超时|无可用模型|参数非法)");

    /** 重复标点（清理后常见 `，，` `。。`）。 */
    private static final Pattern DUP_PUNCT = Pattern.compile("([，,。；;、])\\1+");

    /** 句首空白与标点。 */
    private static final Pattern LEADING_PUNCT = Pattern.compile("^[，,。；;、：:\\s]+");

    /**
     * 是否为实现层文案（不该出现在叙事字段里的句子）。
     *
     * <p>判据是「命中任一标记词」——宁严勿宽：这些词在正常叙事里不会出现，
     * 误判的代价只是少一条可读文本，漏判的代价是玩家读到「程序化骨架（0 AI）」。</p>
     *
     * @param text 文本（可空）
     *
     * @return true=含实现层标记
     */
    public static boolean isEngineeringLeak(String text) {
        if (text == null || text.isBlank()) {
            return false;
        }
        for (String marker : ENGINEERING_MARKERS) {
            if (text.contains(marker)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 清理实现层注记，得到可读的叙事文本。
     *
     * <p>只删「怎么算出来的」，保留「发生了什么」：{@code 米行被占，确定性兜底：改道去粮行}
     * 清理后是 {@code 米行被占，改道去粮行}。清完为空则返回空串——调用方据此跳过这条叙事
     * （而不是把实现层句子原样写进去）。</p>
     *
     * @param text 原始文本（可空）
     *
     * @return 清理后的文本；{@code null} 原样返回
     */
    public static String scrub(String text) {
        if (text == null) {
            return null;
        }
        String out = text;
        out = BRACKETED_NOTE.matcher(out).replaceAll("");
        out = CAUSE_TAIL.matcher(out).replaceAll("");
        out = CAUSE_TAIL_CN.matcher(out).replaceAll("");
        for (String marker : ENGINEERING_MARKERS) {
            out = out.replace(marker, "");
        }
        // 标记词常带前缀「…，」或后缀「：」，删词后留下的孤立分隔符一并收掉
        out = out.replaceAll("[，,；;]\\s*[：:]", "，");
        out = out.replaceAll("[：:]\\s*([，,。；;])", "$1");
        out = out.replaceAll("[，,；;\\s]*[：:]\\s*(?=[，,。；;]|$)", "");
        out = DUP_PUNCT.matcher(out).replaceAll("$1");
        out = LEADING_PUNCT.matcher(out).replaceAll("");
        out = out.replaceAll("\\s{2,}", " ").trim();
        if (out.equals("，") || out.equals("。") || out.equals("：") || out.equals("；")) {
            return "";
        }
        return out;
    }

    /**
     * Turn a decision's reason into a motive a reader can accept, or into an empty string.
     *
     * <p>Display sites used to print the reason verbatim, which produced two kinds of noise in
     * the same field: engine annotations ({@code 发育阶段行为（老年期×白天）}) and tautologies —
     * the programmatic space path wrote {@code 此刻想} + action, so the timeline read
     * 「清理水渠 理由：此刻想清理水渠」. A reason that only repeats the action carries no
     * information, so it is dropped rather than reworded: a missing motive stays missing.</p>
     *
     * @param action the action text the reason is supposed to explain (may be null)
     *
     * @param reason raw reason from the decision map (may be null)
     *
     * @return readable motive, or {@code ""} when the reason is not one
     */
    public static String cleanMotive(String action, String reason) {
        if (reason == null || reason.isBlank() || isEngineeringLeak(reason)) {
            return "";
        }
        String motive = scrub(reason);
        if (motive.isEmpty()) {
            return "";
        }
        String act = action == null ? "" : action.trim();
        if (!act.isEmpty()) {
            String bare = motive.startsWith("此刻想") ? motive.substring(3) : motive;
            if (bare.startsWith("因为")) {
                bare = bare.substring(2);
            }
            String core = act.length() > 8 ? act.substring(0, 8) : act;
            if (bare.contains(core) || act.contains(bare)) {
                return "";
            }
        }
        return motive;
    }

    /**
     * Compose the first-person thought bubble for a decision: 「我打算…（目标：…），因为…」.
     *
     * <p>Two shapes used to reach the bubble unfiltered: the model wrapping its action as
     * {@code {"sentence": "…"}} (rendered verbatim, JSON included) and a reason that was either an
     * engine annotation or an echo of the action. Both are handled here so every caller gets the
     * same sentence, and the result is empty rather than broken when the action is not readable.</p>
     *
     * @param action raw action text from the decision map (may be JSON, may be null)
     *
     * @param target target place or person (may be null)
     *
     * @param reason raw reason from the decision map (may be null)
     *
     * @return thought sentence, or {@code ""} when there is no readable action
     */
    public static String decisionThought(String action, String target, String reason) {
        String act = ActionTexts.unwrap(action);
        if (act == null || act.isBlank() || ActionTexts.looksLikeJson(act)) {
            return "";
        }
        // A model that narrates in the third person ("郑老伯坐檐下，眯眼笑看孙辈") is already a whole
        // sentence; prefixing 「我打算」 turns it into nonsense. Callers pass it through
        // {@link #toFirstPerson} first, so a leading 「我」 means the sentence speaks for itself.
        if (act.startsWith("我")) {
            return act;
        }
        // A full third-person sentence ("亥时，郑老伯在粮行后屋早早歇下，睡得浅。") is a scene report,
        // not an intention: no amount of prefixing makes it the character's own plan.
        if (act.contains("。") && act.length() > 16) {
            return "";
        }
        StringBuilder sb = new StringBuilder("我打算").append(act);
        String tgt = target == null ? "" : target.trim();
        if (!tgt.isBlank() && !tgt.equals(act) && !act.contains(tgt)) {
            sb.append("（目标：").append(tgt).append("）");
        }
        String motive = cleanMotive(act, reason);
        if (!motive.isBlank()) {
            sb.append("，因为").append(motive);
        }
        return sb.toString();
    }

    /** The engine's tag for a chance meeting on the road: `途中交互（某人）`. */
    private static final Pattern ENCOUNTER_TAG = Pattern.compile("途中交互[（(]([^）)]{1,16})[）)]");

    /** Longest actor caption accepted before a colon is treated as punctuation rather than a caption. */
    private static final int ACTOR_CAPTION_MAX = 10;

    /**
     * Compose the thought bubble for something the character just perceived.
     *
     * <p>The bubble used to print `我注意到：` plus the raw event text, and event text is written for
     * prompts: `李二牛：途中交互（钱秀英）`, `世界帧·第377715日`. Read as the character's own thought it
     * says nothing about the character and everything about the engine. The observation is kept but
     * stated plainly — the engine's chance-encounter tag becomes a verb, and the actor caption
     * becomes the subject of a sentence.</p>
     *
     * @param eventText rendered event text (may be null)
     *
     * @return first-person observation, or `""` when the event is engine bookkeeping
     */
    public static String perceptionThought(String eventText) {
        String text = eventText == null ? "" : eventText.trim().replaceAll("\\s+", " ");
        // Frame rows are engine bookkeeping in both spellings ("世界帧·第N日" / "World frame - day N").
        if (text.isEmpty() || text.startsWith("世界帧") || text.startsWith("World frame")) {
            return "";
        }
        text = ENCOUNTER_TAG.matcher(text).replaceAll("路上碰见$1");
        int colon = text.indexOf('：');
        if (colon > 0 && colon <= ACTOR_CAPTION_MAX && colon < text.length() - 1) {
            // `谁：做了什么` → `谁在做什么`; further colons are caption separators, not speech beats
            String actor = text.substring(0, colon).trim();
            String deed = text.substring(colon + 1).trim().replace('：', '，');
            if (!deed.isEmpty()) {
                text = actor + (deed.startsWith("在") ? deed : "在" + deed);
            }
        } else {
            text = text.replace('：', '，');
        }
        if (text.length() > 60) {
            text = text.substring(0, 60) + "…";
        }
        return "方才，" + text;
    }

    /**
     * 把「以自己为主语」的第三人称叙述改成第一人称。
     *
     * <p>只处理<b>句首主语</b>：{@code 他扶着腰走到药铺} → {@code 我扶着腰走到药铺}、
     * {@code 赵秀娘去集市买盐} → {@code 我去集市买盐}。句中的「他」可能指别人，不能动——
     * 记忆污染最刺眼的是「主角用第三人称讲自己的事」，句中代词不是这次要解决的问题。</p>
     *
     * @param text     叙述文本（可空）
     *
     * @param selfName 角色名（可空；为空时只处理「他/她」开头）
     *
     * @return 第一人称文本；{@code null} 原样返回
     */
    public static String toFirstPerson(String text, String selfName) {
        if (text == null) {
            return null;
        }
        String out = text.trim();
        if (out.isEmpty()) {
            return out;
        }
        String name = selfName == null ? "" : selfName.trim();
        if (!name.isEmpty() && out.startsWith(name)) {
            String rest = out.substring(name.length());
            // 「阿贵家的」「阿贵们」是人名作定语，换成「我」会读成「我家的」——那正是想要的；
            // 但「阿贵们」是群体，不能替换
            if (!rest.startsWith("们")) {
                out = "我" + rest;
            }
        } else if (out.startsWith("他") || out.startsWith("她")) {
            out = "我" + out.substring(1);
        }
        out = out.replace("他自己", "我自己").replace("她自己", "我自己")
                .replace("他本人", "我本人").replace("她本人", "我本人");
        return LEADING_PUNCT.matcher(out).replaceAll("");
    }

    /**
     * 记忆文本是否根本不是「经历」——意图、系统错误、设定原文、规划 JSON。
     *
     * <p>四类判据都来自实跑里被写进记忆的原文：</p>
     * <ul>
     *   <li><b>规划 JSON</b>：{@code {"action":…}} 是决策产物，不是经历过的事；</li>
     *   <li><b>系统错误</b>：{@code 找不到药庐} / {@code 未成} / {@code TARGET_NOT_FOUND}；</li>
     *   <li><b>未执行意图</b>：{@code 打算去…} / {@code 准备…} / {@code 计划…} —— 想去做不等于做了；</li>
     *   <li><b>设定原文</b>：命中「性格：」「背景：」「人物设定」这类档案字段标签。</li>
     * </ul>
     *
     * @param text 记忆文本（可空）
     *
     * @return true=不应写成「经历」
     */
    public static boolean isNonExperience(String text) {
        if (text == null || text.isBlank()) {
            return true;
        }
        String t = text.trim();
        if (ActionTexts.looksLikeJson(t)) {
            return true;
        }
        if (isEngineeringLeak(t)) {
            return true;
        }
        if (t.contains("（未成）") || t.contains("(未成)") || t.contains("未成）")
                || t.contains("TARGET_NOT_FOUND")) {
            return true;
        }
        // 行动失败回执（「他问了一圈，镇上并没有「X」这个地方」）与「想做…」意图句：
        // 失败的行动没有发生过，写进记忆只会让角色以为自己去过。
        if (t.startsWith("想做「") || (t.contains("并没有") && t.contains("这个地方"))) {
            return true;
        }
        for (String intent : NON_EXPERIENCE_PREFIXES) {
            if (t.startsWith(intent) || t.startsWith("【事件经历】" + intent)
                    || t.startsWith(PromptSections.EXPERIENCE_MARK + intent)) {
                return true;
            }
        }
        for (String label : PERSONA_LABELS) {
            if (t.startsWith(label)) {
                return true;
            }
        }
        return false;
    }

    /** 「还没发生」的意图起句。 */
    private static final String[] NON_EXPERIENCE_PREFIXES = {
            "打算", "准备去", "准备", "计划", "想要", "想去", "正要", "即将", "明天", "明日"
    };

    /** 人物档案字段标签（设定原文被当成经历抄进来的形态）。 */
    private static final String[] PERSONA_LABELS = {
            "性格：", "性格:", "背景：", "背景:", "外貌：", "外貌:", "人物设定", "角色设定", "人设："
    };

    /**
     * 取第一行（记忆与编年史都只要一句，多行会把上下文撑爆）。
     *
     * @param text 文本（可空）
     *
     * @return 第一行（无换行时原样）；{@code null} 返回空串
     */
    public static String firstLine(String text) {
        if (text == null) {
            return "";
        }
        int idx = text.indexOf('\n');
        String line = idx < 0 ? text : text.substring(0, idx);
        return line.trim();
    }

    /**
     * Transport marker wrapped around an event write-back (not memory content). Rows written before
     * the instruction layer was English still carry the Chinese marker, so both forms are stripped.
     */
    private static final java.util.regex.Pattern MEMORY_TRANSPORT =
            java.util.regex.Pattern.compile(
                    "^【(?:事件经历|演化事件|世界事件|Experience|Evolution|World event)】");

    /** 运输标题：{@code 对话 · 地点：} / {@code 途中交互（某人）：} / {@code 事件：}，English forms included. */
    private static final java.util.regex.Pattern MEMORY_TRANSPORT_TITLE = java.util.regex.Pattern.compile(
            "^(?:对话\\s*·\\s*[^：:\\n]{1,40}|途中交互(?:（[^）\\n]{1,16}）)?|事件"
                    + "|Conversation\\s*·\\s*[^：:\\n]{1,40}|Encounter(?: \\([^)\\n]{1,16}\\))?|Event)[：:]\\s*");

    /**
     * 记忆正文归一：剥掉事件回写的运输标记与运输标题，只留「这个人记住的那句话/那件事」。
     *
     * <p>实跑里三成记忆正文是 {@code 【事件经历】途中交互（周春妮）：停下与周春妮搭话：…}
     * 这种日志头——它记录的是「事件从哪条通道来」，不是角色记得的内容。存进记忆库后，
     * 注入上下文时读起来像后台日志，检索时又会把「事件经历」四个字当正文匹配。</p>
     *
     * @param text 原始文本（可空）
     *
     * @return 归一后的正文（永不为 {@code null}）
     */
    public static String memoryText(String text) {
        if (text == null) {
            return "";
        }
        String t = text.trim();
        // 运输标记可能被说话人标签包在外层（「沈伯年：途中交互（周春妮）：…」），逐层剥
        for (int i = 0; i < 3; i++) {
            String before = t;
            t = MEMORY_TRANSPORT.matcher(t).replaceFirst("");
            t = SPEAKER_BEFORE_TRANSPORT.matcher(t).replaceFirst("");
            t = MEMORY_TRANSPORT_TITLE.matcher(t).replaceFirst("");
            t = t.trim();
            if (t.equals(before)) {
                break;
            }
        }
        // 标题与正文重复（「密谈：深夜密谈达成了口头约定」）时只留正文，避免记忆里出现两遍同一个词
        java.util.regex.Matcher m = TITLE_BODY.matcher(t);
        if (m.matches() && m.group(2).trim().startsWith(m.group(1).trim())) {
            return m.group(2).trim();
        }
        return t;
    }

    /** Speaker label directly in front of a transport marker ({@code 沈伯年：途中交互（…）：…}). */
    private static final java.util.regex.Pattern SPEAKER_BEFORE_TRANSPORT = java.util.regex.Pattern.compile(
            "^[^：:\\n]{1,12}[：:]\\s*(?=【事件经历】|【Experience】|途中交互|对话\\s*·"
                    + "|Conversation\\s*·|Encounter\\s*\\(|Event[：:])");

    /** {@code 标题：正文} 的两段式（标题不含标点、最多 12 字）。 */
    private static final java.util.regex.Pattern TITLE_BODY =
            java.util.regex.Pattern.compile("^([^：:，。！？\\n]{1,12})[：:]\\s*(.+)$");

    /** 供守卫测试枚举标记词（避免测试与生产两份清单漂移）。 */
    public static String[] engineeringMarkers() {
        return ENGINEERING_MARKERS.clone();
    }
}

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

package com.holzyn.actor.domain.companion.persona;

import com.holzyn.actor.domain.companion.ai.CompanionScenes;
import com.holzyn.actor.domain.companion.bond.CompanionBondService;
import com.holzyn.actor.domain.companion.bond.CompanionBondStages;
import com.holzyn.actor.domain.companion.entity.CompanionMemory;
import com.holzyn.actor.domain.companion.entity.CompanionProfile;
import com.holzyn.actor.domain.companion.life.CompanionPresence;
import com.holzyn.actor.domain.companion.rhythm.CompanionRhythmSettings;

import java.time.LocalDateTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 陪伴对话的提示词装配。
 *
 * <p><b>系统段与「此刻」为什么分开</b>：系统提示词只放不随回合变化的东西（她是谁、怎么说话、规矩），
 * 于是它在整段会话里逐字节稳定，模型侧的前缀缓存能一直命中。时间、心情、今天聊了几句、记得什么，
 * 全都放进每一轮开头的 {@code <此刻>} 段——那里本来就要重新发送，写进系统段只会让缓存每轮失效一次。</p>
 *
 * <p><b>为什么这里不出现"通用助手"的措辞</b>：默认模型带着"你是编程助手"的底色。系统提示词必须
 * 明确写成"发消息的女孩"，并逐条否掉助手腔（不列步骤、不主动给建议、不说"作为一个 AI"）。
 * 漏掉这一条，用户第一句话就会收到一段带编号的答复。</p>
 *
 * <p><b>独白与不回是写给模型的形式，不是后处理</b>：只有告诉它"不想发的话可以写在（独白：）里，
 * 这次不想回就写（不回）"，它才会真的那样做；解析器只是把这两种形式识别出来。</p>
 *
 * <p><b>指令正文在 {@code prompts/companion_chat/user.md}</b>：分节骨架、说话方式与底线措辞属于
 * "会反复改的稿子"，落成资源文件（加载与占位符替换见 {@link CompanionPrompts}）；这里只负责把人设、
 * 称呼、连发上限、用户底线与补充设定填进去。</p>
 */
public final class CompanionPromptBuilder {

    /** 「此刻」里用的时间格式。 */
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT);

    /** 「此刻」里用的日期格式。 */
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("M月d日 EEEE", Locale.CHINA);

    /**
     * 记忆里会过期的相对时间词。
     *
     * <p>「我明天要去看牙」这句原话在四天后仍然写着"明天"——记忆本身没有时间轴，只有听说时间。
     * 光标注"（3 天前）"还不够：模型会把它读成"她的明天"，于是把早就发生完的事当未来的事来安慰。</p>
     */
    private static final Pattern STALE_TIME_WORDS = Pattern.compile(
            "明天|后天|大后天|下周|下星期|下个月|今晚|周末|待会|回头|过两天|明年");

    /**
     * 编译「角色设定卡」（人设分维 + 说话方式 + 底线 + 补充设定；同一角色逐字不变）。
     *
     * <p><b>为什么返回文本而不声明成 system 角色</b>：网关为了让全部场景共享同一段最长前缀，
     * 只保留一条统一 system，把调用方自带的 system 一律改挂到本轮用户消息的末尾——人设因此会掉到
     * 整段对话的最后，被「此刻」和历史台词压在下面。设定卡按首条用户消息下发，它就能紧跟在
     * 统一声明与共享契约之后，成为前缀里第二段稳定内容：既在模型注意力里靠前，也仍然逐字稳定。</p>
     *
     * <p><b>为什么人设要分维写</b>：一整段"她好奇、黏人、嘴硬心软"读起来像简介，模型会照着概括，
     * 回出来的人物就成了简介的复述。按身份／外形／性格／说话方式／日常分条给，每条都短，
     * 模型才会把某一条落到某一句上——"被夸会装作不在意，其实尾巴摇得飞快"这类具体行为是演出来的，
     * 形容词是演不出来的。</p>
     *
     * <p><b>底线为什么单列一节</b>：底线是"不能做什么"，与人设的"她是什么样"混在一起时，
     * 模型倾向于把底线也当成性格描写（于是"她不撒谎"变成一句台词）。单列一节并在措辞上用祈使句，
     * 才会真的约束输出。用户档案里的 {@code boundaries} 逐条接在这一节后面。</p>
     *
     * <p><b>骨架在资源文件里</b>：分节标题、说话方式与底线的措辞见
     * {@code prompts/companion_chat/user.md}，这里只负责填变量——调措辞不用改 Java。</p>
     *
     * @param profile 角色主档（非空）
     *
     * @param settings 节奏参数（决定"最多连发几条"）
     *
     * @return 设定卡文本（非空）
     */
    public String settingCard(CompanionProfile profile, CompanionRhythmSettings settings) {
        String name = profile.getName() == null ? "她" : profile.getName();
        List<String> boundaries = CompanionPersonaText.boundaries(profile.getPersonaJson());
        String extra = profile.getSystemPrompt();

        Map<String, String> vars = new LinkedHashMap<>();
        vars.put("name", name);
        vars.put("call_sign", callSignOf(profile));
        vars.put("persona", personaTextOf(profile));
        vars.put("max_segments", String.valueOf(settings.maxSegments()));
        vars.put("boundaries", boundaries.isEmpty() ? ""
                : String.join("\n", boundaries.stream().map(boundary -> "- " + boundary).toList()));
        // 补充设定的标题与正文分成两个占位符：没有补充设定时两行一起消失，不留空标题与多余空行
        vars.put("extra_heading", extra == null || extra.isBlank() ? ""
                : "# 补充设定（对方写给你的，与上面同等重要）");
        vars.put("extra", extra == null || extra.isBlank() ? "" : extra.trim());
        return CompanionPrompts.user(CompanionScenes.CHAT, vars);
    }

    /**
     * 编译「此刻」段（每轮开头，含时间、作息、心情与今天聊了几句）。
     *
     * @param presence 作息推导结果（非空）
     *
     * @param mood 心情基调 0–100
     *
     * @param moodLabel 基调中文标签
     *
     * @param topDims 仍有余量的瞬态情绪标签（可为空）
     *
     * @param now 她的本地时间（非空）
     *
     * @param todayMessages 今天已经聊过的条数
     *
     * @return 「此刻」段文本
     */
    public String momentBlock(CompanionPresence presence, int mood, String moodLabel, List<String> topDims,
                              ZonedDateTime now, int todayMessages) {
        List<String> lines = new ArrayList<>();
        lines.add("【此刻】" + now.format(DATE) + " " + now.format(CLOCK));
        lines.add("【我】" + presence.text());
        String dims = topDims == null || topDims.isEmpty() ? "" : "，" + String.join("、", topDims);
        lines.add("【心情】" + (moodLabel == null ? "还行" : moodLabel) + "（" + mood + "/100）" + dims);
        lines.add("【今天】" + (todayMessages <= 0 ? "还没聊过" : "已经聊了 " + todayMessages + " 句"));
        return String.join("\n", lines);
    }

    /**
     * 编译「我记得的」段（长期记忆；没有记忆时返回空串，调用方跳过）。
     *
     * @param memories 记忆条目（按重要度倒序，最多 12 条）
     *
     * @return 段落文本；无记忆时为空串
     */
    public String memoryBlock(List<CompanionMemory> memories) {
        return memoryBlock(memories, ZonedDateTime.now());
    }

    /**
     * 编译「我记得的」段，并给每条记忆标上「什么时候听说的」。
     *
     * <p><b>为什么要带相对时间</b>：记忆里存的是原话，原话里的「明天」在三天后早就过期了。
     * 实测她会把「我明天要去看牙」在四天后又说一遍——不是记错，是这条记忆没有时间，
     * 模型只能把它当成刚发生的事。标上「3 天前」，她才有可能补一句「你不是早看完了吗」。</p>
     *
     * @param memories 记忆条目（按重要度倒序）
     *
     * @param now      她的本地时间（非空）
     *
     * @return 段落文本；无记忆时为空串
     */
    public String memoryBlock(List<CompanionMemory> memories, ZonedDateTime now) {
        if (memories == null || memories.isEmpty()) {
            return "";
        }
        List<String> aboutUser = new ArrayList<>();
        List<String> aboutSelf = new ArrayList<>();
        List<String> topics = new ArrayList<>();
        for (CompanionMemory memory : memories) {
            String content = memory.getContent();
            if (content == null || content.isBlank()) {
                continue;
            }
            String line = content.trim() + ageOf(memory, now) + staleTimeHint(memory, now);
            switch (memory.getKind() == null ? CompanionMemory.KIND_TOPIC : memory.getKind()) {
                case CompanionMemory.KIND_ABOUT_USER -> aboutUser.add(line);
                case CompanionMemory.KIND_ABOUT_SELF -> aboutSelf.add(line);
                default -> topics.add(line);
            }
        }
        if (aboutUser.isEmpty() && aboutSelf.isEmpty() && topics.isEmpty()) {
            return "";
        }
        List<String> lines = new ArrayList<>();
        lines.add("【我记得的】（括号里是听他说起的时间）");
        appendGroup(lines, "关于他", aboutUser);
        appendGroup(lines, "关于我自己", aboutSelf);
        appendGroup(lines, "我们聊过", topics);
        return String.join("\n", lines);
    }

    /** 记这条是几天前听说的（今天/昨天/N 天前/月日）；时间不明时不标。 */
    private static String ageOf(CompanionMemory memory, ZonedDateTime now) {
        LocalDateTime createdAt = memory.getCreatedAt();
        if (createdAt == null || now == null) {
            return "";
        }
        long days = java.time.temporal.ChronoUnit.DAYS.between(createdAt.toLocalDate(), now.toLocalDate());
        if (days <= 0) {
            return "（今天）";
        }
        if (days == 1) {
            return "（昨天）";
        }
        if (days < 7) {
            return "（" + days + " 天前）";
        }
        return "（" + createdAt.getMonthValue() + "月" + createdAt.getDayOfMonth() + "日）";
    }

    /**
     * 记忆里的「明天/下周」若已经过去，显式点明。
     *
     * <p>只靠「（N 天前）」不够：模型会把昨天说的「明天」读成今天，然后去安慰一件早就结束的事
     * （实测 D5#6 还在说「明天去看牙，别怕」，而前一天他已经说看完牙了）。这句话把时间词钉在
     * 说话的那一天上，她才有可能问「不是早看完了吗」。</p>
     *
     * @param memory 记忆条目
     *
     * @param now    她的本地时间
     *
     * @return 追加的说明；不需要时为空串
     */
    private static String staleTimeHint(CompanionMemory memory, ZonedDateTime now) {
        if (memory == null || memory.getCreatedAt() == null || now == null) {
            return "";
        }
        String content = memory.getContent();
        if (content == null || !STALE_TIME_WORDS.matcher(content).find()) {
            return "";
        }
        long days = java.time.temporal.ChronoUnit.DAYS.between(
                memory.getCreatedAt().toLocalDate(), now.toLocalDate());
        if (days <= 0) {
            return "";
        }
        if (days == 1) {
            return "（昨天说的，里面的「明天/今晚」就是今天，别当成还没发生）";
        }
        return "（" + days + " 天前说的，里面的「明天/下周」早就过了，别当成还没发生）";
    }

    /**
     * 编译「我们」段（关系阶段 + 最近解锁的里程碑；没有关系数据时返回空串）。
     *
     * <p><b>为什么只给行为不给数值</b>：把「亲密度 47/100」写进提示词，模型下一句就会开始
     * 播报数字或解释关系等级——那是系统面板的语言，不是她的语言。这一行要说的是
     * "你们现在能怎么相处"，数值只留给界面。</p>
     *
     * <p><b>为什么里程碑只在 24 小时内提一次</b>：已经解锁的节点如果每轮都提，她会反复回到
     * 同一个高光时刻，像在背功劳簿；只在刚发生那天顺口带一句，才像人记得。</p>
     *
     * @param bond 关系快照（可空）
     *
     * @return 段落文本；无快照时为空串
     */
    public String bondBlock(CompanionBondService.Snapshot bond) {
        if (bond == null) {
            return "";
        }
        String stage = bond.stage() == null ? CompanionBondStages.ACQUAINTED : bond.stage();
        List<String> lines = new ArrayList<>();
        lines.add("【我们】认识第 " + Math.max(1, bond.daysKnown()) + " 天，现在像「" + stage + "」："
                + CompanionBondStages.behavior(stage));
        if (bond.recentMilestone() != null && !bond.recentMilestone().isBlank()) {
            lines.add("【最近】" + bond.recentMilestone() + "——你记得这件事，可以提一次，但不用反复提。");
        }
        return String.join("\n", lines);
    }

    /**
     * 编译对方这一轮说的话。
     *
     * @param profile 角色主档（用它的称呼）
     *
     * @param now 她的本地时间（非空）
     *
     * @param text 用户输入（已去空白）
     *
     * @return 带标签的一行文本
     */
    public String userLine(CompanionProfile profile, ZonedDateTime now, String text) {
        String callSign = callSignOf(profile);
        return "<" + callSign + " 时间=\"" + now.format(CLOCK) + "\">" + text + "</" + callSign + ">";
    }

    /**
     * 她怎么称呼对方（主档为空时用默认称呼）。
     *
     * @param profile 角色主档（非空）
     *
     * @return 称呼
     */
    public String callSignOf(CompanionProfile profile) {
        String callSign = profile.getCallSign();
        if (callSign != null && !callSign.isBlank()) {
            return callSign.trim();
        }
        return CompanionTemplateCatalog.require(profile.getTemplateKey()).defaultCallSign();
    }

    /**
     * 人设正文：优先用档案 JSON 里的字段拼，解析不了就退回自述段落。
     *
     * @param profile 角色主档（非空）
     *
     * @return 人设段落
     */
    private String personaTextOf(CompanionProfile profile) {
        String raw = profile.getPersonaJson();
        if (raw == null || raw.isBlank()) {
            return CompanionTemplateCatalog.require(profile.getTemplateKey()).intro();
        }
        return CompanionPersonaText.render(raw, CompanionTemplateCatalog.require(profile.getTemplateKey()).intro());
    }

    private static void appendGroup(List<String> lines, String title, List<String> items) {
        if (items.isEmpty()) {
            return;
        }
        lines.add("- " + title + "：" + String.join("；", items));
    }
}

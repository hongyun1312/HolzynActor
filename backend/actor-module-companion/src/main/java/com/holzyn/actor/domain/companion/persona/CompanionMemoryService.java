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

import com.holzyn.actor.domain.companion.entity.CompanionMemory;
import com.holzyn.actor.domain.companion.repository.CompanionMemoryRepository;
import com.holzyn.actor.shared.port.PresenceClockPort;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 陪伴长期记忆的写入口（{@code cmp.companion_memory} 的唯一写服务）。
 *
 * <p><b>为什么先做规则抽取，而不是每轮都调模型</b>：记忆抽取是一次额外的模型往返，成本比对话本身
 * 还高，而"用户说起关于自己的一件事"用几条词就能认出来。规则抽取的召回不全，但它不会编——
 * 编制记忆比漏记更伤人：她会"记得"你没说过的事，然后理直气壮地提起。</p>
 *
 * <p><b>为什么按句存而不是按轮存</b>：一轮对话里可能既有琐事也有"我明天面试"。整轮存下来，
 * 明天被问起时会连带把"今天好热"也复述一遍。按句存，注入时才像"她记得你在意的那件事"。</p>
 *
 * <p><b>为什么去重靠内容全等</b>：同一件事被反复提起是常态，精确去重能挡住"同一句话存十遍"，
 * 又不会把"明天面试"和"明天面试有点紧张"误判成一条——后者带着情绪，本身值得记。
 * 比较时只忽略标点与空白（{@link #comparable}），不改字。</p>
 */
@Service
public class CompanionMemoryService {

    /** 单条记忆的正文上限（与表的列宽一致）。 */
    private static final int MAX_CONTENT = 500;

    /** 注入上下文的记忆条数上限。 */
    private static final int CONTEXT_LIMIT = 12;

    /** 去重时往回看的记忆条数（只比最近这些：更早的内容几乎不会再被重复说起）。 */
    private static final int DEDUPE_SCAN = 80;

    /**
     * 认得出来的"关于他"的事实标记。
     *
     * <p><b>为什么谓词表这么长</b>：这是规则抽取唯一的召回开关，漏一个谓词就等于"他说了、她没记住"。
     * 初版只有「叫/是/在/喜欢/想/要/时间词」，于是「我养了只猫」整句被丢掉——那是用户最常主动
     * 交代的一类事（养了什么、有几个家人、搬去哪、戒了什么）。谓词只收"交代自身状态"的动词，
     * 不收「我吃了/我去了」这类一次性动作：那些属于当天的对话，不属于长期记忆。</p>
     */
    private static final Pattern FACT = Pattern.compile(
            "我(?:叫|是|在|住|喜欢|爱|讨厌|害怕|想|要|明天|后天|下周|下个月|今晚|周末|生日|最近|刚"
                    + "|准备|打算|养|有|搬|换|戒|丢|找|学|买|报|加班|上班|下班|休假|生病|感冒|过敏"
                    + "|老家|小时候|以前|朋友|同事|家里)");

    /** 「他说过什么」里的时间约定（重要度更高）。 */
    private static final Pattern APPOINTMENT = Pattern.compile(
            "明天|后天|下周|下个月|今晚|周末|\\d{1,2}\\s*[点号时]|面试|考试|出差|生日");

    /**
     * 在问她、而不是在说他的句子。
     *
     * <p><b>为什么要单独拦</b>：「你是不是也会孤单」带「我」以外的第二人称，却被抽取成
     * 「他说过的事实」存了下来，第二天她就会拿这句话当他知道的事回敬他。问句不是陈述句，
     * 哪怕里面出现了他的字眼。</p>
     */
    private static final Pattern ABOUT_HER = Pattern.compile(
            "你是不是|你会不会|你有没有|你想不想|你要不要|你喜不喜欢|你愿不愿意|你累不累|你还好吗|你在干嘛|你在干什么");

    /** 句子切分（中英文句读与换行）。 */
    private static final Pattern SENTENCE = Pattern.compile("[。！？!?\\n]+");

    /** 比较用的标点与空白（全半角都要去：同一条记忆两次录入的差别常常只有一个逗号）。 */
    private static final Pattern COMPARABLE_NOISE = Pattern.compile(
            "[\\s\\p{Punct}，。！？、；：“”‘’（）《》〈〉…—·「」『』【】]");

    private final CompanionMemoryRepository memories;
    private final PresenceClockPort clock;

    public CompanionMemoryService(CompanionMemoryRepository memories, PresenceClockPort clock) {
        this.memories = memories;
        this.clock = clock;
    }

    /**
     * 写一条记忆（内容为空或重复时跳过）。
     *
     * @param companionId 角色 ID
     *
     * @param kind 类别（{@link CompanionMemory#KIND_ABOUT_USER} 等）
     *
     * @param content 正文
     *
     * @param importance 重要度 1–5
     *
     * @param source 来源标记
     *
     * @return true=真的写入了一条
     */
    @Transactional
    public boolean remember(long companionId, String kind, String content, int importance, String source) {
        return rememberScoped(companionId, kind, content, importance, source, null);
    }

    /**
     * 写一条带分域标签的记忆（内容为空或重复时跳过）。
     *
     * <p><b>为什么要标签</b>：她的经历按「世界内 / 世界外」分开——在世界里跟着你走过的地方、
     * 遇见的人，回到陪伴空间也该记得，只是那份记忆带着「发生在某个世界」的由来。
     * 记忆只有一份（{@code cmp.companion_memory}），标签只回答「这条是在哪儿发生的」；
     * 分成两张表会让「她记得的所有事」变成一次跨表合并。</p>
     *
     * @param companionId 角色 ID
     *
     * @param kind 类别（{@link CompanionMemory#KIND_ABOUT_USER} 等）
     *
     * @param content 正文
     *
     * @param importance 重要度 1–5
     *
     * @param source 来源标记（{@code chat} / {@code manual} / {@code diary} / {@code world}）
     *
     * @param scope 分域标签（可空=陪伴空间；{@code world:{projectId}}=某个世界内）
     *
     * @return true=真的写入了一条
     */
    @Transactional
    public boolean rememberScoped(long companionId, String kind, String content, int importance,
                                  String source, String scope) {
        String text = normalize(content);
        if (companionId <= 0 || text.isEmpty()) {
            return false;
        }
        if (alreadyKnown(companionId, text)) {
            return false;
        }
        CompanionMemory memory = new CompanionMemory();
        memory.setCompanionId(companionId);
        memory.setKind(kind == null || kind.isBlank() ? CompanionMemory.KIND_TOPIC : kind);
        memory.setContent(text);
        memory.setImportance(Math.max(1, Math.min(5, importance)));
        memory.setSource(source == null || source.isBlank() ? "chat" : source);
        memory.setScope(scope == null || scope.isBlank() ? null : scope.trim());
        // 时间走陪伴域时钟：回放模式下"听说时间"必须跟着整体偏移，否则「（3 天前）」会算错。
        memory.setCreatedAt(LocalDateTime.ofInstant(Instant.ofEpochMilli(clock.nowEpochMilli()),
                ZoneId.systemDefault()));
        memories.save(memory);
        return true;
    }

    /**
     * 从用户这一句话里认出关于他的事实并记住。
     *
     * @param companionId 角色 ID
     *
     * @param userText 用户输入（可空）
     *
     * @return 本次写入的条数
     */
    @Transactional
    public int learnFromUserMessage(long companionId, String userText) {
        if (userText == null || userText.isBlank()) {
            return 0;
        }
        int written = 0;
        for (String sentence : SENTENCE.split(userText)) {
            String line = sentence.trim();
            if (line.length() < 3 || line.length() > 120) {
                continue;
            }
            if (!FACT.matcher(line).find() || ABOUT_HER.matcher(line).find()) {
                continue;
            }
            int importance = APPOINTMENT.matcher(line).find() ? 4 : 3;
            if (remember(companionId, CompanionMemory.KIND_ABOUT_USER, line, importance, "chat")) {
                written++;
            }
            if (written >= 2) {
                // 一条消息里最多记两句：再多就不是"记得"，而是把聊天记录抄进长期记忆
                break;
            }
        }
        return written;
    }

    /**
     * 拼提示词用的近期记忆（按写入时间倒序）。
     *
     * @param companionId 角色 ID
     *
     * @return 记忆列表（非空）
     */
    public List<CompanionMemory> recent(long companionId) {
        return memories.findByCompanionIdOrderByIdDesc(companionId, PageRequest.of(0, CONTEXT_LIMIT));
    }

    /**
     * 某类别的记忆（按写入时间倒序）。
     *
     * @param companionId 角色 ID
     *
     * @param kind 类别
     *
     * @return 记忆列表
     */
    public List<CompanionMemory> byKind(long companionId, String kind) {
        return memories.findByCompanionIdAndKindOrderByIdDesc(companionId, kind);
    }

    /**
     * 记忆条数。
     *
     * @param companionId 角色 ID
     *
     * @return 条数
     */
    public long count(long companionId) {
        return memories.countByCompanionId(companionId);
    }

    private static String normalize(String content) {
        if (content == null) {
            return "";
        }
        String text = content.replaceAll("\\s+", " ").trim();
        return text.length() > MAX_CONTENT ? text.substring(0, MAX_CONTENT) : text;
    }

    /**
     * 这条记忆是不是已经记过了（内容全等或只差标点）。
     *
     * <p><b>为什么要去掉标点再比</b>：同一件事被记住两次的最常见形态，是第二次多了一个逗号或句号
     * （「我明天要去看牙」与「我明天要去看牙。」）。旧口径是内容全等，于是同一条在记忆表里存两份，
     * 注入时一起出现，看起来像她反复确认同一件事。比较只去标点与空白，不改字——「有点紧张」这类
     * 追加信息仍然算新的一条。</p>
     *
     * @param companionId 角色 ID
     *
     * @param text 已规范化的正文
     *
     * @return true=已有等价记忆
     */
    private boolean alreadyKnown(long companionId, String text) {
        if (memories.existsByCompanionIdAndContent(companionId, text)) {
            return true;
        }
        String key = comparable(text);
        if (key.isEmpty()) {
            return false;
        }
        for (CompanionMemory memory : memories.findByCompanionIdOrderByIdDesc(
                companionId, PageRequest.of(0, DEDUPE_SCAN))) {
            if (key.equals(comparable(memory.getContent()))) {
                return true;
            }
        }
        return false;
    }

    private static String comparable(String text) {
        return text == null ? "" : COMPARABLE_NOISE.matcher(text).replaceAll("");
    }
}

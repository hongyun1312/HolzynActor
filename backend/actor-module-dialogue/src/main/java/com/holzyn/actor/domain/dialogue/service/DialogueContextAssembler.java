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

package com.holzyn.actor.domain.dialogue.service;

import com.holzyn.actor.shared.util.NpcRefs;
import com.holzyn.actor.domain.conversation.service.ConversationContextService;
import com.holzyn.actor.domain.dialogue.entity.ActorDialogueMessage;
import com.holzyn.actor.domain.dialogue.entity.ActorDialogueSession;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;
import com.holzyn.actor.domain.dialogue.service.DialogueWorldbookService;

/**
 * 对谈上下文装配器（纯文本组装，零 AI、零 @Transactional）。
 * <p>职责：按《对谈设计方案 V1.0》§8.1 装配单聊上下文——<b>L0 稳定前缀（system）</b>：
 * 角色锚定+行为护栏（复用 {@link com.holzyn.actor.shared.port.AgentContextPort#dialogueGuardRail}）+ 世界观
 * （{@link com.holzyn.actor.shared.port.AgentContextPort#worldBrief}）+ 我的身份与处境
 * （{@link com.holzyn.actor.shared.port.AgentContextPort#characterCard}）
 * + 与{玩家}的关系（{@link DialogueRelationService#relationSegmentOf}）+ 关于{玩家}
 * （{@link DialogueRelationService#playerPersonaSegmentOf}，M3 玩家 persona 段）；<b>L1 动态段（user）</b>：
 * 冻结时刻（会话冻结快照）+ 相关记忆（复用 {@link ConversationContextService#buildContextByRef}
 * = 记忆注入 + RAG 知识带〔来源〕）+ <b>世界书片段（M4：会话级关键词触发，
 * {@link DialogueWorldbookService#worldbookContext}）</b> + 对话历史（<b>M4：超窗摘要
 * 以【对话摘要】前置</b>）+ 本轮任务。</p>
 * <p><b>作者注释（M4，可选）</b>：会话级常驻提示，按位置（depth：0=system 最前 /
 * 1=system 末尾[默认] / 2=user 段首）+ 频率（每 N 条消息）注入。</p>
 * <p><b>稳定前缀在前</b>：L0 恒定（命中 prompt caching），L1 动态在后。</p>
 * <p><b>fail-open</b>：依赖服务未装配/数据缺失→该段整段跳过（对齐 P120 上下文契约的哲学），
 * 全空返回空串，不阻断对话。</p>
 */
@Slf4j
@Service
public class DialogueContextAssembler {

    /** Jackson 3 序列化器（冻结快照解析） */
    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** 历史窗口条数（M1 滚动窗口；M4 升级为超窗自动摘要，与 {@link DialogueSummaryService} 同源） */
    private static final int HISTORY_WINDOW = DialogueSummaryService.HISTORY_WINDOW;

    /**
     * 单条历史消息注入上限（字符，2026-10-13 第 61 轮冒烟抓修·上下文压缩）：
     * 此前历史段整条全文注入（角色回复实测 555~867 字/条 → 24 条窗口轻松 12K+ 字符），
     * 与【对话摘要】前置折叠配合，把单条压到 ~160 字以内，抑制上下文膨胀与生成超时。
     */
    private static final int HISTORY_LINE_MAX_CHARS = 160;

    /** 世界书关键词扫描窗口（最近 N 条消息正文，含本轮发言） */
    private static final int WORLDBOOK_SCAN_WINDOW = 6;

    /**
     * 【刚才的话头】单句摘要上限（字符）。
     * <p>此前这里放的是上一位发言者最多 60 字的原话，模型拿到原话最省事的用法就是照抄——
     * 实测出现 43 字整句换个人再说一遍（连「你给我」都没改，语义直接反转）。压到 20 字以内
     * 只留「大意」，抄不到完整句，再配合生成后的 {@code TextEcho} 剪枝兜底。</p>
     */
    private static final int GIST_MAX_CHARS = 20;

    /** 【刚才的话头】最多列几条（再多会把整段历史重讲一遍，反而助长复述）。 */
    private static final int GIST_LINES = 3;

    /** 统一上下文注入契约（P120，世界观/身份卡/护栏/世界动态行；null=降级） */
    @Lazy
    @Autowired(required = false)
    private com.holzyn.actor.shared.port.AgentContextPort injector;

    /** 玩家-角色关系服务（关系段；null=降级） */
    @Lazy
    @Autowired(required = false)
    private DialogueRelationService relationService;

    /** 对话上下文注入服务（记忆 + RAG 知识复用；null=降级） */
    @Autowired(required = false)
    private ConversationContextService conversationContextService;

    /** 会话级世界书服务（M4 关键词触发；null=降级） */
    @Autowired(required = false)
    private DialogueWorldbookService worldbookService;

    /** 角色名契约（名字走 P01，不再直连 actor_profile 仓储） */
    @Autowired(required = false)
    private CharacterQueryPort characterQueryPort;

    /**
     * 装配单聊上下文。
     *
     * @param projectId  项目 ID
     * @param userId     用户 ID（记忆注入凭据归属）
     * @param session    对谈会话（冻结快照/角色引用）
     * @param userMessage 本轮玩家发言
     * @param history    历史消息（<b>不含本轮发言</b>；seq 正序）
     *
     * @return L0 system + L1 user（双段文本）
     */
    public ComposedContext composeSingle(Long projectId, Long userId, ActorDialogueSession session,
                                         String userMessage, List<ActorDialogueMessage> history) {
        String characterRef = session.getCharacterRef();
        String characterName = characterNameOf(characterRef);
        String playerName = relationService == null ? "你" : relationService.playerNameOf(userId);
        String system = stableSystem(projectId, userId, characterRef, characterName, playerName);
        String user = dynamicUser(projectId, userId, session, characterRef, characterName, playerName,
                userMessage, history);
        // 作者注释（M4）：按位置注入——depth 0=system 最前 / 1=system 末尾（默认）/ 2=user 段首
        return applyAuthorNote(system, user, session, history == null ? 0 : history.size());
    }

    /**
     * 装配群聊单回应者上下文（M5，设计 §8.2）。
     * <p>每回应者独立调用：本人 L0 稳定前缀（角色卡/关系/玩家 persona）+ L1 动态段——
     * 【场景】（地点/在场名单/冻结时刻）+ 相关记忆 + 世界书片段 + 【对家】最近他人发言摘要
     * + 本群聊历史（逐消息标注说话人）+ 本轮任务（对玩家/在场对话）。</p>
     *
     * @param projectId   项目 ID
     * @param userId      用户 ID（记忆注入凭据归属）
     * @param session     群聊会话（场景地点/冻结快照）
     * @param memberRef   回应者角色引用（npc:{id}）
     * @param memberName  回应者角色名（可空=「你」）
     * @param playerName  玩家名
     * @param memberNames 在场成员名单（场景段展示；可空）
     * @param userMessage 本轮玩家发言
     * @param history     历史消息（<b>不含本轮发言</b>；seq 正序）
     *
     * @return L0 system + L1 user（双段文本）
     */
    public ComposedContext composeGroup(Long projectId, Long userId, ActorDialogueSession session,
                                        String memberRef, String memberName, String playerName,
                                        List<String> memberNames, String userMessage,
                                        List<ActorDialogueMessage> history) {
        return composeGroup(projectId, userId, session, memberRef, memberName, playerName, memberNames,
                userMessage, history, null);
    }

    /**
     * 装配群聊单回应者上下文（带「本轮该接谁」提示的增强版）。
     *
     * <p>为什么要传 {@link GroupTurnHint}：群聊里四个角色轮流对玩家说话，会变成四个客服；
     * 真人围着桌子聊天时，有人答玩家、有人接旁边人的话、有人只插一句。提示告诉当前回应者
     * 「这一轮更像是说给谁听的」「你可以多说两句还是应一声」，把节拍器打散。</p>
     *
     * @param hint 本轮提示（可空=与旧行为一致）
     *
     * @return L0 system + L1 user（双段文本）
     */
    public ComposedContext composeGroup(Long projectId, Long userId, ActorDialogueSession session,
                                        String memberRef, String memberName, String playerName,
                                        List<String> memberNames, String userMessage,
                                        List<ActorDialogueMessage> history, GroupTurnHint hint) {
        String system = stableSystem(projectId, userId, memberRef, memberName, playerName);
        String user = groupDynamicUser(projectId, userId, session, memberRef, memberName, playerName,
                memberNames, userMessage, history, hint);
        return applyAuthorNote(system, user, session, history == null ? 0 : history.size());
    }

    /**
     * 群聊单轮提示（D15：去节拍器）。
     *
     * @param addressed 玩家这轮是否点了当前回应者的名字（点名必须接）
     *
     * @param focusName 这一轮更适合接谁的话（玩家名或另一位在场角色名；可空）
     *
     * @param longForm  这一轮是否可以让当前回应者多说两句（每轮至多一人，制造长短错落）
     */
    public record GroupTurnHint(boolean addressed, String focusName, boolean longForm) {
    }

    /**
     * 作者注释合并（M4 复用）：按位置注入——depth 0=system 最前 / 1=system 末尾（默认）/ 2=user 段首。
     */
    private ComposedContext applyAuthorNote(String system, String user, ActorDialogueSession session,
                                            int historySize) {
        String note = authorNoteSegment(session, historySize);
        if (note.isBlank()) {
            return new ComposedContext(system, user);
        }
        int depth = session.getAuthorNoteDepth() == null ? 1 : session.getAuthorNoteDepth();
        if (depth == 2) {
            user = user.isBlank() ? note : note + "\n\n" + user;
        } else if (depth <= 0) {
            system = system.isBlank() ? note : note + "\n\n" + system;
        } else {
            system = system.isBlank() ? note : system + "\n\n" + note;
        }
        return new ComposedContext(system, user);
    }

    /**
     * L0 稳定前缀（system）：角色锚定 + 护栏 + 世界观 + 身份处境 + 与玩家关系 + 关于玩家。
     * <p>重载便捷入口：未传 userId 时按本地单用户 1 装配（开场白等场景复用）。</p>
     *
     * @param projectId    项目 ID
     * @param characterRef 对谈角色（可空）
     * @param characterName 角色名（可空=「你」）
     * @param playerName   玩家名
     *
     * @return system 文本（全空返回空串）
     */
    public String stableSystem(Long projectId, String characterRef, String characterName, String playerName) {
        return stableSystem(projectId, 1L, characterRef, characterName, playerName);
    }

    /**
     * L0 稳定前缀（system）：角色锚定 + 护栏 + 世界观 + 身份处境 + 与玩家关系 + 关于玩家。
     *
     * @param projectId    项目 ID
     * @param userId       用户 ID（玩家 persona 段归属）
     * @param characterRef 对谈角色（可空）
     * @param characterName 角色名（可空=「你」）
     * @param playerName   玩家名
     *
     * @return system 文本（全空返回空串）
     */
    public String stableSystem(Long projectId, Long userId, String characterRef, String characterName,
                               String playerName) {
        List<String> segs = new ArrayList<>();
        String anchor = roleAnchor(characterName);
        if (!anchor.isBlank()) {
            segs.add(anchor);
        }
        if (injector != null) {
            String world = blank(injector.worldBrief(projectId));
            if (!world.isBlank()) {
                segs.add("【世界观】\n" + world);
            }
            if (characterRef != null && !characterRef.isBlank()) {
                String card = blank(injector.characterCard(projectId, characterRef));
                if (!card.isBlank()) {
                    segs.add("【我的身份与处境】\n" + card);
                }
            }
        }
        if (relationService != null) {
            if (characterRef != null && !characterRef.isBlank()) {
                String relation = blank(relationService.relationSegmentOf(projectId, characterRef, playerName));
                if (!relation.isBlank()) {
                    segs.add(relation);
                }
            }
            // 关于{玩家}（M3 玩家 persona 段：身份/背景/性格/说话风格/目标/能力）
            String about = blank(relationService.playerPersonaSegmentOf(userId, playerName));
            if (!about.isBlank()) {
                segs.add(about);
            }
        }
        return segs.isEmpty() ? "" : String.join("\n\n", segs).trim();
    }

    /**
     * L1 动态段（user）：冻结时刻 + 相关记忆 + 世界书片段 + 对话历史 + 本轮任务。
     */
    public String dynamicUser(Long projectId, Long userId, ActorDialogueSession session, String characterRef,
                              String characterName, String playerName, String userMessage,
                              List<ActorDialogueMessage> history) {
        List<String> segs = new ArrayList<>();
        String frozen = frozenContext(session);
        if (!frozen.isBlank()) {
            segs.add(frozen);
        }
        String memory = memoryContext(projectId, userId, characterRef, userMessage, history);
        if (!memory.isBlank()) {
            segs.add(memory);
        }
        String worldbook = worldbookContext(session, history, userMessage);
        if (!worldbook.isBlank()) {
            segs.add(worldbook);
        }
        String hist = historyText(session, history, playerName, characterName);
        if (!hist.isBlank()) {
            segs.add("【对话历史】\n" + hist);
        }
        String who = characterName == null || characterName.isBlank() ? "你" : characterName;
        String you = playerName == null || playerName.isBlank() ? "你" : playerName;
        // V1.2 修 P0-2（信念面）：反事实前提"当轮记住、下一轮就丢"，因为前提只躺在对话历史里，
        // 而角色卡写着旧事实，模型两头冲突时选卡片。这里把对方最近说过的三句话单独再列一遍，
        // 明确要求"这些是你已经知道的事、不许忘"——不新增表、不改 schema，纯投影。
        String recent = recentUserUtterances(history, 3);
        if (!recent.isBlank()) {
            segs.add("【" + you + "此前告诉过你的事（你已经知道，不许忘）】\n" + recent);
        }
        String now = timeSegment(session);
        if (!now.isBlank()) {
            segs.add(now);
        }
        // V1.3 修 D17（活人感）：原任务段只有「像真人一样自然回应」一句空话，实测输出变成
        // 每轮 200+ 字、以动作开头、还写玩家的第三人称动作（「抬眼看他」）。改成可执行的五条：
        // 接具体细节 / 限长 / 第一人称只写自己 / 带自己的口气 / 不复述。
        segs.add("【本轮】" + you + "对你说：" + (userMessage == null ? "" : userMessage.trim()) + "\n"
                + "像真人接话那样回他，只写你自己（" + who + "）的反应：\n"
                + "1. 先接住他这句话里最具体的那一点（人、事、数目、时辰、情绪），再往下说；"
                + "他刚说的事不许装没听见，也不许把他刚说的原话复述一遍。\n"
                + "2. 一般一到三句、二三十个字就够；只有说到你真正在意的事（亲人、饭碗、旧账、生死）才多说几句。"
                + "不要每轮都长篇大论，也不要每轮都以动作开头。\n"
                + "3. 用第一人称说自己的话、做自己的动作；不要写" + you + "的动作、表情或心理，"
                + "也不要用「他/她」来指" + you + "——你是对着他说话，不是写小说。\n"
                + "4. 说话带你自己的口气：按角色卡里的说话风格和口头禅来，可以用语气词、半截话、反问；"
                + "不要每句都完整、都客气。\n"
                + "5. 不要输出任何 JSON 外壳、不要标注角色名、不要替" + you + "说话。\n"
                // D32（本轮实测）：角色会把自己「刚才在做什么」的记录当成对方的话回读——
                // 孙二娘开场就答「咳了两声，翻身接着睡？哪有这时候还问话的……」。补一条明示。
                + "6. 上下文里【你的处境】【刚才】【记忆】写的是你自己做过的事、你自己的状态，"
                + "那是你的，不是" + you + "说的话；不要拿它当问句来回答，也不要原样念出来。");
        return String.join("\n\n", segs).trim();
    }

    /**
     * AI 开场白输入（L1 动态段 · 无记忆）：冻结时刻 + 场景 + 任务（对齐设计 §6.7：
     * 输入=角色卡[稳定 system] + 冻结状态 + 对玩家态度[关系段在 system] + 场景）。
     */
    public String greetingPrompt(Long projectId, ActorDialogueSession session, String characterName,
                                 String playerName) {
        List<String> segs = new ArrayList<>();
        String frozen = frozenContext(session);
        if (!frozen.isBlank()) {
            segs.add(frozen);
        }
        String who = characterName == null || characterName.isBlank() ? "你" : characterName;
        String you = playerName == null || playerName.isBlank() ? "你" : playerName;
        segs.add("【场景】" + you + "来到了你身边，想与你聊聊天。"
                + "\n请以" + who + "的口吻说一句开场白（第一人称，不超过 80 字，自然亲切，像真人见面打招呼），"
                + "不要输出任何 JSON 外壳、不要标注角色名。");
        return String.join("\n\n", segs).trim();
    }

    /**
     * 群聊 L1 动态段（M5，设计 §8.2）：场景段（地点/在场/冻结时刻）+ 相关记忆 + 世界书片段
     * + 【对家】最近他人发言 + 本群聊历史（逐消息标注说话人）+ 本轮任务。
     */
    private String groupDynamicUser(Long projectId, Long userId, ActorDialogueSession session,
                                    String memberRef, String memberName, String playerName,
                                    List<String> memberNames, String userMessage,
                                    List<ActorDialogueMessage> history, GroupTurnHint hint) {
        List<String> segs = new ArrayList<>();
        String scene = sceneContext(session, memberNames);
        if (!scene.isBlank()) {
            segs.add(scene);
        }
        String now = timeSegment(session);
        if (!now.isBlank()) {
            segs.add(now);
        }
        String memory = memoryContext(projectId, userId, memberRef, userMessage, history);
        if (!memory.isBlank()) {
            segs.add(memory);
        }
        String worldbook = worldbookContext(session, history, userMessage);
        if (!worldbook.isBlank()) {
            segs.add(worldbook);
        }
        String gist = topicGistSegment(history, memberRef);
        if (!gist.isBlank()) {
            segs.add(gist);
        }
        String hist = groupHistoryText(session, history, playerName);
        if (!hist.isBlank()) {
            segs.add("【对话历史】\n" + hist);
        }
        String who = memberName == null || memberName.isBlank() ? "你" : memberName;
        String you = playerName == null || playerName.isBlank() ? "你" : playerName;
        segs.add(groupTurnTask(who, you, userMessage, hint));
        return String.join("\n\n", segs).trim();
    }

    /**
     * 群聊本轮任务段（V1.3 修 D13/D15/D16）：把「回应玩家」拆成「在人堆里插一句话」。
     *
     * <p>三条硬约束分别对应三个实测缺陷：</p>
     * <ul>
     *   <li>不复述（D13）——此前只给「可以接别人的话」，没说不许照抄，实测 32 对 ≥12 字搬运；</li>
     *   <li>有立场、可沉默、可短（D15）——四个角色同句式「你这话说得敞亮」，因为都在完成
     *       「礼貌回应玩家」这一件事；</li>
     *   <li>动作只用自己手边的（D16）——此前有人被套上别人的招牌手势。</li>
     * </ul>
     */
    private String groupTurnTask(String who, String you, String userMessage, GroupTurnHint hint) {
        StringBuilder sb = new StringBuilder("【本轮】").append(you).append("对大家说：")
                .append(userMessage == null ? "" : userMessage.trim()).append("\n");
        if (hint != null && hint.addressed()) {
            sb.append("他点的是你的名字，先接他的话。\n");
        }
        if (hint != null && hint.focusName() != null && !hint.focusName().isBlank()
                && !hint.focusName().equals(you)) {
            sb.append("这一句更像是说给").append(hint.focusName()).append("听的；你要是接")
                    .append(hint.focusName()).append("的话，就着他的意思表态、追问或反驳，")
                    .append("不必再把").append(you).append("的话答一遍。\n");
        }
        sb.append("像真人在人堆里插话那样回：\n")
                .append("· 一般一两句、十五到五十个字；轮到你说话不必长篇，也可以只应一声（「嗯」「可不是」「真的？」）。\n");
        if (hint != null && hint.longForm()) {
            sb.append("· 这一回你可以多说两句，把你自己知道的那点实情说清楚（人、数目、去处、时辰）。\n");
        }
        sb.append("· 说你自己关心的那一点：可以不同意、可以打岔、可以只讲自己知道的，")
                .append("不要每次都「你说得对」「这话在理」。\n")
                .append("· 不要复述或转述别人刚说的话（换个说法讲同一件事也不行），也不要重复你自己说过的句子。\n")
                .append("· 动作可有可无，别每句都加（…）旁白；动作只能用你自己手边的东西，不要写别人的动作。\n")
                .append("· 只写你自己的话，不要替其他角色或").append(you)
                .append("说话，不要输出任何 JSON 外壳、不要标注角色名。");
        return sb.toString();
    }

    /** 场景段（群聊）：地点 + 在场名单 + 冻结时刻（世界动态行）。 */
    private String sceneContext(ActorDialogueSession session, List<String> memberNames) {
        if (session == null) {
            return "";
        }
        List<String> parts = new ArrayList<>();
        String location = session.getLocationName();
        if (location != null && !location.isBlank()) {
            parts.add("你们在" + location);
        }
        if (memberNames != null && !memberNames.isEmpty()) {
            parts.add("在场的有：" + String.join("、", memberNames));
        }
        String dynamics = snapshotField(session.getFrozenSnapshotJson(), "world_dynamics");
        if (!dynamics.isBlank()) {
            parts.add(dynamics);
        }
        return parts.isEmpty() ? "" : "【场景】" + String.join("，", parts);
    }

    /**
     * 【刚才的话头】段（群聊，V1.3 修 D13）：只给其他发言人最近三句的「大意」，不给原话。
     *
     * <p>原实现把上一位发言者最多 60 字的原话整段贴进来（段头还写着「最近你听到」），
     * 模型最省力的做法就是照抄——实测 43 字整句换个人再说一遍。压到 {@value #GIST_MAX_CHARS}
     * 字以内、只留第一个分句，抄不出完整句；段头也改成「知道意思就行，不要照搬原句」。</p>
     */
    private String topicGistSegment(List<ActorDialogueMessage> history, String memberRef) {
        if (history == null || history.isEmpty()) {
            return "";
        }
        List<String> lines = new ArrayList<>();
        for (int i = history.size() - 1; i >= 0 && lines.size() < GIST_LINES; i--) {
            ActorDialogueMessage m = history.get(i);
            if (m == null || m.getContent() == null || m.getContent().isBlank()) {
                continue;
            }
            if (!("group".equals(m.getRole()) || "assistant".equals(m.getRole()))) {
                continue;
            }
            if (memberRef != null && memberRef.equals(m.getCharacterRef())) {
                continue; // 本人发言不算「别人刚说的」
            }
            String name = m.getCharacterRef() == null ? "角色" : characterNameOf(m.getCharacterRef());
            lines.add("· " + (name == null || name.isBlank() ? "角色" : name) + "：" + gistOf(m.getContent()));
        }
        if (lines.isEmpty()) {
            return "";
        }
        java.util.Collections.reverse(lines);
        return "【刚才的话头】（你知道他们是什么意思就行，不要照搬原句）\n" + String.join("\n", lines);
    }

    /**
     * 单句大意：跳过段首碎句后取够一个分句，并截到 {@value #GIST_MAX_CHARS} 字（去掉动作括号）。
     */
    private static String gistOf(String text) {
        return com.holzyn.actor.shared.util.TextGist.of(text, GIST_MAX_CHARS);
    }

    /**
     * 【此刻】段（V1.3 修 D19）：把冻结时刻换算成「几点 + 十二时辰 + 夜里/清晨」，并明确禁止说错时辰。
     *
     * <p>实测缺陷：冻结在 23:57，角色却在群里说「午间」「申时」——因为上下文里只有一个
     * 带时刻的世界历字符串，模型没有「这个点该是什么光景」的常识锚点，随口就编。</p>
     */
    private String timeSegment(ActorDialogueSession session) {
        Long gs = session == null ? null : session.getFrozenGameSecond();
        if (gs == null || gs <= 0) {
            return "";
        }
        String clock = com.holzyn.actor.shared.util.TimeOfDay.clockOf(gs);
        String shichen = com.holzyn.actor.shared.util.TimeOfDay.shichenOf(gs);
        String daypart = com.holzyn.actor.shared.util.TimeOfDay.daypartOf(gs);
        if (clock.isBlank() || shichen.isBlank()) {
            return "";
        }
        String mood = switch (daypart) {
            case "深夜" -> "深夜，多数人已经歇下";
            case "清晨" -> "清晨，刚起";
            case "上午" -> "上午，正忙";
            case "正午" -> "正午，该吃饭了";
            case "下午" -> "下午";
            case "傍晚" -> "傍晚，天色将暗";
            default -> "夜里";
        };
        return "【此刻】" + clock + "，" + shichen + "，" + mood
                + "。说话要合这个时辰：不要提「晌午」「日头正毒」「刚吃过午饭」这类与现在不符的话。";
    }

    /** 群聊历史段（逐消息标注说话人；M5）。 */
    private String groupHistoryText(ActorDialogueSession session, List<ActorDialogueMessage> history,
                                    String playerName) {
        if (history == null || history.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        String summary = session == null || session.getSummary() == null ? "" : session.getSummary().trim();
        if (!summary.isBlank()) {
            sb.append("【对话摘要】").append(summary);
        }
        int from = Math.max(0, history.size() - HISTORY_WINDOW);
        for (int i = from; i < history.size(); i++) {
            ActorDialogueMessage m = history.get(i);
            if (m == null || m.getContent() == null || m.getContent().isBlank()) {
                continue;
            }
            String speaker;
            if ("user".equals(m.getRole())) {
                speaker = playerName == null || playerName.isBlank() ? "玩家" : playerName;
            } else if ("group".equals(m.getRole()) || "assistant".equals(m.getRole())) {
                String n = m.getCharacterRef() == null ? null : characterNameOf(m.getCharacterRef());
                speaker = n == null || n.isBlank() ? "角色" : n;
            } else {
                speaker = "系统";
            }
            if (sb.length() > 0) {
                sb.append("\n");
            }
            sb.append(speaker).append("：").append(clipHistory(m.getContent().trim()));
        }
        return sb.toString();
    }

    /**
     * 群聊开场白输入（M5，设计 §6.7 群聊开场：场景段 + 首个角色开口）。
     *
     * @param session     群聊会话（场景地点/冻结快照）
     * @param memberName  回应者角色名
     * @param playerName  玩家名
     * @param memberNames 在场成员名单（场景段展示；可空）
     *
     * @return L1 开场输入文本
     */
    public String groupGreetingPrompt(ActorDialogueSession session, String memberName, String playerName,
                                      List<String> memberNames) {
        List<String> segs = new ArrayList<>();
        String scene = sceneContext(session, memberNames);
        if (!scene.isBlank()) {
            segs.add(scene);
        }
        String who = memberName == null || memberName.isBlank() ? "你" : memberName;
        String you = playerName == null || playerName.isBlank() ? "你" : playerName;
        segs.add("【场景】" + you + "来到了大家面前，想与在场的人打个照面聊聊天。"
                + "\n请以" + who + "的口吻说一句开场白（第一人称，不超过 80 字，自然亲切，像真人见面打招呼），"
                + "不要输出任何 JSON 外壳、不要标注角色名。");
        return String.join("\n\n", segs).trim();
    }

    // ==================== 段构建 ====================

    /** 角色锚定 + 行为护栏（复用注入器护栏，稳定前缀）。 */
    private String roleAnchor(String characterName) {
        String who = characterName == null || characterName.isBlank() ? "你" : characterName;
        String guard = injector == null ? "" : injector.dialogueGuardRail(characterName);
        String head = "你是" + who + "，绝不能跳出角色。";
        return guard == null || guard.isBlank() ? head : head + "\n" + guard;
    }

    /** 冻结时刻段（游戏时间/季节/天气 + 位置/情绪；快照缺失回退实时读）。 */
    private String frozenContext(ActorDialogueSession session) {
        if (session == null) {
            return "";
        }
        List<String> parts = new ArrayList<>();
        String dynamics = snapshotField(session.getFrozenSnapshotJson(), "world_dynamics");
        if (!dynamics.isBlank()) {
            parts.add(dynamics);
        }
        String location = snapshotField(session.getFrozenSnapshotJson(), "character_location");
        if (!location.isBlank()) {
            parts.add("你在" + location);
        }
        String mood = snapshotField(session.getFrozenSnapshotJson(), "character_mood");
        if (!mood.isBlank() && !"calm".equalsIgnoreCase(mood)) {
            parts.add("心情" + mood);
        }
        if (parts.isEmpty() && injector != null && session.getProjectId() != null) {
            // 快照缺失 → 回退实时读（世界已冻结，实时=冻结）
            try {
                String line = injector.worldDynamicsLine(session.getProjectId());
                if (line != null && !line.isBlank()) {
                    parts.add(line);
                }
            } catch (Exception e) {
                log.debug("[对谈装配] 冻结时刻回退实时读失败（跳过）: {}", e.getMessage());
            }
        }
        return parts.isEmpty() ? "" : "【冻结时刻】" + String.join("，", parts);
    }

    /** 相关记忆段（复用对话上下文注入：记忆注入 + RAG 知识带〔来源〕）。 */
    private String memoryContext(Long projectId, Long userId, String characterRef, String userMessage,
                                 List<ActorDialogueMessage> history) {
        if (conversationContextService == null || characterRef == null || characterRef.isBlank()) {
            return "";
        }
        try {
            List<String> excludeTexts = historyTextLines(history);
            return blank(conversationContextService.buildContextByRef(userId, projectId, characterRef,
                    userMessage == null ? "" : userMessage, excludeTexts));
        } catch (Exception e) {
            log.debug("[对谈装配] 相关记忆检索失败（跳过，零阻断）: {}", e.getMessage());
            return "";
        }
    }

    /**
     * 世界书片段段（M4：会话级关键词触发世界书）。
     * <p>扫描最近 {@link #WORLDBOOK_SCAN_WINDOW} 条历史 + 本轮发言的正文，
     * 命中条目以【世界书片段】注入（标注触发关键词〔来源〕）。</p>
     */
    private String worldbookContext(ActorDialogueSession session, List<ActorDialogueMessage> history,
                                    String userMessage) {
        if (worldbookService == null || session == null || session.getId() == null) {
            return "";
        }
        try {
            List<String> recent = new ArrayList<>();
            if (history != null) {
                int from = Math.max(0, history.size() - WORLDBOOK_SCAN_WINDOW);
                for (int i = from; i < history.size(); i++) {
                    ActorDialogueMessage m = history.get(i);
                    if (m != null && m.getContent() != null && !m.getContent().isBlank()) {
                        recent.add(m.getContent().trim());
                    }
                }
            }
            if (userMessage != null && !userMessage.isBlank()) {
                recent.add(userMessage.trim());
            }
            return worldbookService.worldbookContext(session.getId(), recent, null);
        } catch (Exception e) {
            log.debug("[对谈装配] 世界书检索失败（跳过，零阻断）: {}", e.getMessage());
            return "";
        }
    }

    /**
     * 作者注释段文本（M4，可选）：会话级常驻提示，按「位置（深度）+ 频率（每 N 条）」注入。
     * <p>频率门控：{@code authorNoteFrequency} 每 N 条消息注入一次（null/&lt;=0 = 恒注入）。</p>
     *
     * @param session     会话（含作者注释配置）
     * @param historySize 当前消息条数（频率门控依据）
     *
     * @return 作者注释段（未启用/频率未命中返回空串）
     */
    public String authorNoteSegment(ActorDialogueSession session, int historySize) {
        if (session == null || session.getAuthorNote() == null || session.getAuthorNote().isBlank()) {
            return "";
        }
        Integer freq = session.getAuthorNoteFrequency();
        if (freq != null && freq > 0 && historySize % freq != 0) {
            return "";
        }
        return "【作者注释】" + session.getAuthorNote().trim();
    }

    /**
     * 便捷入口（开场白等非 compose 场景复用）：按位置把作者注释并入 system。
     * depth 2（user 段首）不入 system——由调用方自行并入 user；其余按 0=最前 / 1=末尾。
     *
     * @param system     既有 system 文本
     * @param session    会话（含作者注释配置）
     * @param historySize 当前消息条数
     *
     * @return 并入后的 system 文本
     */
    public String withSystemAuthorNote(String system, ActorDialogueSession session, int historySize) {
        String note = authorNoteSegment(session, historySize);
        if (note.isBlank()) {
            return system;
        }
        int depth = session.getAuthorNoteDepth() == null ? 1 : session.getAuthorNoteDepth();
        if (depth == 2) {
            return system;
        }
        if (depth <= 0) {
            return system == null || system.isBlank() ? note : note + "\n\n" + system;
        }
        return system == null || system.isBlank() ? note : system + "\n\n" + note;
    }

    /** 历史消息行截断（第 61 轮冒烟抓修·上下文压缩）：超长单条裁剪到 {@link #HISTORY_LINE_MAX_CHARS} 并标注省略。 */
    private static String clipHistory(String text) {
        if (text == null) {
            return "";
        }
        if (text.length() <= HISTORY_LINE_MAX_CHARS) {
            return text;
        }
        return text.substring(0, HISTORY_LINE_MAX_CHARS) + "…（前文过长已略）";
    }

    /** 对话历史段（对谈专用前缀；M4：超窗摘要以【对话摘要】前置；末尾本轮发言已由调用方剔除）。 */
    private String historyText(ActorDialogueSession session, List<ActorDialogueMessage> history,
                               String playerName, String characterName) {
        if (history == null || history.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        String summary = session == null || session.getSummary() == null ? "" : session.getSummary().trim();
        if (!summary.isBlank()) {
            sb.append("【对话摘要】").append(summary);
        }
        int from = Math.max(0, history.size() - HISTORY_WINDOW);
        for (int i = from; i < history.size(); i++) {
            ActorDialogueMessage m = history.get(i);
            if (m == null || m.getContent() == null || m.getContent().isBlank()) {
                continue;
            }
            String speaker;
            if ("user".equals(m.getRole())) {
                speaker = playerName == null || playerName.isBlank() ? "玩家" : playerName;
            } else if ("assistant".equals(m.getRole()) || "group".equals(m.getRole())) {
                speaker = characterName == null || characterName.isBlank() ? "角色" : characterName;
            } else {
                speaker = "系统";
            }
            if (sb.length() > 0) {
                sb.append("\n");
            }
            sb.append(speaker).append("：").append(clipHistory(m.getContent().trim()));
        }
        return sb.toString();
    }

    /**
     * 取对方（玩家）最近 {@code n} 句原话，用于「你已经知道、不许忘」段（V1.2 修 P0-2 信念面）。
     * <p>只取 user 角色、跳过空串，按时间正序用「·」串起来；不足一句返回空串（fail-open）。
     * 不做任何语义判断——就是在历史之外再投影一遍，保证反事实前提不会因为窗口/摘要而消失。</p>
     */
    private String recentUserUtterances(List<ActorDialogueMessage> history, int n) {
        if (history == null || history.isEmpty() || n <= 0) {
            return "";
        }
        // 两遍扫：先挑「陈述句」（对方告诉你的事），不够再用最近的问句兜底。
        // 依据是实测：注入的反事实前提在第 3 个追问时已经退到窗口第 4–6 位，
        // 只取「最近三句」会把它挤掉；而问句只问不告诉，本来就不承载事实。
        List<String> statements = new ArrayList<>();
        for (int i = history.size() - 1; i >= 0 && statements.size() < n; i--) {
            String text = userTextOf(history.get(i));
            if (text == null) {
                continue;
            }
            if (isStatement(text)) {
                statements.add(clipHistory(text));
            }
        }
        if (!statements.isEmpty()) {
            java.util.Collections.reverse(statements);
            return "· " + String.join("\n· ", statements);
        }
        List<String> picked = new ArrayList<>();
        for (int i = history.size() - 1; i >= 0 && picked.size() < 2; i--) {
            String text = userTextOf(history.get(i));
            if (text != null) {
                picked.add(clipHistory(text));
            }
        }
        if (picked.isEmpty()) {
            return "";
        }
        java.util.Collections.reverse(picked);
        return "· " + String.join("\n· ", picked);
    }

    /** user 角色的非空正文；其它角色/空串返回 null。 */
    private String userTextOf(ActorDialogueMessage m) {
        if (m == null || !"user".equals(m.getRole()) || m.getContent() == null
                || m.getContent().isBlank()) {
            return null;
        }
        return m.getContent().trim();
    }

    /** 粗判陈述句：不以问号结尾、且够长（问句只问不告诉，不承载事实）。 */
    private boolean isStatement(String text) {
        if (text == null || text.length() < 12) {
            return false;
        }
        String t = text.trim();
        return !(t.endsWith("？") || t.endsWith("?")) && !t.endsWith("吗") && !t.endsWith("呢");
    }

    /** 历史文本行（记忆注入去重用：剔除与历史窗口重叠的记忆）。 */    private List<String> historyTextLines(List<ActorDialogueMessage> history) {
        List<String> out = new ArrayList<>();
        if (history == null) {
            return out;
        }
        int from = Math.max(0, history.size() - HISTORY_WINDOW);
        for (int i = from; i < history.size(); i++) {
            ActorDialogueMessage m = history.get(i);
            if (m != null && m.getContent() != null && !m.getContent().isBlank()) {
                out.add(m.getContent().trim());
            }
        }
        return out;
    }

    /** 冻结快照 JSON 字段（解析失败/缺失返回空串）。 */
    private static String snapshotField(String frozenSnapshotJson, String field) {
        if (frozenSnapshotJson == null || frozenSnapshotJson.isBlank()) {
            return "";
        }
        try {
            JsonNode n = MAPPER.readTree(frozenSnapshotJson);
            JsonNode v = n.path(field);
            return v.isMissingNode() || v.isNull() ? "" : v.asText().trim();
        } catch (Exception e) {
            return "";
        }
    }

    /** 角色名（解析失败返回 null）。 */
    private String characterNameOf(String characterRef) {
        if (characterQueryPort == null || characterRef == null) {
            return null;
        }
        Long id = NpcRefs.idOf(characterRef);
        if (id == null) {
            return null;
        }
        try {
            return characterQueryPort.nameOf(id);
        } catch (Exception e) {
            return null;
        }
    }

    /** null → 空串（fail-open：外部服务异常返回 null 时不 NPE）。 */
    private static String blank(String s) {
        return s == null ? "" : s;
    }

    /**
     * 装配结果（L0 system + L1 user 双段）。
     *
     * @param system L0 稳定前缀
     * @param user   L1 动态段（含本轮任务）
     */
    public record ComposedContext(String system, String user) {
    }
}

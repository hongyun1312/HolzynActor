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
import com.holzyn.actor.shared.util.PromptSections;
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
 * 角色锚定+行为护栏（复用 {@link com.holzyn.actor.shared.port.agent.AgentContextPort#dialogueGuardRail}）+ 世界观
 * （{@link com.holzyn.actor.shared.port.agent.AgentContextPort#worldBrief}）+ 我的身份与处境
 * （{@link com.holzyn.actor.shared.port.agent.AgentContextPort#characterCard}）
 * + 与{玩家}的关系（{@link DialogueRelationService#relationSegmentOf}）+ 关于{玩家}
 * （{@link DialogueRelationService#playerPersonaSegmentOf}， 玩家 persona 段）；<b>L1 动态段（user）</b>：
 * 冻结时刻（会话冻结快照）+ 相关记忆（复用 {@link ConversationContextService#buildContextByRef}
 * = 记忆注入 + RAG 知识带〔来源〕）+ <b>世界书片段（会话级关键词触发，
 * {@link DialogueWorldbookService#worldbookContext}）</b> + 对话历史（<b>：超窗摘要
 * 以【对话摘要】前置</b>）+ 本轮任务。</p>
 * <p><b>作者注释（可选）</b>：会话级常驻提示，按位置（depth：0=system 最前 /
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

    /** 历史窗口条数（滚动窗口； 升级为超窗自动摘要，与 {@link DialogueSummaryService} 同源） */
    private static final int HISTORY_WINDOW = DialogueSummaryService.HISTORY_WINDOW;

    /**
 * 单条历史消息注入上限（字符， 第 61 轮冒烟抓修·上下文压缩）：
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

    /**
 * 统一上下文注入契约（P120，世界观/身份卡/护栏/世界动态行）。
     */
    @Lazy
    @Autowired
    private com.holzyn.actor.shared.port.agent.AgentContextPort injector;

    /** 玩家-角色关系服务（关系段；null=降级） */
    @Lazy
    @Autowired(required = false)
    private DialogueRelationService relationService;

    /** 对话上下文注入服务（记忆 + RAG 知识复用；null=降级） */
    @Autowired(required = false)
    private ConversationContextService conversationContextService;

    /** 会话级世界书服务（关键词触发；null=降级） */
    @Autowired(required = false)
    private DialogueWorldbookService worldbookService;

    /** 角色名契约（名字走 P01，不再直连 actor_profile 仓储） */
    @Autowired
    private CharacterQueryPort characterQueryPort;

    /** World output language, deciding the bracket examples in the format block; null keeps Chinese. */
    private com.holzyn.actor.shared.port.world.WorldSettingPort worldSettingPort;

    /** Required setter: the port is always wired, and a constructor change would break every construction point. */
    @org.springframework.beans.factory.annotation.Autowired
    public void setWorldSettingPort(com.holzyn.actor.shared.port.world.WorldSettingPort port) {
        this.worldSettingPort = port;
    }

    /** World output language of a project, Chinese when the setting cannot be read. */
    private com.holzyn.actor.shared.view.ContentLanguage contentLanguageOf(Long projectId) {
        if (worldSettingPort == null || projectId == null) {
            return com.holzyn.actor.shared.view.ContentLanguage.DEFAULT;
        }
        try {
            return worldSettingPort.contentLanguage(projectId);
        } catch (RuntimeException e) {
            return com.holzyn.actor.shared.view.ContentLanguage.DEFAULT;
        }
    }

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
        String playerName = relationService == null ? "you" : relationService.playerNameOf(userId);
        String system = stableSystem(projectId, userId, characterRef, characterName, playerName);
        String user = dynamicUser(projectId, userId, session, characterRef, characterName, playerName,
                userMessage, history);
        // 作者注释：按位置注入——depth 0=system 最前 / 1=system 末尾（默认）/ 2=user 段首
        return applyAuthorNote(system, user, session, history == null ? 0 : history.size());
    }

    /**
 * 装配群聊单回应者上下文（设计 §8.2）。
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
 * 作者注释合并（复用）：按位置注入——depth 0=system 最前 / 1=system 末尾（默认）/ 2=user 段首。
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
        String world = blank(injector.worldBrief(projectId));
        if (!world.isBlank()) {
            segs.add("[World setting]\n" + world);
        }
        if (characterRef != null && !characterRef.isBlank()) {
            String card = blank(injector.characterCard(projectId, characterRef));
            if (!card.isBlank()) {
                segs.add("[Who I am and where I stand]\n" + card);
            }
        }
        if (relationService != null) {
            if (characterRef != null && !characterRef.isBlank()) {
                String relation = blank(relationService.relationSegmentOf(projectId, characterRef, playerName));
                if (!relation.isBlank()) {
                    segs.add(relation);
                }
            }
            // 关于{玩家}（玩家 persona 段：身份/背景/性格/说话风格/目标/能力）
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
            segs.add("[Conversation so far]\n" + hist);
        }
        String who = characterName == null || characterName.isBlank() ? "you" : characterName;
        String you = playerName == null || playerName.isBlank() ? "you" : playerName;
        // V1.2 修 P0-2（信念面）：反事实前提"当轮记住、下一轮就丢"，因为前提只躺在对话历史里，
        // 而角色卡写着旧事实，模型两头冲突时选卡片。这里把对方最近说过的三句话单独再列一遍，
        // 明确要求"这些是你已经知道的事、不许忘"——不新增表、不改 schema，纯投影。
        String recent = recentUserUtterances(history, 3);
        if (!recent.isBlank()) {
            segs.add("[What " + you + " told you before (you already know it, do not forget it)]\n" + recent);
        }
        String now = timeSegment(session);
        if (!now.isBlank()) {
            segs.add(now);
        }
        // V1.3 修 D17（活人感）：原任务段只有「像真人一样自然回应」一句空话，实测输出变成
        // 每轮 200+ 字、以动作开头、还写玩家的第三人称动作（「抬眼看他」）。改成可执行的五条：
        // 接具体细节 / 限长 / 第一人称只写自己 / 带自己的口气 / 不复述。
        segs.add("[This turn] " + you + " says to you: " + (userMessage == null ? "" : userMessage.trim()) + "\n"
                + "Answer the way a real person picks a conversation up, and write only your own (" + who + ") reaction:\n"
                + "1. Take hold of the most concrete thing in that line first (a person, an errand, the hour, a price, a feeling), then go on;"
                + " do not pretend you did not hear what he just said, and do not repeat his words back.\n"
                + "2. One to three sentences, twenty or thirty characters, is normally enough; say more only when it touches something you"
                + " really care about (kin, your livelihood, an old debt, life and death). Do not write a long piece every turn, and do not"
                + " open every turn with a movement.\n"
                + "3. Speak and move in the first person; never write " + you + "'s movements, face or thoughts, and never call " + you
                + " \"he\" or \"she\" - you are talking to him, not writing a novel.\n"
                + "4. Keep your own voice: follow the way of speaking, the address habits and the sentence length in your character sheet,"
                + " but perform one of them at a time; a sentence particle, a half sentence or a question back are all fine, and not"
                + " every sentence needs to be complete and polite.\n"
                + "5. No JSON wrapper, no character name label, and never speak for " + you + ".\n"
                // D32（本轮实测）：角色会把自己「刚才在做什么」的记录当成对方的话回读——
                // 孙二娘开场就答「咳了两声，翻身接着睡？哪有这时候还问话的……」。补一条明示。
                + "6. The situation, the recent-memory and the earlier-words sections above describe things you yourself did and how you"
                + " yourself stand; they are yours, not words " + you + " said. Do not answer them as questions, and do not read them out.");
        segs.add(com.holzyn.actor.shared.util.SpeechHabit.dialogueRules());
        String alreadySaid = com.holzyn.actor.shared.util.SpeechHabit.alreadySaid(
                recentSelfLines(history, characterRef));
        if (!alreadySaid.isBlank()) {
            segs.add(alreadySaid);
        }
        // Last section of the turn message: one kind of content per line, so the bubble can split it.
        segs.add(com.holzyn.actor.shared.util.DialogueFormat.rules(contentLanguageOf(projectId)));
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
        String who = characterName == null || characterName.isBlank() ? "yourself" : characterName;
        String you = playerName == null || playerName.isBlank() ? "the player" : playerName;
        segs.add("[Scene] " + you + " walks up to you and wants to talk."
                + "\nSpeak one opening line as " + who + ": first person, 80 characters at most, warm and"
                + " natural, the way a real person greets someone. No JSON wrapper, no name label.");
        // Same line contract as a normal turn: an opening may carry a movement, never a mixed paragraph.
        segs.add(com.holzyn.actor.shared.util.DialogueFormat.rules(contentLanguageOf(projectId)));
        return String.join("\n\n", segs).trim();
    }

    /**
 * 群聊 L1 动态段（设计 §8.2）：场景段（地点/在场/冻结时刻）+ 相关记忆 + 世界书片段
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
            segs.add("[Conversation so far]\n" + hist);
        }
        String who = memberName == null || memberName.isBlank() ? "you" : memberName;
        String you = playerName == null || playerName.isBlank() ? "you" : playerName;
        segs.add(groupTurnTask(who, you, userMessage, hint));
        segs.add(com.holzyn.actor.shared.util.SpeechHabit.dialogueRules());
        String alreadySaid = com.holzyn.actor.shared.util.SpeechHabit.alreadySaid(
                recentSelfLines(history, memberRef));
        if (!alreadySaid.isBlank()) {
            segs.add(alreadySaid);
        }
        // Last section of the turn message: one kind of content per line, so the bubble can split it.
        segs.add(com.holzyn.actor.shared.util.DialogueFormat.rules(contentLanguageOf(projectId)));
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
        StringBuilder sb = new StringBuilder("[This turn] ").append(you).append(" says to everyone: ")
                .append(userMessage == null ? "" : userMessage.trim()).append("\n");
        if (hint != null && hint.addressed()) {
            sb.append("He named you, so answer him first.\n");
        }
        if (hint != null && hint.focusName() != null && !hint.focusName().isBlank()
                && !hint.focusName().equals(you)) {
            sb.append("This line is really aimed at ").append(hint.focusName()).append("; if you answer")
                    .append(" ").append(hint.focusName()).append(", take a side on what he means, ask back or disagree -")
                    .append(" you need not answer ").append(you).append("'s words again.\n");
        }
        sb.append("Answer the way a real person cuts into a crowd:\n")
                .append("- one or two sentences at your own sentence length; when the profile gives no length, fifteen to forty characters is usual. Your turn does not need a speech, and a single sound (\"mm\", \"is that so\", \"really?\") is enough.\n");
        if (hint != null && hint.longForm()) {
            sb.append("- this time you may say a little more: set out the little you know for certain (who, where, what hour, what price).\n");
        }
        sb.append("- speak to the point you yourself care about: you may disagree, cut in, or say only what you know,")
                .append(" and you do not have to agree (\"you are right\", \"that makes sense\") every time.\n")
                .append("- do not repeat or report what someone else just said (not even the same thing in other words), and do not")
                .append(" repeat sentences you have already said.\n")
                .append("- a movement is optional and takes a line of its own; do not add one every turn, and use only what is in")
                .append(" your own hands, never someone else's movement.\n")
                .append("- write only your own words, never speak for the other characters or for ").append(you)
                .append(", and output no JSON wrapper and no character name label.");
        return sb.toString();
    }

    /** Scene segment (group chat): location, who is present, and the frozen moment. */
    private String sceneContext(ActorDialogueSession session, List<String> memberNames) {
        if (session == null) {
            return "";
        }
        List<String> parts = new ArrayList<>();
        String location = session.getLocationName();
        if (location != null && !location.isBlank()) {
            parts.add("you are at " + location);
        }
        if (memberNames != null && !memberNames.isEmpty()) {
            parts.add("present: " + String.join(", ", memberNames));
        }
        String dynamics = snapshotField(session.getFrozenSnapshotJson(), "world_dynamics");
        if (!dynamics.isBlank()) {
            parts.add(dynamics);
        }
        return parts.isEmpty() ? "" : PromptSections.SCENE + String.join("; ", parts);
    }

    /**
     * The "just now" segment (group chat): only the gist of the last three lines spoken by
     * others, never their exact wording.
     *
     * <p>Quoting the previous speaker verbatim made copying the cheapest move for the model,
     * which produced near-duplicate lines. Keeping the gist under {@value #GIST_MAX_CHARS}
     * characters and cutting to the first clause removes the sentence it could copy.</p>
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
                continue; // your own lines are not what someone else just said
            }
            String name = m.getCharacterRef() == null ? "a character" : characterNameOf(m.getCharacterRef());
            // What the others said: speech only, so nobody's inner thought is quoted back as a line.
            String spoken = com.holzyn.actor.shared.util.DialogueFormat.speechOnly(m.getContent());
            lines.add("- " + (name == null || name.isBlank() ? "a character" : name) + ": " + gistOf(spoken));
        }
        if (lines.isEmpty()) {
            return "";
        }
        java.util.Collections.reverse(lines);
        return PromptSections.JUST_NOW
                + " (you only need the gist; do not copy their wording)\n" + String.join("\n", lines);
    }

    /** One-line gist: skip the fragment at the head and cut to {@value #GIST_MAX_CHARS} characters. */
    private static String gistOf(String text) {
        return com.holzyn.actor.shared.util.TextGist.of(text, GIST_MAX_CHARS);
    }

    /**
     * The "this hour" segment: turns the frozen moment into a clock time, the double-hour name
     * and a daypart mood, and forbids the character from picking a wrong time of day.
     *
     * <p>Without such an anchor the model happily said "at noon" while the session was frozen
     * at 23:57, because all it had was a world calendar string.</p>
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
            case "深夜" -> "late at night, most people have gone to bed";
            case "清晨" -> "early morning, people have just got up";
            case "上午" -> "late morning, everyone is busy";
            case "正午" -> "midday, time to eat";
            case "下午" -> "afternoon";
            case "傍晚" -> "dusk, the light is going";
            default -> "night";
        };
        return PromptSections.THIS_HOUR + clock + ", " + shichen + ", " + mood
                + ". Keep to this hour: do not say things that only fit another time of day"
                + " (such as \"high noon\" or \"just had lunch\").";
    }

    /** Group-chat history: one line per message, prefixed with the speaker. */
    private String groupHistoryText(ActorDialogueSession session, List<ActorDialogueMessage> history,
                                    String playerName) {
        if (history == null || history.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        String summary = session == null || session.getSummary() == null ? "" : session.getSummary().trim();
        if (!summary.isBlank()) {
            sb.append(PromptSections.DIALOGUE_SUMMARY).append(summary);
        }
        int from = Math.max(0, history.size() - HISTORY_WINDOW);
        for (int i = from; i < history.size(); i++) {
            ActorDialogueMessage m = history.get(i);
            if (m == null || m.getContent() == null || m.getContent().isBlank()) {
                continue;
            }
            String speaker;
            if ("user".equals(m.getRole())) {
                speaker = playerName == null || playerName.isBlank() ? "the player" : playerName;
            } else if ("group".equals(m.getRole()) || "assistant".equals(m.getRole())) {
                String n = m.getCharacterRef() == null ? null : characterNameOf(m.getCharacterRef());
                speaker = n == null || n.isBlank() ? "a character" : n;
            } else {
                speaker = "system";
            }
            if (sb.length() > 0) {
                sb.append("\n");
            }
            sb.append(speaker).append(": ").append(clipHistory(m.getContent().trim()));
        }
        return sb.toString();
    }

    /**
 * 群聊开场白输入（设计 §6.7 群聊开场：场景段 + 首个角色开口）。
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
        String who = memberName == null || memberName.isBlank() ? "yourself" : memberName;
        String you = playerName == null || playerName.isBlank() ? "the player" : playerName;
        segs.add("[Scene] " + you + " comes up to the group for a quick round of greetings."
                + "\nSpeak one opening line as " + who + ": first person, 80 characters at most, warm and"
                + " natural, the way a real person greets someone. No JSON wrapper, no name label.");
        return String.join("\n\n", segs).trim();
    }

    // ==================== 段构建 ====================

    /** Character anchor plus behaviour guard rail (the guard is a stable prefix). */
    private String roleAnchor(String characterName) {
        String who = characterName == null || characterName.isBlank() ? "a character in this world" : characterName;
        String guard = injector.dialogueGuardRail(characterName);
        String head = com.holzyn.actor.shared.util.PromptPhrases.stayInCharacter(who);
        return guard == null || guard.isBlank() ? head : head + "\n" + guard;
    }

    /** Frozen moment: in-game time, weather, location and mood; falls back to a live read. */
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
            parts.add("you are at " + location);
        }
        String mood = snapshotField(session.getFrozenSnapshotJson(), "character_mood");
        if (!mood.isBlank() && !"calm".equalsIgnoreCase(mood)) {
            parts.add("mood: " + mood);
        }
        if (parts.isEmpty() && session.getProjectId() != null) {
            // No snapshot: read live instead; the world is frozen here, so live equals frozen.
            try {
                String line = injector.worldDynamicsLine(session.getProjectId());
                if (line != null && !line.isBlank()) {
                    parts.add(line);
                }
            } catch (Exception e) {
                log.debug("[对谈装配] 冻结时刻回退实时读失败（跳过）: {}", e.getMessage());
            }
        }
        return parts.isEmpty() ? "" : PromptSections.FROZEN_MOMENT + String.join("; ", parts);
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
 * 世界书片段段（会话级关键词触发世界书）。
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
     * Author-note segment (optional): a standing instruction for the session, injected according
     * to its configured position and cadence.
     *
     * <p>Cadence gate: {@code authorNoteFrequency} injects the note once every N messages;
     * null or a non-positive value injects it every time.</p>
     */
    public String authorNoteSegment(ActorDialogueSession session, int historySize) {
        if (session == null || session.getAuthorNote() == null || session.getAuthorNote().isBlank()) {
            return "";
        }
        Integer freq = session.getAuthorNoteFrequency();
        if (freq != null && freq > 0 && historySize % freq != 0) {
            return "";
        }
        return PromptSections.AUTHOR_NOTE + session.getAuthorNote().trim();
    }

    /**
     * Convenience entry point for callers outside the main compose path: merges the note into
     * the system prompt according to its position. Depth 2 belongs at the head of the user
     * message and is therefore left to the caller; depth 0 goes first, anything else goes last.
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

    /**
     * The character's own last lines in this session, oldest first (speech only).
     *
     * Used to detect a sentence the character keeps recycling: the check only makes sense on what
     * is actually spoken, since an inner thought never reads as repetition.
     */
    private static List<String> recentSelfLines(List<ActorDialogueMessage> history, String characterRef) {
        if (history == null || history.isEmpty()) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (int i = history.size() - 1; i >= 0 && out.size() < 2; i--) {
            ActorDialogueMessage m = history.get(i);
            if (m == null || m.getContent() == null || m.getContent().isBlank()) {
                continue;
            }
            boolean mine;
            if ("group".equals(m.getRole())) {
                mine = characterRef != null && characterRef.equals(m.getCharacterRef());
            } else {
                mine = "assistant".equals(m.getRole()) && (characterRef == null
                        || m.getCharacterRef() == null || characterRef.equals(m.getCharacterRef()));
            }
            if (!mine) {
                continue;
            }
            String spoken = com.holzyn.actor.shared.util.DialogueFormat.speechOnly(m.getContent()).trim();
            if (spoken.isEmpty()) {
                continue;
            }
            out.add(spoken.length() <= 60 ? spoken : spoken.substring(0, 60));
        }
        java.util.Collections.reverse(out);
        return out;
    }

    /** 历史消息行截断（第 61 轮冒烟抓修·上下文压缩）：超长单条裁剪到 {@link #HISTORY_LINE_MAX_CHARS} 并标注省略。 */
    private static String clipHistory(String text) {
        if (text == null) {
            return "";
        }
        if (text.length() <= HISTORY_LINE_MAX_CHARS) {
            return text;
        }
        return text.substring(0, HISTORY_LINE_MAX_CHARS) + "... (earlier text truncated)";
    }

    /** Dialogue history: the running summary first, then one line per message with its speaker. */
    private String historyText(ActorDialogueSession session, List<ActorDialogueMessage> history,
                               String playerName, String characterName) {
        if (history == null || history.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        String summary = session == null || session.getSummary() == null ? "" : session.getSummary().trim();
        if (!summary.isBlank()) {
            sb.append(PromptSections.DIALOGUE_SUMMARY).append(summary);
        }
        int from = Math.max(0, history.size() - HISTORY_WINDOW);
        for (int i = from; i < history.size(); i++) {
            ActorDialogueMessage m = history.get(i);
            if (m == null || m.getContent() == null || m.getContent().isBlank()) {
                continue;
            }
            String speaker;
            if ("user".equals(m.getRole())) {
                speaker = playerName == null || playerName.isBlank() ? "the player" : playerName;
            } else if ("assistant".equals(m.getRole()) || "group".equals(m.getRole())) {
                speaker = characterName == null || characterName.isBlank() ? "a character" : characterName;
            } else {
                speaker = "system";
            }
            if (sb.length() > 0) {
                sb.append("\n");
            }
            sb.append(speaker).append(": ").append(clipHistory(m.getContent().trim()));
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
            return "- " + String.join("\n- ", statements);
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
        return "- " + String.join("\n- ", picked);
    }

    /** Body text of a user message; null for other roles and blank content. */
    private String userTextOf(ActorDialogueMessage m) {
        if (m == null || !"user".equals(m.getRole()) || m.getContent() == null
                || m.getContent().isBlank()) {
            return null;
        }
        return m.getContent().trim();
    }

    /** 粗判陈述句：不以问号结尾、且够长（问句只问不告诉，不承载事实）。 */    private boolean isStatement(String text) {
        if (text == null || text.length() < 12) {
            return false;
        }
        String t = text.trim();
        return !(t.endsWith("？") || t.endsWith("?")) && !t.endsWith("吗") && !t.endsWith("呢");
    }

    /** History body lines, used to drop memories that repeat the visible window. */
    private List<String> historyTextLines(List<ActorDialogueMessage> history) {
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

    /** Frozen-snapshot field; blank when the JSON is missing or unparsable. */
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
        if (characterRef == null) {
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

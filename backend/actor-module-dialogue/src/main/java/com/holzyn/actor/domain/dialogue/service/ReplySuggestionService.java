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

import com.holzyn.actor.domain.conversation.service.ConversationService;
import com.holzyn.actor.domain.dialogue.entity.ActorConversation;
import com.holzyn.actor.domain.dialogue.entity.ActorDialogueMessage;
import com.holzyn.actor.domain.dialogue.entity.ActorDialogueSession;
import com.holzyn.actor.domain.dialogue.vo.ReplySuggestionVO;
import com.holzyn.actor.shared.dto.ai.AiChatRequest;
import com.holzyn.actor.shared.dto.ai.AiChatResult;
import com.holzyn.actor.shared.dto.ai.AiUsageRecord;
import com.holzyn.actor.shared.dto.dialogue.ConversationMemberView;
import com.holzyn.actor.shared.dto.dialogue.ConversationTurnView;
import com.holzyn.actor.shared.error.AiCallException;
import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.port.agent.AgentContextPort;
import com.holzyn.actor.shared.port.AiGateway;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.port.dialogue.ConversationPort;
import com.holzyn.actor.shared.port.PromptCatalog;
import com.holzyn.actor.shared.port.TraceContextPort;
import com.holzyn.actor.shared.port.UsageMeter;
import com.holzyn.actor.shared.util.DialogueFormat;
import com.holzyn.actor.shared.util.NpcRefs;
import com.holzyn.actor.shared.util.TokenEstimator;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Generates the player's reply candidates for the last character turn.
 *
 * <p>One service, one generation core and two thin entry points: talk sessions read
 * {@code soc.talk_message}, chat-page conversations read {@code soc.dialogue_message}. Everything
 * else (context caps, prompt shape, filtering, persistence, concurrency guard, usage) is shared, so
 * a third channel only needs a new context builder.
 *
 * <p>No transaction: the AI call is a network wait measured in seconds, and the two writes are
 * single-row updates delegated to the table owners ({@link DialogueMessageService} and
 * {@link ConversationPort}). The class is guarded by {@code AiCallOutsideTransactionTest}.
 *
 * <p>Failure is silent for the caller's automatic path: no usable options raise {@code 502} and
 * nothing is stored, so the previous batch is cleared instead of lingering as stale advice.
 */
@Slf4j
@Service
public class ReplySuggestionService {

    /** Scene code shared by usage, trace and the prompt registry. */
    public static final String SCENE = "dialogue_suggestion";

    /** Messages sent as transcript context. */
    private static final int TRANSCRIPT_LINES = 12;

    /** Per-line cap inside the transcript. */
    private static final int TRANSCRIPT_LINE_CHARS = 160;

    /** Cap for the line being answered. */
    private static final int LAST_WORDS_CHARS = 400;

    /** Cap for the world brief segment. */
    private static final int WORLD_BRIEF_CHARS = 600;

    /** Cap for the scene line. */
    private static final int SCENE_CHARS = 200;

    /** How many recent player lines are repeated to the model so it avoids them. */
    private static final int RECENT_PLAYER_LINES = 3;

    /** One generation per target message at a time. */
    private final Map<String, Boolean> inFlight = new ConcurrentHashMap<>();

    /** Talk message store (also the single writer of soc.talk_message). */
    private final DialogueMessageService messageService;

    /** Chat-page conversation store (ownership + scene fields). */
    private final ConversationService conversationService;

    /** Chat-page message and settings read/write face (P125). */
    private final ConversationPort conversationPort;

    /** Player name and persona. */
    private final DialogueRelationService relationService;

    /** Character names. */
    private final CharacterQueryPort characterQueryPort;

    /** World brief. */
    private final AgentContextPort agentContextPort;

    /** AI gateway (implementation behind the contract). */
    private final AiGateway aiChatGateway;

    /** Sampling temperature and output cap. */
    private final PromptCatalog promptCatalog;

    /** Usage ledger. */
    private final UsageMeter usageMeter;

    /** Trace attribution. */
    private final TraceContextPort traceContextPort;

    /**
     * Spring constructor: every collaborator is optional at wiring time.
     *
     * <p>Trimmed contexts (unit tests, the evaluation desk) mount only a subset of the beans, and the
     * entry points already fail closed with a business exception when a store is missing. Object
     * providers keep that degradation possible without field injection, which R03 forbids.
     */
    @Autowired
    public ReplySuggestionService(ObjectProvider<DialogueMessageService> messageService,
                                  ObjectProvider<ConversationService> conversationService,
                                  ObjectProvider<ConversationPort> conversationPort,
                                  ObjectProvider<DialogueRelationService> relationService,
                                  ObjectProvider<CharacterQueryPort> characterQueryPort,
                                  ObjectProvider<AgentContextPort> agentContextPort,
                                  ObjectProvider<AiGateway> aiChatGateway,
                                  ObjectProvider<PromptCatalog> promptCatalog,
                                  ObjectProvider<UsageMeter> usageMeter,
                                  ObjectProvider<TraceContextPort> traceContextPort) {
        this.messageService = messageService.getIfAvailable();
        this.conversationService = conversationService.getIfAvailable();
        this.conversationPort = conversationPort.getIfAvailable();
        this.relationService = relationService.getIfAvailable();
        this.characterQueryPort = characterQueryPort.getIfAvailable();
        this.agentContextPort = agentContextPort.getIfAvailable();
        this.aiChatGateway = aiChatGateway.getIfAvailable();
        this.promptCatalog = promptCatalog.getIfAvailable();
        this.usageMeter = usageMeter.getIfAvailable();
        this.traceContextPort = traceContextPort.getIfAvailable();
    }

    /** Explicit constructor for tests; any argument may be null. */
    ReplySuggestionService(DialogueMessageService messageService, ConversationService conversationService,
                           ConversationPort conversationPort, DialogueRelationService relationService,
                           CharacterQueryPort characterQueryPort, AgentContextPort agentContextPort,
                           AiGateway aiChatGateway, PromptCatalog promptCatalog, UsageMeter usageMeter,
                           TraceContextPort traceContextPort) {
        this.messageService = messageService;
        this.conversationService = conversationService;
        this.conversationPort = conversationPort;
        this.relationService = relationService;
        this.characterQueryPort = characterQueryPort;
        this.agentContextPort = agentContextPort;
        this.aiChatGateway = aiChatGateway;
        this.promptCatalog = promptCatalog;
        this.usageMeter = usageMeter;
        this.traceContextPort = traceContextPort;
    }

    // ==================== talk sessions ====================

    /**
     * Generate and store candidates for the last character turn of a talk session.
     *
     * @param projectId project id
     *
     * @param userId    owning user
     *
     * @param sessionId talk session id
     *
     * @return the stored batch (empty when the session has no character turn yet)
     */
    public ReplySuggestionVO suggestForDialogue(Long projectId, Long userId, Long sessionId) {
        requireStores();
        ActorDialogueSession session = messageService.requireSession(projectId, sessionId);
        List<ActorDialogueMessage> messages = messageService.listEntities(projectId, sessionId);
        int targetIndex = lastSpeakerIndex(messages);
        if (targetIndex < 0) {
            return ReplySuggestionVO.empty();
        }
        ActorDialogueMessage target = messages.get(targetIndex);
        return withLock("talk:" + target.getId(), () -> {
            TurnContext ctx = dialogueContext(userId, session, messages, targetIndex);
            List<ReplySuggestionVO.Option> options = generate(userId, projectId, ctx);
            messageService.saveSuggestions(target.getId(), ReplySuggestionParse.toJson(options));
            return new ReplySuggestionVO(target.getId(), options);
        });
    }

    /**
     * Read the stored batch of the last character turn (no AI call).
     *
     * @param projectId project id
     *
     * @param sessionId talk session id
     *
     * @return stored batch, or an empty one
     */
    public ReplySuggestionVO latestForDialogue(Long projectId, Long sessionId) {
        requireStores();
        ActorDialogueSession session = messageService.requireSession(projectId, sessionId);
        List<ActorDialogueMessage> messages = messageService.listEntities(projectId, sessionId);
        int targetIndex = lastSpeakerIndex(messages);
        if (targetIndex < 0) {
            return ReplySuggestionVO.empty();
        }
        ActorDialogueMessage target = messages.get(targetIndex);
        List<ReplySuggestionVO.Option> options =
                ReplySuggestionParse.fromJson(messageService.suggestionsOf(target.getId()));
        return options.isEmpty() ? ReplySuggestionVO.empty() : new ReplySuggestionVO(target.getId(), options);
    }

    // ==================== chat-page conversations ====================

    /**
     * Generate and store candidates for the last character turn of a conversation.
     *
     * @param userId         owning user
     *
     * @param conversationId conversation id
     *
     * @return the stored batch (empty when the conversation has no character turn yet)
     */
    public ReplySuggestionVO suggestForConversation(Long userId, Long conversationId) {
        requireConversationStores();
        var conversation = conversationService.requireOwned(conversationId, userId);
        Long projectId = conversation.getProjectId();
        List<ConversationTurnView> turns = conversationPort.turnsOf(conversationId);
        int targetIndex = lastTurnSpeakerIndex(turns);
        if (targetIndex < 0) {
            return ReplySuggestionVO.empty();
        }
        ConversationTurnView target = turns.get(targetIndex);
        return withLock("conv:" + target.id(), () -> {
            TurnContext ctx = conversationContext(userId, conversation, turns, targetIndex);
            List<ReplySuggestionVO.Option> options = generate(userId, projectId, ctx);
            conversationPort.saveSuggestions(target.id(), ReplySuggestionParse.toJson(options));
            return new ReplySuggestionVO(target.id(), options);
        });
    }

    /**
     * Read the stored batch of the last character turn (no AI call).
     *
     * @param userId         owning user
     *
     * @param conversationId conversation id
     *
     * @return stored batch, or an empty one
     */
    public ReplySuggestionVO latestForConversation(Long userId, Long conversationId) {
        requireConversationStores();
        conversationService.requireOwned(conversationId, userId);
        List<ConversationTurnView> turns = conversationPort.turnsOf(conversationId);
        int targetIndex = lastTurnSpeakerIndex(turns);
        if (targetIndex < 0) {
            return ReplySuggestionVO.empty();
        }
        ConversationTurnView target = turns.get(targetIndex);
        List<ReplySuggestionVO.Option> options =
                ReplySuggestionParse.fromJson(conversationPort.suggestionsOf(target.id()));
        return options.isEmpty() ? ReplySuggestionVO.empty() : new ReplySuggestionVO(target.id(), options);
    }

    // ==================== generation ====================

    /** Call the model and filter its answer; throws when fewer than two options survive. */
    private List<ReplySuggestionVO.Option> generate(Long userId, Long projectId, TurnContext ctx) {
        if (aiChatGateway == null) {
            throw new BizException(503, "AI 未配置，暂时无法生成候选回复");
        }
        String prompt = buildPrompt(projectId, ctx);
        double temperature = promptCatalog == null ? 0.8 : promptCatalog.temperatureOf(SCENE);
        int maxTokens = promptCatalog == null ? 260 : promptCatalog.maxOutputTokensOf(SCENE);
        AiChatRequest request = new AiChatRequest(null,
                List.of(new AiChatRequest.ChatMessage("user", prompt)), temperature, maxTokens, true);
        AiChatResult result;
        try {
            result = callGateway(userId, projectId, ctx.npcId(), request);
        } catch (AiCallException e) {
            log.warn("[候选回复] AI 调用失败: session/turn={} : {}", ctx.targetId(), e.getMessage());
            throw new BizException(502, "候选回复生成失败");
        } catch (Exception e) {
            log.warn("[候选回复] AI 调用异常: session/turn={} : {}", ctx.targetId(), e.getMessage());
            throw new BizException(502, "候选回复生成失败");
        }
        String content = result == null ? null : result.content();
        // Record before filtering: the tokens were spent whether or not the answer survives.
        recordUsage(userId, projectId, ctx.npcId(), request, content, result);
        List<ReplySuggestionVO.Option> options = ReplySuggestionParse.parse(content, ctx.recentPlayerLines());
        if (options.isEmpty()) {
            log.info("[候选回复] 本轮没有可用候选（被过滤或输出为空）: turn={}", ctx.targetId());
            throw new BizException(502, "候选回复生成失败");
        }
        return options;
    }

    /** Run the gateway call inside a trace scope so the scene owns its usage row. */
    private AiChatResult callGateway(Long userId, Long projectId, Long npcId, AiChatRequest request) {
        AiChatResult[] out = {null};
        Runnable call = () -> out[0] = aiChatGateway.chatCompletionJson(userId, projectId, null, request);
        if (traceContextPort == null) {
            call.run();
        } else {
            traceContextPort.traceScope(SCENE, npcId, call);
        }
        return out[0];
    }

    /** Usage ledger: provider numbers first, local estimate as the fallback (never blocks the reply). */
    private void recordUsage(Long userId, Long projectId, Long npcId, AiChatRequest request,
                             String answer, AiChatResult result) {
        if (usageMeter == null) {
            return;
        }
        try {
            Integer in = result != null && result.promptTokens() != null ? result.promptTokens()
                    : TokenEstimator.estimatePromptTokens(request.messages());
            Integer out = result != null && result.completionTokens() != null ? result.completionTokens()
                    : TokenEstimator.estimateTokens(answer == null ? "" : answer);
            usageMeter.record(new AiUsageRecord(userId, projectId, npcId, null, null, SCENE, in, out,
                    result == null ? null : result.cacheHitTokens(),
                    result == null ? null : result.cacheMissTokens(), null));
        } catch (Exception e) {
            log.warn("[候选回复] 用量记账失败（忽略，不影响候选）: {}", e.getMessage());
        }
    }

    // ==================== prompt ====================

    /** Build the single user message; the gateway prepends its own system and shared contract. */
    private String buildPrompt(Long projectId, TurnContext ctx) {
        String player = ctx.playerName();
        StringBuilder sb = new StringBuilder();
        sb.append("[Scene] ").append(ctx.scene()).append("\n\n");
        String world = clip(worldBrief(projectId), WORLD_BRIEF_CHARS);
        if (!world.isBlank()) {
            sb.append("[World]\n").append(world).append("\n\n");
        }
        if (!ctx.aboutPlayer().isBlank()) {
            sb.append("[About ").append(player).append("]\n").append(ctx.aboutPlayer()).append("\n\n");
        }
        if (!ctx.recentPlayerLines().isEmpty()) {
            sb.append("[What ").append(player).append(" said lately]\n");
            for (String line : ctx.recentPlayerLines()) {
                sb.append("- ").append(line).append('\n');
            }
            sb.append('\n');
        }
        sb.append("[Conversation so far]\n")
                .append(ctx.transcript().isBlank() ? "(no earlier lines)" : ctx.transcript()).append("\n\n");
        sb.append("[Last words to answer] ").append(ctx.lastSpeaker()).append(": ")
                .append(ctx.lastWords()).append("\n\n");
        sb.append(TASK_HEAD.replace("{{player}}", player)
                .replace("{{max}}", String.valueOf(ReplySuggestionParse.MAX_OPTION_CHARS)));
        if (ctx.group()) {
            sb.append("\n6. This is a group: several people are present. An option may address someone by name"
                    + " when the scene calls for it, but no option needs a target label.");
        }
        sb.append("\n\n[Output] exactly one JSON object, nothing before or after:\n")
                .append("{\"options\":[{\"tone\":\"advance\",\"text\":\"...\"},")
                .append("{\"tone\":\"probe\",\"text\":\"...\"},{\"tone\":\"retreat\",\"text\":\"...\"}]}");
        return sb.toString();
    }

    /** Task rules before the group-only extra rule; placeholders are replaced verbatim. */
    private static final String TASK_HEAD = """
            [Task] Player reply options

            The exchange above ends with what the others just said. Draft the three things {{player}} is \
            most likely to say next, one per direction:

            - advance: move the matter on - agree, promise, ask for the concrete next step, take the \
            errand, close the distance.
            - probe: test the water - ask why, doubt the claim, weigh the cost, name the thing nobody \
            said out loud.
            - retreat: step back - decline politely, change the subject, buy time, answer without \
            committing.

            Rules for all three:
            1. Write what {{player}} says out loud, in the first person, in that person's own words and \
            rhythm; no name prefix, no quotation marks, no markdown, no explanation.
            2. One short sentence each, at most {{max}} characters. A line that needs a comma to survive \
            is too long.
            3. Speech only. If the moment truly needs a physical beat, at most one option may open \
            with one short line in full-width parentheses, and that line counts toward the length.
            4. Never write the others' words, faces, thoughts or reactions; never explain or rank \
            the options; never mark a recommended one.
            5. The three must differ in intent, not only in wording, and none may repeat a line the \
            player already said above.""";

    // ==================== context builders ====================

    /** Context for a talk session (single or group). */
    private TurnContext dialogueContext(Long userId, ActorDialogueSession session,
                                        List<ActorDialogueMessage> messages, int targetIndex) {
        ActorDialogueMessage target = messages.get(targetIndex);
        String player = playerNameOf(userId);
        boolean group = "group".equalsIgnoreCase(session.getType());
        Set<String> names = new LinkedHashSet<>();
        if (session.getCharacterRef() != null) {
            addName(names, session.getCharacterRef());
        }
        for (int i = targetIndex; i >= 0 && names.size() < 8; i--) {
            String ref = messages.get(i).getCharacterRef();
            if (ref != null) {
                addName(names, ref);
            }
        }
        StringBuilder scene = new StringBuilder();
        if (session.getLocationName() != null && !session.getLocationName().isBlank()) {
            scene.append("in ").append(session.getLocationName().trim());
        } else {
            scene.append("in conversation");
        }
        if (!names.isEmpty()) {
            scene.append(group ? " · present: " : " · with: ").append(String.join(", ", names));
        }
        String transcript = transcriptOf(messages.subList(0, targetIndex), player);
        List<String> recentPlayer = recentPlayerLines(messages.subList(0, targetIndex), player);
        return new TurnContext(clip(scene.toString(), SCENE_CHARS), player, aboutPlayer(userId, player),
                transcript, nameOf(target.getCharacterRef(), "the other side"),
                clip(compact(target.getContent()), LAST_WORDS_CHARS), recentPlayer, group,
                NpcRefs.idOf(target.getCharacterRef()), target.getId());
    }

    /** Context for a chat-page conversation (single or group, including the NPC inner group). */
    private TurnContext conversationContext(Long userId, ActorConversation conv,
                                            List<ConversationTurnView> turns, int targetIndex) {
        ConversationTurnView target = turns.get(targetIndex);
        String player = playerNameOf(userId);
        boolean group = "group".equalsIgnoreCase(conv.getMode());
        Set<String> names = new LinkedHashSet<>();
        if (conversationPort != null) {
            for (ConversationMemberView m : conversationPort.activeMembersOf(conv.getId())) {
                String name = m.memberName();
                if (name == null || name.isBlank()) {
                    name = characterQueryPort == null || m.characterId() == null
                            ? null : characterQueryPort.nameOf(m.characterId());
                }
                if (name != null && !name.isBlank()) {
                    names.add(name.trim());
                }
            }
        }
        StringBuilder scene = new StringBuilder();
        String location = conv.getLocation();
        scene.append(location == null || location.isBlank() ? "in conversation" : "in " + location.trim());
        if (conv.getGameTimeText() != null && !conv.getGameTimeText().isBlank()) {
            scene.append(" · ").append(conv.getGameTimeText().trim());
        }
        if (!names.isEmpty()) {
            scene.append(group ? " · present: " : " · with: ").append(String.join(", ", names));
        }
        String transcript = transcriptOfTurns(turns.subList(0, targetIndex), player);
        List<String> recentPlayer = recentPlayerLinesOfTurns(turns.subList(0, targetIndex), player);
        String speaker = characterQueryPort == null || target.characterId() == null
                ? "the other side" : nameOrFallback(characterQueryPort.nameOf(target.characterId()), "the other side");
        return new TurnContext(clip(scene.toString(), SCENE_CHARS), player, aboutPlayer(userId, player),
                transcript, speaker, clip(compact(target.content()), LAST_WORDS_CHARS), recentPlayer, group,
                target.characterId(), target.id());
    }

    // ==================== helpers ====================

    /**
     * Index of the turn to answer: the last message, only when a character spoke it.
     *
     * <p>Walking further back would answer an older turn the player already replied to, which is
     * exactly the stale-batch state the client hides by message id; failing here keeps the server
     * and the client on the same rule.
     */
    private static int lastSpeakerIndex(List<ActorDialogueMessage> messages) {
        if (messages.isEmpty()) {
            return -1;
        }
        int last = messages.size() - 1;
        ActorDialogueMessage m = messages.get(last);
        boolean speaker = "assistant".equals(m.getRole()) || "group".equals(m.getRole());
        return speaker && m.getContent() != null && !m.getContent().isBlank() ? last : -1;
    }

    /** Same rule for the chat-page projection (role assistant only). */
    private static int lastTurnSpeakerIndex(List<ConversationTurnView> turns) {
        if (turns.isEmpty()) {
            return -1;
        }
        int last = turns.size() - 1;
        ConversationTurnView t = turns.get(last);
        return "assistant".equals(t.role()) && t.content() != null && !t.content().isBlank() ? last : -1;
    }

    /** Transcript of the last N talk messages, one line each. */
    private String transcriptOf(List<ActorDialogueMessage> before, String player) {
        int from = Math.max(0, before.size() - TRANSCRIPT_LINES);
        StringBuilder sb = new StringBuilder();
        for (int i = from; i < before.size(); i++) {
            ActorDialogueMessage m = before.get(i);
            if (m.getContent() == null || m.getContent().isBlank()) {
                continue;
            }
            String speaker = "user".equals(m.getRole()) ? player : nameOf(m.getCharacterRef(), "someone");
            sb.append(speaker).append(": ").append(clip(compact(m.getContent()), TRANSCRIPT_LINE_CHARS))
                    .append('\n');
        }
        return sb.toString().trim();
    }

    /** Transcript of the last N conversation turns. */
    private String transcriptOfTurns(List<ConversationTurnView> before, String player) {
        int from = Math.max(0, before.size() - TRANSCRIPT_LINES);
        StringBuilder sb = new StringBuilder();
        for (int i = from; i < before.size(); i++) {
            ConversationTurnView t = before.get(i);
            if (t.content() == null || t.content().isBlank()) {
                continue;
            }
            String speaker;
            if ("user".equals(t.role())) {
                speaker = player;
            } else if ("system".equals(t.role())) {
                speaker = "scene";
            } else {
                speaker = characterQueryPort == null || t.characterId() == null
                        ? "someone" : nameOrFallback(characterQueryPort.nameOf(t.characterId()), "someone");
            }
            sb.append(speaker).append(": ").append(clip(compact(t.content()), TRANSCRIPT_LINE_CHARS)).append('\n');
        }
        return sb.toString().trim();
    }

    /** Last few user lines of a talk session, speech only. */
    private List<String> recentPlayerLines(List<ActorDialogueMessage> before, String player) {
        List<String> out = new ArrayList<>();
        for (int i = before.size() - 1; i >= 0 && out.size() < RECENT_PLAYER_LINES; i--) {
            ActorDialogueMessage m = before.get(i);
            if ("user".equals(m.getRole()) && m.getContent() != null && !m.getContent().isBlank()) {
                out.add(0, clip(DialogueFormat.speechOnly(m.getContent()), TRANSCRIPT_LINE_CHARS));
            }
        }
        return out;
    }

    /** Last few user lines of a conversation, speech only. */
    private List<String> recentPlayerLinesOfTurns(List<ConversationTurnView> before, String player) {
        List<String> out = new ArrayList<>();
        for (int i = before.size() - 1; i >= 0 && out.size() < RECENT_PLAYER_LINES; i--) {
            ConversationTurnView t = before.get(i);
            if ("user".equals(t.role()) && t.content() != null && !t.content().isBlank()) {
                out.add(0, clip(DialogueFormat.speechOnly(t.content()), TRANSCRIPT_LINE_CHARS));
            }
        }
        return out;
    }

    /** Player name with the same fallbacks the dialogue prompt uses. */
    private String playerNameOf(Long userId) {
        if (relationService == null) {
            return "the player";
        }
        String name = relationService.playerNameOf(userId);
        return name == null || name.isBlank() ? "the player" : name.trim();
    }

    /** Player persona segment (identity, personality, voice, ...); empty when no profile exists. */
    private String aboutPlayer(Long userId, String player) {
        if (relationService == null) {
            return "";
        }
        try {
            String seg = relationService.playerPersonaSegmentOf(userId, player);
            return seg == null ? "" : clip(seg.trim(), WORLD_BRIEF_CHARS);
        } catch (Exception e) {
            return "";
        }
    }

    /** World brief, empty when the port or the value is missing. */
    private String worldBrief(Long projectId) {
        if (agentContextPort == null || projectId == null) {
            return "";
        }
        try {
            String brief = agentContextPort.worldBrief(projectId);
            return brief == null ? "" : brief.trim();
        } catch (Exception e) {
            return "";
        }
    }

    /** Resolve and record a character name. */
    private void addName(Set<String> names, String characterRef) {
        String name = nameOf(characterRef, "");
        if (!name.isBlank()) {
            names.add(name);
        }
    }

    /** Character name by ref, or the fallback. */
    private String nameOf(String characterRef, String fallback) {
        if (characterQueryPort == null || characterRef == null) {
            return fallback;
        }
        Long id = NpcRefs.idOf(characterRef);
        if (id == null) {
            return fallback;
        }
        return nameOrFallback(characterQueryPort.nameOf(id), fallback);
    }

    /** Trim a name and fall back when it is missing. */
    private static String nameOrFallback(String name, String fallback) {
        return name == null || name.isBlank() ? fallback : name.trim();
    }

    /** Collapse newlines so one message stays one transcript line. */
    private static String compact(String text) {
        if (text == null) {
            return "";
        }
        return text.replaceAll("\\R+", " / ").trim();
    }

    /** Clip to a character budget (code points are close enough for prompt sizing). */
    private static String clip(String text, int max) {
        if (text == null) {
            return "";
        }
        String t = text.trim();
        return t.length() <= max ? t : t.substring(0, max).trim() + "…";
    }

    /** Reject overlapping generations for the same target message. */
    private ReplySuggestionVO withLock(String key, java.util.function.Supplier<ReplySuggestionVO> body) {
        if (inFlight.putIfAbsent(key, Boolean.TRUE) != null) {
            throw new BizException(409, "候选回复正在生成");
        }
        try {
            return body.get();
        } finally {
            inFlight.remove(key);
        }
    }

    /** Both talk-side stores must exist for the endpoint to be meaningful. */
    private void requireStores() {
        if (messageService == null) {
            throw new BizException(503, "对谈消息服务未装配");
        }
    }

    /** Chat-page stores. */
    private void requireConversationStores() {
        if (conversationService == null || conversationPort == null) {
            throw new BizException(503, "会话服务未装配");
        }
    }

    /**
     * Everything the prompt needs, independent of which table produced it.
     *
     * @param scene            place, time and who is present
     *
     * @param playerName       how the player is addressed
     *
     * @param aboutPlayer      persona segment
     *
     * @param transcript       recent exchange, one line per message
     *
     * @param lastSpeaker      who said the line being answered
     *
     * @param lastWords        that line
     *
     * @param recentPlayerLines lines the player already said
     *
     * @param group            whether several characters are present
     *
     * @param npcId            speaker character id for trace/usage attribution
     *
     * @param targetId         message the candidates answer
     */
    private record TurnContext(String scene, String playerName, String aboutPlayer, String transcript,
                               String lastSpeaker, String lastWords, List<String> recentPlayerLines,
                               boolean group, Long npcId, Long targetId) {
    }
}

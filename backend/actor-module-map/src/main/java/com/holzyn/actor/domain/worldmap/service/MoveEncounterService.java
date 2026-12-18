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

package com.holzyn.actor.domain.worldmap.service;

import com.holzyn.actor.shared.dto.ai.AiChatRequest;
import com.holzyn.actor.shared.dto.ai.AiChatResult;
import com.holzyn.actor.shared.dto.ai.AiUsageRecord;
import com.holzyn.actor.shared.dto.character.CharacterProfileView;
import com.holzyn.actor.shared.dto.character.CharacterRelationView;
import com.holzyn.actor.shared.dto.platform.PromptVars;
import com.holzyn.actor.shared.port.agent.AgentContextPort;
import com.holzyn.actor.shared.port.AiGateway;
import com.holzyn.actor.shared.port.ai.AiRoutePort;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.shared.port.PromptCatalog;
import com.holzyn.actor.shared.port.TraceContextPort;
import com.holzyn.actor.shared.port.UsageMeter;
import com.holzyn.actor.shared.port.world.WorldRuntimePort;
import com.holzyn.actor.shared.util.JsonUtil;
import com.holzyn.actor.shared.util.PromptPhrases;
import com.holzyn.actor.domain.sandbox.service.WorldSandboxSseHub;
import com.holzyn.actor.domain.worldmap.config.WorldMapProperties;
import com.holzyn.actor.domain.worldmap.entity.ActorMovement;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

/**
 * Passing encounters: the single entry point for light interaction while a character is walking.
 *
 * <p>When a mover comes across another character, whether to stop and talk is decided by the model
 * through {@code scene=move_encounter} (SCHEMA_JSON, output {@code {greet:"...", stop:false}}).
 * Two cooldowns bound the cost and the noise: one per character per game hour
 * ({@code holzyn.actor.world-map.encounter-cooldown-game-hours}, default 1) and one per unordered
 * pair per game day, which mirrors the daily idempotency key of the {@code move_encounter} event.
 * Only {@code stop=true} interrupts a movement; any failure fails open and the character walks on.
 * Ordinary residents never start an AI interaction.</p>
 *
 * <p>This service makes AI calls, so its public methods carry no {@code @Transactional}
 * (guarded by {@code AiCallOutsideTransactionTest}); the judgement runs on a virtual thread and
 * never blocks the engine tick. Cooldowns live in process memory
 * ({@code ConcurrentHashMap}); losing them on restart is acceptable under the single-instance
 * assumption and needs no extra table.</p>
 *
 * <p>Wiring: {@link MovementService#tick} detects a nearby character
 * ({@code WorldMapQueryService.nearbyRefs}) and calls {@link #maybeEncounter}. The outcome is an
 * SSE {@code npc:encounter}, an event row of kind {@code move_encounter}, and an optional
 * movement interrupt.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MoveEncounterService {

    /** AI scene for tracing and usage metering; mirrors the built-in prompt template code. */
    public static final String SCENE_MOVE_ENCOUNTER = "move_encounter";

    /** SSE event name for a passing encounter. */
    public static final String EVENT_NPC_ENCOUNTER = "npc:encounter";

    /** Upper bound on each cooldown map, so a long run cannot grow them without limit. */
    private static final int COOLDOWN_CACHE_LIMIT = 5000;

    private final WorldMapProperties properties;
    private final MovementService movementService;
    private final WorldMapQueryService worldMapQueryService;
    private final PromptCatalog promptCatalog;
    private final AiGateway aiChatGateway;
    private final UsageMeter usageMeter;
    private final IdentityPort identityPort;
    private final CharacterQueryPort characterQueryPort;
    private final TraceContextPort traceContextPort;
    private final ObjectMapper objectMapper;

    /** Sandbox SSE hub; @Lazy breaks the hub → sandbox service → MovementService → here cycle. Null skips. */
    @org.springframework.context.annotation.Lazy
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private WorldSandboxSseHub sandboxHub;

    /**
     * Engine clock, used as the cooldown baseline; a null port falls back to a zero baseline so two
     * encounters in the same tick still collapse.
     *
 * <p>@Lazy breaks the cycle that bit: the WorldRuntimePort implementation depends 
     * WorldEngine, whose construction chain runs through the npc state service into the movement
     * port and then into this service.</p>
     */
    @org.springframework.context.annotation.Lazy
    @org.springframework.beans.factory.annotation.Autowired
    private WorldRuntimePort worldRuntimePort;

    /**
     * Shared AI context injection. A passing encounter is judged from the mover's point of view, so
     * it needs the worldview brief plus the mover's core card. Null or failure adds nothing.
     */
    @org.springframework.beans.factory.annotation.Autowired
    private AgentContextPort agentContextPort;

    /** Scene routing, so the move_encounter tier can override the caller's maxTokens. Null uses the default. */
    @org.springframework.beans.factory.annotation.Autowired
    private AiRoutePort aiRoutePort;

    /** Virtual-thread executor: the AI judgement must never block the engine tick. */
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    /** projectId:npcRef → the game hour of the last trigger, one meeting per character per hour. */
    private final Map<String, Long> lastEncounterHour = new ConcurrentHashMap<>();

    /**
     * Pair Map: projectId:pairKey → the game day on which that pair already met.
     *
     * <p>Why it exists next to {@link #lastEncounterHour}: the mover cooldown is per character, so
     * two people walking the same road kept meeting once an hour and the reader saw the same
     * sentence replayed four or five times a day. The event row was already deduplicated per pair
     * per day, but the AI call, the speech bubble and the movement interrupt were not. This map
     * makes the trigger agree with the event layer: one meeting per unordered pair per game day.</p>
     */
    private final Map<String, Long> lastPairDay = new ConcurrentHashMap<>();

    // ==================== Trigger entry points ====================

    /**
     * Hook called from MovementService.tick: some character is near the mover, so ask the model
     * whether to stop and talk. Silent skip when disabled, unwired, nobody nearby, or still cooling
     * down. Ordinary residents never start an AI interaction.
     */
    public void maybeEncounter(Long projectId, String moverRef, double sandboxX, double sandboxZ,
                               Long gameSecond) {
        if (projectId == null || moverRef == null || moverRef.isBlank()
                || !properties.isEncounterEnabled()) {
            return;
        }
        if (!com.holzyn.actor.shared.util.NpcRefs.isNpcRef(moverRef)) {
            return;
        }
        try {
            // Nearby characters along the route; the mover is excluded.
            List<String> nearby = worldMapQueryService.nearbyRefs(projectId, sandboxX, sandboxZ, moverRef, 30);
            if (nearby.isEmpty()) {
                return;
            }
            maybeEncounterWith(projectId, moverRef, nearby, gameSecond);
        } catch (Exception e) {
            log.warn("[途中交互] 触发失败（fail-open 继续走）: ref={} : {}", moverRef, e.getMessage());
        }
    }

    /**
     * Same decision, but the caller already knows who is nearby.
     *
 * <p>Split out: sandbox movement is no longer the only path into the world.
     * NpcMovementService advances the authoritative track (actor_npc_path) in metres and can work
     * out its own neighbours, a space that has nothing in common with the 0..500 sandbox grid.
     * Separating "find who is nearby" from "decide whether to talk" lets both movement engines share
     * one cooldown/budget/async path instead of each keeping its own copy.</p>
     *
     * <p>{@code nearby} is expected to exclude the mover; an empty list does nothing.</p>
     */
    public void maybeEncounterWith(Long projectId, String moverRef, List<String> nearby,
                                   Long gameSecond) {
        if (projectId == null || moverRef == null || moverRef.isBlank()
                || !properties.isEncounterEnabled()) {
            return;
        }
        if (!com.holzyn.actor.shared.util.NpcRefs.isNpcRef(moverRef)) {
            return;
        }
        if (nearby == null || nearby.isEmpty()) {
            return;
        }
        try {
            // One meeting per character per game hour; same tick or inside the window is skipped.
            Long hour = currentGameHour(projectId, gameSecond);
            String key = cooldownKey(projectId, moverRef);
            Long last = lastEncounterHour.get(key);
            int cooldownHours = Math.max(1, properties.getEncounterCooldownGameHours());
            if (last != null && hour != null && hour - last < cooldownHours) {
                log.debug("[途中交互] 冷却期内跳过: project={} ref={} 距上次 {} 游戏小时",
                        projectId, moverRef, hour - last);
                return;
            }
            if (hour != null) {
                lastEncounterHour.put(key, hour);
                enforceCooldownLimit(lastEncounterHour);
            }
            // One meeting per unordered pair per game day: pick the first neighbour this mover has
            // not met today and reserve it before going async, so the reverse direction (B walking
            // past A) cannot fire a second AI call in the same tick window.
            Long day = currentGameDay(projectId, gameSecond);
            String otherRef = reservePair(projectId, moverRef, nearby, day);
            if (otherRef == null) {
                log.debug("[途中交互] 附近角色今日均已相遇，跳过: project={} ref={} nearby={}",
                        projectId, moverRef, nearby.size());
                return;
            }
            // Off the tick thread. A rejected task must give the pair back, otherwise the day is lost.
            String pairKey = pairKey(projectId, moverRef, otherRef);
            try {
                executor.execute(() -> evaluateAsync(projectId, moverRef, otherRef, gameSecond, pairKey, day));
            } catch (RejectedExecutionException rejected) {
                releasePair(pairKey, day);
                log.warn("[途中交互] 执行器拒绝任务，已释放配对预占: ref={} other={}", moverRef, otherRef);
            }
        } catch (Exception e) {
            log.warn("[途中交互] 触发失败（fail-open 继续走）: ref={} : {}", moverRef, e.getMessage());
        }
    }

    // ==================== Async judgement ====================

    /**
     * One light judgement on a virtual thread: render move_encounter, read {greet, stop} back, then
     * broadcast the SSE bubble, persist a move_encounter event and interrupt the walk when stop=true.
     *
     * <p>No transaction anywhere, because the AI call must stay outside one (see the class comment);
     * persistence goes through the repository's short transaction. Any failure fails open, and a
     * judgement that produced nothing hands the pair back so a later hour can retry.</p>
     */
    private void evaluateAsync(Long projectId, String moverRef, String otherRef, Long gameSecond,
                               String pairKey, Long gameDay) {
        boolean produced = false;
        try {
            Long userId = identityPort == null ? 1L : identityPort.currentUserId();
            CharacterProfileView mover = characterQueryPort
                    .profileOf(com.holzyn.actor.shared.util.NpcRefs.idOf(moverRef));
            if (mover == null) {
                return;
            }
            CharacterProfileView other = characterQueryPort
                    .profileOf(com.holzyn.actor.shared.util.NpcRefs.idOf(otherRef));
            String otherName = other == null ? otherRef : other.name();
            String relationHint = relationHint(projectId, mover.characterId(), other);
            String mySituation = mover.currentActivity() == null || mover.currentActivity().isBlank()
                    ? "正赶路" : mover.currentActivity().trim();

            Map<String, Object> ph = new LinkedHashMap<>();
            ph.put("my_name", mover.name());
            ph.put("my_situation", mySituation);
            ph.put("other_name", otherName == null ? otherRef : otherName);
            ph.put("relation_hint", relationHint);
            String prompt = promptCatalog.render(userId, projectId,
                    PromptCatalog.CODE_MOVE_ENCOUNTER, PromptVars.fromMap(ph));
            // Mover-side context: worldview brief plus the mover's core card, added.
            String injected = agentContextPort.worldContextPrefix(projectId, moverRef);
            // Current world dynamics and state, so weather, mood and hunger can sway the answer;
            // missing data yields an empty string and changes nothing.
            String decisionPrefix = agentContextPort.decisionStatePrefix(projectId, moverRef, gameSecond);
            String finalPrompt;
            if (injected.isBlank() && decisionPrefix.isBlank()) {
                finalPrompt = prompt;
            } else {
                StringBuilder sb = new StringBuilder();
                if (!injected.isBlank()) {
                    sb.append(injected);
                }
                if (!decisionPrefix.isBlank()) {
                    if (sb.length() > 0) {
                        sb.append("\n\n");
                    }
                    sb.append(decisionPrefix);
                }
                if (sb.length() > 0) {
                    sb.append("\n\n");
                }
                sb.append(prompt);
                finalPrompt = sb.toString();
            }

            AiChatRequest req = new AiChatRequest(null, List.of(
                    new AiChatRequest.ChatMessage("system", PromptPhrases.JSON_ONLY),
                    new AiChatRequest.ChatMessage("user", finalPrompt)),
                    promptCatalog.temperatureOf(SCENE_MOVE_ENCOUNTER),
                    promptCatalog.maxOutputTokensOf(SCENE_MOVE_ENCOUNTER), true);
            // Scene tier for move_encounter overrides the caller's maxTokens.
            AiChatRequest finalReq = req;
            finalReq = aiRoutePort.applySceneRoute(req, SCENE_MOVE_ENCOUNTER);
            AiChatRequest chatReq = finalReq;
            long startMs = System.currentTimeMillis();
            AiChatResult result = traceContextPort.traceAiCall(
                    SCENE_MOVE_ENCOUNTER, mover.characterId(), () -> aiChatGateway.chatCompletion(
                            userId, projectId, null, chatReq));
            usageMeter.record(new AiUsageRecord(userId, projectId, mover.characterId(),
                    result.providerId(), result.model(),
                    SCENE_MOVE_ENCOUNTER, result.promptTokens(), result.completionTokens(),
                    result.cacheHitTokens(), result.cacheMissTokens(),
                    (int) (System.currentTimeMillis() - startMs)));

            String json = JsonUtil.extractJson(result.content());
            if (json == null) {
                log.warn("[途中交互] AI 未返回有效 JSON（fail-open 继续走）: ref={}", moverRef);
                return;
            }
            JsonNode node = objectMapper.readTree(json);
            String greet = node.path("greet").asText("");
            boolean stop = node.path("stop").asBoolean(false);
            log.info("[途中交互] {} 途中遇到 {}：greet={} stop={}", mover.name(), otherName, greet, stop);
            // SSE npc:encounter carries the greet text; failures are isolated from persistence.
            publishEncounter(projectId, moverRef, otherRef, otherName, greet, stop, gameSecond);
            // Event row, kind=move_encounter; failures are isolated from the rest.
            movementService.publishEncounterEvent(projectId, moverRef, otherRef, otherName, greet, stop, gameSecond);
            produced = true;
            // Only stop=true interrupts the walk; failures are isolated.
            if (stop) {
                try {
                    movementService.cancelMove(projectId, moverRef, gameSecond);
                    log.debug("[途中交互] {} 停下与 {} 搭话（移动打断）", mover.name(), otherName);
                } catch (Exception e) {
                    log.warn("[途中交互] 打断移动失败（隔离继续）: ref={} : {}", moverRef, e.getMessage());
                }
            }
        } catch (Exception e) {
            log.warn("[途中交互] AI 判定失败（fail-open 不交互继续走）: ref={} : {}", moverRef, e.getMessage());
        } finally {
            // A failed judgement must not spend the pair for the whole day: release the reservation
            // so the next hour can try again. Only a published meeting keeps it.
            if (!produced) {
                releasePair(pairKey, gameDay);
            }
        }
    }

    // ==================== Internals ====================

    /** Broadcast npc:encounter; failures never reach the caller. */
    private void publishEncounter(Long projectId, String moverRef, String otherRef, String otherName,
                                  String greet, boolean stop, Long gameSecond) {
        try {
            if (sandboxHub != null) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("npcRef", moverRef);
                m.put("otherRef", otherRef);
                m.put("otherName", otherName);
                m.put("greet", greet);
                m.put("stop", stop);
                m.put("gameSecond", gameSecond);
                sandboxHub.publish(projectId, EVENT_NPC_ENCOUNTER, m);
            }
        } catch (Exception e) {
            log.warn("[途中交互] npc:encounter 广播失败（隔离继续）: ref={} : {}", moverRef, e.getMessage());
        }
    }

    /** Current game hour, from the engine position first; null means unknown (treated as hour 0). */
    private Long currentGameHour(Long projectId, Long gameSecond) {
        if (gameSecond != null) {
            return Math.floorDiv(gameSecond, 3600L);
        }
        try {
            Long sec = worldRuntimePort.currentGameSecond(projectId);
            return sec == null ? null : Math.floorDiv(sec, 3600L);
        } catch (Exception e) {
            log.debug("[途中交互] 引擎时刻读取失败（按未知）: {}", e.getMessage());
        }
        return null;
    }

    /**
     * Current game day, the same divisor the encounter event uses for its daily idempotency key.
     * Null when the clock cannot be read, and then the pair rule is skipped rather than blocking.
     */
    private Long currentGameDay(Long projectId, Long gameSecond) {
        Long hour = currentGameHour(projectId, gameSecond);
        return hour == null ? null : Math.floorDiv(hour, 24L);
    }

    /** Cooldown key: projectId:npcRef. */
    static String cooldownKey(Long projectId, String npcRef) {
        return projectId + ":" + npcRef;
    }

    /**
     * Unordered pair key shared with {@link MovementService}, so the trigger and the event row agree
     * on what "the same pair" means. Both refs are sorted, which also collapses A→B and B→A.
     */
    static String pairKey(Long projectId, String refA, String refB) {
        return projectId + ":" + MovementService.encounterPairKey(refA, refB);
    }

    /**
     * Reserve the first neighbour this mover has not met today, in preference order.
     *
     * <p>A neighbour already met today is skipped rather than treated as the end of the list, so a
     * spent pair never costs the mover an afternoon of encounters. Null day keeps the old behaviour
     * (first neighbour wins) because the pair rule needs a clock. Returns null when every neighbour
     * is spent.</p>
     */
    private String reservePair(Long projectId, String moverRef, List<String> nearby, Long day) {
        for (String candidate : nearby) {
            if (candidate == null || candidate.isBlank() || candidate.equals(moverRef)) {
                continue;
            }
            String key = pairKey(projectId, moverRef, candidate);
            if (day == null) {
                return candidate;
            }
            Long met = lastPairDay.get(key);
            if (met != null && met == day.longValue()) {
                continue;
            }
            lastPairDay.put(key, day);
            enforceCooldownLimit(lastPairDay);
            return candidate;
        }
        return null;
    }

    /** Give back a reservation that produced nothing, so a later hour can retry the same pair. */
    private void releasePair(String key, Long day) {
        if (key != null && day != null) {
            lastPairDay.remove(key, day);
        }
    }

    /** Cap on a cooldown map so a long run cannot grow it without limit. */
    private void enforceCooldownLimit(Map<String, Long> map) {
        if (map.size() > COOLDOWN_CACHE_LIMIT) {
            map.clear();
            log.warn("[途中交互] 冷却 Map 超上限清空（防膨胀）");
        }
    }

    /** Relation hint for the prompt (type plus description); empty when the two are strangers. */
    String relationHint(Long projectId, Long moverId, CharacterProfileView other) {
        if (moverId == null || other == null || other.characterId() == null) {
            return "";
        }
        try {
            for (CharacterRelationView r : characterQueryPort.relationsOfProject(projectId)) {
                if (r == null) {
                    continue;
                }
                boolean involved = (r.fromCharacterId() != null && moverId.equals(r.fromCharacterId())
                        && other.characterId().equals(r.toCharacterId()))
                        || (r.toCharacterId() != null && moverId.equals(r.toCharacterId())
                        && other.characterId().equals(r.fromCharacterId()));
                if (involved) {
                    String type = r.relationType() == null || r.relationType().isBlank()
                            ? "相识" : r.relationType().trim();
                    String desc = r.description() == null || r.description().isBlank()
                            ? "" : "（" + r.description().trim() + "）";
                    return type + desc;
                }
            }
        } catch (Exception e) {
            log.debug("[途中交互] 关系读取失败（按路人）: {}", e.getMessage());
        }
        return "";
    }
}

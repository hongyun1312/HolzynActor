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

package com.holzyn.actor.domain.memory.service;

import com.holzyn.actor.shared.util.TokenEstimator;
import com.holzyn.actor.shared.util.NpcRefs;
import com.holzyn.actor.shared.util.MemoryDedup;
import com.holzyn.actor.shared.util.PromptSections;
import com.holzyn.actor.shared.kernel.SimClock;
import com.holzyn.actor.domain.memory.common.ActorMemoryTypes;
import com.holzyn.actor.domain.memory.entity.ActorMemory;
import com.holzyn.actor.domain.memory.entity.ActorMemoryWorking;
import com.holzyn.actor.domain.memory.repository.ActorMemoryRepository;
import com.holzyn.actor.domain.memory.common.MemoryRecency;
import com.holzyn.actor.shared.port.world.WorldMemoryPort;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import static com.holzyn.actor.domain.memory.service.MemoryInjectionRouter.TIER_HIGH;
import static com.holzyn.actor.domain.memory.service.MemoryInjectionRouter.TIER_LOW;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import com.holzyn.actor.domain.memory.service.AgentMemoryService;
import com.holzyn.actor.domain.memory.service.CoreMemoryService;
import com.holzyn.actor.domain.memory.service.L1FuzzificationService;
import com.holzyn.actor.domain.memory.service.MemoryWorkingService;

/**
 * Scene-aware memory injection: the one entry point that decides which memory tiers a scene gets.
 *
 * Per scene: dialogue takes core + working buffer + scored L2 + world chronicle + earlier summary;
 * decision takes core + scored L2 including reflection insights; perception takes core + working
 * snapshot + relevant L2; reflection takes highly important episodic/semantic rows with
 * stale-flagged ones first.
 *
 * L2 ranking runs on a single weighted score (episodic favours recency, semantic favours relevance,
 * reflection favours importance) so the tiers stop competing on different yardsticks. Public method
 * signatures are unchanged: scattered injection helpers were consolidated onto this class rather
 * than callers being rewritten.
 */
@Slf4j
@Service
public class MemoryInjectorService {

    // ==================== Scene keys ====================

    /** Dialogue scene (roleplay / conversation context). */
    public static final String SCENE_DIALOG = "dialog";
    /** Decision scene (decision service / agent runtime). */
    public static final String SCENE_DECISION = "decision";
    /** Perception scene. */
    public static final String SCENE_PERCEPTION = "perception";
    /** Reflection scene. */
    public static final String SCENE_REFLECTION = "reflection";

    // ==================== Configuration (holzyn.actor.memory.inject.*) ====================

    /** Master switch for injection. */
    @Value("${holzyn.actor.memory.inject.enabled:true}")
    private boolean enabled;

    /** Budget-aware routing; false keeps the legacy static combination for a full rollback. */
    @Value("${holzyn.actor.memory.router.enabled:true}")
    private boolean routerEnabled;

    /** Token budget of the L3 core section. */
    @Value("${holzyn.actor.memory.inject.budget-core-tokens:800}")
    private int budgetCoreTokens;

    /** Token budget of the L1 working buffer. */
    @Value("${holzyn.actor.memory.inject.budget-working-tokens:400}")
    private int budgetWorkingTokens;

    /** Token budget of the L2 long-term section. */
    @Value("${holzyn.actor.memory.inject.budget-l2-tokens:1200}")
    private int budgetL2Tokens;

    /** Row cap of the character-level L2 section (applied before the token budget). */
    @Value("${holzyn.actor.memory.inject.l2-top-k:8}")
    private int l2TopK;

    /** Row cap of the project-level chronicle section. */
    @Value("${holzyn.actor.memory.inject.project-top-k:4}")
    private int projectTopK;

    /** Row cap of the L1 working buffer. */
    @Value("${holzyn.actor.memory.inject.working-top-k:5}")
    private int workingTopK;

    /** Half-life of the exponential recency decay, in hours (same yardstick as the memory service). */
    @Value("${holzyn.actor.memory.recency-decay-hours:24}")
    private int recencyDecayHours;

    /** Recency reference: event time (default) or last retrieval time (same yardstick as the memory service). */
    @Value("${holzyn.actor.memory.recency-basis:event}")
    private String recencyBasis;

    /** Overlap threshold above which a memory is treated as already present. */
    @Value("${holzyn.actor.memory.dedup-threshold:0.6}")
    private double dedupThreshold;

    /** Episodic weights: importance, recency, relevance. */
    @Value("${holzyn.actor.memory.inject.weight-episodic-imp:2}")
    private double weightEpisodicImp;
    @Value("${holzyn.actor.memory.inject.weight-episodic-rec:3.5}")
    private double weightEpisodicRec;
    @Value("${holzyn.actor.memory.inject.weight-episodic-rel:1.5}")
    private double weightEpisodicRel;

    /** Semantic weights: importance, recency, relevance. */
    @Value("${holzyn.actor.memory.inject.weight-semantic-imp:2}")
    private double weightSemanticImp;
    @Value("${holzyn.actor.memory.inject.weight-semantic-rec:2}")
    private double weightSemanticRec;
    @Value("${holzyn.actor.memory.inject.weight-semantic-rel:3}")
    private double weightSemanticRel;

    /** Reflection weights: importance, recency, relevance. */
    @Value("${holzyn.actor.memory.inject.weight-reflection-imp:3}")
    private double weightReflectionImp;
    @Value("${holzyn.actor.memory.inject.weight-reflection-rec:2}")
    private double weightReflectionRec;
    @Value("${holzyn.actor.memory.inject.weight-reflection-rel:1}")
    private double weightReflectionRel;

    // ==================== Collaborators (repository and clock are constructor args; L3/L1 optional) ====================

    private final ActorMemoryRepository memoryRepository;
    private final SimClock simClock;

    /** L3 core memory service (optional). */
    @Autowired(required = false)
    private CoreMemoryService coreService;

    /** L1 working memory service (optional). */
    @Autowired(required = false)
    private MemoryWorkingService workingService;

    /**
     * Project-level memory: chronicle news plus entity state changes. Null when the provider module
     * is not assembled, which keeps the behaviour identical to before it existed.
     */
    private final WorldMemoryPort worldMemoryPort;

    /** Token budget shared by the world news and world changes sections. */
    @Value("${holzyn.actor.memory.inject.budget-world-tokens:300}")
    private int budgetWorldTokens;

    /** Budget-aware router; null falls back to the legacy static combination. */
    @Autowired(required = false)
    private MemoryInjectionRouter router;

    /** L1 fuzzification engine used to mark half-remembered items. */
    @Autowired(required = false)
    private L1FuzzificationService fuzzService;

    /** Embedding service for the L1 hybrid retrieval; null means Dice overlap only. */
    @Autowired(required = false)
    private MemoryVectorService memoryVectorService;

    /** L3 core memory repository (optional). */
    @Autowired(required = false)
    private com.holzyn.actor.domain.memory.repository.ActorCoreMemoryRepository coreRepository;

    /**
     * Constructor keeps only the repository and the clock; the L3/L1 services are field-injected so
     * existing unit tests keep their construction sites.
     */
    public MemoryInjectorService(ActorMemoryRepository memoryRepository, SimClock simClock,
                                 WorldMemoryPort worldMemoryPort) {
        this.memoryRepository = memoryRepository;
        this.simClock = simClock;
        this.worldMemoryPort = worldMemoryPort;
    }

    // ==================== Scene-aware entry points ====================

    /**
     * Assemble the injection for a scene and return the structured result (section texts, hits,
     * budget statistics).
     *
     * @param projectId    project id
     *
     * @param characterRef unified character reference ({@code npc:{actor_profile.id}})
     *
     * @param scenario     dialog / decision / perception / reflection
     *
     * @param query        retrieval query (situation text for decision and perception; may be empty
     *                     for dialogue)
     *
     * @param excludeTexts history window used to drop memories already in the prompt (nullable)
     *
     * @return injection result; empty when the switch is off or an argument is missing
     */
    public InjectionResult build(Long projectId, String characterRef, String scenario,
                                 String query, List<String> excludeTexts) {
        return build(projectId, characterRef, scenario, query, null, excludeTexts);
    }

    /**
     * Assemble the injection for a scene.
     *
     * With routing on (the default), the router decides the tier from the scene, rules and the
     * character's attention, ranks the L1 rows with the fuzzification signal, and truncates by row
     * quota; with routing off the legacy static combination runs unchanged.
     *
     * An empty query is replaced by the character's current focus and a missing urgency by the
     * composite situational urgency, so tier decisions stop being made on a constant input. An
     * explicitly supplied query or urgency always wins, which is how a caller pins them.
     */
    public InjectionResult build(Long projectId, String characterRef, String scenario,
                                 String query, Integer urgency, List<String> excludeTexts) {
        if (!enabled || projectId == null || characterRef == null || characterRef.isBlank()) {
            return InjectionResult.empty(scenario);
        }
        if (routerEnabled && router != null) {
            try {
                String ref = characterRef.trim();
                String q = (query == null || query.isBlank()) ? router.recentContextQuery(projectId, ref) : query;
                Integer u = urgency != null ? urgency : router.situationalUrgency(projectId, ref, scenario);
                return buildRouted(projectId, ref, scenario, q, u, excludeTexts);
            } catch (Exception e) {
                log.warn("[记忆注入] 路由组装失败（回退静态组合）: {}", e.getMessage());
            }
        }
        return buildLegacy(projectId, characterRef, scenario, query, excludeTexts);
    }

    /**
     * Degraded world-clock read: returns {@code null} instead of throwing.
     *
     * {@code SimClock} deliberately throws when it cannot answer, while the injection side wants
     * "no time reference means no time-dependent decision". Both conventions are right; joining
     * them in one place stops the old split where half the components read the engine clock and
     * half the flowing clock.
     */
    private Long gameHourAtOrNull(Long projectId, LocalDateTime at) {
        if (simClock == null || projectId == null || at == null) {
            return null;
        }
        try {
            return simClock.gameHourAt(projectId, at);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * Legacy static combination, kept as the rollback path when routing is disabled.
     */
    private InjectionResult buildLegacy(Long projectId, String characterRef, String scenario,
                                        String query, List<String> excludeTexts) {
        String ref = characterRef.trim();
        String sc = scenario == null || scenario.isBlank() ? SCENE_DIALOG : scenario.trim();
        Long nowGameHour = gameHourAtOrNull(projectId, LocalDateTime.now());
        Map<String, Segment> segments = new LinkedHashMap<>();

        // L3 core is always present; dialogue receives the memory block through this section, while
        // perception and decision reach it through the perception block.
        appendCore(projectId, ref, segments);

        if (SCENE_DIALOG.equals(sc)) {
            // Dialogue: core, working buffer, scored L2, chronicle, world news and changes, summary.
            appendWorking(projectId, ref, segments);
            appendL2(projectId, ref, query, excludeTexts, true, nowGameHour, segments);
            appendProject(projectId, segments);
            appendWorldNews(projectId, segments);
            appendWorldDynamics(projectId, ref, segments);
            appendSummary(projectId, ref, segments);
        } else if (SCENE_DECISION.equals(sc)) {
            // Decision: core plus scored L2 including reflection insights.
            appendL2(projectId, ref, query, excludeTexts, true, nowGameHour, segments);
        } else if (SCENE_PERCEPTION.equals(sc)) {
            // Perception: core, working snapshot, relevant L2.
            appendWorking(projectId, ref, segments);
            appendL2(projectId, ref, query, excludeTexts, true, nowGameHour, segments);
        } else if (SCENE_REFLECTION.equals(sc)) {
            // Reflection: highly important episodic and semantic rows, stale ones first.
            appendReflectionInput(projectId, ref, segments);
        }
        return InjectionResult.from(segments, sc);
    }

    /**
     * Query-aware, budget-aware routing.
     *
     * Order: tier decision (model plus rule fallback) → tier quota → priority truncation (clear L1
     * before fuzzy L1 before L2 before L3 consolidation) → fuzzy ranking, down-weighting and
     * marking → retrieval counters → routing trace.
     */
    private InjectionResult buildRouted(Long projectId, String characterRef, String scenario,
                                        String query, Integer urgency, List<String> excludeTexts) {
        String ref = characterRef.trim();
        String sc = scenario == null || scenario.isBlank() ? SCENE_DIALOG : scenario.trim();
        Long nowGameHour = gameHourAtOrNull(projectId, LocalDateTime.now());
        // Tier decision: model judgement with a rule fallback. The call carries the character
        // reference so the request is prefixed with the usual memory chain sections.
        String tier = router.determineTier(projectId, ref, sc, query, urgency);
        // Attention weighting nudges the tier: a focused character gets a more generous recall
        // budget, a dormant one only recent items. No signal means no change.
        tier = router.adjustTierByAttention(projectId, ref, tier);
        String reason = aiTierReason(projectId, sc, query, urgency);
        int budget = Integer.MAX_VALUE; // Row quotas are enforced; there is no hard token ceiling.
        // Row quota per tier: L1 clear rows and L2 top-K scale with attention
        // (focus 5/4, ambient 4/3, dormant 2/2); no signal falls back to the existing 5/3.
        int attL1Cap = router.attentionTopKByTier(projectId, ref, "l1", 5);
        int attL2TopK = router.attentionTopKByTier(projectId, ref, "l2", 3);
        Map<String, Segment> segments = new LinkedHashMap<>();
        Map<String, MemoryInjectionRouter.LayerStat> layers = new LinkedHashMap<>();
        int used = 0;
        // L3 core is always present; its row count is bounded by the core renderer, not by tokens.
        appendCore(projectId, ref, segments);
        if (segments.containsKey("core")) {
            used += segments.get("core").tokens();
            layers.put("core", new MemoryInjectionRouter.LayerStat("L3核心", 1, segments.get("core").tokens()));
        }
        // L1 short-term: a low tier takes clear rows only (at most three), the mid tier takes clear
        // rows, the high tier adds fuzzy rows at a discount. Row quota, no token ceiling.
        List<MemoryInjectionRouter.L1Candidate> l1 = router.scoreL1(projectId, ref, query);
        List<MemoryInjectionRouter.L1Candidate> clear = new ArrayList<>();
        List<MemoryInjectionRouter.L1Candidate> fuzzy = new ArrayList<>();
        for (MemoryInjectionRouter.L1Candidate c : l1) {
            if (c.fuzzy()) {
                fuzzy.add(c);
            } else {
                clear.add(c);
            }
        }
        List<MemoryInjectionRouter.L1Candidate> l1Chosen = new ArrayList<>();
        if (!TIER_LOW.equals(tier)) {
            l1Chosen.addAll(clear);
            if (TIER_HIGH.equals(tier)) {
                l1Chosen.addAll(fuzzy); // fuzzy rows enter at a discount (1 - fuzz)
            }
        } else {
            l1Chosen.addAll(clear);
        }
        if (!l1Chosen.isEmpty()) {
            int l1Tokens = 0;
            List<HitVO> l1Hits = new ArrayList<>();
            StringBuilder sb = new StringBuilder(MemoryVoice.SECTION_SHORT_TERM);
            int addedL1 = 0;
            // Row quota: the L1 section total (clear plus fuzzy) is capped by the attention tier
            // (focus 5 / ambient 4 / dormant 2; the low tier also keeps the historical three-row
            // rule) so the input stays predictable. Fuzzy rows carry their own cap of three.
            int l1TotalCap = TIER_LOW.equals(tier) ? Math.min(3, attL1Cap) : attL1Cap;
            for (MemoryInjectionRouter.L1Candidate c : l1Chosen) {
                if (addedL1 >= l1TotalCap) {
                    break; // attention-tier row quota
                }
                if (c.fuzzy() && addedL1 - countClear(l1Chosen) >= 3) {
                    break; // fuzzy rows: at most three
                }
                int tokens = TokenEstimator.estimateTokens(c.content());
                // No "[clear]/[fuzzy]" tag: it carries no information, and fuzzy rows already say
                // so. Dropping it saves a few characters per row and keeps the format uniform.
                String mark = c.fuzzy() ? " (not remembered clearly)" : "";
                sb.append("\n- ").append(c.content()).append(mark);
                l1Tokens += tokens;
                l1Hits.add(new HitVO(c.memoryWorkingId(), "l1-short-term", 1,
                        c.content(), round(c.relevance()), c.fuzzy(), tokens));
                // 检索标记（反复被检索=重要 → 蒸馏触发）
                router.markRetrieved(c.memoryWorkingId());
                addedL1++;
            }
            if (addedL1 > 0) {
                segments.put("l1", new Segment("l1", PromptSections.SHORT_TERM_MEMORY + "L1",
                        sb.toString().trim(), l1Tokens, l1Hits));
                used += l1Tokens;
                layers.put("l1", new MemoryInjectionRouter.LayerStat("L1短期", addedL1, l1Tokens));
            }
        }
        // L2 semantic rows: mid and high tiers only, row quota from the attention tier.
        if (!TIER_LOW.equals(tier)) {
            // High tier keeps at least three rows; otherwise the attention tier decides.
            int l2TopK = TIER_HIGH.equals(tier) ? Math.max(attL2TopK, 3) : attL2TopK;
            appendL2(projectId, ref, query, excludeTexts, true, nowGameHour, segments, Integer.MAX_VALUE, l2TopK);
            if (segments.containsKey("l2")) {
                used += segments.get("l2").tokens();
                layers.put("l2", new MemoryInjectionRouter.LayerStat("L2语义", segments.get("l2").hits().size(),
                        segments.get("l2").tokens()));
            }
        }
        // L3 consolidation, the persona-level summary: high tier only.
        if (TIER_HIGH.equals(tier) && coreRepository != null) {
            appendL3Consolidated(projectId, ref, Integer.MAX_VALUE, segments);
            if (segments.containsKey("l3c")) {
                used += segments.get("l3c").tokens();
                layers.put("l3c", new MemoryInjectionRouter.LayerStat("L3巩固", segments.get("l3c").hits().size(),
                        segments.get("l3c").tokens()));
            }
        }
        // World news and world changes: dialogue only; each provider applies its own row quota.
        if (SCENE_DIALOG.equals(sc)) {
            appendWorldNews(projectId, segments, Integer.MAX_VALUE);
            appendWorldDynamics(projectId, ref, segments, Integer.MAX_VALUE);
            if (segments.containsKey("worldNews") || segments.containsKey("worldDynamics")) {
                int w = (segments.containsKey("worldNews") ? segments.get("worldNews").tokens() : 0)
                        + (segments.containsKey("worldDynamics") ? segments.get("worldDynamics").tokens() : 0);
                layers.put("world", new MemoryInjectionRouter.LayerStat("世界记忆", 1, w));
            }
        }
        // Routing trace, replayed by the debug front end.
        Long gameDay = nowGameHour == null ? null : Math.floorDiv(nowGameHour, 24);
        router.recordTrace(projectId, ref, sc, gameDay, tier, reason, urgency, layers);
        return InjectionResult.from(segments, sc);
    }

    /** Number of clear (non-fuzzy) rows among the chosen L1 candidates. */
    private static int countClear(List<MemoryInjectionRouter.L1Candidate> chosen) {
        int n = 0;
        for (MemoryInjectionRouter.L1Candidate c : chosen) {
            if (!c.fuzzy()) {
                n++;
            }
        }
        return n;
    }

    /** Human-readable reason for the tier decision, shown in the routing trace. */
    private static String aiTierReason(Long projectId, String scenario, String query, Integer urgency) {
        return "urgency=" + (urgency == null ? "-" : urgency) + " scenario=" + scenario;
    }

    /** L3 consolidation section: the persona-level summary. */
    private void appendL3Consolidated(Long projectId, String ref, int budget, Map<String, Segment> segments) {
        try {
            List<com.holzyn.actor.domain.memory.entity.ActorCoreMemory> all = coreRepository
                    .findByProjectIdAndCharacterRefAndDeletedOrderByImportanceDesc(projectId, ref, 0);
            if (all.isEmpty()) {
                return;
            }
            StringBuilder sb = new StringBuilder();
            List<HitVO> hits = new ArrayList<>();
            int tokens = 0;
            for (com.holzyn.actor.domain.memory.entity.ActorCoreMemory c : all) {
                if (c.getBlockKey() == null || !c.getBlockKey().startsWith("consolidated:")) {
                    continue; // only consolidation rows; persona core is injected elsewhere
                }
                if (c.getContent() == null || c.getContent().isBlank()) {
                    continue;
                }
                int t = TokenEstimator.estimateTokens(c.getContent());
                // No hard token ceiling: the whole set is injected.
                if (sb.length() == 0) {
                    sb.append(PromptSections.SETTLED_PATTERNS)
                            .append("What has settled over time into your read of these people and"
                                    + " your own tendencies (a persona-level summary):");
                }
                sb.append("\n- ").append(c.getContent());
                tokens += t;
                hits.add(new HitVO(c.getId(), "l3-consolidated",
                        c.getImportance() == null ? 3 : c.getImportance(),
                        c.getContent(), 0, false, t));
            }
            if (sb.length() > 0) {
                segments.put("l3c", new Segment("l3c", PromptSections.SETTLED_PATTERNS + "L3",
                        sb.toString().trim(), tokens, hits));
            }
        } catch (Exception e) {
            log.warn("[记忆注入] L3 巩固段失败（跳过）: {}", e.getMessage());
        }
    }

    /** L2 section with an explicit row quota (routing path; delegates to the shared builder). */
    private void appendL2(Long projectId, String ref, String query, List<String> excludeTexts,
                          boolean includeReflection, Long nowGameHour, Map<String, Segment> segments,
                          int budget, int topK) {
        int savedBudget = budgetL2Tokens;
        int savedTopK = l2TopK;
        try {
            budgetL2Tokens = budget;
            l2TopK = topK;
            appendL2(projectId, ref, query, excludeTexts, includeReflection, nowGameHour, segments);
        } finally {
            budgetL2Tokens = savedBudget;
            l2TopK = savedTopK;
        }
    }

    /** World news section with an explicit row quota (routing path). */
    private void appendWorldNews(Long projectId, Map<String, Segment> segments, int budget) {
        int saved = budgetWorldTokens;
        try {
            budgetWorldTokens = budget;
            appendWorldNews(projectId, segments);
        } finally {
            budgetWorldTokens = saved;
        }
    }

    /** World changes section with an explicit row quota (routing path). */
    private void appendWorldDynamics(Long projectId, String ref, Map<String, Segment> segments, int budget) {
        int saved = budgetWorldTokens;
        try {
            budgetWorldTokens = budget;
            appendWorldDynamics(projectId, ref, segments);
        } finally {
            budgetWorldTokens = saved;
        }
    }

    /**
     * Render the structured result as one block of text. Empty when nothing was assembled, which
     * lets the caller skip injection and keep the previous behaviour.
     */
    public String render(InjectionResult result) {
        if (result == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (Segment s : result.segments().values()) {
            if (s.text() == null || s.text().isBlank()) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append("\n");
            }
            sb.append(s.text());
        }
        return sb.toString().trim();
    }

    // ==================== Section builders ====================

    /**
     * L3 core section: always-on context rendered by the core memory service.
     */
    private void appendCore(Long projectId, String ref, Map<String, Segment> segments) {
        if (coreService == null) {
            return;
        }
        try {
            String core = coreService.renderCoreSegment(projectId, ref);
            if (core == null || core.isBlank()) {
                return;
            }
            String trimmed = trimToBudget(core, budgetCoreTokens);
            segments.put("core", new Segment("core", "【Core memory】L3", trimmed, TokenEstimator.estimateTokens(trimmed), List.of()));
        } catch (Exception e) {
            log.warn("[记忆注入] L3 核心段失败（跳过）: {}", e.getMessage());
        }
    }

    /**
     * L1 working buffer, rendered by the working memory service.
     */
    private void appendWorking(Long projectId, String ref, Map<String, Segment> segments) {
        if (workingService == null) {
            return;
        }
        try {
            String working = workingService.injectWorkingSegment(projectId, ref, workingTopK);
            if (working == null || working.isBlank()) {
                return;
            }
            String trimmed = trimToBudget(working, budgetWorkingTokens);
            segments.put("working", new Segment("working", PromptSections.WORKING_FOCUS + "L1",
                    trimmed, TokenEstimator.estimateTokens(trimmed), List.of()));
        } catch (Exception e) {
            log.warn("[记忆注入] L1 热缓冲段失败（跳过）: {}", e.getMessage());
        }
    }

    /**
     * L2 long-term section: one weighted score, tier weights, row quota, dedupe and staleness mark.
     *
     * @param includeReflection whether reflection insights join the ranking (decision yes, dialogue
     *                          and perception no)
     */
    private void appendL2(Long projectId, String ref, String query, List<String> excludeTexts,
                          boolean includeReflection, Long nowGameHour, Map<String, Segment> segments) {
        List<ActorMemory> all = loadMemories(projectId, ref);
        if (all.isEmpty()) {
            return;
        }
        List<Scored> scored = new ArrayList<>();
        for (ActorMemory m : all) {
            String type = m.getType();
            boolean eligible = ActorMemoryTypes.TYPE_SEMANTIC.equals(type)
                    || ActorMemoryTypes.TYPE_EPISODIC.equals(type)
                    || (includeReflection && ActorMemoryTypes.TYPE_REFLECTION.equals(type));
            if (!eligible) {
                continue; // plans are not ranked; decisions read the latest plan directly
            }
            LocalDateTime base = MemoryRecency.recencyBase(
                    recencyBasis, m.getCreatedAt(), m.getLastAccessAt());
            double recency = recencyScore(base, LocalDateTime.now(), recencyDecayHours);
            double relevance = (query == null || query.isBlank()) ? 0 : relevanceScore(query, m.getContent());
            double score = weightedScore(type, m.getImportance() == null ? 1 : m.getImportance(), recency, relevance);
            m.setStale(staleFlag(projectId, m, nowGameHour));
            scored.add(new Scored(m, score));
        }
        if (scored.isEmpty()) {
            return;
        }
        // Rank descending, dedupe, then truncate by row quota (there is no token ceiling).
        scored.sort(Comparator.comparingDouble(Scored::score).reversed());
        List<Scored> filtered = new ArrayList<>();
        for (Scored s : scored) {
            if (filterAgainstTexts(s.memory(), excludeTexts, dedupThreshold)) {
                filtered.add(s);
            }
            if (filtered.size() >= l2TopK) {
                break;
            }
        }
        if (filtered.isEmpty()) {
            return;
        }
        // Keep everything: the row quota already bounded the size.
        List<Scored> kept = filtered;
        int totalTokens = 0;
        for (Scored s : kept) {
            totalTokens += TokenEstimator.estimateTokens(s.memory().getContent());
        }
        StringBuilder sb = new StringBuilder();
        sb.append(MemoryVoice.SECTION_LONG_TERM_INJECT);
        List<HitVO> hits = new ArrayList<>();
        for (Scored s : kept) {
            ActorMemory m = s.memory();
            String stale = m.isStale() ? " (possibly outdated; trust the latest situation)" : "";
            sb.append("\n- [importance ").append(m.getImportance()).append("] ")
                    .append(m.getContent()).append(stale);
            hits.add(new HitVO(m.getId(), m.getType(), m.getImportance() == null ? 1 : m.getImportance(),
                    m.getContent(), round(s.score()), m.isStale(), TokenEstimator.estimateTokens(m.getContent())));
        }
        segments.put("l2", new Segment("l2", PromptSections.LONG_TERM_MEMORY + "L2",
                sb.toString().trim(), totalTokens, hits));
    }

    /**
     * 项目级（世界大事记）段：项目级 semantic top-K（所有角色可见，重要度 desc + 较新）。
     */
    private void appendProject(Long projectId, Map<String, Segment> segments) {
        List<ActorMemory> proj = memoryRepository
                .findByProjectIdAndCharacterIdIsNullAndDeletedOrderByCreatedAtDesc(projectId, 0);
        if (proj.isEmpty()) {
            return;
        }
        List<ActorMemory> ranked = rankForInjection(proj, projectTopK);
        if (ranked.isEmpty()) {
            return;
        }
        StringBuilder sb = new StringBuilder();
        sb.append(PromptSections.WORLD_CHRONICLE)
                .append("What has recently happened in this project; every character knows it:");
        List<HitVO> hits = new ArrayList<>();
        int tokens = 0;
        for (ActorMemory m : ranked) {
            sb.append("\n- [importance ").append(m.getImportance()).append("] ").append(m.getContent());
            tokens += TokenEstimator.estimateTokens(m.getContent());
            hits.add(new HitVO(m.getId(), m.getType(), m.getImportance() == null ? 1 : m.getImportance(),
                    m.getContent(), 0, false, TokenEstimator.estimateTokens(m.getContent())));
        }
        segments.put("project", new Segment("project", PromptSections.WORLD_CHRONICLE + "project",
                sb.toString().trim(), tokens, hits));
    }

    /**
     * 【世界近闻】段：编年史最近 K 条（世界公共事件，所有角色可见；
     * 委托 WorldMemoryService.recentChronicleSegment，token 预算截断）。
     */
    private void appendWorldNews(Long projectId, Map<String, Segment> segments) {
        if (worldMemoryPort == null) {
            return;
        }
        try {
            String news = worldMemoryPort.recentChronicleSegment(projectId, 0);
            if (news == null || news.isBlank()) {
                return;
            }
            String trimmed = trimToBudget(news, budgetWorldTokens);
            segments.put("worldNews", new Segment("worldNews", PromptSections.WORLD_NEWS + "project",
                    trimmed, TokenEstimator.estimateTokens(trimmed), List.of()));
        } catch (Exception e) {
            log.warn("[记忆注入] 世界近闻段失败（跳过）: {}", e.getMessage());
        }
    }

    /**
     * 【世界动态】段：相关实体状态变化（nearby 过滤——按注入角色的
     * 所在地/关系网过滤，普通 NPC 仅注入其归属地实体；委托 WorldMemoryService.entityDynamicsSegment）。
     */
    private void appendWorldDynamics(Long projectId, String ref, Map<String, Segment> segments) {
        if (worldMemoryPort == null) {
            return;
        }
        try {
            String dynamics = worldMemoryPort.entityDynamicsSegment(projectId, ref, 0);
            if (dynamics == null || dynamics.isBlank()) {
                return;
            }
            String trimmed = trimToBudget(dynamics, budgetWorldTokens);
            segments.put("worldDynamics", new Segment("worldDynamics", PromptSections.WORLD_CHANGES + "entities",
                    trimmed, TokenEstimator.estimateTokens(trimmed), List.of()));
        } catch (Exception e) {
            log.warn("[记忆注入] 世界动态段失败（跳过）: {}", e.getMessage());
        }
    }

    /**
     * 过往对话摘要段（S2 窗口压缩承接）：取该角色最近一条会话摘要。
     */
    private void appendSummary(Long projectId, String ref, Map<String, Segment> segments) {        try {
            List<ActorMemory> summaries = memoryRepository
                    // ：npc:{id} 不再编码类型，此处按意图 A 处理——解析 actor_profile.id 统一走 NpcRefs.idOf
                    .findSummariesByProjectIdAndCharacterId(projectId, NpcRefs.idOf(ref));
            if (summaries.isEmpty()) {
                return;
            }
            String content = summaries.get(0).getContent();
            if (content == null || content.isBlank()) {
                return;
            }
            String text = PromptSections.EARLIER_TALK + content;
            segments.put("summary", new Segment("summary", PromptSections.EARLIER_TALK + "L2", text,
                    TokenEstimator.estimateTokens(text), List.of()));
        } catch (Exception e) {
            log.warn("[记忆注入] 过往摘要段失败（跳过）: {}", e.getMessage());
        }
    }

    /**
     * 反思输入段（§9.4）：L2 高重要 episodic+semantic top-N（staleness 优先复核）+ 反思洞察。
     * <p>反思输入不按严格 token 预算（反思 Prompt 自身有 recent-memories 条数上限），
     * 按「重要度 desc + 较新优先」取（对齐既有 ReflectionService.recentMemories 口径）。</p>
     */
    private void appendReflectionInput(Long projectId, String ref, Map<String, Segment> segments) {
        List<ActorMemory> all = loadMemories(projectId, ref);
        if (all.isEmpty()) {
            return;
        }
        Long nowGameHour = gameHourAtOrNull(projectId, LocalDateTime.now());
        List<ActorMemory> eligible = new ArrayList<>();
        for (ActorMemory m : all) {
            String type = m.getType();
            if (ActorMemoryTypes.TYPE_SEMANTIC.equals(type) || ActorMemoryTypes.TYPE_EPISODIC.equals(type)
                    || ActorMemoryTypes.TYPE_REFLECTION.equals(type)) {
                m.setStale(staleFlag(projectId, m, nowGameHour));
                eligible.add(m);
            }
        }
        if (eligible.isEmpty()) {
            return;
        }
        // staleness 优先（反思优先复核被标记事实），再按重要度 desc + 较新
        // （单测抓修：① 原误建空 staleFirst 列表仅对 eligible 排序，反思输入恒 0 命中——改为对副本排序；
        // ② 原链式 .reversed() 会反转整个已累积比较器，致重要度实为升序——改为各子比较器局部反转）
        List<ActorMemory> staleFirst = new ArrayList<>(eligible);
        staleFirst.sort(Comparator
                .comparingInt((ActorMemory m) -> Boolean.compare(m.isStale(), false)).reversed()
                .thenComparing(Comparator
                        .comparingInt((ActorMemory m) -> m.getImportance() == null ? 1 : m.getImportance()).reversed())
                .thenComparing(Comparator
                        .comparing((ActorMemory m) -> m.getCreatedAt(),
                                Comparator.nullsFirst(Comparator.naturalOrder())).reversed()));
        StringBuilder sb = new StringBuilder();
        sb.append(PromptSections.FOR_REFLECTION)
                .append("Recent experience and facts worth reflecting on (items flagged \"possibly"
                        + " outdated\" should be re-checked first):");
        List<HitVO> hits = new ArrayList<>();
        int tokens = 0;
        int n = 0;
        for (ActorMemory m : staleFirst) {
            if (n >= Math.max(1, l2TopK)) {
                break;
            }
            String stale = m.isStale() ? " (possibly outdated; trust the latest situation)" : "";
            sb.append("\n- [importance ").append(m.getImportance()).append("] ")
                    .append(m.getContent()).append(stale);
            tokens += TokenEstimator.estimateTokens(m.getContent());
            hits.add(new HitVO(m.getId(), m.getType(), m.getImportance() == null ? 1 : m.getImportance(),
                    m.getContent(), 0, m.isStale(), TokenEstimator.estimateTokens(m.getContent())));
            n++;
        }
        segments.put("reflection", new Segment("reflection", PromptSections.FOR_REFLECTION + "L2",
                sb.toString().trim(), tokens, hits));
    }

    // ==================== 评分（分层权重，§6.3） ====================

    /**
     * 按类型差异化权重评分（§6.3）：episodic 侧重 recency、semantic 侧重 relevance、reflection 侧重 importance。
     */
    double weightedScore(String type, int importance, double recency, double relevance) {
        if (ActorMemoryTypes.TYPE_EPISODIC.equals(type)) {
            return weightEpisodicImp * importance + weightEpisodicRec * recency + weightEpisodicRel * relevance;
        }
        if (ActorMemoryTypes.TYPE_REFLECTION.equals(type)) {
            return weightReflectionImp * importance + weightReflectionRec * recency + weightReflectionRel * relevance;
        }
        // semantic（默认）
        return weightSemanticImp * importance + weightSemanticRec * recency + weightSemanticRel * relevance;
    }

    /**
     * recency 指数衰减分（0~1，与 AgentMemoryService.recencyScore 同口径）。
     */
    static double recencyScore(LocalDateTime base, LocalDateTime now, int decayHours) {
        if (base == null || now == null) {
            return 0;
        }
        long ageSeconds = Duration.between(base, now).getSeconds();
        if (ageSeconds <= 0) {
            return 1;
        }
        double decaySeconds = Math.max(1, decayHours) * 3600.0;
        return Math.exp(-ageSeconds / decaySeconds);
    }

    /**
     * 文本相关性分（Dice 二元组重叠，无 embedding 降级，与 AgentMemoryService 同口径）。
     */
    static double relevanceScore(String query, String content) {
        if (query == null || query.isBlank() || content == null || content.isBlank()) {
            return 0;
        }
        return MemoryDedup.overlapScore(query, content);
    }

    /**
 * staleness 判定（与 AgentMemoryService.staleFlag 同口径：重要度≥阈值 + 超游戏日未复核）。
     */
    boolean staleFlag(Long projectId, ActorMemory m, Long nowGameHour) {
        if (projectId == null || m == null || nowGameHour == null || simClock == null) {
            return false;
        }
        if (m.getImportance() == null || m.getImportance() < 3) {
            return false;
        }
        String type = m.getType();
        if (!ActorMemoryTypes.TYPE_SEMANTIC.equals(type) && !ActorMemoryTypes.TYPE_EPISODIC.equals(type)) {
            return false;
        }
        LocalDateTime base = m.getLastAccessAt() != null ? m.getLastAccessAt() : m.getCreatedAt();
        if (base == null) {
            return false;
        }
        Long baseGameHour = gameHourAtOrNull(projectId, base);
        if (baseGameHour == null) {
            return false;
        }
        long nowDay = Math.floorDiv(nowGameHour, 24);
        long baseDay = Math.floorDiv(baseGameHour, 24);
        return MemoryRecency.staleByGameDays(baseDay, nowDay, 3);
    }

    /**
     * 注入去重：记忆与历史窗口文本重叠度 ≥ 阈值则剔除。
     */
    static boolean filterAgainstTexts(ActorMemory m, List<String> excludeTexts, double threshold) {
        if (m == null || excludeTexts == null || excludeTexts.isEmpty()) {
            return true;
        }
        String content = m.getContent();
        if (content == null) {
            return false;
        }
        for (String t : excludeTexts) {
            if (t != null && !t.isBlank()
                    && MemoryDedup.overlapScore(content, t) >= threshold) {
                return false;
            }
        }
        return true;
    }

    /**
     * 按 token 预算截断文本（超预算从尾部截断；预算下限保护防空）。
 * <p> 决策：不设字数硬边界——本方法保持签名与调用点不变，
     * 但恒等返回原文（不再截断），确保 AI 请求输入完整。</p>
     */
    static String trimToBudget(String text, int budget) {
        return text == null ? "" : text;
    }

    // ==================== 私有辅助 ====================

    /**
     * 加载某角色全部记忆（双轨并入仅 character_id 存量）。
     */
    private List<ActorMemory> loadMemories(Long projectId, String characterRef) {
        List<ActorMemory> out = new ArrayList<>(memoryRepository
                .findByProjectIdAndCharacterRefAndDeletedOrderByCreatedAtDesc(projectId, characterRef, 0));
        // ：npc:{id} 不再编码类型，此处按意图 A 处理——解析 actor_profile.id 统一走 NpcRefs.idOf
        Long charId = NpcRefs.idOf(characterRef);
        if (charId != null) {
            List<ActorMemory> legacy = memoryRepository
                    .findByProjectIdAndCharacterIdAndTypeInAndDeletedOrderByCreatedAtDesc(
                            projectId, charId, List.of(ActorMemoryTypes.TYPE_SEMANTIC, ActorMemoryTypes.TYPE_EPISODIC), 0);
            java.util.Set<Long> seen = new java.util.HashSet<>();
            for (ActorMemory m : out) {
                if (m.getId() != null) {
                    seen.add(m.getId());
                }
            }
            for (ActorMemory m : legacy) {
                if (m.getId() == null || !seen.contains(m.getId())) {
                    out.add(m);
                }
            }
        }
        return out;
    }

    /**
     * 按「重要度 desc + 较新优先」排序取 top-K（降级兜底 / 项目级大事记排序）。
     */
    static List<ActorMemory> rankForInjection(List<ActorMemory> all, int topK) {
        if (all == null || all.isEmpty() || topK <= 0) {
            return List.of();
        }
        List<ActorMemory> sorted = new ArrayList<>(all);
        sorted.sort(Comparator
                .comparingInt((ActorMemory m) -> m.getImportance() == null ? 1 : m.getImportance()).reversed()
                .thenComparing(Comparator.comparing((ActorMemory m) -> m.getCreatedAt(),
                        Comparator.nullsFirst(Comparator.naturalOrder())).reversed()));
        return sorted.size() <= topK ? sorted : new ArrayList<>(sorted.subList(0, topK));
    }

    /** 数值保留 2 位小数（得分展示）。 */
    private static double round(double v) {
        return Math.round(v * 100d) / 100d;
    }

    // ==================== 内部记录 ====================

    /** 注入结果：各段 + 场景（空结果=无内容）。 */
    public record InjectionResult(Map<String, Segment> segments, String scenario) {
        /** 空结果（注入器不可用/无内容时使用）。 */
        public static InjectionResult empty(String scenario) {
            return new InjectionResult(Map.of(), scenario);
        }

        static InjectionResult from(Map<String, Segment> segments, String scenario) {
            return new InjectionResult(segments, scenario);
        }

        /** 总 token 估算（各段合计）。 */
        public int totalTokens() {
            int total = 0;
            for (Segment s : segments.values()) {
                total += s.tokens();
            }
            return total;
        }
    }

    /** 注入段（键/标题/文本/token/命中记忆）。 */
    public record Segment(String key, String title, String text, int tokens, List<HitVO> hits) {
    }

    /** 命中记忆 VO（预览展示：id/type/重要度/内容/得分/过时标记/token）。 */
    public record HitVO(Long id, String type, int importance, String content, double score,
                        boolean stale, int tokens) {
    }

    /** 评分记录。 */
    private record Scored(ActorMemory memory, double score) {
    }
}

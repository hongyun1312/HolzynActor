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

package com.holzyn.actor.app.wiring;

import com.holzyn.actor.shared.port.decision.DecisionGatePort;
import com.holzyn.actor.domain.growth.space.GrowthSpace;
import com.holzyn.actor.domain.growth.space.GrowthSpaceParse;
import com.holzyn.actor.domain.growth.space.GrowthSpaceService;
import com.holzyn.actor.domain.growth.space.SocialGatheringService;
import com.holzyn.actor.domain.growth.space.SpaceDecisionCandidates;
import com.holzyn.actor.domain.growth.space.SpaceDecisionServiceUtils;
import com.holzyn.actor.domain.growth.space.SpaceNeedSnapshot;
import com.holzyn.actor.domain.growth.space.SpacePreconditionEvaluator;
import com.holzyn.actor.domain.growth.space.SpaceTriggerJudge;
import com.holzyn.actor.domain.growth.stage.GrowthStage;
import com.holzyn.actor.domain.npc.physio.PhysioNeedService;
import com.holzyn.actor.domain.npc.profile.entity.ActorCharacter;
import com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository;
import com.holzyn.actor.domain.npc.state.config.NpcStateProperties;
import com.holzyn.actor.domain.npc.state.entity.ActorNpcState;
import com.holzyn.actor.domain.npc.state.repository.ActorNpcStateRepository;
import com.holzyn.actor.domain.npc.state.service.NpcActivityStateService;
import com.holzyn.actor.domain.npc.state.service.NpcStateService;
import com.holzyn.actor.shared.dto.map.MapPlaceView;
import com.holzyn.actor.shared.dto.agent.SpaceChoiceView;
import com.holzyn.actor.shared.dto.agent.SpaceDecisionQuery;
import com.holzyn.actor.shared.dto.agent.SpacePickQuery;
import com.holzyn.actor.shared.dto.agent.SpacePickView;
import com.holzyn.actor.shared.port.map.SpatialQueryPort;
import com.holzyn.actor.shared.port.agent.SpaceDecisionPort;
import com.holzyn.actor.shared.port.world.WorldClockReadPort;
import com.holzyn.actor.shared.port.world.WorldPerceptionPort;
import com.holzyn.actor.shared.util.NpcRefs;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Transitional implementation of the growth space decision port (finalized when the growth artifact is
 * completed).
 *
 * It moves the whole space path of the legacy NpcStateService here unchanged: ensureSpace, parse the space document,
 * assemble candidates, merge social and physiological candidates, build the precondition context, decide, and pick
 * the winner. The path is moved as one piece rather than split into five contracts because the five intermediate steps
 * pass growth-internal structures, namely the space document, the precondition context, and the candidate records,
 * and splitting them would copy the most important knowledge, which is their order, back into npc.
 *
 * Importing npc entities and repositories is allowed here because the transition package is the adapter layer used
 * while code is being moved, as the transition section of module-dependencies.yaml describes, and it does not count
 * against the module coupling budget. Its job is precisely to connect a chain of cross-module calls by borrowing the
 * implementations on both sides. When deletes legacy this path returns in the form of growth reading character
 * state on its own.
 *
 * Zero blocking: every layer of the original implementation returns null on failure and falls back to the programmatic
 * candidate set, and that semantics is preserved here with a single warn log at the outermost layer.
 */
public class SpaceDecisionPortAdapter implements SpaceDecisionPort {

    private static final Logger log = LoggerFactory.getLogger(SpaceDecisionPortAdapter.class);

    private final ObjectProvider<GrowthSpaceService> growthSpaceProvider;

    private final ObjectProvider<SocialGatheringService> socialGatheringProvider;

    private final ObjectProvider<DecisionGatePort> decisionGateProvider;

    private final ObjectProvider<ActorCharacterRepository> characterRepositoryProvider;

    private final ObjectProvider<NpcStateService> npcStateServiceProvider;

    private final ObjectProvider<NpcActivityStateService> activityServiceProvider;

    private final ObjectProvider<NpcStateProperties> statePropertiesProvider;

    private final ObjectProvider<SpatialQueryPort> mapQueryProvider;

    private final ObjectProvider<WorldPerceptionPort> environmentProvider;

    private final ObjectProvider<WorldClockReadPort> clockProvider;

    private final ObjectProvider<SpaceTriggerJudge> triggerJudgeProvider;

    private final ObjectProvider<ActorNpcStateRepository> stateRepositoryProvider;

    private final ObjectProvider<com.holzyn.actor.shared.port.map.MapQueryPort> sandboxProvider;

    /**
 * Deterministic random source (blueprint section 4.6 and P150).
     *
     * This adapter is the layer where the project id, the character id, and the game second are visible at the same
     * time, so the random source is derived once here and handed to lowCandidates on the npc side. Before this change
     * an inline new Random() made the order of physiological candidates a character received on the same day
     * unreproducible.
     */
    private final com.holzyn.actor.shared.kernel.DeterministicRandom deterministicRandom;

    /**
     * Creates the adapter with providers for the growth space service, the social gathering candidates, the decision
     * gate, the character repository, the NPC state service, the activity state service, the state properties, the map
     * query port, the environment context, the world clock read port, the space trigger judge, the state repository,
     * and the sandbox state read port used for candidate distance labels. Every provider may be absent, in which case
     * the corresponding step is skipped.
     */
    public SpaceDecisionPortAdapter(ObjectProvider<GrowthSpaceService> growthSpaceProvider,
                                    ObjectProvider<SocialGatheringService> socialGatheringProvider,
                                    ObjectProvider<DecisionGatePort> decisionGateProvider,
                                    ObjectProvider<ActorCharacterRepository> characterRepositoryProvider,
                                    ObjectProvider<NpcStateService> npcStateServiceProvider,
                                    ObjectProvider<NpcActivityStateService> activityServiceProvider,
                                    ObjectProvider<NpcStateProperties> statePropertiesProvider,
                                    ObjectProvider<SpatialQueryPort> mapQueryProvider,
                                    ObjectProvider<WorldPerceptionPort> environmentProvider,
                                    ObjectProvider<WorldClockReadPort> clockProvider,
                                    ObjectProvider<SpaceTriggerJudge> triggerJudgeProvider,
                                    ObjectProvider<ActorNpcStateRepository> stateRepositoryProvider,
                                    ObjectProvider<com.holzyn.actor.shared.port.map.MapQueryPort> sandboxProvider,
                                    com.holzyn.actor.shared.kernel.DeterministicRandom deterministicRandom) {
        this.growthSpaceProvider = growthSpaceProvider;
        this.socialGatheringProvider = socialGatheringProvider;
        this.decisionGateProvider = decisionGateProvider;
        this.characterRepositoryProvider = characterRepositoryProvider;
        this.npcStateServiceProvider = npcStateServiceProvider;
        this.activityServiceProvider = activityServiceProvider;
        this.statePropertiesProvider = statePropertiesProvider;
        this.mapQueryProvider = mapQueryProvider;
        this.environmentProvider = environmentProvider;
        this.clockProvider = clockProvider;
        this.triggerJudgeProvider = triggerJudgeProvider;
        this.stateRepositoryProvider = stateRepositoryProvider;
        this.sandboxProvider = sandboxProvider;
        this.deterministicRandom = deterministicRandom;
    }

    @Override
    public SpaceChoiceView decideCrowdSpace(SpaceDecisionQuery query) {
        GrowthSpaceService growthSpaceService = growthSpaceProvider.getIfAvailable();
        ActorCharacterRepository characterRepository = characterRepositoryProvider.getIfAvailable();
        NpcStateService npcStateService = npcStateServiceProvider.getIfAvailable();
        if (query == null || growthSpaceService == null || characterRepository == null || npcStateService == null) {
            return null;
        }
        Long projectId = query.projectId();
        ActorCharacter npc = characterRepository.findById(query.characterId()).orElse(null);
        if (npc == null || npc.getId() == null) {
            return null;
        }
        try {
            Long gs = query.gameSecond();
            if (gs == null) {
                WorldClockReadPort clock = clockProvider.getIfAvailable();
                gs = clock == null ? null : clock.currentEngineGameSecond(projectId);
            }
            if (gs == null) {
                return null;
            }
            String npcRef = NpcRefs.of(npc.getId());
            ActorNpcState st = npcStateService.ensureState(projectId, NpcRefs.normalizeType(npc.getType()),
                    npcRef, gs);
            if (st == null) {
                return null;
            }
            String currentActivity = currentActivityOf(projectId, npcRef);
            // ensureSpace runs during the decision: a missing space or an expired TTL regenerates it at the
            // configured level of detail, and ordinary NPCs use the ambient AI space tier.
            growthSpaceService.ensureSpace(projectId, npcRef, gs);
            GrowthSpace space = growthSpaceService.currentSpace(projectId, npcRef);
            if (space == null || space.getSpaceJson() == null || space.getSpaceJson().isBlank()) {
                return null;
            }
            GrowthSpaceParse.GrowthSpaceDoc doc = GrowthSpaceParse.parse(space.getSpaceJson());
            if (doc == null || doc.possibleActions() == null || doc.possibleActions().isEmpty()) {
                return null;
            }
            SpacePreconditionEvaluator.Context pctx = preconditionContext(projectId, npc, gs, st);
            MapPlaceView here = placeOf(projectId, npcRef);
            String hereName = here == null ? null : here.name();
            String hereCategory = here == null ? null : here.category();
            List<SpaceDecisionCandidates.SpaceCandidate> candidates = SpaceDecisionCandidates.candidatesFrom(
                    doc, needsOf(st), List.of(), false, currentActivity, hereName, hereCategory);
            List<SpaceDecisionCandidates.SpaceCandidate> extra = new ArrayList<>();
            boolean suppressLight = false;
            SocialGatheringService social = socialGatheringProvider.getIfAvailable();
            if (social != null) {
                List<SpaceDecisionCandidates.SpaceCandidate> socialCandidates = social.candidatesFor(
                        projectId, npc.getLocation(),
                        pctx.presentNames() == null || pctx.presentNames().isEmpty(),
                        engineHourOfDay(projectId));
                if (!socialCandidates.isEmpty()) {
                    extra.addAll(socialCandidates);
                }
            }
            NpcStateProperties props = statePropertiesProvider.getIfAvailable();
            if (props != null && props.getPhysio() != null && props.getPhysio().isEnabled()) {
                Integer hour = (int) Math.floorDiv(gs, 3600L) % 24;
                // the npc side returns a cross-module projection, SpaceCandidateView, which growth folds
                // into the pool through fromView.
                List<com.holzyn.actor.shared.dto.agent.SpaceCandidateView> physio = PhysioNeedService.lowCandidates(
                        st, props.getPhysio(), hour, npcStateService.locationNames(projectId),
                        deterministicRandom.randomOf("npc",
                                "project:" + projectId + ":npc:" + npc.getId(), gs, "npc.physio.low"));
                if (!physio.isEmpty()) {
                    for (com.holzyn.actor.shared.dto.agent.SpaceCandidateView v : physio) {
                        extra.add(SpaceDecisionCandidates.fromView(v));
                    }
                    suppressLight = PhysioNeedService.hasLowNeed(st, props.getPhysio(), hour);
                }
            }
            if (!extra.isEmpty()) {
                candidates = SpaceDecisionCandidates.candidatesFrom(doc, needsOf(st), extra, suppressLight,
                        currentActivity, hereName, hereCategory);
            }
            if (candidates.size() < 2) {
                return null;
            }
            SpaceDecisionCandidates.SpaceCandidate chosen = SpaceDecisionServiceUtils.decide(
                    decisionGateProvider.getIfAvailable(), projectId, npc.getId(), candidates, pctx,
                    npcStateService.buildDecisionCrowdStateText(npc, st, currentActivity,
                            query.environmentText()));
            if (chosen == null) {
                return null;
            }
            return new SpaceChoiceView(chosen.key(), chosen.action(), chosen.target(), chosen.generic());
        } catch (Exception e) {
            log.warn("[状态驱动] 决策模型 空间候选判定失败（回退程序化候选集）: ref=npc:{} : {}",
                    npc.getId(), e.getMessage());
            return null;
        }
    }

    @Override
    public void onEmotionEvaluated(long projectId, String npcRef, String emotionBefore, long gameSecond) {
        SpaceTriggerJudge judge = triggerJudgeProvider.getIfAvailable();
        ActorCharacterRepository repository = characterRepositoryProvider.getIfAvailable();
        ActorNpcStateRepository stateRepository = stateRepositoryProvider.getIfAvailable();
        if (judge == null || repository == null || stateRepository == null || npcRef == null) {
            return;
        }
        try {
            ActorNpcState st = stateRepository.findByProjectIdAndNpcRef(projectId, npcRef).orElse(null);
            if (st == null) {
                return;
            }
            judge.onEmotionEval(projectId, npcRef, emotionBefore, st.getDominantEmotion(),
                    st.getEmotionPleasure(), gameSecond);
        } catch (Exception e) {
            log.debug("[状态] 空间触发判定失败（隔离继续）: ref={} : {}", npcRef, e.getMessage());
        }
    }

    @Override
    public void onRelationJump(long projectId, String npcRef, String oldState, String newState,
                               String changeText, Long gameSecond) {
        SpaceTriggerJudge judge = triggerJudgeProvider.getIfAvailable();
        if (judge == null || npcRef == null) {
            return;
        }
        try {
            judge.onRelationJump(projectId, npcRef, oldState, newState, changeText, gameSecond);
        } catch (Exception e) {
            log.debug("[状态] 关系跳变空间触发失败（隔离继续）: ref={} : {}", npcRef, e.getMessage());
        }
    }

    @Override
    public void evaluateRelationDeltaAsync(Long projectId, String refA, String refB, String eventTitle,
                                           String eventContent, int fallbackDelta, Long gameSecond) {
        SpaceTriggerJudge judge = triggerJudgeProvider.getIfAvailable();
        if (judge == null || projectId == null || refA == null || refB == null) {
            return;
        }
        try {
            judge.evaluateRelationDeltaAsync(projectId, refA, refB, eventTitle, eventContent,
                    fallbackDelta, gameSecond);
        } catch (Exception e) {
            log.debug("[状态] 关系变化量判定失败（隔离继续）: {}~{} : {}", refA, refB, e.getMessage());
        }
    }

    @Override
    public String innerThoughtOf(long projectId, String npcRef) {
        GrowthSpaceService growthSpaceService = growthSpaceProvider.getIfAvailable();
        if (growthSpaceService == null || npcRef == null) {
            return "";
        }
        try {
            GrowthSpace space = growthSpaceService.currentSpace(projectId, npcRef);
            if (space == null || space.getSpaceJson() == null || space.getSpaceJson().isBlank()) {
                return "";
            }
            GrowthSpaceParse.GrowthSpaceDoc doc = GrowthSpaceParse.parse(space.getSpaceJson());
            if (doc == null || doc.inner() == null || doc.inner().dominantThought() == null) {
                return "";
            }
            return doc.inner().dominantThought().trim();
        } catch (Exception e) {
            return "";
        }
    }

    @Override
    public SpacePickView pickSpace(SpacePickQuery query) {
        GrowthSpaceService growthSpaceService = growthSpaceProvider.getIfAvailable();
        ActorCharacterRepository characterRepository = characterRepositoryProvider.getIfAvailable();
        NpcStateService npcStateService = npcStateServiceProvider.getIfAvailable();
        if (query == null || growthSpaceService == null || characterRepository == null
                || npcStateService == null) {
            return SpacePickView.EMPTY;
        }
        ActorCharacter npc = characterRepository.findById(query.characterId()).orElse(null);
        if (npc == null || npc.getId() == null) {
            return SpacePickView.EMPTY;
        }
        try {
            Long projectId = query.projectId();
            String npcRef = NpcRefs.of(npc.getId());
            Long gs = query.gameSecond();
            if (gs == null) {
                WorldClockReadPort clock = clockProvider.getIfAvailable();
                gs = clock == null ? null : clock.currentEngineGameSecond(projectId);
            }
            if (gs == null) {
                return SpacePickView.EMPTY;
            }
            ActorNpcState st = npcStateService.ensureState(projectId, NpcRefs.normalizeType(npc.getType()),
                    npcRef, gs);
            if (st == null) {
                return SpacePickView.EMPTY;
            }
            growthSpaceService.ensureSpace(projectId, npcRef, gs);
            GrowthSpace space = growthSpaceService.currentSpace(projectId, npcRef);
            if (space == null || space.getSpaceJson() == null || space.getSpaceJson().isBlank()) {
                return SpacePickView.EMPTY;
            }
            GrowthSpaceParse.GrowthSpaceDoc doc = GrowthSpaceParse.parse(space.getSpaceJson());
            if (doc == null || doc.possibleActions() == null || doc.possibleActions().isEmpty()) {
                return SpacePickView.EMPTY;
            }
            SpacePreconditionEvaluator.Context pctx = preconditionContext(projectId, npc, gs, st);
            String currentActivity = query.currentActivity() == null || query.currentActivity().isBlank()
                    ? currentActivityOf(projectId, npcRef) : query.currentActivity();
            // Candidate pool: the space document plus the three generic options when there are no extra
            // candidates, plus any extras the caller supplies such as low physiological needs.
            List<SpaceDecisionCandidates.SpaceCandidate> candidates;
            if (query.extraCandidates().isEmpty()) {
                candidates = SpaceDecisionCandidates.candidatesFrom(doc, needsOf(st));
            } else {
                List<SpaceDecisionCandidates.SpaceCandidate> extra = new ArrayList<>();
                for (com.holzyn.actor.shared.dto.agent.SpaceCandidateView v : query.extraCandidates()) {
                    if (v != null) {
                        extra.add(SpaceDecisionCandidates.fromView(v));
                    }
                }
                candidates = SpaceDecisionCandidates.candidatesFrom(doc, needsOf(st), extra,
                        query.suppressLight());
            }
            if (candidates.size() < 2) {
                return SpacePickView.EMPTY;
            }
            // Social gathering candidates: being alone, not late at night, and not at a social centre enables
            // migration candidates such as going to sit in the teahouse. This block used to hang only on the crowd
            // path, decideCrowdSpace, so a character that took pickSpace never received it and residents drifted
            // toward busy places only while crowd scheduling was enabled, which was measured at zero times across
            // four game days.
            SocialGatheringService social = socialGatheringProvider.getIfAvailable();
            if (social != null) {
                List<SpaceDecisionCandidates.SpaceCandidate> socialCandidates = social.candidatesFor(
                        projectId, npc.getLocation(),
                        pctx.presentNames() == null || pctx.presentNames().isEmpty(),
                        engineHourOfDay(projectId));
                if (!socialCandidates.isEmpty()) {
                    List<SpaceDecisionCandidates.SpaceCandidate> extraAll = new ArrayList<>();
                    for (com.holzyn.actor.shared.dto.agent.SpaceCandidateView v : query.extraCandidates()) {
                        if (v != null) {
                            extraAll.add(SpaceDecisionCandidates.fromView(v));
                        }
                    }
                    extraAll.addAll(socialCandidates);
                    candidates = SpaceDecisionCandidates.candidatesFrom(doc, needsOf(st), extraAll,
                            query.suppressLight());
                }
            }
            candidates = enrichWithDistance(projectId, npcRef, candidates);
            String stateText = query.stateText() == null || query.stateText().isBlank()
                    ? npcStateService.buildDecisionCrowdStateText(npc, st, currentActivity, null)
                    : query.stateText();
            List<String> considered = new ArrayList<>();
            for (SpaceDecisionCandidates.SpaceCandidate c : candidates) {
                if (c.action() != null && !c.action().isBlank()) {
                    considered.add(c.action());
                }
            }
            SpaceDecisionCandidates.SpaceCandidate chosen = SpaceDecisionServiceUtils.decide(
                    decisionGateProvider.getIfAvailable(), projectId, npc.getId(), candidates, pctx, stateText);
            if (chosen == null) {
                return new SpacePickView(null, considered, candidates.size());
            }
            return new SpacePickView(
                    new SpaceChoiceView(chosen.key(), chosen.action(), chosen.target(), chosen.generic()),
                    considered, candidates.size());
        } catch (Exception e) {
            log.warn("[状态驱动] 空间候选挑选失败（回退程序化候选集）: ref=npc:{} : {}",
                    npc.getId(), e.getMessage());
            return SpacePickView.EMPTY;
        }
    }

    /**
     * Annotates candidates with distances, appending the near, medium, or far band to candidates that carry a target
     * location. Candidates are returned unchanged when the coordinates or the map are unavailable.
     */
    private List<SpaceDecisionCandidates.SpaceCandidate> enrichWithDistance(
            Long projectId, String npcRef, List<SpaceDecisionCandidates.SpaceCandidate> candidates) {
        SpatialQueryPort spatial = mapQueryProvider.getIfAvailable();
        com.holzyn.actor.shared.port.map.MapQueryPort sandbox = sandboxProvider.getIfAvailable();
        if (spatial == null || sandbox == null || candidates == null || candidates.isEmpty()) {
            return candidates;
        }
        try {
            com.holzyn.actor.shared.dto.map.SandboxStateView st = sandbox.sandboxStateOf(projectId, npcRef).orElse(null);
            if (st == null || st.posX() == null || st.posZ() == null) {
                return candidates;
            }
            List<SpaceDecisionCandidates.SpaceCandidate> out = new ArrayList<>(candidates.size());
            for (SpaceDecisionCandidates.SpaceCandidate c : candidates) {
                if (c == null || c.generic() || c.target() == null || c.target().isBlank()) {
                    out.add(c);
                    continue;
                }
                String dist = null;
                try {
                    Long locId = spatial.locationIdByName(projectId, c.target());
                    if (locId != null) {
                        dist = spatial.distanceToTarget(projectId, st.posX(), st.posZ(), locId);
                    }
                } catch (Exception e) {
                    log.debug("[状态驱动] 候选距离标注失败（跳过该候选）: {}", e.getMessage());
                }
                if (dist == null || dist.isBlank()) {
                    out.add(c);
                    continue;
                }
                String q = c.questionText() == null || c.questionText().isBlank()
                        ? c.action() : c.questionText();
                out.add(new SpaceDecisionCandidates.SpaceCandidate(c.key(), c.action(),
                        q + "（距 " + dist + "）", c.target(), c.precondition(), c.weight(), c.generic()));
            }
            return out;
        } catch (Exception e) {
            return candidates;
        }
    }

    /** Returns the current action, meaning the latest activity recorded in the activity state, or null when the service is absent or the value is empty. */
    private String currentActivityOf(Long projectId, String npcRef) {
        NpcActivityStateService activityService = activityServiceProvider.getIfAvailable();
        if (activityService == null) {
            return null;
        }
        try {
            NpcActivityStateService.ActivityUpdate update = activityService.activityOf(projectId, npcRef);
            if (update != null && update.lastAction() != null && !update.lastAction().isBlank()) {
                return update.lastAction();
            }
        } catch (Exception e) {
            log.debug("[状态驱动] 当前行动读取失败（回退 null）: {}", e.getMessage());
        }
        return null;
    }

    /** Returns the place the character is at right now, or null when the map port is absent. */
    private MapPlaceView placeOf(Long projectId, String npcRef) {
        SpatialQueryPort spatialQueryPort = mapQueryProvider.getIfAvailable();
        return spatialQueryPort == null ? null : spatialQueryPort.placeAt(projectId, npcRef);
    }

    /** Returns the hour of day at the engine position, or null when it cannot be read, which is then treated permissively as not late at night. */
    private Integer engineHourOfDay(Long projectId) {
        WorldClockReadPort clock = clockProvider.getIfAvailable();
        if (clock == null) {
            return null;
        }
        try {
            Long h = clock.currentGameHour(projectId);
            return h == null ? null : (int) (h % 24L);
        } catch (Exception e) {
            log.debug("[状态驱动] 引擎时刻读取失败（按未知）: {}", e.getMessage());
            return null;
        }
    }

    /**
     * Builds the precondition context of the space path, covering the hour, the needs, who is present, the whole
     * village, the weather, and the location.
     *
     * The rule matches the legacy NpcStateService#buildSpacePreconditionContext: the present names are read from the
     * main character table, which supplies the names at the same location plus the names of every living character in
     * the village, and the weather comes from the unified environment service.
     */
    private SpacePreconditionEvaluator.Context preconditionContext(Long projectId, ActorCharacter npc,
                                                                   Long gameSecond, ActorNpcState st) {
        Integer hourOfDay = engineHourOfDay(projectId);
        List<String> present = new ArrayList<>();
        List<String> village = new ArrayList<>();
        ActorCharacterRepository repository = characterRepositoryProvider.getIfAvailable();
        try {
            if (repository != null) {
                for (ActorCharacter ch : repository.findByProjectIdAndDeletedOrderByIdAsc(projectId, 0)) {
                    if (GrowthStage.DECEASED.name().equalsIgnoreCase(ch.getStage())
                            || ch.getId().equals(npc.getId())) {
                        continue;
                    }
                    village.add(ch.getName());
                    if (npc.getLocation() != null && npc.getLocation().equals(ch.getLocation())) {
                        present.add(ch.getName());
                    }
                }
            }
        } catch (Exception e) {
            log.debug("[状态驱动] 在场者名单读取失败（按未知）: {}", e.getMessage());
        }
        String weather = null;
        WorldPerceptionPort environment = environmentProvider.getIfAvailable();
        if (environment != null) {
            try {
                weather = environment.weatherOf(projectId, gameSecond);
            } catch (Exception e) {
                log.debug("[状态驱动] 天气读取失败（按未知）: {}", e.getMessage());
            }
        }
        return new SpacePreconditionEvaluator.Context(hourOfDay, needsOf(st), present, village, weather,
                npc.getLocation());
    }

    /**
     * Maps a state row onto the trimmed space need snapshot of growth, which has seven columns.
     *
     * The method exists for one reason: transition is the adapter layer of the move and the only place allowed to see
     * both the npc entity and the growth projection, and it does not count against the coupling budget, as the
 * transition section of module-dependencies.yaml states. After growth performs this conversion itself through
     * SpaceNeedSnapshot.of(view).
     */
    private static SpaceNeedSnapshot needsOf(ActorNpcState st) {
        if (st == null) {
            return null;
        }
        return new SpaceNeedSnapshot(st.getHunger(), st.getThirst(), st.getEnergy(), st.getSocial(),
                st.getMood(), st.getHealth(), st.getUrgencyText());
    }
}

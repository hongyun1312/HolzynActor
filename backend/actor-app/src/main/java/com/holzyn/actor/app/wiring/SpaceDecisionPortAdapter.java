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

import com.holzyn.actor.shared.port.DecisionGatePort;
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
import com.holzyn.actor.shared.dto.MapPlaceView;
import com.holzyn.actor.shared.dto.SpaceChoiceView;
import com.holzyn.actor.shared.dto.SpaceDecisionQuery;
import com.holzyn.actor.shared.dto.SpacePickQuery;
import com.holzyn.actor.shared.dto.SpacePickView;
import com.holzyn.actor.shared.port.SpatialQueryPort;
import com.holzyn.actor.shared.port.SpaceDecisionPort;
import com.holzyn.actor.shared.port.WorldClockReadPort;
import com.holzyn.actor.shared.port.WorldPerceptionPort;
import com.holzyn.actor.shared.util.NpcRefs;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * 成长空间决策端口的过渡实现（R7 随 growth 构件收口）。
 *
 * <p><b>它做了什么</b>：把 legacy 里 {@code NpcStateService} 的整段「空间路径」
 * （ensureSpace → 解析空间文档 → 组装候选 → 合并社交/生理候选 → 前置条件上下文 → 判定 → 选中项）
 * 原样搬到这里。这一段之所以整体搬而不是拆成五段契约：中间五步传的都是 growth 的内部结构
 * （空间文档、前置条件上下文、候选记录），拆开只会把「顺序」这个最重要的知识复制回 npc。</p>
 *
 * <p><b>为什么这里可以 import npc 的实体与仓储</b>：{@code transition} 包是搬家期间的适配层
 * （见 {@code module-dependencies.yaml} 的 transition 段），不计入模块耦合预算；它的职责就是
 * 「借用两侧的实现把一串跨模块调用接起来」。R7 删 legacy 时，这一段会以
 * 「growth 自己读角色状态」的形式重新归位。</p>
 *
 * <p><b>零阻断</b>：原实现的每一层都是「失败就返回 null（回退程序化候选集）」，这里保持同一语义，
 * 只在最外层留一条 warn 日志。</p>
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

    private final ObjectProvider<com.holzyn.actor.shared.port.MapQueryPort> sandboxProvider;

    /**
     * 确定性随机源（R4b-B2；施工图 §4.6 / P150）。
     *
     * <p>本适配器是这个端口上「projectId / characterId / 游戏秒同时可见」的那一层，
     * 随机源在这里派生一次，再交给 npc 侧的 {@code lowCandidates}——
     * 改造前那处内联 {@code new Random()} 让「同一角色同一天拿到的生理候选顺序」不可复现。</p>
     */
    private final com.holzyn.actor.shared.kernel.DeterministicRandom deterministicRandom;

    /**
     * 构造器。
     *
     * @param growthSpaceProvider 空间服务（可能不存在）
     *
     * @param socialGatheringProvider 社交聚集候选（可能不存在）
     *
     * @param decisionGateProvider 判定闸（可能不存在）
     *
     * @param characterRepositoryProvider 角色仓储（可能不存在）
     *
     * @param npcStateServiceProvider 状态服务（可能不存在）
     *
     * @param activityServiceProvider 作息运行态服务（可能不存在）
     *
     * @param statePropertiesProvider 状态配置（可能不存在）
     *
     * @param mapQueryProvider 地图查询端口（可能不存在）
     *
     * @param environmentProvider 环境上下文（可能不存在）
     *
     * @param clockProvider 世界时钟只读端口（可能不存在）
     *
     * @param triggerJudgeProvider 空间触发判定（可能不存在）
     *
     * @param stateRepositoryProvider 状态仓储（可能不存在）
     *
     * @param sandboxProvider 沙盘状态读口（可能不存在；候选距离标注用）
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
                                    ObjectProvider<com.holzyn.actor.shared.port.MapQueryPort> sandboxProvider,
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
            // 决策时 ensureSpace（空间缺失/TTL 过期 → 按 LOD 生成；普通 NPC ambient 档 AI 空间）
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
                //：npc 侧返回跨模块投影（SpaceCandidateView），由 growth 的 fromView 装进池子
                List<com.holzyn.actor.shared.dto.SpaceCandidateView> physio = PhysioNeedService.lowCandidates(
                        st, props.getPhysio(), hour, npcStateService.locationNames(projectId),
                        deterministicRandom.randomOf("npc",
                                "project:" + projectId + ":npc:" + npc.getId(), gs, "npc.physio.low"));
                if (!physio.isEmpty()) {
                    for (com.holzyn.actor.shared.dto.SpaceCandidateView v : physio) {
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
            // 候选池：空间文档 + 通用三项（额外候选为空）+ 调用方额外候选（生理低值等）
            List<SpaceDecisionCandidates.SpaceCandidate> candidates;
            if (query.extraCandidates().isEmpty()) {
                candidates = SpaceDecisionCandidates.candidatesFrom(doc, needsOf(st));
            } else {
                List<SpaceDecisionCandidates.SpaceCandidate> extra = new ArrayList<>();
                for (com.holzyn.actor.shared.dto.SpaceCandidateView v : query.extraCandidates()) {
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
            // 社交聚集候选：独处 + 非深夜 + 不在社交中心 → 「去茶馆坐坐」这类迁移候选。
            // 这一段原先只挂在人群路径（decideCrowdSpace）上，特殊角色走 pickSpace 时永远拿不到，
            // 于是「居民自己流向热闹处」只在人群调度开着时才可能发生（实测 4 个游戏日 0 次）。
            SocialGatheringService social = socialGatheringProvider.getIfAvailable();
            if (social != null) {
                List<SpaceDecisionCandidates.SpaceCandidate> socialCandidates = social.candidatesFor(
                        projectId, npc.getLocation(),
                        pctx.presentNames() == null || pctx.presentNames().isEmpty(),
                        engineHourOfDay(projectId));
                if (!socialCandidates.isEmpty()) {
                    List<SpaceDecisionCandidates.SpaceCandidate> extraAll = new ArrayList<>();
                    for (com.holzyn.actor.shared.dto.SpaceCandidateView v : query.extraCandidates()) {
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
     * 候选距离标注（带目标地点的候选追加「（距 X 近/中/远）」；坐标/地图不可用则原样返回）。
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 角色引用
     *
     * @param candidates 候选池
     *
     * @return 标注后的候选池（失败返回原列表）
     */
    private List<SpaceDecisionCandidates.SpaceCandidate> enrichWithDistance(
            Long projectId, String npcRef, List<SpaceDecisionCandidates.SpaceCandidate> candidates) {
        SpatialQueryPort spatial = mapQueryProvider.getIfAvailable();
        com.holzyn.actor.shared.port.MapQueryPort sandbox = sandboxProvider.getIfAvailable();
        if (spatial == null || sandbox == null || candidates == null || candidates.isEmpty()) {
            return candidates;
        }
        try {
            com.holzyn.actor.shared.dto.SandboxStateView st = sandbox.sandboxStateOf(projectId, npcRef).orElse(null);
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

    /** 当前行动（作息运行态里最近一次动作；未装配/为空返回 null）。 */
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

    /** 此刻所在地点（地图端口未装配时返回 null）。 */
    private MapPlaceView placeOf(Long projectId, String npcRef) {
        SpatialQueryPort spatialQueryPort = mapQueryProvider.getIfAvailable();
        return spatialQueryPort == null ? null : spatialQueryPort.placeAt(projectId, npcRef);
    }

    /** 引擎推进位置的时刻（小时；不可读返回 null，按非深夜宽松处理）。 */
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
     * 空间路径 precondition 判定上下文（时刻/状态/在场者/全村/天气/地点）。
     *
     * <p>与 legacy {@code NpcStateService#buildSpacePreconditionContext} 同口径：
     * 在场者名单读角色主表（同地点角色名 + 全村在世角色名），天气经统一环境服务。</p>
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
     * 状态行 → 空间需求快照（growth 的裁剪投影；7 列）。
     *
     * <p>本方法存在的唯一理由：{@code transition} 是搬家期适配层，唯一允许同时看见
     * npc 实体与 growth 投影的地方（不参与耦合预算，见 module-dependencies.yaml 的 transition 段）。
     * R7 后这段换算由 growth 自己从端口取 {@code SpaceNeedSnapshot.of(view)}。</p>
     */
    private static SpaceNeedSnapshot needsOf(ActorNpcState st) {
        if (st == null) {
            return null;
        }
        return new SpaceNeedSnapshot(st.getHunger(), st.getThirst(), st.getEnergy(), st.getSocial(),
                st.getMood(), st.getHealth(), st.getUrgencyText());
    }
}

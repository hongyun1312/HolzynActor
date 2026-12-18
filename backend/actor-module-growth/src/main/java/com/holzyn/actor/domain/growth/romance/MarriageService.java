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

package com.holzyn.actor.domain.growth.romance;

import com.holzyn.actor.shared.util.NpcRefs;
import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.shared.dto.world.WorldEventCommand;
import com.holzyn.actor.shared.port.world.WorldEventPublishPort;
import com.holzyn.actor.shared.port.memory.MemoryPort;
import com.holzyn.actor.domain.growth.config.GrowthProperties;
import com.holzyn.actor.domain.growth.lineage.ActorGrowthLineage;
import com.holzyn.actor.domain.growth.lineage.ActorGrowthLineageRepository;
import com.holzyn.actor.domain.growth.lineage.LineageService;
import com.holzyn.actor.domain.growth.milestone.GrowthMilestone;
import com.holzyn.actor.domain.growth.milestone.GrowthMilestoneRepository;
import com.holzyn.actor.domain.growth.stage.GrowthStage;
import com.holzyn.actor.shared.dto.character.CharacterEdgeDraft;
import com.holzyn.actor.shared.dto.character.CharacterProfileView;
import com.holzyn.actor.shared.dto.character.CharacterRelationView;
import com.holzyn.actor.shared.dto.character.NpcDiagnosticView;
import com.holzyn.actor.shared.dto.character.NpcStateDiagnosticView;
import com.holzyn.actor.shared.port.character.CharacterEdgePort;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.port.character.NpcDiagnosticsPort;
import com.holzyn.actor.shared.port.PromptCatalog;
import com.holzyn.actor.shared.port.UsageMeter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 婚育流程编排服务。
 * <p><b>流程（日检 {@link #dailyCheck} 驱动，挂 WorldEngine 日级任务）</b>：</p>
 * <pre>
 * 心动（AI 判定，7 游戏日冷却/对）
 * └→ 单向 ROMANTIC 边（actor_relation，description 存恋爱状态机元数据）
 * 双向心动 → 恋爱成立
 * 恋爱满 30 游戏日（每 15 游戏日检查）→ 求婚（AI 判定）
 * └→ 成功 → 婚礼（lineage 婚姻边 + 事件 + 里程碑 + AI 叙事 + 双方记忆）
 * 婚后每 30 游戏日 → 生育意愿（AI 判定，门控：适龄/冷却/人口）
 * └→ 想生 → PregnancyService 受孕 → 280 游戏日 → OffspringGenerator 分娩
 * </pre>
 * <p><b>程序化硬门控（零 AI，不可被 AI 覆盖）</b>：适龄（YOUTH~MIDDLE=18~60 岁）/ 在世 /
 * 同村 / 异性 / 无婚姻边 / <b>三代内血亲禁婚</b>（{@code LineageService.isBloodRelated}）/
 * 好感 ≥ 60 / 恋爱 ≥ 30 游戏日 / 生育冷却 180 游戏日 / 人口上限 50。</p>
 * <p><b>三插拔点（决策模型 预留）</b>：{@link RomanceDecisionSource} / {@link ProposalDecisionSource} /
 * {@link FertilityDecisionSource}——AI 主判定，程序化兜底，N 轨道换实现零重写主流程。</p>
 * <p><b>架构不变量</b>：本类公开方法<b>不含</b>{@code @Transactional}（日检含 AI 判定，事务内
 * 持锁会堵世界）；婚礼叙事在虚拟线程异步执行；任何一步失败只告警不阻断日检。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MarriageService {

    /** 婚礼叙事场景码（PromptSpecRegistry 登记 + PromptTemplateService 内置模板） */
    public static final String SCENE_WEDDING_NARRATIVE = "growth_wedding_narrative";

    /** 恋爱状态机元数据键（actor_relation.description 存 JSON） */
    private static final String ROMANCE_STATE_COURTING = "courting";
    private static final String ROMANCE_STATE_MARRIED = "married";

    /** 婚礼叙事异步池（不占日检线程；与阶段叙事同款） */
    private final ExecutorService narrativeExecutor = Executors.newVirtualThreadPerTaskExecutor();

    private final NpcDiagnosticsPort npcDiagnosticsPort;
    private final CharacterQueryPort characterQueryPort;
    private final CharacterEdgePort characterEdgePort;
    private final ActorGrowthLineageRepository lineageRepository;
    private final GrowthMilestoneRepository milestoneRepository;
    private final LineageService lineageService;
    private final GrowthProperties growthProperties;
    private final RomanceDecisionSource romanceDecisionSource;
    private final ProposalDecisionSource proposalDecisionSource;
    private final FertilityDecisionSource fertilityDecisionSource;
    private final PregnancyService pregnancyService;
    private final MemoryPort agentMemoryService;
    private final WorldEventPublishPort worldEventBus;
    private final IdentityPort currentUserProvider;
    private final PromptCatalog promptTemplateService;
    private final UsageMeter usageLogService;
    private final AiDecisionSourceSupport aiSupport;
    /** 项目读面：婚礼叙事取世界名（通用世界观——不预设任何特定文化/聚落形态） */
    private final com.holzyn.actor.shared.port.project.ProjectPort projectPort;

    private final ObjectMapper objectMapper = new ObjectMapper();

    //
    // 日检
    //

    /**
     * 婚育日检：心动 → 求婚 → 生育意愿 → 分娩（全部零阻断，失败隔离）。
     *
     * @param projectId 项目 ID
     *
     * @param gameSecond 当前世界时刻
     */
    public void dailyCheck(Long projectId, Long gameSecond) {
        if (!growthProperties.getReproduction().isEnabled()) {
            return;
        }
        try {
            checkAttractions(projectId, gameSecond);
        } catch (Exception e) {
            log.warn("[婚育] 心动检查失败（隔离继续）: projectId={} : {}", projectId, e.getMessage());
        }
        try {
            checkProposals(projectId, gameSecond);
        } catch (Exception e) {
            log.warn("[婚育] 求婚检查失败（隔离继续）: projectId={} : {}", projectId, e.getMessage());
        }
        try {
            checkFertility(projectId, gameSecond);
        } catch (Exception e) {
            log.warn("[婚育] 生育意愿检查失败（隔离继续）: projectId={} : {}", projectId, e.getMessage());
        }
        try {
            pregnancyService.checkBirths(projectId, gameSecond);
        } catch (Exception e) {
            log.warn("[婚育] 分娩检查失败（隔离继续）: projectId={} : {}", projectId, e.getMessage());
        }
    }

    //
    // ① 心动检查（每 7 游戏日/对，AI 判定；ROMANTIC 边 = 已心动）
    //

    /** 心动检查：对每对「适龄未婚 + 好感达标 + 非血亲 + 冷却到期」的候选做 AI 心动判定。 */
    void checkAttractions(Long projectId, Long gameSecond) {
        int attractionCooldown = growthProperties.getReproduction().getAttractionCooldownGameDays() * 86400;
        List<NpcDiagnosticView> all = npcDiagnosticsPort.charactersOfProject(projectId);
        for (NpcDiagnosticView npc : all) {
            if (!romanceEligible(npc)) {
                continue;
            }
            // 候选池：异性、适龄、在世、无婚姻边、非血亲、好感 ≥ 门槛、无既有 ROMANTIC 边、冷却到期
            CharacterRelationView best = null;
            int bestAffinity = Integer.MIN_VALUE;
            for (CharacterRelationView rel : relationsOf(projectId, npc.characterId())) {
                if (rel == null) {
                    continue;
                }
                String otherRef = npc.characterId().equals(rel.fromCharacterId()) ? rel.toRef() : rel.fromRef();
                if (otherRef == null || !otherRef.startsWith("npc:")) {
                    continue;
                }
                NpcDiagnosticView other = npcDiagnosticsPort.characterOf(NpcRefs.idOf(otherRef));
                if (other == null || !romanceEligible(other)) {
                    continue;
                }
                if (rel.affinity() == null || rel.affinity() < growthProperties.getReproduction()
                        .getRomanceAffinityThreshold()) {
                    continue;
                }
                if (!isOppositeGender(npc, other)) {
                    continue;
                }
                if (lineageService.isMarried(projectId, otherRef)
                        || lineageService.isBloodRelated(projectId, refOf(npc), otherRef)) {
                    continue;
                }
                if (hasRomanceEdge(projectId, refOf(npc), otherRef)) {
                    continue;
                }
                // 冷却：7 游戏日内判定过该对象 → 跳过
                Long lastCheck = lastCheckOf(rel.description());
                if (lastCheck != null && gameSecond - lastCheck < attractionCooldown) {
                    continue;
                }
                if (rel.affinity() > bestAffinity) {
                    bestAffinity = rel.affinity();
                    best = rel;
                }
            }
            if (best == null) {
                continue;
            }
            String partnerRef = npc.characterId().equals(best.fromCharacterId()) ? best.toRef() : best.fromRef();
            NpcDiagnosticView partner = npcDiagnosticsPort.characterOf(NpcRefs.idOf(partnerRef));
            if (partner == null) {
                continue;
            }
            RomanceDecisions.AttractionContext ctx = new RomanceDecisions.AttractionContext(
                    projectId, refOf(npc), npc.name(), partnerRef, partner.name(),
                    interactionEvidenceOf(best), bestAffinity, gameSecond);
            RomanceDecisions.AttractionDecision decision;
            try {
                decision = romanceDecisionSource.decide(ctx);
            } catch (Exception e) {
                log.warn("[婚育] 心动判定异常（按不动心跳过）: {} → {} : {}", npc.name(), partner.name(),
                        e.getMessage());
                continue;
            }
            if (decision != null && decision.attracted()) {
                registerRomance(projectId, npc, partner, gameSecond);
            }
        }
    }

    /** 登记单向心动（ROMANTIC 边 + 事件 + 记忆；幂等）。 */
    private void registerRomance(Long projectId, NpcDiagnosticView npc, NpcDiagnosticView partner,
                                 Long gameSecond) {
        CharacterRelationView existing = findRelation(projectId, npc.characterId(), partner.characterId());
        // 类型改写用 promoteEdge：同一条边从「相识」升格为「心动」不该变成第二条边
        characterEdgePort.promoteEdge(new CharacterEdgeDraft(projectId, npc.characterId(),
                partner.characterId(), "ROMANTIC", "intimate",
                metaOf(ROMANCE_STATE_COURTING, gameSecond, gameSecond),
                existing == null || existing.affinity() == null ? 60 : existing.affinity(),
                existing == null || existing.trust() == null ? 40 : existing.trust()));
        // 双向 → 恋爱成立：事件 + 双方记忆
        if (hasRomanceEdge(projectId, refOf(partner), refOf(npc))) {
            agentMemoryService.recordObservation(projectId, refOf(npc),
                    "与" + partner.name() + "两情相悦，开始交往", 4);
            agentMemoryService.recordObservation(projectId, refOf(partner),
                    "与" + npc.name() + "两情相悦，开始交往", 4);
            publishEvent(projectId, "romance", "两情相悦",
                    npc.name() + "与" + partner.name() + "互生情愫，结为恋人。", 3,
                    List.of(refOf(npc), refOf(partner)),
                    "growth-romance:" + npc.characterId() + ":" + partner.characterId(),
                    gameSecond);
            log.info("[婚育] 恋爱成立：{} ↔ {}", npc.name(), partner.name());
        } else {
            log.info("[婚育] 心动（单向）：{} → {}", npc.name(), partner.name());
        }
    }

    //
    // ② 求婚检查（恋爱满 30 游戏日，每 15 游戏日 AI 判定；成功 → 婚礼）
    //

    /** 求婚检查：双向 ROMANTIC 且恋爱满 30 游戏日 → AI 判定求婚。 */
    void checkProposals(Long projectId, Long gameSecond) {
        int romanceMin = growthProperties.getReproduction().getRomanceDurationGameDays() * 86400;
        int proposalCycle = growthProperties.getReproduction().getProposalCheckGameDays() * 86400;
        for (NpcDiagnosticView npc : npcDiagnosticsPort.charactersOfProject(projectId)) {
            if (!romanceEligible(npc)) {
                continue;
            }
            List<CharacterRelationView> myRomances = romanceEdgesOf(projectId, refOf(npc));
            if (myRomances.isEmpty()) {
                continue;
            }
            // 候选 = 双向心动的对象
            List<String> candidates = new ArrayList<>();
            List<String> candidateNames = new ArrayList<>();
            for (CharacterRelationView rel : myRomances) {
                String partnerRef = rel.toRef();
                if (partnerRef == null || !hasRomanceEdge(projectId, partnerRef, refOf(npc))) {
                    continue;
                }
                Long stateSecond = stateSecondOf(rel.description());
                if (stateSecond == null || gameSecond - stateSecond < romanceMin) {
                    continue;
                }
                Long lastCheck = lastCheckOf(rel.description());
                if (lastCheck != null && gameSecond - lastCheck < proposalCycle) {
                    continue;
                }
                candidates.add(partnerRef);
                candidateNames.add(nameOf(projectId, partnerRef));
            }
            if (candidates.isEmpty()) {
                continue;
            }
            StringBuilder summary = new StringBuilder();
            for (int i = 0; i < candidates.size(); i++) {
                summary.append(candidates.get(i)).append("（").append(candidateNames.get(i)).append("）");
                if (i < candidates.size() - 1) {
                    summary.append("、");
                }
            }
            RomanceDecisions.ProposalContext ctx = new RomanceDecisions.ProposalContext(
                    projectId, refOf(npc), npc.name(), candidates, summary.toString(),
                    romanceDaysOf(projectId, npc, candidates, gameSecond), gameSecond);
            RomanceDecisions.ProposalDecision decision;
            try {
                decision = proposalDecisionSource.decide(ctx);
            } catch (Exception e) {
                log.warn("[婚育] 求婚判定异常（跳过）: {} : {}", npc.name(), e.getMessage());
                continue;
            }
            // 记录检查时刻（无论结果；防每 15 日重复判定）
            markCheck(projectId, refOf(npc), candidates, gameSecond);
            if (decision != null && decision.propose() && decision.targetRef() != null
                    && candidates.contains(decision.targetRef())) {
                NpcDiagnosticView partner = npcDiagnosticsPort.characterOf(NpcRefs.idOf(decision.targetRef()));
                if (partner != null) {
                    performWedding(projectId, npc, partner, gameSecond);
                }
            }
        }
    }

    /**
     * 婚礼流程（公开：日检求婚成功与调试接口共用）：谱系婚姻边 + 关系升格 + 里程碑 + 世界事件 +
     * AI 叙事 + 双方/亲属记忆。幂等（婚姻边已存在则跳过重复执行）。
     *
     * @param projectId 项目 ID
     *
     * @param a 当事人 A
     *
     * @param b 当事人 B
     *
     * @param gameSecond 婚礼时刻
     */
    public void performWedding(Long projectId, NpcDiagnosticView a, NpcDiagnosticView b, Long gameSecond) {
        // 配偶排序（男左女右惯例；lineage.marry(夫, 妻)）
        boolean aIsMale = "男".equals(a.gender());
        String husbandRef = aIsMale ? refOf(a) : refOf(b);
        String wifeRef = aIsMale ? refOf(b) : refOf(a);
        ActorGrowthLineage edge = lineageService.marry(projectId, husbandRef, wifeRef, gameSecond);
        if (edge == null) {
            log.info("[婚育] 婚姻边已存在，跳过婚礼重复执行：{} ↔ {}", a.name(), b.name());
            return;
        }
        NpcDiagnosticView husband = aIsMale ? a : b;
        NpcDiagnosticView wife = aIsMale ? b : a;
        // 关系边升格 MARRIAGE（双向）
        upgradeToMarriage(projectId, a, b, gameSecond);
        // 里程碑（双方各记一条）
        GrowthMilestone m1 = new GrowthMilestone();
        m1.setProjectId(projectId);
        m1.setNpcRef(refOf(a));
        m1.setGameSecond(gameSecond);
        m1.setKind(GrowthMilestone.KIND_MARKER);
        m1.setTitle("成婚");
        m1.setImportance(4);
        m1.setDetail("程序化记录：" + a.name() + " 与 " + b.name() + " 成婚。");
        milestoneRepository.save(m1);
        GrowthMilestone m2 = new GrowthMilestone();
        m2.setProjectId(projectId);
        m2.setNpcRef(refOf(b));
        m2.setGameSecond(gameSecond);
        m2.setKind(GrowthMilestone.KIND_MARKER);
        m2.setTitle("成婚");
        m2.setImportance(4);
        m2.setDetail("程序化记录：" + b.name() + " 与 " + a.name() + " 成婚。");
        milestoneRepository.save(m2);
        // 世界事件（importance=4，双当事人）
        publishEvent(projectId, "marriage", "成婚",
                husband.name() + " 与 " + wife.name() + " 成婚，亲友邻里道贺。", 4,
                List.of(refOf(a), refOf(b)),
                "growth-marriage:" + husband.characterId() + ":" + wife.characterId(),
                gameSecond);
        // 双方记忆（importance=4/5）
        agentMemoryService.recordObservation(projectId, refOf(a), "与" + b.name() + "成婚，结为夫妻", 5);
        agentMemoryService.recordObservation(projectId, refOf(b), "与" + a.name() + "成婚，结为夫妻", 5);
        // AI 婚礼叙事（异步执行体：不占婚礼主线程——AI 延迟不阻塞端点/日检，失败零阻断，
        // 里程碑保留程序化详情；与架构不变量「AI 调用不进同步链路」一致）
        final GrowthMilestone m1Ref = m1;
        final GrowthMilestone m2Ref = m2;
        final NpcDiagnosticView husbandCh = husband;
        final NpcDiagnosticView wifeCh = wife;
        narrativeExecutor.submit(() -> {
            try {
                final String narrative = weddingNarrative(projectId, husbandCh, wifeCh);
                if (narrative != null && !narrative.isBlank()) {
                    m1Ref.setDetail(narrative);
                    m2Ref.setDetail("程序化记录：" + wifeCh.name() + " 与 " + husbandCh.name() + " 成婚。\n" + narrative);
                    milestoneRepository.save(m1Ref);
                    milestoneRepository.save(m2Ref);
                }
            } catch (Exception e) {
                log.warn("[婚育] 婚礼叙事异步写入失败（里程碑保留程序化详情）: {}", e.getMessage());
            }
        });
        // 亲属知晓记忆
        notifyKin(projectId, a, b, gameSecond);
        log.info("[婚育] 婚礼完成：{} ↔ {}（{} 游戏秒）", husband.name(), wife.name(), gameSecond);
    }

    /**
     * 离婚（治理批次 0 · 卡5-方案 A ②：离婚入口——关系 CRUD/状态机此前均无离婚操作）。
     * <p>离异语义：① 谱系婚姻边 active=0（{@link LineageService#terminateMarriage}，历史保留）；
     * ② 关系表 MARRIAGE 双向行终止；③ 双方记忆 + 世界事件。完成后离异者可再发起恋爱
     * （romanceEligible 依赖配偶查询为空——含 spouseOf 读侧 alive 过滤双保险）。失败隔离零阻断。</p>
     *
     * @param projectId 项目 ID
     *
     * @param aRef 当事人 A npcRef
     *
     * @param bRef 当事人 B npcRef
     *
     * @param gameSecond 当前世界时刻（游戏秒）
     */
    public void divorce(Long projectId, String aRef, String bRef, Long gameSecond) {
        if (projectId == null || aRef == null || bRef == null) {
            return;
        }
        try {
            lineageService.terminateMarriage(projectId, aRef, "divorce");
        } catch (Exception e) {
            log.warn("[婚育] 离婚-婚姻边终止失败（跳过）: {} : {}", aRef, e.getMessage());
        }
        try {
            lineageService.terminateMarriage(projectId, bRef, "divorce");
        } catch (Exception e) {
            log.warn("[婚育] 离婚-婚姻边终止失败（跳过）: {} : {}", bRef, e.getMessage());
        }
        try {
            // 婚配边终止：按「角色 + 类型」表达意图（见 CharacterEdgePort#removeEdgesOf 的裁定）；
            // 一夫一妻由谱系婚姻边保证，因此按任一方清 MARRIAGE 即等于清掉这一对
            characterEdgePort.removeEdgesOf(projectId, aRef, "MARRIAGE");
            if (!aRef.equals(bRef)) {
                characterEdgePort.removeEdgesOf(projectId, bRef, "MARRIAGE");
            }
        } catch (Exception e) {
            log.warn("[婚育] 离婚-婚配关系行终止失败（跳过）: {} ↔ {} : {}", aRef, bRef, e.getMessage());
        }
        try {
            agentMemoryService.recordObservation(projectId, aRef, "与" + bRef + "离异，婚姻关系结束", 4);
            agentMemoryService.recordObservation(projectId, bRef, "与" + aRef + "离异，婚姻关系结束", 4);
        } catch (Exception e) {
            log.warn("[婚育] 离婚-记忆写入失败（跳过）: {} ↔ {}", aRef, bRef);
        }
        publishEvent(projectId, "divorce", "离异",
                "一对夫妻离异，婚姻关系结束。", 3, List.of(aRef, bRef),
                "growth-divorce:" + aRef + ":" + bRef, gameSecond);
        log.info("[婚育] 离婚完成：{} ↔ {}", aRef, bRef);
    }

    /** AI 婚礼叙事（PLAIN_TEXT，异步执行体；失败返回 null）。 */
    private String weddingNarrative(Long projectId, NpcDiagnosticView husband, NpcDiagnosticView wife) {
        try {
            return aiSupport.call(projectId, husband.characterId(), SCENE_WEDDING_NARRATIVE, AiDecisionSourceSupport.ph(
                    "husband", husband.name(),
                    "wife", wife.name(),
                    "world_name", worldNameOf(projectId)));
        } catch (Exception e) {
            log.warn("[婚育] 婚礼叙事失败（里程碑保留程序化详情）: {}", e.getMessage());
            return null;
        }
    }

    /** 世界（项目）名称（通用世界观：取项目名；缺省中性兜底，不预设任何聚落形态）。 */
    private String worldNameOf(Long projectId) {
        try {
            String name = projectPort.nameOf(projectId);
            return name == null || name.isBlank() ? "这个世界" : name;
        } catch (Exception e) {
            return "这个世界";
        }
    }

    /** 亲属知晓（双方父母/子女/兄弟姐妹获得记忆，importance=3）。 */
    private void notifyKin(Long projectId, NpcDiagnosticView a, NpcDiagnosticView b, Long gameSecond) {
        List<String> kin = new ArrayList<>();
        kin.addAll(lineageService.childrenOf(projectId, refOf(a)));
        kin.addAll(lineageService.childrenOf(projectId, refOf(b)));
        for (ActorGrowthLineage pe : lineageService.parentEdgesOf(projectId, refOf(a))) {
            kin.add(pe.getFromRef());
        }
        for (ActorGrowthLineage pe : lineageService.parentEdgesOf(projectId, refOf(b))) {
            kin.add(pe.getFromRef());
        }
        for (String ref : kin) {
            if (ref == null || ref.equals(refOf(a)) || ref.equals(refOf(b))) {
                continue;
            }
            try {
                agentMemoryService.recordObservation(projectId, ref,
                        "家中的" + a.name() + "与" + b.name() + "成婚了", 3);
            } catch (Exception e) {
                log.warn("[婚育] 亲属记忆写入失败（隔离继续）: {}", e.getMessage());
            }
        }
    }

    //
    // ③ 生育意愿检查（婚后每 30 游戏日，AI 判定；想生 → 受孕）
    //

    /** 生育意愿检查：对每对存续婚姻夫妇，门控通过 → AI 判定 → 受孕。 */
    void checkFertility(Long projectId, Long gameSecond) {
        int fertilityCycle = growthProperties.getReproduction().getFertilityCheckGameDays() * 86400;
        long cooldownSeconds = (long) growthProperties.getReproduction().getCooldownGameDays() * 86400L;
        long population = npcDiagnosticsPort.charactersOfProject(projectId).stream()
                .filter(c -> !"DECEASED".equalsIgnoreCase(c.stage())).count();
        for (NpcDiagnosticView wife : npcDiagnosticsPort.charactersOfProject(projectId)) {
            Optional<String> husbandRef = lineageService.spouseOf(projectId, refOf(wife));
            if (husbandRef.isEmpty()) {
                continue;
            }
            NpcDiagnosticView husband = npcDiagnosticsPort.characterOf(NpcRefs.idOf(husbandRef.get()));
            if (husband == null || "DECEASED".equalsIgnoreCase(husband.stage())) {
                continue;
            }
            if (!fertile(wife) || !fertile(husband)) {
                continue;
            }
            // 性别前置：只有「女 + 男」的配偶组合才可能受孕。旧实现只筛育龄阶段，
            // 同性配偶（族谱规划、档案补齐把性别改写过）会落到 PregnancyService 落孕期，
            // 于是出现「男性配偶有了身孕」这种玩家可见的硬错乱。
            if (!"女".equals(wife.gender()) || !"男".equals(husband.gender())) {
                continue;
            }
            NpcStateDiagnosticView state = npcDiagnosticsPort.stateOf(projectId, refOf(wife));
            if (state == null || state.pregnancyFromRef() != null) {
                continue;
            }
            // 冷却：最近分娩 180 游戏日内不启动新孕期
            if (state.lastBirthGameSecond() != null
                    && gameSecond - state.lastBirthGameSecond() < cooldownSeconds) {
                continue;
            }
            // 人口上限
            if (population >= growthProperties.getReproduction().getPopulationCap()) {
                continue;
            }
            // 检查周期：30 游戏日（内存基准；重启后可能提前一次判定，可接受——判定幂等）
            Long lastCheck = lastFertilityCheck(projectId, refOf(wife));
            if (lastCheck != null && gameSecond - lastCheck < fertilityCycle) {
                continue;
            }
            markFertilityCheck(projectId, refOf(wife), gameSecond);
            RomanceDecisions.FertilityContext ctx = new RomanceDecisions.FertilityContext(
                    projectId, refOf(wife), wife.name(), refOf(husband), husband.name(),
                    (gameSecond - marriageSecondOf(projectId, refOf(wife), refOf(husband))) / 86400L,
                    lineageService.childrenOf(projectId, refOf(wife)).size(),
                    wife.age() + " 岁 / " + husband.age() + " 岁", (int) population, gameSecond);
            RomanceDecisions.FertilityDecision decision;
            try {
                decision = fertilityDecisionSource.decide(ctx);
            } catch (Exception e) {
                log.warn("[婚育] 生育意愿判定异常（跳过）: {} : {}", wife.name(), e.getMessage());
                continue;
            }
            if (decision != null && decision.want()) {
                boolean started = pregnancyService.startPregnancy(projectId, refOf(wife), refOf(husband),
                        gameSecond);
                if (started) {
                    agentMemoryService.recordObservation(projectId, refOf(wife),
                            "怀上了" + husband.name() + "的孩子，满心期待", 4);
                    agentMemoryService.recordObservation(projectId, refOf(husband),
                            wife.name() + "有了身孕，自己要当爹了", 4);
                    publishEvent(projectId, "pregnancy", "有喜",
                            wife.name() + "有了身孕（" + husband.name() + "家）。", 3,
                            List.of(refOf(wife), refOf(husband)),
                            "growth-pregnancy:" + wife.characterId() + ":" + gameSecond / 86400L, gameSecond);
                }
            }
        }
    }

    //
    // 工具（关系/元数据/门控）
    //

    private boolean romanceEligible(NpcDiagnosticView ch) {
        if (ch == null || "DECEASED".equalsIgnoreCase(ch.stage())
                || (ch.deleted() != null && ch.deleted() != 0)
                // V1.2 （§7.2）：玩家不参与 NPC 自主恋爱/求婚（玩家关系由人驱动）
                || isPlayer(ch)) {
            return false;
        }
        int age = ch.age() == null ? 0 : ch.age();
        return age >= growthProperties.getReproduction().getMarriageMinAge()
                && age <= growthProperties.getReproduction().getMarriageMaxAge()
                && !lineageService.isMarried(ch.projectId(), refOf(ch));
    }

    private boolean fertile(NpcDiagnosticView ch) {
        if (ch == null || "DECEASED".equalsIgnoreCase(ch.stage())) {
            return false;
        }
        // V1.2 （§7.2）：玩家不参与 NPC 自主生育链路
        if (isPlayer(ch)) {
            return false;
        }
        String stage = ch.stage();
        return GrowthStage.YOUTH.name().equals(stage) || GrowthStage.PRIME.name().equals(stage)
                || GrowthStage.MIDDLE.name().equals(stage);
    }

    /** 角色引用（{@code npc:{id}}；投影里 id 为空时返回 {@code null}）。 */
    private static String refOf(NpcDiagnosticView ch) {
        return ch == null || ch.characterId() == null ? null : NpcRefs.of(ch.characterId());
    }

    /**
     * 是否玩家角色（{@code controller=player}）。
     *
     * <p>判据走 {@link CharacterQueryPort#profileInProject} 的 {@code player} 列而不是投影：
     * 控制方是「这个角色归谁操作」的判断面事实，档案诊断投影按读者裁剪时没有收这一列
     * （调试台要看的是档案列，不看归属）。</p>
     */
    private boolean isPlayer(NpcDiagnosticView ch) {
        if (ch == null || ch.characterId() == null || ch.projectId() == null) {
            return false;
        }
        CharacterProfileView profile = characterQueryPort.profileInProject(ch.characterId(), ch.projectId());
        return profile != null && profile.player();
    }

    private boolean isOppositeGender(NpcDiagnosticView a, NpcDiagnosticView b) {
        if (a.gender() == null || b.gender() == null) {
            return true; // 性别未知不拦（避免程序化误判），AI 判定兜底
        }
        return !a.gender().equals(b.gender());
    }

    /** 本角色参与的全部关系（from 或 to）。 */
    private List<CharacterRelationView> relationsOf(Long projectId, Long profileId) {
        return characterQueryPort.relationsOfProject(projectId).stream()
                .filter(r -> r != null && (profileId.equals(r.fromCharacterId())
                        || profileId.equals(r.toCharacterId())))
                .toList();
    }

    /** 本角色作为 from 的 ROMANTIC 边。 */
    private List<CharacterRelationView> romanceEdgesOf(Long projectId, String npcRef) {
        return characterQueryPort.relationsOfProject(projectId).stream()
                .filter(r -> r != null && "ROMANTIC".equals(r.relationType())
                        && npcRef.equals(r.fromRef()))
                .toList();
    }

    /** 是否存在 from→to 的 ROMANTIC 边。 */
    private boolean hasRomanceEdge(Long projectId, String fromRef, String toRef) {
        return characterQueryPort.relationsOfProject(projectId).stream().anyMatch(r -> r != null
                && "ROMANTIC".equals(r.relationType()) && fromRef.equals(r.fromRef())
                && toRef.equals(r.toRef()));
    }

    private CharacterRelationView findRelation(Long projectId, Long fromId, Long toId) {
        return characterQueryPort.relationsOfProject(projectId).stream()
                .filter(r -> r != null && fromId.equals(r.fromCharacterId()) && toId.equals(r.toCharacterId()))
                .findFirst().orElse(null);
    }

    /** 恋爱状态机元数据 JSON（description 承载：state + 起点时刻 + 上次判定时刻）。 */
    private String metaOf(String state, long stateGameSecond, Long lastCheck) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("romance_state", state);
        m.put("state_game_second", stateGameSecond);
        if (lastCheck != null) {
            m.put("last_check_game_second", lastCheck);
        }
        try {
            return objectMapper.writeValueAsString(m);
        } catch (Exception e) {
            return null;
        }
    }

    private Long lastCheckOf(String description) {
        return readMeta(description, "last_check_game_second");
    }

    private Long stateSecondOf(String description) {
        return readMeta(description, "state_game_second");
    }

    private Long readMeta(String description, String key) {
        if (description == null || description.isBlank()) {
            return null;
        }
        try {
            JsonNode node = objectMapper.readTree(description);
            return node.has(key) && node.get(key).isNumber() ? node.get(key).asLong() : null;
        } catch (Exception e) {
            return null;
        }
    }

    private String nameOf(Long projectId, String ref) {
        NpcDiagnosticView ch = npcDiagnosticsPort.characterOf(NpcRefs.idOf(ref));
        return ch == null ? ref : ch.name();
    }

    private String interactionEvidenceOf(CharacterRelationView rel) {
        StringBuilder sb = new StringBuilder();
        sb.append("好感 ").append(rel.affinity() == null ? 0 : rel.affinity());
        if (rel.trust() != null) {
            sb.append("，信任 ").append(rel.trust());
        }
        if (rel.description() != null && !rel.description().isBlank()) {
            sb.append("；关系备注：").append(rel.description());
        }
        return sb.toString();
    }

    /** 恋爱时长（游戏日；取最早 ROMANTIC 边的起点）。 */
    private long romanceDaysOf(Long projectId, NpcDiagnosticView npc, List<String> candidates, Long gameSecond) {
        long earliest = gameSecond;
        for (CharacterRelationView rel : romanceEdgesOf(projectId, refOf(npc))) {
            if (candidates.contains(rel.toRef())) {
                Long s = stateSecondOf(rel.description());
                if (s != null && s < earliest) {
                    earliest = s;
                }
            }
        }
        return (gameSecond - earliest) / 86400L;
    }

    /** 记录求婚检查时刻（双方边的 description 更新 last_check）。 */
    private void markCheck(Long projectId, String npcRef, List<String> candidates, Long gameSecond) {
        Long npcId = NpcRefs.idOf(npcRef);
        if (npcId == null) {
            return;
        }
        for (CharacterRelationView rel : characterQueryPort.relationsOfProject(projectId)) {
            if (rel == null || !npcRef.equals(rel.fromRef()) || !candidates.contains(rel.toRef())
                    || rel.toCharacterId() == null) {
                continue;
            }
            Long stateSecond = stateSecondOf(rel.description());
            characterEdgePort.upsertEdge(new CharacterEdgeDraft(projectId, npcId, rel.toCharacterId(),
                    "ROMANTIC", null,
                    metaOf(ROMANCE_STATE_COURTING, stateSecond == null ? gameSecond : stateSecond, gameSecond),
                    null, null));
        }
    }

    /** 关系边升格 MARRIAGE（双向；保留 ROMANTIC 语义历史）。 */
    private void upgradeToMarriage(Long projectId, NpcDiagnosticView a, NpcDiagnosticView b, Long gameSecond) {
        upsertMarriageEdge(projectId, a, b, gameSecond);
        upsertMarriageEdge(projectId, b, a, gameSecond);
    }

    private void upsertMarriageEdge(Long projectId, NpcDiagnosticView from, NpcDiagnosticView to,
                                    Long gameSecond) {
        if (from.characterId() == null || to.characterId() == null) {
            return;
        }
        // 类型改写（ROMANTIC/相识 → MARRIAGE）用 promoteEdge：同一对角色之间只该有一条边
        characterEdgePort.promoteEdge(new CharacterEdgeDraft(projectId, from.characterId(), to.characterId(),
                "MARRIAGE", "intimate", metaOf(ROMANCE_STATE_MARRIED, gameSecond, gameSecond), 80, 80));
    }

    /** 婚姻时刻（谱系婚姻边的 game_second；缺省当前时刻）。 */
    private long marriageSecondOf(Long projectId, String wifeRef, String husbandRef) {
        for (ActorGrowthLineage e : lineageRepository.findByProjectIdOrderByIdAsc(projectId)) {
            if (ActorGrowthLineage.EDGE_MARRIAGE.equals(e.getEdgeType())
                    && wifeRef.equals(e.getToRef()) && husbandRef.equals(e.getFromRef())
                    && e.getGameSecond() != null) {
                return e.getGameSecond();
            }
        }
        return 0;
    }

    /** 生育检查基准（内存 Map；重启丢基准=可能提前一次判定，判定幂等可接受）。 */
    private final Map<String, Long> lastFertilityCheckMap = new java.util.concurrent.ConcurrentHashMap<>();

    private Long lastFertilityCheck(Long projectId, String npcRef) {
        return lastFertilityCheckMap.get(projectId + ":" + npcRef);
    }

    private void markFertilityCheck(Long projectId, String npcRef, Long gameSecond) {
        lastFertilityCheckMap.put(projectId + ":" + npcRef, gameSecond);
    }

    /** 世界事件发布（婚育专用；失败隔离）。 */
    private void publishEvent(Long projectId, String kind, String title, String content, int importance,
                              List<String> refs, String sourceKey, Long gameSecond) {
        try {
            worldEventBus.publish(currentUserProvider.currentUserId(), projectId,
                    new WorldEventCommand(kind, "growth", "global", title, content, importance,
                            gameSecond == null ? null : gameSecond / 3600L, sourceKey,
                            refs.isEmpty() ? null : NpcRefs.idOf(refs.get(0)), refs));
        } catch (Exception e) {
            log.warn("[婚育] 事件发布失败（隔离继续）: {} : {}", sourceKey, e.getMessage());
        }
    }
}

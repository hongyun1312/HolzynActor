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

package com.holzyn.actor.domain.growth.lineage;

import com.holzyn.actor.shared.util.NpcRefs;
import com.holzyn.actor.domain.growth.config.GrowthProperties;
import com.holzyn.actor.domain.growth.genetic.GenomeService;
import com.holzyn.actor.shared.dto.character.CharacterRelationView;
import com.holzyn.actor.shared.dto.character.NpcDiagnosticView;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.port.character.NpcDiagnosticsPort;
import com.holzyn.actor.shared.port.world.WorldClockReadPort;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;

/**
 * Family and genome archiving at world start, in two scopes.
 *
 * {@link #ensure} is the full pass and serves the manual backfill runner: complete the growth profiles,
 * plan a family graph from surnames and bands, write marriage and parent edges, then file the genomes.
 * {@link #ensureProfileAndGenome} is the initialisation pass: profiles and genomes, no kinship edge.
 *
 * The initialisation pass writes no kinship edge on purpose. Every kinship edge of a new world comes from
 * the relation web and the resident fill step, and the relation step validates the caps those edges have to
 * respect (one sibling pair, one collateral pair, no parent edge inside the core cast). A surname-clustering
 * pass runs after that validation, so it would add back exactly the edges the check had just removed.
 *
 * No transaction on either method. The profile pass may call the model, and an AI call must stay outside a
 * transaction: H2 row locks held across a model round trip time out and the paid answer is lost. Each step
 * opens its own short transaction, and a failure is logged rather than thrown, because one character must
 * not break a world.
 *
 * Deliberately untouched: {@code actor_relation} rows, wedding events and the world clock. The relation table
 * has its own writer and a wedding carries narration plus a broadcast, so an opening world would start with
 * invented weddings; the lineage page and the birth chain read {@code actor_growth_lineage} only.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FamilyGenesisService {

    /** Marriage pairs per band and cluster, kept in step with the planner so logs explain the plan. */
    private static final int MAX_PAIRS = FamilyGraphPlanner.MAX_PAIRS_PER_BAND;

    private final NpcDiagnosticsPort npcDiagnosticsPort;
    private final CharacterQueryPort characterQueryPort;
    private final LineageService lineageService;
    private final ProfileCompletionService profileCompletionService;
    private final GenomeService genomeService;
    private final GrowthProperties growthProperties;
    private final WorldClockReadPort worldClockService;

    /**
 * Deterministic random source (build plan 4.6 / P150).
     *
     * Both draws in this class already carry an explicit seed ({@code projectId} and
     * {@code projectId * 1000 + characterId}), so switching to {@code randomOf(seed)} keeps the sequence
     * bit for bit; the only gain is that business code no longer builds a {@link Random} itself.
     */
    private final com.holzyn.actor.shared.kernel.DeterministicRandom deterministicRandom;

    /**
     * Result of one archive pass, used by the debug endpoint and the logs.
     *
     * @param profilesFixed characters whose growth profile was completed
     *
     * @param families family clusters recognised
     *
     * @param marriages marriage edges written by this pass
     *
     * @param parentEdges parent edges written by this pass
     *
     * @param genomes genome rows written by this pass
     */
    public record Result(int profilesFixed, int families, int marriages, int parentEdges, int genomes) {

        /** Empty result. */
        public static final Result EMPTY = new Result(0, 0, 0, 0, 0);
    }

    /**
     * Runs one full archive pass at the current world time (idempotent).
     *
     * @param userId owner of the AI usage, null skips the model
     *
     * @param projectId project id
     *
     * @return result, never null
     */
    public Result ensure(Long userId, Long projectId) {
        return ensure(userId, projectId, worldClockService.currentEngineGameSecond(projectId));
    }

    /**
     * Runs one full archive pass (idempotent): profiles, family graph, edges, genomes.
     *
     * @param userId owner of the AI usage, null skips the model
     *
     * @param projectId project id
     *
     * @param gameSecond current world second, null treated as zero
     *
     * @return result, never null
     */
    public Result ensure(Long userId, Long projectId, Long gameSecond) {
        if (projectId == null) {
            return Result.EMPTY;
        }
        long gs = gameSecond == null ? 0L : gameSecond;
        List<NpcDiagnosticView> chars = npcDiagnosticsPort.charactersOfProject(projectId);
        if (chars == null || chars.isEmpty()) {
            return Result.EMPTY;
        }
        int profilesFixed = completeProfiles(userId, projectId, chars, gs);
        if (profilesFixed > 0) {
            chars = npcDiagnosticsPort.charactersOfProject(projectId);
        }
        List<FamilyGraphPlanner.CharSnap> snaps = new ArrayList<>();
        for (NpcDiagnosticView c : chars) {
            if (c == null || c.characterId() == null) {
                continue;
            }
            snaps.add(new FamilyGraphPlanner.CharSnap(c.characterId(), NpcRefs.of(c.characterId()), c.name(),
                    c.gender(), c.age() == null ? 0 : c.age(),
                    "DECEASED".equalsIgnoreCase(c.stage()),
                    c.importance() == null ? 1 : c.importance()));
        }
        List<FamilyGraphPlanner.RelSnap> rels = new ArrayList<>();
        try {
            for (CharacterRelationView r : characterQueryPort.relationsOfProject(projectId)) {
                if (r == null || r.fromRef() == null || r.toRef() == null) {
                    continue;
                }
                rels.add(new FamilyGraphPlanner.RelSnap(r.relationType(), r.fromRef(), r.toRef()));
            }
        } catch (Exception e) {
            log.warn("[家族] 关系快照读取失败（按无关系规划）: project={} 原因={}", projectId, e.getMessage());
        }
        FamilyGraphPlanner.Plan plan;
        try {
            plan = FamilyGraphPlanner.plan(snaps, rels, gs,
                    growthProperties.getAging().getGameSecondsPerYear(),
                    growthProperties.getReproduction().getMarriageMinAge(),
                    deterministicRandom.randomOf(projectId));
        } catch (Exception e) {
            log.warn("[家族] 家族图规划失败: project={} 原因={}", projectId, e.getMessage());
            return new Result(profilesFixed, 0, 0, 0, 0);
        }
        int marriages = writeMarriages(projectId, plan);
        int parentEdges = writeParentEdges(projectId, plan);
        // Genomes come last: a child can only inherit once its parents are on record
        int genomes = fileGenomes(projectId, chars);
        Result result = new Result(profilesFixed, plan.families().size(), marriages, parentEdges, genomes);
        log.info("[家族] 建档完成：project={}, 档案 +{}, 家族 {} 簇（每簇每代 ≤{} 对）, 婚姻 +{}, 亲子 +{}, 基因 +{}",
                projectId, profilesFixed, plan.families().size(), MAX_PAIRS, marriages, parentEdges, genomes);
        return result;
    }

    /**
     * Runs the initialisation pass: growth profiles and genomes, no kinship edge (idempotent).
     *
     * @param userId owner of the AI usage, null skips the model
     *
     * @param projectId project id
     *
     * @param gameSecond current world second, null treated as zero
     *
     * @return result with zero families, marriages and parent edges, never null
     */
    public Result ensureProfileAndGenome(Long userId, Long projectId, Long gameSecond) {
        if (projectId == null) {
            return Result.EMPTY;
        }
        long gs = gameSecond == null ? 0L : gameSecond;
        List<NpcDiagnosticView> chars = npcDiagnosticsPort.charactersOfProject(projectId);
        if (chars == null || chars.isEmpty()) {
            return Result.EMPTY;
        }
        int profilesFixed = completeProfiles(userId, projectId, chars, gs);
        if (profilesFixed > 0) {
            chars = npcDiagnosticsPort.charactersOfProject(projectId);
        }
        int genomes = fileGenomes(projectId, chars);
        log.info("[家族] 基因建档完成：project={}, 档案 +{}, 基因 +{}（不落婚姻与亲子边）",
                projectId, profilesFixed, genomes);
        return new Result(profilesFixed, 0, 0, 0, genomes);
    }

    /**
     * Completes gender, age, birth second and stage for every character.
     *
     * @param userId owner of the AI usage, null skips the model
     *
     * @param projectId project id
     *
     * @param chars characters to complete
     *
     * @param gameSecond current world second
     *
     * @return number of characters whose profile changed, zero when the pass failed
     */
    private int completeProfiles(Long userId, Long projectId, List<NpcDiagnosticView> chars, long gameSecond) {
        try {
            return profileCompletionService.complete(userId, projectId, chars, gameSecond);
        } catch (Exception e) {
            log.warn("[家族] 成长档案补齐失败（继续用现有字段）: project={} 原因={}", projectId, e.getMessage());
            return 0;
        }
    }

    /**
     * Writes the planned marriage edges, skipping anyone already married and any blood-related pair.
     *
     * @param projectId project id
     *
     * @param plan family graph plan
     *
     * @return number of edges written
     */
    private int writeMarriages(Long projectId, FamilyGraphPlanner.Plan plan) {
        int marriages = 0;
        for (FamilyGraphPlanner.MarriagePlan m : plan.marriages()) {
            try {
                if (lineageService.isMarried(projectId, m.husbandRef())
                        || lineageService.isMarried(projectId, m.wifeRef())) {
                    continue;
                }
                // The planner already isolates clusters and bands; the authoritative check runs again here
                if (lineageService.isBloodRelated(projectId, m.husbandRef(), m.wifeRef())) {
                    log.warn("[家族] 跳过血亲婚配：{} × {}（家族 {}）", m.husbandRef(), m.wifeRef(), m.familyKey());
                    continue;
                }
                lineageService.marry(projectId, m.husbandRef(), m.wifeRef(), m.gameSecond());
                marriages++;
            } catch (Exception e) {
                log.warn("[家族] 婚姻边落库失败（跳过）: {} × {} 原因={}", m.husbandRef(), m.wifeRef(), e.getMessage());
            }
        }
        return marriages;
    }

    /**
     * Writes the planned parent edges.
     *
     * Only edges that are actually new are counted: counting a skipped existing edge as new made an idempotent
     * rerun report "parent edges +3" while the table had not changed, which is a log that lies.
     *
     * @param projectId project id
     *
     * @param plan family graph plan
     *
     * @return number of edges written
     */
    private int writeParentEdges(Long projectId, FamilyGraphPlanner.Plan plan) {
        int parentEdges = 0;
        for (FamilyGraphPlanner.ParentPlan p : plan.parentEdges()) {
            try {
                if (lineageService.addParentChild(projectId, p.parentRef(), p.childRef(), p.relation(), p.gameSecond())) {
                    parentEdges++;
                }
            } catch (Exception e) {
                log.warn("[家族] 亲子边落库失败（跳过）: {} → {} 原因={}", p.parentRef(), p.childRef(), e.getMessage());
            }
        }
        return parentEdges;
    }

    /**
     * Files one genome row per character: inherited from the recorded parents when there are any, inferred
     * from the persona otherwise.
     *
     * A character is visited once even when the roster lists it twice (merged sources), because the genome
     * table is unique on (project_id, npc_ref) and the second write would be a unique index violation.
     *
     * @param projectId project id
     *
     * @param chars characters to file
     *
     * @return number of rows written
     */
    private int fileGenomes(Long projectId, List<NpcDiagnosticView> chars) {
        int genomes = 0;
        java.util.Set<String> genomeSeen = new java.util.LinkedHashSet<>();
        for (NpcDiagnosticView c : chars) {
            String cRef = c == null || c.characterId() == null ? null : NpcRefs.of(c.characterId());
            if (cRef == null || !genomeSeen.add(cRef)) {
                continue;
            }
            try {
                // ensureXxx returns the existing row rather than null, so presence is probed first; otherwise
                // an idempotent rerun always reports "genomes +2" against zero rows written
                boolean existed = genomeService.find(projectId, cRef).isPresent();
                Optional<String> fatherRef = lineageService.fatherOf(projectId, cRef);
                Optional<String> motherRef = lineageService.motherOf(projectId, cRef);
                NpcDiagnosticView father = characterOf(projectId, fatherRef.orElse(null));
                NpcDiagnosticView mother = characterOf(projectId, motherRef.orElse(null));
                Object built = father != null || mother != null
                        ? genomeService.ensureInherited(projectId, c, father, mother,
                                deterministicRandom.randomOf(projectId * 1000L + c.characterId()))
                        : genomeService.ensureInferred(projectId, c);
                if (!existed && built != null) {
                    genomes++;
                }
            } catch (Exception e) {
                log.warn("[家族] 基因建档失败（跳过）: {} 原因={}", cRef, e.getMessage());
            }
        }
        return genomes;
    }

    /**
     * Resolves a character by reference.
     *
     * @param projectId project id
     *
     * @param ref unified character reference
     *
     * @return the character, or null when the reference is invalid, unknown or from another project
     */
    private NpcDiagnosticView characterOf(Long projectId, String ref) {
        Long id = NpcRefs.idOf(ref);
        if (id == null || projectId == null) {
            return null;
        }
        NpcDiagnosticView c = npcDiagnosticsPort.characterOf(id);
        if (c == null || c.projectId() == null || !c.projectId().equals(projectId)) {
            return null;
        }
        return c;
    }
}

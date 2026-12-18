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

package com.holzyn.actor.domain.character.service;

import com.holzyn.actor.domain.npc.profile.entity.ActorCharacter;
import com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository;
import com.holzyn.actor.domain.npc.relation.entity.ActorCharacterRelation;
import com.holzyn.actor.domain.npc.relation.repository.ActorCharacterRelationRepository;
import com.holzyn.actor.shared.dto.character.CharacterEdgeDraft;
import com.holzyn.actor.shared.dto.character.RelationConsistencySummary;
import com.holzyn.actor.shared.dto.worldgen.RelationWebView;
import com.holzyn.actor.shared.port.character.CharacterCommandPort;
import com.holzyn.actor.shared.port.character.CharacterEdgePort;
import com.holzyn.actor.shared.port.worldgen.RelationWebPort;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Runs one consistency pass over a world's relation topology.
 *
 * <p>The pass has to start by writing the design, not by reading the table: the cast-to-cast edges
 * live in the web until something applies them, and checking a table that is missing the very edges
 * the world was designed around would report a clean topology that does not exist. Applying them
 * first also makes the step idempotent, since the edge contract upserts.</p>
 *
 * <p>Planning and applying are separate on purpose. {@link RelationConsistencyPlan} is a pure
 * function over a snapshot, so every rule is testable without a database; this class only gathers
 * the snapshot, hands the plan to the existing writers, and reports what happened. Deletions and
 * type downgrades go through the relation service, additions through the edge contract, and age
 * corrections through the command contract — three entries that already own those writes, so the
 * pass adds a rule set rather than a fourth way to write a relation row.</p>
 *
 * <p>Nothing here opens a transaction. Each write is its own short unit, and the caller is the
 * sequential world-initialization loop, which must be able to retry this step alone.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RelationConsistencyService {

    private final RelationWebPort relationWeb;

    private final CharacterRelationService relationService;

    private final CharacterEdgePort edges;

    private final CharacterCommandPort commands;

    private final ActorCharacterRepository characters;

    private final ActorCharacterRelationRepository relations;

    /**
     * Reconciles the relation topology of one project.
     *
     * @param projectId project id
     *
     * @return what was designed, written, corrected and left; {@link RelationConsistencySummary#NONE}
     *         when the world never designed a relation web
     */
    public RelationConsistencySummary reconcile(long projectId) {
        RelationWebView web = relationWeb.webOf(projectId);
        if (web.castEdges().isEmpty() && web.slots().isEmpty()) {
            return RelationConsistencySummary.NONE;
        }
        try {
            return reconcile(projectId, web);
        } catch (RuntimeException e) {
            // The web exists, so the step must not fall back to inferring relations: replacing a
            // design because one pass failed would leave the world with a topology nobody wrote.
            log.warn("[关系校验] 校验失败（保留关系网设计，不改为 AI 识别）：project={}，原因={}",
                    projectId, e.getMessage());
            return new RelationConsistencySummary(true, web.castEdges().size(), web.slots().size(),
                    0, 0, 0, 0, 0, 1, List.of("一致性校验失败：" + e.getMessage()));
        }
    }

    /** Applies the design, plans the repairs and hands each one to the writer that owns it. */
    private RelationConsistencySummary reconcile(long projectId, RelationWebView web) {
        int written = relationWeb.applyCastEdges(projectId);
        RelationConsistencyPlan.Snapshot snapshot = snapshot(projectId, web);
        RelationConsistencyPlan.Plan plan = RelationConsistencyPlan.plan(snapshot);

        int removed = plan.removeRows().isEmpty()
                ? 0 : relationService.removeRows(projectId, plan.removeRows());
        int retyped = plan.retypeRows().isEmpty()
                ? 0 : relationService.retypeRows(projectId, plan.retypeRows());
        int aged = 0;
        for (Map.Entry<Long, Integer> entry : plan.ages().entrySet()) {
            commands.applyStage(entry.getKey(), null, entry.getValue(), null);
            aged++;
        }
        for (RelationConsistencyPlan.NewEdge edge : plan.addRows()) {
            edges.upsertEdge(new CharacterEdgeDraft(projectId, edge.fromId(), edge.toId(), edge.type(),
                    null, edge.note(), null, null));
        }

        int rows = snapshot.rows().size() - removed + plan.addRows().size();
        RelationConsistencySummary summary = new RelationConsistencySummary(true,
                web.castEdges().size(), web.slots().size(), written + plan.addRows().size(),
                removed, retyped, aged, rows, plan.issues().size(), plan.issues());
        logSummary(projectId, summary, plan);
        return summary;
    }

    /** Reads the three sides the pass compares: the people, the stored rows and the filled slots. */
    private RelationConsistencyPlan.Snapshot snapshot(long projectId, RelationWebView web) {
        List<RelationConsistencyPlan.Person> people = new ArrayList<>();
        for (ActorCharacter character : characters.findByProjectIdAndDeletedOrderByIdAsc(projectId, 0)) {
            if (character == null || character.getId() == null) {
                continue;
            }
            people.add(new RelationConsistencyPlan.Person(character.getId(), character.getName(),
                    character.getType(), character.getAge(), character.getGender()));
        }
        List<RelationConsistencyPlan.Row> rows = new ArrayList<>();
        for (ActorCharacterRelation relation : relations.findByProjectId(projectId)) {
            if (relation == null || relation.getId() == null) {
                continue;
            }
            rows.add(new RelationConsistencyPlan.Row(relation.getId(),
                    id(relation.getFromCharacterId()), id(relation.getToCharacterId()),
                    relation.getFromName(), relation.getToName(), relation.getRelationType()));
        }
        return new RelationConsistencyPlan.Snapshot(people, rows, web.castEdges(),
                relationWeb.filledSlots(projectId));
    }

    /**
     * Logs the outcome: one summary line, then the repairs and the issues it could not repair.
     *
     * Repairs are capped like issues, because a world whose relation table was written twice would
     * otherwise print hundreds of identical lines and bury the one line that matters.
     */
    private void logSummary(long projectId, RelationConsistencySummary summary,
                            RelationConsistencyPlan.Plan plan) {
        log.info("[关系校验] project={}：核心角色边 {} / 槽位 {}，落边 {} 行，删除 {} 行，降级 {} 行，"
                        + "改龄 {} 人，现存 {} 行，遗留违规 {} 条",
                projectId, summary.castEdges(), summary.slots(), summary.written(), summary.removed(),
                summary.retyped(), summary.agesAdjusted(), summary.rows(), summary.violations());
        int logged = 0;
        for (String fix : plan.fixes()) {
            if (logged++ >= RelationConsistencyPlan.MAX_ISSUES) {
                log.info("[关系校验] 其余修正略（共 {} 条）", plan.fixes().size());
                break;
            }
            log.info("[关系校验] 修正：{}", fix);
        }
        for (String issue : summary.notes()) {
            log.warn("[关系校验] 遗留：{}", issue);
        }
    }

    private static long id(Long value) {
        return value == null || value <= 0 ? 0L : value;
    }
}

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

package com.holzyn.actor.domain.worldgen.service;

import com.holzyn.actor.domain.worldgen.dto.RelationSlotDraft;
import com.holzyn.actor.domain.worldgen.entity.ActorWorldgenRelationSeed;
import com.holzyn.actor.domain.worldgen.entity.ActorWorldgenRelationWeb;
import com.holzyn.actor.domain.worldgen.repository.ActorWorldgenRelationSeedRepository;
import com.holzyn.actor.domain.worldgen.repository.ActorWorldgenRelationWebRepository;
import com.holzyn.actor.shared.dto.worldgen.RelationEdgeView;
import com.holzyn.actor.shared.util.RelationCodes;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Sole writer and reader of the relation web and its slots.
 *
 * <p>Both tables belong to world generation, and one service owns them so that "who writes the
 * web" has exactly one answer. Every other module reaches this data through
 * {@link com.holzyn.actor.shared.port.worldgen.RelationWebPort}.</p>
 *
 * <p>Writing keeps two different rules on purpose. Edges are replaced, because the latest design is
 * the whole truth about who knows whom. Slots are merged, because a retried workflow must not
 * duplicate them (the unique key would reject it) and must not resurrect a slot that already
 * received a person — an existing slot is refreshed only while it is still pending. That second
 * rule is also why the writer never deletes rows: a filled slot is evidence that the world got the
 * person it asked for.</p>
 *
 * <p>Parsing is tolerant on purpose. Edges arrive from a model, so a malformed element costs that
 * element, not the whole web; an unparsable payload leaves the world with no web instead of failing
 * the workflow step that produced it.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RelationWebStoreService {

    /** Origin value for a web produced by the character workflow. */
    public static final String SOURCE_WORKFLOW = "workflow";

    /** Origin value for a web maintained by hand. */
    public static final String SOURCE_MANUAL = "manual";

    /** Static JSON codec (Jackson 3). */
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final ActorWorldgenRelationWebRepository webRepository;

    private final ActorWorldgenRelationSeedRepository seedRepository;

    /**
     * Stores the web of a project, merging edges and slots into whatever is already there.
     *
     * <p>Edges are lowercased into canonical codes and de-duplicated by {@code (from, to, code)},
     * because a model that lists the same pair twice with different casing is describing one
     * relation, not two. Slots are matched by their unique key; a slot that already received a
     * character keeps that character.</p>
     *
     * @param projectId project id
     *
     * @param taskId    generation task, may be null for a manually maintained web
     *
     * @param source    origin value, null falls back to {@link #SOURCE_WORKFLOW}
     *
     * @param edges     cast-to-cast edges, may be null
     *
     * @param slots     slots to store, may be null
     *
     * @return number of slots created or refreshed
     */
    @Transactional
    public int saveWeb(long projectId, Long taskId, String source,
                       List<RelationEdgeView> edges, List<RelationSlotDraft> slots) {
        List<RelationEdgeView> cleanEdges = cleanEdges(edges);
        ActorWorldgenRelationWeb web = webRepository.findByProjectId(projectId).orElseGet(() -> {
            ActorWorldgenRelationWeb created = new ActorWorldgenRelationWeb();
            created.setProjectId(projectId);
            return created;
        });
        web.setTaskId(taskId);
        web.setSource(source == null || source.isBlank() ? SOURCE_WORKFLOW : source.trim());
        web.setEdgesJson(writeEdges(cleanEdges));
        ActorWorldgenRelationWeb saved = webRepository.save(web);

        Map<String, ActorWorldgenRelationSeed> existing = new LinkedHashMap<>();
        for (ActorWorldgenRelationSeed seed : seedRepository.findByProjectIdOrderByRequiredFlagDescIdAsc(projectId)) {
            existing.put(slotKey(seed.getAnchorCharacterId(), seed.getRelationCode(), seed.getSlotIndex()), seed);
        }
        int touched = 0;
        if (slots != null) {
            for (RelationSlotDraft draft : slots) {
                if (draft == null || RelationCodes.isKnown(draft.relationCode()) == false) {
                    continue;
                }
                String code = RelationCodes.normalize(draft.relationCode());
                ActorWorldgenRelationSeed seed = existing.get(slotKey(draft.anchorCharacterId(), code, draft.slotIndex()));
                if (seed == null) {
                    seed = new ActorWorldgenRelationSeed();
                    seed.setProjectId(projectId);
                    seed.setAnchorCharacterId(draft.anchorCharacterId());
                    seed.setRelationCode(code);
                    seed.setSlotIndex(draft.slotIndex());
                    seed.setStatus(ActorWorldgenRelationSeed.STATUS_PENDING);
                } else if (!ActorWorldgenRelationSeed.STATUS_PENDING.equals(seed.getStatus())) {
                    // A slot that already carries a person is evidence, not a draft: leave it alone.
                    continue;
                }
                seed.setWebId(saved.getId());
                seed.setRequiredFlag(draft.required());
                seed.setDisplayRole(draft.displayRole());
                seed.setHintGender(draft.hintGender());
                seed.setAgeMin(draft.ageMin());
                seed.setAgeMax(draft.ageMax());
                seed.setHintOccupation(draft.hintOccupation());
                seed.setHintAffiliation(draft.hintAffiliation());
                seed.setHintLocation(draft.hintLocation());
                seed.setNote(draft.note());
                seed.setCohabit(draft.cohabit());
                ActorWorldgenRelationSeed stored = seedRepository.save(seed);
                existing.put(slotKey(stored.getAnchorCharacterId(), stored.getRelationCode(),
                        stored.getSlotIndex()), stored);
                touched++;
            }
        }
        log.info("[relation-web] 关系网落库：project={}，边 {} 条，槽位 {}/{} 条（请求 {}）",
                projectId, cleanEdges.size(), touched, existing.size(), slots == null ? 0 : slots.size());
        return touched;
    }

    /**
     * Finds the web row of a project.
     *
     * @param projectId project id
     *
     * @return the row, empty when the world has no web
     */
    @Transactional(readOnly = true)
    public Optional<ActorWorldgenRelationWeb> webOf(long projectId) {
        return webRepository.findByProjectId(projectId);
    }

    /**
     * Reads the cast-to-cast edges of a project's web.
     *
     * @param projectId project id
     *
     * @return edges, never null; empty when there is no web or the payload is unusable
     */
    @Transactional(readOnly = true)
    public List<RelationEdgeView> castEdgesOf(long projectId) {
        return webRepository.findByProjectId(projectId)
                .map(web -> readEdges(web.getEdgesJson()))
                .orElseGet(List::of);
    }

    /**
     * Lists the slots of a project, required ones first, then creation order.
     *
     * @param projectId project id
     *
     * @return slots, never null
     */
    @Transactional(readOnly = true)
    public List<ActorWorldgenRelationSeed> seedsOf(long projectId) {
        return seedRepository.findByProjectIdOrderByRequiredFlagDescIdAsc(projectId);
    }

    /**
     * Lists the slots still waiting for a person.
     *
     * @param projectId project id
     *
     * @param limit     maximum number of slots, zero or negative means no limit
     *
     * @return pending slots, never null
     */
    @Transactional(readOnly = true)
    public List<ActorWorldgenRelationSeed> pendingSeeds(long projectId, int limit) {
        List<ActorWorldgenRelationSeed> pending = seedRepository
                .findByProjectIdAndStatusOrderByRequiredFlagDescIdAsc(
                        projectId, ActorWorldgenRelationSeed.STATUS_PENDING);
        if (limit <= 0 || pending.size() <= limit) {
            return pending;
        }
        return new ArrayList<>(pending.subList(0, limit));
    }

    /**
     * Marks a pending slot as filled.
     *
     * @param projectId         project id
     *
     * @param seedId            slot id
     *
     * @param filledCharacterId character that fills it
     *
     * @return true when the slot changed state
     */
    @Transactional
    public boolean markFilled(long projectId, long seedId, long filledCharacterId) {
        ActorWorldgenRelationSeed seed = seedRepository.findByIdAndProjectId(seedId, projectId).orElse(null);
        if (seed == null || !ActorWorldgenRelationSeed.STATUS_PENDING.equals(seed.getStatus())) {
            return false;
        }
        seed.setStatus(ActorWorldgenRelationSeed.STATUS_FILLED);
        seed.setFilledCharacterId(filledCharacterId);
        seedRepository.save(seed);
        return true;
    }

    /**
     * Marks a pending slot as skipped.
     *
     * @param projectId project id
     *
     * @param seedId    slot id
     *
     * @return true when the slot changed state
     */
    @Transactional
    public boolean markSkipped(long projectId, long seedId) {
        ActorWorldgenRelationSeed seed = seedRepository.findByIdAndProjectId(seedId, projectId).orElse(null);
        if (seed == null || !ActorWorldgenRelationSeed.STATUS_PENDING.equals(seed.getStatus())) {
            return false;
        }
        seed.setStatus(ActorWorldgenRelationSeed.STATUS_SKIPPED);
        seedRepository.save(seed);
        return true;
    }

    // ==================== JSON ====================

    /**
     * Drops unusable edges and folds duplicates into the first occurrence.
     *
     * @param edges raw edges, may be null
     *
     * @return clean edges, never null
     */
    private static List<RelationEdgeView> cleanEdges(List<RelationEdgeView> edges) {
        Map<String, RelationEdgeView> unique = new LinkedHashMap<>();
        if (edges == null) {
            return List.of();
        }
        for (RelationEdgeView edge : edges) {
            if (edge == null || edge.fromName() == null || edge.toName() == null) {
                continue;
            }
            String from = edge.fromName().trim();
            String to = edge.toName().trim();
            String code = RelationCodes.normalize(edge.relationCode());
            if (from.isEmpty() || to.isEmpty() || code == null || from.equals(to)) {
                continue;
            }
            String key = from + '\u0000' + to + '\u0000' + code;
            RelationEdgeView kept = unique.get(key);
            if (kept == null) {
                unique.put(key, new RelationEdgeView(from, to, code, edge.displayLabel(), edge.note(),
                        edge.cohabit()));
            } else if ((kept.displayLabel() == null || kept.displayLabel().isBlank())
                    && edge.displayLabel() != null && !edge.displayLabel().isBlank()) {
                unique.put(key, new RelationEdgeView(from, to, code, edge.displayLabel(),
                        kept.note() == null ? edge.note() : kept.note(), kept.cohabit() || edge.cohabit()));
            }
        }
        return List.copyOf(unique.values());
    }

    /**
     * Serialises edges into the stored array shape.
     *
     * @param edges clean edges
     *
     * @return JSON array text
     */
    private static String writeEdges(List<RelationEdgeView> edges) {
        try {
            return MAPPER.writeValueAsString(edges);
        } catch (RuntimeException e) {
            log.warn("[relation-web] 关系网边序列化失败，按空关系网落库：{}", e.getMessage());
            return "[]";
        }
    }

    /**
     * Reads the stored array shape, skipping elements that no longer parse.
     *
     * @param json stored JSON, may be null
     *
     * @return edges, never null
     */
    private static List<RelationEdgeView> readEdges(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            JsonNode root = MAPPER.readTree(json);
            if (!root.isArray()) {
                return List.of();
            }
            List<RelationEdgeView> edges = new ArrayList<>();
            for (JsonNode node : root) {
                String from = node.path("fromName").asText("").trim();
                String to = node.path("toName").asText("").trim();
                String code = RelationCodes.normalize(node.path("relationCode").asText(""));
                if (from.isEmpty() || to.isEmpty() || code == null || from.equals(to)) {
                    continue;
                }
                String label = node.path("displayLabel").asText("");
                edges.add(new RelationEdgeView(from, to, code,
                        label.isBlank() ? null : label,
                        node.path("note").asText(""),
                        node.path("cohabit").asBoolean()));
            }
            return edges;
        } catch (RuntimeException e) {
            log.warn("[relation-web] 关系网边 JSON 解析失败，按无关系处理：{}", e.getMessage());
            return List.of();
        }
    }

    /**
     * Unique-key text of a slot.
     *
     * @param anchorCharacterId anchor character id
     *
     * @param code              relation code
     *
     * @param slotIndex         slot ordinal
     *
     * @return key text
     */
    private static String slotKey(Long anchorCharacterId, String code, Integer slotIndex) {
        return anchorCharacterId + "/" + code + "/" + slotIndex;
    }
}

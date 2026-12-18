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

package com.holzyn.actor.domain.crowd.service;

import com.holzyn.actor.domain.npc.profile.entity.ActorCharacter;
import com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository;
import com.holzyn.actor.shared.dto.character.CharacterEdgeDraft;
import com.holzyn.actor.shared.dto.worldgen.RelationSlotView;
import com.holzyn.actor.shared.i18n.LocalizedText;
import com.holzyn.actor.shared.i18n.RequestLanguage;
import com.holzyn.actor.shared.port.character.CharacterEdgePort;
import com.holzyn.actor.shared.port.worldgen.RelationWebPort;
import com.holzyn.actor.shared.util.RelationCodes;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Settles the people a resident batch was generated for: it closes their slot in the relation web
 * and writes the edges that make the new person reachable from the anchor.
 *
 * Generation and saving are two calls, so the intent of each generated name has to survive between
 * them. It is remembered here, keyed by project and name, and consumed once the row exists: a slot
 * can only be closed against a character id, and a draft has none yet.
 *
 * Nothing here is allowed to fail the save. The residents are already inserted when this runs, and
 * a missing anchor or a stale slot must cost one edge, never the batch; every step is isolated and
 * only logged.
 *
 * Edges are written through the edge contract rather than the repository so a repeated world
 * initialization refreshes them instead of duplicating them, and so this class stays outside the
 * question of which table a relation lives in.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RelationFillSettlement {

    /** Cap of remembered intents, so a discarded draft batch cannot grow the map for ever. */
    private static final int MAX_PENDING = 2000;

    private final RelationWebPort relationWeb;

    private final CharacterEdgePort edges;

    private final ActorCharacterRepository characters;

    /** name of a generated person -> what the batch asked them to be. */
    private final Map<String, Assignment> pending = new LinkedHashMap<>();

    /** One generated person and the seat they were generated for. */
    private record Assignment(RelationSlotView slot, int circle, RelationFillPlan.Circle circlePlan) {
    }

    /** A saved resident: the name the model chose and the id the row got. */
    public record Saved(String name, Long characterId) {
    }

    /**
     * Remembers why a name was generated, until the row that carries it is saved.
     *
     * A name without a slot and without a circle is not remembered: it is a free-form resident and
     * has nothing to settle.
     */
    public void remember(long projectId, String name, RelationSlotView slot, int circle,
                         RelationFillPlan.Circle circlePlan) {
        if (name == null || name.isBlank() || (slot == null && circle < 0)) {
            return;
        }
        synchronized (pending) {
            pending.put(key(projectId, name.trim()), new Assignment(slot, circle, circlePlan));
            while (pending.size() > MAX_PENDING) {
                String eldest = pending.keySet().iterator().next();
                pending.remove(eldest);
            }
        }
    }

    /**
     * Closes the slots and writes the edges of one saved batch.
     *
     * Returns the number of relation rows written, counting both directions of a symmetric edge;
     * names that were never remembered are skipped, which is the normal case for a free-form batch.
     */
    public int settle(long projectId, List<Saved> saved) {
        if (saved == null || saved.isEmpty()) {
            return 0;
        }
        Map<String, Long> ids = new HashMap<>();
        Map<Integer, List<Saved>> members = new LinkedHashMap<>();
        Map<Integer, RelationFillPlan.Circle> plans = new HashMap<>();
        int written = 0;
        int settled = 0;
        for (Saved resident : saved) {
            if (resident == null || resident.name() == null || resident.characterId() == null) {
                continue;
            }
            Assignment assignment = take(projectId, resident.name());
            if (assignment == null) {
                continue;
            }
            settled++;
            try {
                written += closeSlot(projectId, resident, assignment, ids);
                if (assignment.circle() >= 0 && assignment.circlePlan() != null) {
                    members.computeIfAbsent(assignment.circle(), k -> new ArrayList<>()).add(resident);
                    plans.putIfAbsent(assignment.circle(), assignment.circlePlan());
                }
            } catch (RuntimeException e) {
                log.warn("[居民补位] 槽位结算失败（继续处理其余补位）：project={}，name={}，原因={}",
                        projectId, resident.name(), e.getMessage());
            }
        }
        for (Map.Entry<Integer, List<Saved>> entry : members.entrySet()) {
            try {
                written += closeCircle(projectId, entry.getValue(), plans.get(entry.getKey()), ids);
            } catch (RuntimeException e) {
                log.warn("[居民补位] 新关系小圈落边失败：project={}，circle={}，原因={}",
                        projectId, entry.getKey(), e.getMessage());
            }
        }
        if (settled > 0) {
            log.info("[居民补位] 结算完成：project={}，结算 {} 位（入库 {} 位），小圈 {} 组，写入关系 {} 行",
                    projectId, settled, saved.size(), members.size(), written);
        }
        return written;
    }

    /** Marks the slot filled and links the new resident to the anchor. */
    private int closeSlot(long projectId, Saved resident, Assignment assignment, Map<String, Long> ids) {
        RelationSlotView slot = assignment.slot();
        if (slot == null) {
            return 0;
        }
        relationWeb.markFilled(projectId, slot.seedId(), resident.name());
        Long anchorId = idOf(projectId, slot.anchorName(), ids);
        if (anchorId == null || anchorId.equals(resident.characterId())) {
            return 0;
        }
        return linkSlot(projectId, slot, anchorId, resident.characterId());
    }

    /** Writes the edge between anchor and resident, oriented by the relation code. */
    private int linkSlot(long projectId, RelationSlotView slot, long anchorId, long residentId) {
        String code = slot.relationCode();
        String type = RelationCodes.edgeType(code, slot.displayRole());
        if (type == null) {
            return 0;
        }
        String note = slot.note();
        if (RelationCodes.isSymmetric(code)) {
            edges.upsertEdge(edge(projectId, residentId, anchorId, type, note));
            edges.upsertEdge(edge(projectId, anchorId, residentId, type, note));
            return 2;
        }
        boolean anchorSource = RelationCodes.anchorIsSource(code);
        long from = anchorSource ? anchorId : residentId;
        long to = anchorSource ? residentId : anchorId;
        edges.upsertEdge(edge(projectId, from, to, type, note));
        return 1;
    }

    /** Writes every pair inside one circle, plus the outward link of its first member. */
    private int closeCircle(long projectId, List<Saved> members, RelationFillPlan.Circle plan,
                            Map<String, Long> ids) {
        int written = 0;
        // The note is world text, so it is spelled in the world's language rather than in Chinese.
        String note = LocalizedText.current("旧识：同在一处讨生活，彼此熟识",
                "Old acquaintances: they make a living in the same place and know each other");
        for (int i = 0; i < members.size(); i++) {
            for (int j = i + 1; j < members.size(); j++) {
                written += bothWays(projectId, members.get(i).characterId(), members.get(j).characterId(),
                        RelationCodes.edgeType(RelationCodes.FRIEND, null), note);
            }
        }
        if (plan != null && plan.linked() && !members.isEmpty()) {
            Long linkId = idOf(projectId, plan.linkName(), ids);
            if (linkId != null && !linkId.equals(members.get(0).characterId())) {
                written += bothWays(projectId, members.get(0).characterId(), linkId,
                        RelationCodes.edgeType(RelationCodes.FRIEND, null),
                        LocalizedText.format(RequestLanguage.current(),
                                "旧识：从%s那一头就认得的人",
                                "An old acquaintance known through %s", plan.linkName()));
            }
        }
        return written;
    }

    /** Writes a symmetric edge in both directions; the relation table stores one row per direction. */
    private int bothWays(long projectId, Long first, Long second, String type, String note) {
        if (first == null || second == null || first.equals(second) || type == null) {
            return 0;
        }
        edges.upsertEdge(edge(projectId, first, second, type, note));
        edges.upsertEdge(edge(projectId, second, first, type, note));
        return 2;
    }

    private static CharacterEdgeDraft edge(long projectId, long from, long to, String type, String note) {
        return new CharacterEdgeDraft(projectId, from, to, type, null, note, null, null);
    }

    /** Takes the remembered intent of a name, once. */
    private Assignment take(long projectId, String name) {
        synchronized (pending) {
            return pending.remove(key(projectId, name.trim()));
        }
    }

    /** Resolves a character name inside the project, caching the scan for the rest of the batch. */
    private Long idOf(long projectId, String name, Map<String, Long> ids) {
        if (name == null || name.isBlank()) {
            return null;
        }
        String key = name.trim();
        Long cached = ids.get(key);
        if (cached != null) {
            return cached;
        }
        Long found = null;
        for (ActorCharacter character : characters.findByProjectIdAndDeletedOrderByIdAsc(projectId, 0)) {
            if (key.equals(character.getName()) && character.getId() != null) {
                found = character.getId();
                break;
            }
        }
        if (found != null) {
            ids.put(key, found);
        }
        return found;
    }

    private static String key(long projectId, String name) {
        return projectId + "\u0000" + name;
    }
}

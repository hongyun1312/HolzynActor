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

package com.holzyn.actor.domain.worldgen.plugin;

import com.holzyn.actor.domain.worldgen.entity.ActorWorldgenRelationSeed;
import com.holzyn.actor.domain.worldgen.service.RelationWebStoreService;
import com.holzyn.actor.shared.dto.character.CharacterEdgeDraft;
import com.holzyn.actor.shared.dto.character.CharacterProfileView;
import com.holzyn.actor.shared.dto.worldgen.FilledSlotView;
import com.holzyn.actor.shared.dto.worldgen.RelationEdgeView;
import com.holzyn.actor.shared.dto.worldgen.RelationSlotView;
import com.holzyn.actor.shared.dto.worldgen.RelationWebView;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.port.character.CharacterEdgePort;
import com.holzyn.actor.shared.port.worldgen.RelationWebPort;
import com.holzyn.actor.shared.util.RelationCodes;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Relation web port implementation.
 *
 * <p>The adapter exists so the storage shape stays inside world generation. Names are resolved to
 * characters here rather than in the store, because resolving is a read of the character table that
 * belongs to its provider, and the store has no business knowing how a character is looked up.</p>
 *
 * <p>Nothing here opens a transaction: each store call carries its own short transaction, and the
 * caller is the sequential world-initialization loop, which needs every step to fail on its own.</p>
 *
 * <p>Every unresolved name is skipped rather than raised. The web is authored from a model output
 * and the anchor may legitimately not exist yet (a slot generated before the roster was persisted),
 * so a hard failure would abort the whole step over one typo; a warning leaves the remaining slots
 * usable and the missing ones repairable.</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RelationWebPortAdapter implements RelationWebPort {

    private final RelationWebStoreService store;

    private final CharacterQueryPort characters;

    private final CharacterEdgePort edges;

    @Override
    public List<RelationSlotView> pendingSlots(long projectId, int limit) {
        List<ActorWorldgenRelationSeed> seeds = store.pendingSeeds(projectId, limit);
        Map<Long, CharacterProfileView> anchors = new HashMap<>();
        List<RelationSlotView> out = new ArrayList<>(seeds.size());
        for (ActorWorldgenRelationSeed seed : seeds) {
            out.add(toView(projectId, seed, anchors));
        }
        return out;
    }

    @Override
    public List<FilledSlotView> filledSlots(long projectId) {
        List<ActorWorldgenRelationSeed> seeds = store.seedsOf(projectId);
        List<FilledSlotView> out = new ArrayList<>();
        for (ActorWorldgenRelationSeed seed : seeds) {
            if (!ActorWorldgenRelationSeed.STATUS_FILLED.equals(seed.getStatus())
                    || seed.getFilledCharacterId() == null || seed.getFilledCharacterId() <= 0
                    || seed.getAnchorCharacterId() == null) {
                continue;
            }
            out.add(new FilledSlotView(seed.getId() == null ? 0L : seed.getId(),
                    seed.getAnchorCharacterId(), seed.getRelationCode(), seed.getDisplayRole(),
                    seed.getFilledCharacterId()));
        }
        return out;
    }

    @Override
    public RelationWebView webOf(long projectId) {
        List<RelationEdgeView> castEdges = store.castEdgesOf(projectId);
        List<ActorWorldgenRelationSeed> seeds = store.seedsOf(projectId);
        Map<Long, CharacterProfileView> anchors = new HashMap<>();
        List<RelationSlotView> slots = new ArrayList<>(seeds.size());
        for (ActorWorldgenRelationSeed seed : seeds) {
            slots.add(toView(projectId, seed, anchors));
        }
        return new RelationWebView(castEdges, slots);
    }

    @Override
    public int applyCastEdges(long projectId) {
        List<RelationEdgeView> castEdges = store.castEdgesOf(projectId);
        int written = 0;
        for (RelationEdgeView edge : castEdges) {
            CharacterProfileView from = characters.profileByName(projectId, edge.fromName());
            CharacterProfileView to = characters.profileByName(projectId, edge.toName());
            if (from == null || to == null || from.characterId() == null || to.characterId() == null
                    || from.characterId().equals(to.characterId())) {
                log.warn("[relation-web] 跳过无法落边的核心角色关系：project={}，{} -> {}（{}）",
                        projectId, edge.fromName(), edge.toName(), edge.relationCode());
                continue;
            }
            String relationType = RelationCodes.edgeType(edge.relationCode(), edge.displayLabel());
            if (relationType == null) {
                continue;
            }
            edges.upsertEdge(new CharacterEdgeDraft(projectId, from.characterId(), to.characterId(),
                    relationType, null, edge.note(), null, null));
            written++;
            if (RelationCodes.isSymmetric(edge.relationCode())) {
                edges.upsertEdge(new CharacterEdgeDraft(projectId, to.characterId(), from.characterId(),
                        relationType, null, edge.note(), null, null));
                written++;
            }
        }
        log.info("[relation-web] 核心角色关系落边：project={}，写入 {} 行（双向对称关系记两行）", projectId, written);
        return written;
    }

    @Override
    public void markFilled(long projectId, long seedId, String characterName) {
        if (characterName == null || characterName.isBlank()) {
            return;
        }
        CharacterProfileView character = characters.profileByName(projectId, characterName.trim());
        if (character == null || character.characterId() == null) {
            log.warn("[relation-web] 补位角色不存在，槽位保持待补：project={}，slot={}，name={}",
                    projectId, seedId, characterName);
            return;
        }
        if (!store.markFilled(projectId, seedId, character.characterId())) {
            log.info("[relation-web] 槽位状态未变化（已补或已放弃）：project={}，slot={}", projectId, seedId);
        }
    }

    @Override
    public void markSkipped(long projectId, long seedId) {
        store.markSkipped(projectId, seedId);
    }

    /**
     * Projects one stored slot into the contract view, caching the anchor lookup per call.
     *
     * @param projectId project id
     *
     * @param seed      stored slot
     *
     * @param anchors   anchor cache, filled on demand
     *
     * @return slot view
     */
    private RelationSlotView toView(long projectId, ActorWorldgenRelationSeed seed,
                                    Map<Long, CharacterProfileView> anchors) {
        Long anchorId = seed.getAnchorCharacterId();
        CharacterProfileView anchor = null;
        if (anchorId != null) {
            anchor = anchors.get(anchorId);
            if (anchor == null) {
                anchor = characters.profileInProject(anchorId, projectId);
                if (anchor != null) {
                    anchors.put(anchorId, anchor);
                }
            }
        }
        return new RelationSlotView(
                seed.getId() == null ? 0L : seed.getId(),
                anchor == null ? null : anchor.name(),
                anchor == null ? null : anchor.age(),
                anchor == null ? null : anchor.gender(),
                seed.getRelationCode(),
                seed.getDisplayRole(),
                seed.getHintGender(),
                seed.getAgeMin(),
                seed.getAgeMax(),
                seed.getHintOccupation(),
                seed.getHintAffiliation(),
                seed.getHintLocation(),
                seed.getNote(),
                Boolean.TRUE.equals(seed.getCohabit()));
    }
}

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

package com.holzyn.actor.domain.npc.plugin;

import com.holzyn.actor.domain.character.service.RelationRefs;
import com.holzyn.actor.domain.npc.profile.entity.ActorCharacter;
import com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository;
import com.holzyn.actor.domain.npc.relation.entity.ActorCharacterRelation;
import com.holzyn.actor.domain.npc.relation.repository.ActorCharacterRelationRepository;
import com.holzyn.actor.shared.dto.character.CharacterEdgeDraft;
import com.holzyn.actor.shared.port.character.CharacterEdgePort;
import com.holzyn.actor.shared.util.NpcRefs;

import java.util.List;
import java.util.Objects;

/**
 * {@link CharacterEdgePort} 的过渡实现（growth 的关系结构写面）。
 *
 * <p><b>为什么直接落仓储而不是走某个领域服务</b>：{@code actor_character_relation} 目前没有
 * 「唯一写入口」的领域服务——写入散在成长域与 npc 侧各处。这一批正好把成长域的三处收成一个口，
 * 等 搬 npc 时再连同 npc 侧的写点一起升格为构件内的关系服务；此刻再造一个中间层只是搬运对象。</p>
 *
 * <p><b>为什么按「项目内全量 → 内存过滤」而不是给仓储加派生查询</b>：关系表的规模是「项目内角色数 × 少量边」，
 * 一个中型世界几千行；加一个 {@code findByProjectIdAndFromCharacterId...} 派生方法会把这条 SQL 固化进
 * 仓储接口，而它只在低频的婚配/出生/死亡链路上用。等 有了真实性能数据再优化，不为想象中的热点建索引。</p>
 */
public class CharacterEdgePortAdapter implements CharacterEdgePort {

    private final ActorCharacterRelationRepository relationRepository;

    private final ActorCharacterRepository characterRepository;

    /**
     * 构造。
     *
     * @param relationRepository 关系行仓储
     *
     * @param characterRepository 角色档案仓储（只为补 {@code from_name}/{@code to_name} 快照）
     */
    public CharacterEdgePortAdapter(ActorCharacterRelationRepository relationRepository,
                                    ActorCharacterRepository characterRepository) {
        this.relationRepository = relationRepository;
        this.characterRepository = characterRepository;
    }

    @Override
    public void upsertEdge(CharacterEdgeDraft draft) {
        if (draft == null || draft.relationType() == null || draft.relationType().isBlank()) {
            return;
        }
        ActorCharacterRelation row = relationRepository.findByProjectId(draft.projectId()).stream()
                .filter(r -> r != null
                        && Objects.equals(r.getFromCharacterId(), draft.fromCharacterId())
                        && Objects.equals(r.getToCharacterId(), draft.toCharacterId())
                        && draft.relationType().equals(r.getRelationType()))
                .findFirst()
                .orElse(null);
        if (row == null) {
            row = new ActorCharacterRelation();
            row.setProjectId(draft.projectId());
            row.setFromCharacterId(draft.fromCharacterId());
            row.setToCharacterId(draft.toCharacterId());
            row.setFromRef(NpcRefs.of(draft.fromCharacterId()));
            row.setToRef(NpcRefs.of(draft.toCharacterId()));
            row.setFromName(nameOf(draft.fromCharacterId()));
            row.setToName(nameOf(draft.toCharacterId()));
            row.setRelationType(draft.relationType());
        }
        if (draft.relationState() != null) {
            row.setRelationState(draft.relationState());
        }
        if (draft.description() != null) {
            row.setDescription(draft.description());
        }
        if (draft.affinity() != null) {
            row.setAffinity(draft.affinity());
        }
        if (draft.trust() != null) {
            row.setTrust(draft.trust());
        }
        relationRepository.save(row);
    }

    @Override
    public void promoteEdge(CharacterEdgeDraft draft) {
        if (draft == null || draft.relationType() == null || draft.relationType().isBlank()) {
            return;
        }
        ActorCharacterRelation row = relationRepository.findByProjectId(draft.projectId()).stream()
                .filter(r -> r != null
                        && Objects.equals(r.getFromCharacterId(), draft.fromCharacterId())
                        && Objects.equals(r.getToCharacterId(), draft.toCharacterId()))
                .findFirst()
                .orElse(null);
        if (row == null) {
            upsertEdge(draft);
            return;
        }
        row.setRelationType(draft.relationType());
        if (draft.relationState() != null) {
            row.setRelationState(draft.relationState());
        }
        if (draft.description() != null) {
            row.setDescription(draft.description());
        }
        if (draft.affinity() != null) {
            row.setAffinity(draft.affinity());
        }
        if (draft.trust() != null) {
            row.setTrust(draft.trust());
        }
        relationRepository.save(row);
    }

    @Override
    public void removeEdgesOf(long projectId, String npcRef, String relationType) {
        if (npcRef == null || npcRef.isBlank()) {
            return;
        }
        Long id = NpcRefs.idOf(npcRef);
        List<ActorCharacterRelation> doomed = relationRepository.findByProjectId(projectId).stream()
                .filter(r -> r != null
                        && (relationType == null || relationType.equals(r.getRelationType()))
                        && touches(r, id, npcRef))
                .toList();
        if (!doomed.isEmpty()) {
            relationRepository.deleteAll(doomed);
        }
    }

    @Override
    public Long applyCurrentState(CharacterEdgeDraft draft) {
        if (draft == null) {
            return null;
        }
        ActorCharacterRelation row = findByEndpoints(draft.projectId(),
                draft.fromCharacterId(), draft.toCharacterId());
        if (row == null) {
            row = new ActorCharacterRelation();
            row.setProjectId(draft.projectId());
            row.setFromCharacterId(draft.fromCharacterId());
            row.setToCharacterId(draft.toCharacterId());
            row.setFromRef(NpcRefs.of(draft.fromCharacterId()));
            row.setToRef(NpcRefs.of(draft.toCharacterId()));
            row.setFromName(nameOf(draft.fromCharacterId()));
            row.setToName(nameOf(draft.toCharacterId()));
            row.setRelationType(draft.relationType() == null || draft.relationType().isBlank()
                    ? "未知关系" : draft.relationType());
        }
        if (draft.relationState() != null) {
            row.setRelationState(draft.relationState());
        }
        if (draft.description() != null) {
            row.setDescription(draft.description());
        }
        if (draft.affinity() != null) {
            row.setAffinity(draft.affinity());
        }
        if (draft.trust() != null) {
            row.setTrust(draft.trust());
        }
        if (draft.lastInteractionAt() != null) {
            row.setLastInteractionAt(draft.lastInteractionAt());
        }
        return relationRepository.save(row).getId();
    }

    /**
     * 按「角色对」定位当前关系行（<b>不看类型</b>：类型会迁移，定位只看两端是谁）。
     *
     * <p>匹配规则复用 {@link RelationRefs#endpointMatches}——存量行有 {@code character_id=0}
     * 只填了 ref 的老数据，规则若在这里另写一份，就会出现「写进 A 行、读的是 B 行」的双行漂移。</p>
     */
    private ActorCharacterRelation findByEndpoints(long projectId, long fromId, long toId) {
        RelationRefs.Endpoint from = new RelationRefs.Endpoint(NpcRefs.of(fromId), positive(fromId), null);
        RelationRefs.Endpoint to = new RelationRefs.Endpoint(NpcRefs.of(toId), positive(toId), null);
        for (ActorCharacterRelation r : relationRepository.findByProjectId(projectId)) {
            if (r != null
                    && RelationRefs.endpointMatches(r.getFromRef(), r.getFromCharacterId(), r.getFromName(), from)
                    && RelationRefs.endpointMatches(r.getToRef(), r.getToCharacterId(), r.getToName(), to)) {
                return r;
            }
        }
        return null;
    }

    /** id → 正数（0/负数视作「没有 id」，只按 ref 匹配）。 */
    private static Long positive(long id) {
        return id > 0 ? id : null;
    }

    /** 这一行的任一端是这个角色（id 优先，ref 兜底——历史行可能只填了 ref）。 */
    private static boolean touches(ActorCharacterRelation r, Long id, String npcRef) {
        if (id != null && (id.equals(r.getFromCharacterId()) || id.equals(r.getToCharacterId()))) {
            return true;
        }
        return npcRef.equals(r.getFromRef()) || npcRef.equals(r.getToRef());
    }

    private String nameOf(long characterId) {
        return characterRepository.findById(characterId).map(ActorCharacter::getName).orElse(null);
    }
}

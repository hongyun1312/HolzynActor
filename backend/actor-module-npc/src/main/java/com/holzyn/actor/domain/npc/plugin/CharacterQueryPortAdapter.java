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
import com.holzyn.actor.domain.npc.goal.repository.ActorCharacterGoalRepository;
import com.holzyn.actor.domain.npc.profile.entity.ActorAgentProfile;
import com.holzyn.actor.domain.npc.profile.entity.ActorCharacter;
import com.holzyn.actor.domain.npc.profile.repository.ActorAgentProfileRepository;
import com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository;
import com.holzyn.actor.domain.npc.profile.service.NpcTypeResolver;
import com.holzyn.actor.domain.npc.relation.entity.ActorCharacterRelation;
import com.holzyn.actor.domain.npc.relation.repository.ActorCharacterRelationRepository;
import com.holzyn.actor.shared.dto.character.CharacterBrainView;
import com.holzyn.actor.shared.dto.character.CharacterGoalView;
import com.holzyn.actor.shared.dto.character.CharacterProfileView;
import com.holzyn.actor.shared.dto.character.CharacterRefView;
import com.holzyn.actor.shared.dto.character.CharacterRelationView;
import com.holzyn.actor.shared.dto.character.CharacterView;
import com.holzyn.actor.shared.port.CharacterQueryPort;

import java.util.ArrayList;
import java.util.List;

/**
 * {@link CharacterQueryPort} 的过渡实现：把四张 npc 表投影成只读视图。
 *
 * <p><b>为什么不复用 {@code CharacterService.NpcTypeResolver} 之外的门面</b>：记忆侧要的是
 * 「一次拿齐身份 + 脑力 + 目标 + 关系」，而现有门面各自只负责一件事（角色卡、关系生成、目标生成），
 * 拼四个门面进来反而多四次跨域调用。适配器的职责就是「把散在四张表的事实拼成一个回答」。</p>
 *
 * <p><b>软删口径</b>：目标只取 {@code deleted=0}（与 legacy 调用点一致）；角色档不在这里过滤，
 * 因为调用方拿视图后还要按自己那条 {@code deleted == 0} 断言决定抛 404 还是继续——
 * 两种用法（渲染 vs 校验）对「软删该不该看见」的回答不同，过滤塞进投影就只剩一种答案。</p>
 */
public class CharacterQueryPortAdapter implements CharacterQueryPort {

    /** 未软删标记（与全仓 {@code deleted=0} 口径一致）。 */
    private static final int NOT_DELETED = 0;

    /** 特殊型 agent_type（{@code actor_agent_profile.agent_type}）。 */
    private static final String AGENT_TYPE_SPECIAL = "special";

    /** 进行中的目标状态。 */
    private static final String GOAL_STATUS_ACTIVE = "active";

    private final ActorCharacterRepository characterRepository;
    private final ActorAgentProfileRepository agentProfileRepository;
    private final ActorCharacterGoalRepository goalRepository;
    private final ActorCharacterRelationRepository relationRepository;
    private final NpcTypeResolver npcTypeResolver;

    /** 角色门面（可空；{@code requireOwned} 的归属校验与 404 语义在门面里） */
    private final org.springframework.beans.factory.ObjectProvider<
            com.holzyn.actor.domain.character.service.CharacterService> characterServiceProvider;

    /**
     * 构造。
     *
     * @param characterRepository 角色仓储
     *
     * @param agentProfileRepository 代理档案仓储（脑力档位）
     *
     * @param goalRepository 长期目标仓储
     *
     * @param relationRepository 关系仓储
     *
     * @param npcTypeResolver NPC 类型解析器（可空：未装配时特殊型判定按 legacy 口径回退）
     *
     * @param characterServiceProvider 角色门面（可空：仅 {@code requireOwned} 用到，
     *        归属校验的 404 语义在门面里，适配器不复制那份判定）
     */
    public CharacterQueryPortAdapter(ActorCharacterRepository characterRepository,
                                     ActorAgentProfileRepository agentProfileRepository,
                                     ActorCharacterGoalRepository goalRepository,
                                     ActorCharacterRelationRepository relationRepository,
                                     NpcTypeResolver npcTypeResolver,
                                     org.springframework.beans.factory.ObjectProvider<
                                             com.holzyn.actor.domain.character.service.CharacterService>
                                             characterServiceProvider) {
        this.characterRepository = characterRepository;
        this.agentProfileRepository = agentProfileRepository;
        this.goalRepository = goalRepository;
        this.relationRepository = relationRepository;
        this.npcTypeResolver = npcTypeResolver;
        this.characterServiceProvider = characterServiceProvider;
    }

    @Override
    public CharacterView characterOf(long characterId) {
        ActorCharacter c = characterRepository.findById(characterId).orElse(null);
        return c == null ? null : toView(c);
    }

    @Override
    public CharacterView characterInProject(long characterId, long projectId) {
        ActorCharacter c = characterRepository.findByIdAndProjectId(characterId, projectId).orElse(null);
        return c == null ? null : toView(c);
    }

    @Override
    public CharacterBrainView brainOf(long characterId) {
        ActorAgentProfile p = agentProfileRepository
                .findByAgentTypeAndAgentRefId(AGENT_TYPE_SPECIAL, characterId).orElse(null);
        return p == null ? null
                : new CharacterBrainView(p.getBrainLevel(), p.getModelTier(),
                        Integer.valueOf(1).equals(p.getPlanningEnabled()),
                        p.getDecisionFrequency(),
                        Integer.valueOf(1).equals(p.getThinkingEnabled()));
    }

    @Override
    public List<CharacterGoalView> activeGoals(long projectId, String agentRef) {
        List<CharacterGoalView> out = new ArrayList<>();
        for (var g : goalRepository.findByProjectIdAndAgentRefAndStatusAndDeletedOrderByCreatedAtDesc(
                projectId, agentRef, GOAL_STATUS_ACTIVE, NOT_DELETED)) {
            out.add(new CharacterGoalView(g.getTitle(), g.getDescription(), g.getPriority()));
        }
        return out;
    }

    @Override
    public List<CharacterRelationView> relationsOfProject(long projectId) {
        List<ActorCharacterRelation> all = relationRepository.findByProjectId(projectId);
        List<CharacterRelationView> out = new ArrayList<>(all.size());
        for (ActorCharacterRelation r : all) {
            out.add(toRelationView(r));
        }
        return out;
    }

    @Override
    public CharacterRelationView relationBetween(long projectId, long fromCharacterId, String fromRef,
                                                 long toCharacterId, String toRef) {
        RelationRefs.Endpoint from = new RelationRefs.Endpoint(fromRef, positive(fromCharacterId), null);
        RelationRefs.Endpoint to = new RelationRefs.Endpoint(toRef, positive(toCharacterId), null);
        for (ActorCharacterRelation r : relationRepository.findByProjectId(projectId)) {
            if (r != null
                    && RelationRefs.endpointMatches(r.getFromRef(), r.getFromCharacterId(), r.getFromName(), from)
                    && RelationRefs.endpointMatches(r.getToRef(), r.getToCharacterId(), r.getToName(), to)) {
                return toRelationView(r);
            }
        }
        return null;
    }

    /** id → 正数（0/负数视作「没有 id」，只按 ref 匹配）。 */
    private static Long positive(long id) {
        return id > 0 ? id : null;
    }

    /** 关系行 → 视图（关系表只有一个投影，{@code relationsOfProject} 与 {@code relationBetween} 共用）。 */
    private static CharacterRelationView toRelationView(ActorCharacterRelation r) {
        return new CharacterRelationView(r.getFromCharacterId(), r.getToCharacterId(),
                r.getFromRef(), r.getToRef(), r.getFromName(), r.getToName(),
                r.getRelationType(), r.getRelationState(), r.getAffinity(),
                r.getId(), r.getTrust(), r.getDescription());
    }

    @Override
    public boolean isCommonNpc(long projectId, String characterRef) {
        return npcTypeResolver != null && npcTypeResolver.isCommon(projectId, characterRef);
    }

    @Override
    public boolean isSpecialNpc(long projectId, String characterRef) {
        return npcTypeResolver == null || npcTypeResolver.isSpecial(projectId, characterRef);
    }

    @Override
    public List<CharacterRefView> refsOfProject(long projectId) {
        List<CharacterRefView> out = new ArrayList<>();
        for (ActorCharacter c : characterRepository.findByProjectIdAndDeletedOrderByIdAsc(projectId, NOT_DELETED)) {
            out.add(new CharacterRefView(c.getId(), c.getName()));
        }
        return out;
    }

    @Override
    public List<CharacterProfileView> profilesOfProject(long projectId) {
        List<CharacterProfileView> out = new ArrayList<>();
        for (ActorCharacter c : characterRepository.findByProjectIdAndDeletedOrderByIdAsc(projectId, NOT_DELETED)) {
            out.add(toProfile(c));
        }
        return out;
    }

    @Override
    public CharacterProfileView profileOf(long characterId) {
        return characterRepository.findById(characterId).map(CharacterQueryPortAdapter::toProfile).orElse(null);
    }

    @Override
    public String nameOf(long characterId) {
        // findById —— 与 P01 其余读方法的口径不同（它们过滤 deleted）：名字是「历史事实」，
        // 角色软删后历史消息里的署名不该跟着消失，故这里不过滤软删行。
        return characterRepository.findById(characterId).map(ActorCharacter::getName).orElse(null);
    }

    @Override
    public Long projectIdOf(long characterId) {
        // 与 nameOf 同口径：不过滤软删——调度壳要判「这个世界的时钟暂停了没」，
        // 角色被软删并不改变它属于哪个世界。
        return characterRepository.findById(characterId).map(ActorCharacter::getProjectId).orElse(null);
    }

    @Override
    public CharacterProfileView profileInProject(long characterId, long projectId) {
        return characterRepository.findByIdAndProjectId(characterId, projectId)
                .map(CharacterQueryPortAdapter::toProfile).orElse(null);
    }

    @Override
    public List<CharacterProfileView> profilesOfProject(long projectId, Long locationId, String type) {
        List<ActorCharacter> rows;
        if (locationId != null) {
            rows = characterRepository.findByProjectIdAndLocationIdAndDeletedOrderByIdAsc(
                    projectId, locationId, NOT_DELETED);
        } else if (type != null) {
            rows = characterRepository.findByProjectIdAndTypeAndDeletedOrderByIdAsc(projectId, type, NOT_DELETED);
        } else {
            rows = characterRepository.findByProjectIdAndDeletedOrderByIdAsc(projectId, NOT_DELETED);
        }
        List<CharacterProfileView> out = new ArrayList<>(rows.size());
        for (ActorCharacter c : rows) {
            out.add(toProfile(c));
        }
        return out;
    }

    @Override
    public List<CharacterProfileView> profilesOf(List<Long> characterIds) {
        if (characterIds == null || characterIds.isEmpty()) {
            return List.of();
        }
        List<CharacterProfileView> out = new ArrayList<>();
        for (ActorCharacter c : characterRepository.findByIdIn(characterIds)) {
            out.add(toProfile(c));
        }
        return out;
    }

    @Override
    public List<CharacterProfileView> profilesNotDeleted() {
        List<CharacterProfileView> out = new ArrayList<>();
        for (ActorCharacter c : characterRepository.findByDeletedOrderByIdAsc(NOT_DELETED)) {
            out.add(toProfile(c));
        }
        return out;
    }

    @Override
    public List<CharacterProfileView> profilesIncludingDeleted() {
        List<CharacterProfileView> out = new ArrayList<>();
        for (ActorCharacter c : characterRepository.findAll()) {
            out.add(toProfile(c));
        }
        return out;
    }

    @Override
    public List<CharacterProfileView> profilesOfProjectIncludingDeleted(long projectId) {
        List<CharacterProfileView> out = new ArrayList<>();
        for (ActorCharacter c : characterRepository.findByProjectIdOrderByIdAsc(projectId)) {
            out.add(toProfile(c));
        }
        return out;
    }

    @Override
    public CharacterProfileView profileByName(long projectId, String name) {
        List<ActorCharacter> rows = characterRepository.findByProjectIdAndName(projectId, name);
        if (rows == null || rows.isEmpty()) {
            return null;
        }
        // 同名多行取 ID 最小的一条：与 findByProjectIdAndName 的既有调用方（取第一个）同口径。
        ActorCharacter first = rows.get(0);
        for (ActorCharacter c : rows) {
            if (c.getId() != null && (first.getId() == null || c.getId() < first.getId())) {
                first = c;
            }
        }
        return toProfile(first);
    }

    @Override
    public long countOfProject(long projectId) {
        return characterRepository.countByProjectIdAndDeleted(projectId, NOT_DELETED);
    }

    @Override
    public long countOfProject(long projectId, String type) {
        return characterRepository.countByProjectIdAndType(projectId, type);
    }

    @Override
    public long countActiveOfProject(long projectId, String type) {
        return characterRepository.countByProjectIdAndTypeAndDeleted(projectId, type, NOT_DELETED);
    }

    @Override
    public boolean existsActive(long characterId, long projectId) {
        ActorCharacter c = characterRepository.findByIdAndProjectId(characterId, projectId).orElse(null);
        return c != null && c.getDeleted() != null && c.getDeleted() == NOT_DELETED;
    }

    /**
     * 归一类型：直接委托 {@link NpcTypeResolver}（与 legacy 调用点同口径，含 {@code special} 回退）。
     *
     * <p>解析器缺席时返回 {@code null}（消费方按 {@code special} 回退），而不是自己再查一次档案行——
     * 「什么算特殊型」的判定只能有一个来源。</p>
     */
    @Override
    public String typeOf(long projectId, String characterRef) {
        return npcTypeResolver == null ? null : npcTypeResolver.typeOf(projectId, characterRef);
    }

    @Override
    public String typeOfLenient(String characterRef) {
        return npcTypeResolver == null ? null : npcTypeResolver.typeOf(null, characterRef);
    }

    /**
     * 实体 → 档案摘要视图。
     *
     * @param c 角色实体（非空）
     *
     * @return 视图
     */
    private static CharacterProfileView toProfile(ActorCharacter c) {
        return new CharacterProfileView(c.getId(), c.getName(), c.getTitle(), c.getGender(), c.getRace(),
                c.getAge(), c.getAffiliation(), c.getOccupation(), c.getImportance(),
                c.getIsProtagonist() != null && c.getIsProtagonist() == 1,
                c.getPersonaJson(), c.getDetail(), c.getType(), c.getLocation(), c.getLocationId(),
                c.getCurrentActivity(), c.getStage(), c.getCreatedAt(), c.isDeceased(), c.isPlayer(),
                c.getProjectId(), c.getSubRace(), Integer.valueOf(1).equals(c.getDeleted()));
    }

    /**
     * 实体 → 只读视图。
     *
     * @param c 角色实体（非空）
     *
     * @return 视图
     */
    private static CharacterView toView(ActorCharacter c) {
        return new CharacterView(c.getId(), c.getProjectId(), c.getName(), c.getRace(), c.getOccupation(),
                c.getAffiliation(), c.getLocation(), c.getDetail(), c.getDeleted());
    }

    @Override
    public CharacterProfileView requireOwned(long characterId) {
        return toProfile(characterService().requireOwned(characterId));
    }

    @Override
    public CharacterProfileView requireOwned(long characterId, Long userId) {
        return toProfile(characterService().requireOwned(characterId, userId));
    }

    /** 角色门面（缺装配即 500：{@code requireOwned} 没有「降级」这条语义）。 */
    private com.holzyn.actor.domain.character.service.CharacterService characterService() {
        com.holzyn.actor.domain.character.service.CharacterService service =
                characterServiceProvider == null ? null : characterServiceProvider.getIfAvailable();
        if (service == null) {
            throw new com.holzyn.actor.shared.error.BizException(500, "角色门面未装配");
        }
        return service;
    }
}

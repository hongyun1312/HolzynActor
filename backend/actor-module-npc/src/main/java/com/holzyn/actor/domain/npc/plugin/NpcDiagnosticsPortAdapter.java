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

import com.holzyn.actor.domain.npc.goal.entity.ActorCharacterGoal;
import com.holzyn.actor.domain.npc.goal.repository.ActorCharacterGoalRepository;
import com.holzyn.actor.domain.npc.profile.entity.ActorAgentProfile;
import com.holzyn.actor.domain.npc.profile.entity.ActorCharacter;
import com.holzyn.actor.domain.npc.profile.repository.ActorAgentProfileRepository;
import com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository;
import com.holzyn.actor.domain.npc.state.entity.ActorNpcState;
import com.holzyn.actor.domain.npc.state.repository.ActorNpcStateRepository;
import com.holzyn.actor.shared.dto.character.AgentProfileDiagnosticView;
import com.holzyn.actor.shared.dto.character.NpcDiagnosticView;
import com.holzyn.actor.shared.dto.character.NpcGoalDiagnosticView;
import com.holzyn.actor.shared.dto.character.NpcStateDiagnosticView;
import com.holzyn.actor.shared.port.character.NpcDiagnosticsPort;
import com.holzyn.actor.shared.util.NpcRefs;
import org.springframework.data.domain.PageRequest;

import java.util.ArrayList;
import java.util.List;

/**
 * 诊断端口（P108）的过渡实现：把 npc 侧六个仓储的「按列读」翻译成契约投影（入边批次）。
 *
 * <p><b>为什么整类没有一个写方法</b>：调试台的只读约束是 的验收项（L4）。这个适配器持有
 * 六个仓储，只调 {@code find*}，一个 {@code save} 都没有——「观测页面不改变被观测的世界」
 * 因此不是纪律，而是这里根本没有那条路。</p>
 *
 * <p><b>为什么投影写成静态方法</b>：四个 {@code to*} 都是「一行实体 → 一行视图」的纯映射，
 * 不含任何查询与判断；做成实例方法只会让人以为它们可以被重写/定制。
 * 与 {@code CharacterQueryPortAdapter#toProfile} 同风格。</p>
 *
 * <p><b>为什么 {@code goals} 的两个条件都走不同仓储方法</b>：{@code actor_character_goal} 的
 * 检索骨架有「项目+角色」「只项目」「只角色」「全库」四种，实体上只有四个派生的
 * {@code find*}；按条件分派比拼一个动态 {@code Specification} 更不容易把「哪一档漏了 deleted
 * 过滤」写错。档位与 legacy 调用点逐一对齐（见各分支注释）。</p>
 *
 * <p><b> 迁移</b>：本类随 npc 主源码一起搬进 {@code actor-module-npc} 的 {@code plugin/}，
 * 届时把六个仓储换成构件内的同名仓储即可，契约与消费方零改动。</p>
 */
public class NpcDiagnosticsPortAdapter implements NpcDiagnosticsPort {

    /** 未删标记（{@code actor_profile.deleted}/{@code actor_npc_state.deleted}/目标表同义） */
    private static final Integer NOT_DELETED = 0;

    private final ActorCharacterRepository characterRepository;
    private final ActorNpcStateRepository stateRepository;
    private final ActorCharacterGoalRepository goalRepository;
    private final ActorAgentProfileRepository agentProfileRepository;

    /**
     * 构造适配器。
     *
     * @param characterRepository 角色档案仓储
     *
     * @param stateRepository 角色运行态仓储
     *
     * @param goalRepository 角色目标仓储
     *
     * @param agentProfileRepository 脑力档案仓储
     */
    public NpcDiagnosticsPortAdapter(ActorCharacterRepository characterRepository,
                                     ActorNpcStateRepository stateRepository,
                                     ActorCharacterGoalRepository goalRepository,
                                     ActorAgentProfileRepository agentProfileRepository) {
        this.characterRepository = characterRepository;
        this.stateRepository = stateRepository;
        this.goalRepository = goalRepository;
        this.agentProfileRepository = agentProfileRepository;
    }

    @Override
    public List<NpcDiagnosticView> charactersOfProject(long projectId) {
        return toCharacters(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(projectId, NOT_DELETED));
    }

    @Override
    public List<NpcDiagnosticView> charactersOfProject(long projectId, String type) {
        if (type == null) {
            return charactersOfProject(projectId);
        }
        return toCharacters(characterRepository.findByProjectIdAndTypeAndDeletedOrderByIdAsc(
                projectId, type, NOT_DELETED));
    }

    @Override
    public List<NpcDiagnosticView> charactersNotDeleted() {
        return toCharacters(characterRepository.findByDeletedOrderByIdAsc(NOT_DELETED));
    }

    @Override
    public NpcDiagnosticView characterOf(long characterId) {
        return characterRepository.findById(characterId).map(NpcDiagnosticsPortAdapter::toCharacter).orElse(null);
    }

    @Override
    public NpcDiagnosticView characterInProject(long characterId, long projectId) {
        ActorCharacter c = characterRepository.findByIdAndProjectId(characterId, projectId).orElse(null);
        if (c == null || !NOT_DELETED.equals(c.getDeleted())) {
            return null;
        }
        return toCharacter(c);
    }

    @Override
    public List<NpcDiagnosticView> searchCharacters(long projectId, String keyword, int limit) {
        int size = limit <= 0 ? 1 : limit;
        return toCharacters(characterRepository.searchByKeyword(projectId, keyword, PageRequest.of(0, size)));
    }

    @Override
    public List<NpcStateDiagnosticView> statesOfProject(long projectId) {
        List<ActorNpcState> rows = stateRepository.findByProjectIdAndDeletedOrderByIdAsc(projectId, NOT_DELETED);
        List<NpcStateDiagnosticView> out = new ArrayList<>(rows.size());
        for (ActorNpcState st : rows) {
            out.add(toState(st));
        }
        return out;
    }

    @Override
    public NpcStateDiagnosticView stateOf(long projectId, String npcRef) {
        return stateRepository.findByProjectIdAndNpcRef(projectId, npcRef)
                .map(NpcDiagnosticsPortAdapter::toState).orElse(null);
    }

    @Override
    public List<NpcGoalDiagnosticView> goalsOf(long projectId, String agentRef) {
        return toGoals(goalRepository.findByProjectIdAndAgentRefAndDeleted(projectId, agentRef, NOT_DELETED));
    }

    @Override
    public List<NpcGoalDiagnosticView> goals(Long projectId, Long characterId) {
        if (characterId != null) {
            // 档位一：只给角色 → 全库按 agentRef 取（legacy 漂移指标的同一条派生）
            return toGoals(goalRepository.findByAgentRefAndDeletedOrderByIdAsc(
                    NpcRefs.of(characterId), NOT_DELETED));
        }
        if (projectId != null) {
            // 档位二：给项目 → 该项目全量
            return toGoals(goalRepository.findByProjectIdAndDeletedOrderByIdAsc(projectId, NOT_DELETED));
        }
        // 档位三：都不给 → 全库
        return toGoals(goalRepository.findByDeletedOrderByIdAsc(NOT_DELETED));
    }

    @Override
    public List<AgentProfileDiagnosticView> agentProfiles() {
        List<ActorAgentProfile> rows = agentProfileRepository.findAll();
        List<AgentProfileDiagnosticView> out = new ArrayList<>(rows.size());
        for (ActorAgentProfile p : rows) {
            out.add(new AgentProfileDiagnosticView(p.getAgentRefId(), p.getAgentType(), p.getBrainLevel(),
                    p.getModelTier(), p.getDecisionFrequency(), p.getThinkingEnabled(), p.getPlanningEnabled(),
                    p.getReflectionEnabled(), p.getMemoryBudget(), p.getAiBudgetPerTick(), p.getUpdatedAt()));
        }
        return out;
    }

    // ==================== 实体 → 视图 ====================

    /**
     * 批量翻译角色行。
     *
     * @param rows 实体列表（可空）
     *
     * @return 视图列表（永不为 {@code null}）
     */
    private static List<NpcDiagnosticView> toCharacters(List<ActorCharacter> rows) {
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        List<NpcDiagnosticView> out = new ArrayList<>(rows.size());
        for (ActorCharacter c : rows) {
            out.add(toCharacter(c));
        }
        return out;
    }

    /**
     * 批量翻译目标行。
     *
     * @param rows 实体列表（可空）
     *
     * @return 视图列表（永不为 {@code null}）
     */
    private static List<NpcGoalDiagnosticView> toGoals(List<ActorCharacterGoal> rows) {
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        List<NpcGoalDiagnosticView> out = new ArrayList<>(rows.size());
        for (ActorCharacterGoal g : rows) {
            out.add(new NpcGoalDiagnosticView(g.getId(), g.getTitle(), g.getDescription(), g.getStatus(),
                    g.getPriority(), g.getFinishedAt(), g.getCreatedAt()));
        }
        return out;
    }

    /**
     * 角色实体 → 诊断投影（27 列原样搬运，不做判定）。
     *
     * @param c 实体（非空）
     *
     * @return 视图
     */
    private static NpcDiagnosticView toCharacter(ActorCharacter c) {
        return new NpcDiagnosticView(c.getId(), c.getProjectId(), c.getName(), c.getType(), c.getTitle(),
                c.getDetail(), c.getAvatarUrl(), c.getGender(), c.getRace(), c.getSubRace(), c.getAffiliation(),
                c.getOccupation(), c.getAge(), c.getBirthGameSecond(), c.getStage(), c.getBrainTier(),
                c.getImportance(), c.getIsProtagonist(), c.getStatus(), c.getPersonaVersion(), c.getPersonaJson(),
                c.getCurrentActivity(), c.getLocation(), c.getLocationId(), c.getCreatedAt(), c.getUpdatedAt(),
                c.getDeleted());
    }

    /**
     * 运行态实体 → 诊断投影（33 列原样搬运，不做判定）。
     *
     * @param st 实体（非空）
     *
     * @return 视图
     */
    private static NpcStateDiagnosticView toState(ActorNpcState st) {
        return new NpcStateDiagnosticView(st.getNpcRef(), st.getNpcType(), st.getActivityState(),
                st.getLastAction(), st.getHunger(), st.getThirst(), st.getEnergy(), st.getBladder(),
                st.getHygiene(), st.getSocial(), st.getFun(), st.getComfort(), st.getMood(), st.getHealth(),
                st.getEmotionPleasure(), st.getEmotionArousal(), st.getEmotionDominance(), st.getDominantEmotion(),
                st.getEmotionIntensity(), st.getExpressedPleasure(), st.getExpressedArousal(),
                st.getExpressedDominance(), st.getUrgencyLevel(), st.getUrgencyText(), st.getEnvModifier(),
                st.getGameSecond(), st.getLastEatGameSecond(), st.getLastSleepGameSecond(), st.getPhysioJson(),
                st.getPhysioCoefJson(), st.getDailyPlanJson(), st.getMaskSnapshotJson(), st.getUpdatedAt(),
                st.getStageAtLastTick(), st.getPregnancyFromRef(), st.getPregnancyStartGameSecond(),
                st.getPregnancyDueGameSecond(), st.getLastBirthGameSecond(), st.getDeleted());
    }
}

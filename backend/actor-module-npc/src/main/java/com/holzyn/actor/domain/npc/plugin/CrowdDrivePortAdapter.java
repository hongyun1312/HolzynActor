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

import com.holzyn.actor.domain.npc.profile.entity.ActorCharacter;
import com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository;
import com.holzyn.actor.domain.npc.state.service.CrowdDecisionParse;
import com.holzyn.actor.domain.npc.state.service.NpcStateService;
import com.holzyn.actor.shared.dto.character.CrowdActionView;
import com.holzyn.actor.shared.port.character.CrowdDrivePort;
import org.springframework.beans.factory.ObjectProvider;

import java.util.Random;

/**
 * {@link CrowdDrivePort} 的过渡实现（agent 入边； 随 npc 构件收口）。
 *
 * <p><b>为什么每一步都先查角色</b>：四条 drive 在 npc 侧的入参是实体
 * （{@code decideCrowdAction(projectId, ActorCharacter, …)}）——它们要读 {@code type}、
 * {@code name}、{@code location}、{@code importance} 等档案列。契约只给 {@code characterId}，
 * 「查角色」这一步就落在适配器里，与 {@code PhysioPortAdapter} 同一条裁定：
 * 调用方只需要一个 ID，查表是提供方的活。</p>
 *
 * <p><b>为什么决策失败返回 {@code null} 而不是抛异常</b>：四条 drive 都是「能给就给」的
 * 增强判定，调用方的兜底分支（程序化候选集）必须照常走；异常意味着判定本身出错，
 * 那里会打日志，不该由契约层再包一层。</p>
 *
 * <p><b>为什么 {@code probabilisticDrive} 的随机流由本类派生</b>：适配器就是这个端口上
 * 「projectId / characterId / gameSecond 三者同时可见」的那一层，随机源属实现细节，正好在这里
 * 按 {@code (npc, 游戏秒, crowd.drive)} 派生一次再交给 npc 侧——调用方（agent 的策略链）不需要
 * 知道世界是怎么抽样的。改造前这里是 {@code new Random()}：同一轮内不可复现，也不参与种子管理。</p>
 *
 * <p><b>事务语义</b>：只读判定不开事务；{@code applyCrowdAction} 由 npc 侧自己带短事务（§5.4 T2）。</p>
 */
public class CrowdDrivePortAdapter implements CrowdDrivePort {

    /** npc 运行态服务（可空：裁剪装配下没有它，所有判定退化为 {@code null}/false） */
    private final ObjectProvider<NpcStateService> stateServiceProvider;

    /** 角色仓储（取实体：drive 的入参是实体） */
    private final ActorCharacterRepository characterRepository;

    /** 确定性随机源（契约 Javadoc 规则 3：随机源只从容器取）。 */
    private final com.holzyn.actor.shared.kernel.DeterministicRandom deterministicRandom;

    /**
     * 构造器。
     *
     * @param stateServiceProvider npc 运行态服务提供者（装配期不解析）
     *
     * @param characterRepository 角色仓储
     *
     * @param deterministicRandom 确定性随机源
     */
    public CrowdDrivePortAdapter(ObjectProvider<NpcStateService> stateServiceProvider,
                                 ActorCharacterRepository characterRepository,
                                 com.holzyn.actor.shared.kernel.DeterministicRandom deterministicRandom) {
        this.stateServiceProvider = stateServiceProvider;
        this.characterRepository = characterRepository;
        this.deterministicRandom = deterministicRandom;
    }

    @Override
    public boolean crowdAiEligible(long projectId, String npcRef) {
        NpcStateService service = service();
        return service != null && service.isCrowdAiEligible(projectId, npcRef);
    }

    @Override
    public boolean probabilisticDriveEnabled() {
        NpcStateService service = service();
        return service != null && service.isProbabilisticDriveEnabled();
    }

    @Override
    public CrowdActionView decideCrowdAction(long projectId, long characterId, Long gameSecond,
                                             String environmentText) {
        NpcStateService service = service();
        ActorCharacter ch = characterOf(projectId, characterId);
        if (service == null || ch == null) {
            return null;
        }
        return toView(service.decideCrowdAction(projectId, ch, gameSecond, environmentText));
    }

    @Override
    public CrowdActionView crowdChoiceDrive(long projectId, long characterId, Long gameSecond,
                                            String environmentText) {
        NpcStateService service = service();
        ActorCharacter ch = characterOf(projectId, characterId);
        if (service == null || ch == null) {
            return null;
        }
        return toView(service.crowdChoiceDrive(projectId, ch, gameSecond, environmentText));
    }

    @Override
    public CrowdActionView dangerDrive(long projectId, long characterId, Long gameSecond) {
        NpcStateService service = service();
        ActorCharacter ch = characterOf(projectId, characterId);
        if (service == null || ch == null) {
            return null;
        }
        return toView(service.dangerDrive(projectId, ch, gameSecond));
    }

    @Override
    public CrowdActionView probabilisticDrive(long projectId, long characterId, Long gameSecond) {
        NpcStateService service = service();
        ActorCharacter ch = characterOf(projectId, characterId);
        if (service == null || ch == null) {
            return null;
        }
        return toView(service.probabilisticDrive(projectId, ch, gameSecond,
                deterministicRandom.randomOf("npc",
                        "project:" + projectId + ":npc:" + ch.getId(),
                        gameSecond != null ? gameSecond : 0L, "crowd.drive")));
    }

    @Override
    public void applyCrowdAction(long projectId, long characterId, CrowdActionView action, Long gameSecond) {
        NpcStateService service = service();
        ActorCharacter ch = characterOf(projectId, characterId);
        if (service == null || ch == null || action == null) {
            return;
        }
        service.applyCrowdAction(projectId, ch,
                new CrowdDecisionParse.CrowdAction(action.action(), action.type(), action.target(),
                        action.reason()),
                gameSecond);
    }

    /** npc 运行态服务（可空）。 */
    private NpcStateService service() {
        return stateServiceProvider == null ? null : stateServiceProvider.getIfAvailable();
    }

    /** 取角色（不存在/不属于该项目 → null）。 */
    private ActorCharacter characterOf(long projectId, long characterId) {
        if (characterRepository == null) {
            return null;
        }
        return characterRepository.findByIdAndProjectId(characterId, projectId).orElse(null);
    }

    /** npc 决策 → 契约视图（{@code null} 原样透传）。 */
    private static CrowdActionView toView(CrowdDecisionParse.CrowdAction action) {
        if (action == null) {
            return null;
        }
        return new CrowdActionView(action.action(), action.actionType(), action.target(), action.reason());
    }
}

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

package com.holzyn.actor.domain.world.plugin;

import com.holzyn.actor.domain.world.entity.ActorEvolutionTurn;
import com.holzyn.actor.domain.world.entity.ActorScene;
import com.holzyn.actor.domain.world.repository.ActorEvolutionTurnRepository;
import com.holzyn.actor.domain.world.repository.ActorSceneRepository;
import com.holzyn.actor.shared.dto.world.WorldEvolutionTurnView;
import com.holzyn.actor.shared.dto.world.WorldSceneView;
import com.holzyn.actor.shared.port.world.WorldEvolutionPort;

import java.util.List;

/**
 * {@link WorldEvolutionPort} 的实现（P54）。
 *
 * <p><b>为什么直接接仓储，而不是转发到 {@code SceneService} / {@code WorldEvolutionMechanismService}</b>：
 * 那两个服务的方法面很宽（场景增删改、演化机制的整套调度），把它们整只注入进来只为了四个动作，
 * 会让适配器变成一个「能顺手调到调度逻辑」的后门。仓储的查询与 {@code save} 就是这四个动作的
 * 全部所需，边界更清楚。</p>
 *
 * <p><b>行为等价性</b>：</p>
 * <ul>
 * <li>{@link #scenesOfProject} 直调 {@code findByProjectIdOrderByEnabledDescIdAsc}，顺序原样保留
 * （「启用优先」是 world 的排序口径，调用方不该自己排）。</li>
 * <li>{@link #scene} 直调 {@code findById}，未命中返回 {@code null}（与迁移前
 * {@code ifPresent(...)} 的「没有就不拼」等价）。</li>
 * <li>{@link #evolutionTurns} 直调 {@code findByEvolutionIdOrderByIdAsc}，顺序即时间顺序。</li>
 * <li>{@link #appendEvolutionTurn} 逐字段 set 后 {@code save}，与迁移前扮演层自己
 * {@code new + save} 的落库形状逐列一致（不补默认值、不改列）。</li>
 * </ul>
 *
 * <p><b>事务</b>：本类不开事务（§5.4 T2），写入落在调用方事务里。</p>
 */
public class WorldEvolutionPortAdapter implements WorldEvolutionPort {

    private final ActorSceneRepository sceneRepository;

    private final ActorEvolutionTurnRepository turnRepository;

    /**
     * 构造。
     *
     * @param sceneRepository 演化场景仓储
     *
     * @param turnRepository 演化拍仓储
     */
    public WorldEvolutionPortAdapter(ActorSceneRepository sceneRepository,
                                     ActorEvolutionTurnRepository turnRepository) {
        this.sceneRepository = sceneRepository;
        this.turnRepository = turnRepository;
    }

    @Override
    public List<WorldSceneView> scenesOfProject(long projectId) {
        return sceneRepository.findByProjectIdOrderByEnabledDescIdAsc(projectId).stream()
                .filter(s -> s != null)
                .map(WorldEvolutionPortAdapter::toView)
                .toList();
    }

    @Override
    public WorldSceneView scene(Long sceneId) {
        if (sceneId == null) {
            return null;
        }
        return sceneRepository.findById(sceneId).map(WorldEvolutionPortAdapter::toView).orElse(null);
    }

    @Override
    public List<WorldEvolutionTurnView> evolutionTurns(Long evolutionId) {
        if (evolutionId == null) {
            return List.of();
        }
        return turnRepository.findByEvolutionIdOrderByIdAsc(evolutionId).stream()
                .filter(t -> t != null)
                .map(WorldEvolutionPortAdapter::toView)
                .toList();
    }

    @Override
    public void appendEvolutionTurn(Long evolutionId, Long characterId, String role,
                                    String type, String content) {
        ActorEvolutionTurn turn = new ActorEvolutionTurn();
        turn.setEvolutionId(evolutionId);
        turn.setCharacterId(characterId);
        turn.setRole(role);
        turn.setType(type);
        turn.setContent(content);
        turnRepository.save(turn);
    }

    /**
     * 场景实体 → 视图（字段搬运，无换算）。
     *
     * @param s 场景实体
     *
     * @return 场景视图
     */
    private static WorldSceneView toView(ActorScene s) {
        return new WorldSceneView(s.getId(), s.getName(), s.getDescription(), s.getBackground());
    }

    /**
     * 演化拍实体 → 视图（字段搬运，无换算）。
     *
     * @param t 演化拍实体
     *
     * @return 拍视图
     */
    private static WorldEvolutionTurnView toView(ActorEvolutionTurn t) {
        return new WorldEvolutionTurnView(t.getId(), t.getCharacterId(), t.getRole(),
                t.getType(), t.getContent());
    }
}

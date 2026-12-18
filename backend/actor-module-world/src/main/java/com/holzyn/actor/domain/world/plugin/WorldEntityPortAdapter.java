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

import com.holzyn.actor.domain.world.entity.ActorWorldEntity;
import com.holzyn.actor.domain.world.repository.ActorWorldEntityRepository;
import com.holzyn.actor.shared.dto.world.WorldEntityView;
import com.holzyn.actor.shared.port.world.WorldEntityPort;

import java.util.List;

/**
 * {@link WorldEntityPort} 的实现（P51）。
 *
 * <p><b>行为等价性</b>：直调 {@code findByProjectIdOrderByIdDesc}，逐行搬运四个字段，
 * 顺序原样保留（倒序是契约的一部分：消费方靠 {@code putIfAbsent} 取「该名字的最新一版」）。</p>
 *
 * <p><b>为什么不加工</b>：过滤（空名字跳过、状态文本语义判定）都是消费方的口径，
 * 放进适配器会让两个消费点被迫共用一套过滤规则——而它们要的过滤并不相同
 * （上下文注入跳过空名字，审计要按 {@code entityKey} 前缀分类）。</p>
 *
 * <p><b>事务</b>：只读，本类不开事务（§5.4 T2）。</p>
 */
public class WorldEntityPortAdapter implements WorldEntityPort {

    private final ActorWorldEntityRepository entityRepository;

    /**
     * 构造。
     *
     * @param entityRepository 世界实体仓储
     */
    public WorldEntityPortAdapter(ActorWorldEntityRepository entityRepository) {
        this.entityRepository = entityRepository;
    }

    @Override
    public List<WorldEntityView> entitiesOfProjectDesc(long projectId) {
        return entityRepository.findByProjectIdOrderByIdDesc(projectId).stream()
                .filter(e -> e != null)
                .map(WorldEntityPortAdapter::toView)
                .toList();
    }

    /**
     * 实体行 → 视图（字段搬运，无换算）。
     *
     * @param e 实体行
     *
     * @return 实体视图
     */
    private static WorldEntityView toView(ActorWorldEntity e) {
        return new WorldEntityView(e.getId(), e.getEntityKey(), e.getName(),
                e.getCurrentState(), e.getValidToGameDay());
    }
}

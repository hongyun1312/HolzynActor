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

import com.holzyn.actor.domain.world.entity.ActorWorldChronicle;
import com.holzyn.actor.domain.world.repository.ActorWorldChronicleRepository;
import com.holzyn.actor.shared.dto.world.WorldChronicleCommand;
import com.holzyn.actor.shared.port.world.WorldChroniclePort;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@link WorldChroniclePort} 的世界域实现（剩余次批）。
 *
 * <p><b>为什么用 {@code REQUIRES_NEW}</b>：调用方（决策台账）在自己的事务里补录编年史，
 * 而迁移前的 try/catch 语义是「编年史写失败不影响决策台账落库」。若共用调用方事务，
 * 一次插入失败会把调用方事务标记为 rollback-only——try/catch 也救不回来。
 * 独立事务把这条边界的语义写成注解，而不是靠调用方记得。</p>
 *
 * <p><b>为什么不吞异常</b>：隔离的责任在调用方（它知道这是旁路记录）。实现吞掉异常会让
 * 「编年史一直没写进去」变成无声故障。</p>
 */
public class WorldChroniclePortAdapter implements WorldChroniclePort {

    /** 编年史仓储（world 内唯一写入口） */
    private final ActorWorldChronicleRepository chronicleRepository;

    /**
     * 构造。
     *
     * @param chronicleRepository 编年史仓储
     */
    public WorldChroniclePortAdapter(ActorWorldChronicleRepository chronicleRepository) {
        this.chronicleRepository = chronicleRepository;
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void append(WorldChronicleCommand command) {
        if (command == null || command.projectId() == null) {
            return;
        }
        ActorWorldChronicle entry = new ActorWorldChronicle();
        entry.setProjectId(command.projectId());
        entry.setGameDay(command.gameDay());
        entry.setGameHour(command.gameHour());
        entry.setTitle(command.title());
        entry.setContent(command.content());
        entry.setImportance(command.importance());
        entry.setSource(command.source());
        entry.setDecisionSource(command.decisionSource());
        entry.setInvolvedCharacters(command.involvedCharacters());
        chronicleRepository.save(entry);
    }
}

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

import com.holzyn.actor.domain.world.companion.CompanionPresenceService;
import com.holzyn.actor.shared.dto.CompanionPresenceView;
import com.holzyn.actor.shared.port.CompanionPresencePort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

/**
 * 陪伴角色影子的世界侧实现（{@link CompanionPresencePort}）。
 *
 * <p><b>为什么适配器只转发</b>：端口是「别的模块怎么问世界」的形状，服务是「世界自己怎么算」。
 * 判定写进适配器，就等于把业务逻辑搬到模块边界上——换一个消费方（感知、界面、目录库索引）
 * 每多一处调用点就要多一次「这段属于谁」的争论。</p>
 *
 * <p><b>不开事务</b>：事务边界在服务里（§5.4 T2）。适配器开事务会把调用方的
 * 「先问在不在、再决定做什么」包进一个读事务，读到的是一个可能已过期的快照。</p>
 */
@Component
@RequiredArgsConstructor
public class CompanionPresencePortAdapter implements CompanionPresencePort {

    /** 影子服务 */
    private final CompanionPresenceService companionPresenceService;

    @Override
    public List<CompanionPresenceView> presentAt(long projectId) {
        return companionPresenceService.presentAt(projectId);
    }

    @Override
    public Optional<CompanionPresenceView> presentOf(long projectId, long companionId) {
        return companionPresenceService.presentOf(projectId, companionId);
    }

    @Override
    public CompanionPresenceView enter(long projectId, long companionId, String displayName) {
        return companionPresenceService.enter(projectId, companionId, displayName);
    }

    @Override
    public void leave(long projectId, long companionId) {
        companionPresenceService.leave(projectId, companionId);
    }

    @Override
    public void followTo(long projectId, String locationKey) {
        companionPresenceService.followTo(projectId, locationKey);
    }
}

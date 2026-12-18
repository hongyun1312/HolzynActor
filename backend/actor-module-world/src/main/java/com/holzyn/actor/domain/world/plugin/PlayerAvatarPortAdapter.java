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

import com.holzyn.actor.domain.world.player.PlayerAvatarService;
import com.holzyn.actor.shared.dto.character.AvatarDraft;
import com.holzyn.actor.shared.dto.character.AvatarView;
import com.holzyn.actor.shared.port.character.PlayerAvatarPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * 玩家化身边界（{@link PlayerAvatarPort} 的世界侧实现）。
 *
 * <p><b>为什么适配器薄得只剩转发</b>：端口是「别的模块怎么问世界」的形状，服务是「世界自己怎么算」。
 * 把判定写进适配器，就等于把业务逻辑搬到模块边界上——换个消费方（感知、沙盘、界面）时
 * 每多一个调用点就要多一次「这段逻辑属于谁」的争论。</p>
 *
 * <p><b>不开事务</b>：事务边界在服务里（§5.4 T2）。适配器开事务会让调用方的
 * 「先问在场、再决定做什么」被包进一个读事务里，读到的是一个可能已过期的快照。</p>
 */
@Component
@RequiredArgsConstructor
public class PlayerAvatarPortAdapter implements PlayerAvatarPort {

    /** 化身服务 */
    private final PlayerAvatarService playerAvatarService;

    @Override
    public Optional<AvatarView> presentOf(long projectId) {
        return playerAvatarService.presentOf(projectId);
    }

    @Override
    public AvatarView enter(long projectId, AvatarDraft draft) {
        return playerAvatarService.enter(projectId, draft);
    }

    @Override
    public void leave(long projectId) {
        playerAvatarService.leave(projectId);
    }

    @Override
    public AvatarView move(long projectId, String locationKey) {
        return playerAvatarService.move(projectId, locationKey);
    }
}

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

package com.holzyn.actor.domain.world.repository;

import com.holzyn.actor.domain.world.entity.PlayerAvatar;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

/**
 * 玩家化身仓库。
 *
 * <p>只有按项目查一个方法：本表每项目恰一行（uk），跨项目列表没有调用方——
 * 化身是「按世界读写」的，做跨库聚合只会引入第二套口径。</p>
 */
public interface PlayerAvatarRepository extends JpaRepository<PlayerAvatar, Long> {

    /**
     * 按项目查化身行（uk，至多 1 行）。
     *
     * @param projectId 项目 ID
     *
     * @return 化身行；从未进入过该世界时为空
     */
    Optional<PlayerAvatar> findByProjectId(Long projectId);
}

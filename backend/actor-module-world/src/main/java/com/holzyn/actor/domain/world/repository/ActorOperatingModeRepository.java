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

import com.holzyn.actor.domain.world.entity.ActorOperatingMode;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

/**
 * 项目运行模式仓库。
 *
 * <p>只有按项目查一个方法：本表每项目恰一行，跨项目列表没有任何调用方
 * （模式是「按世界读写」的，跨库/跨项目聚合会引入第二套口径）。</p>
 */
public interface ActorOperatingModeRepository extends JpaRepository<ActorOperatingMode, Long> {

    /** 按项目查模式行（uk，至多 1 行；无行=从未切换过，按世界模式处理） */
    Optional<ActorOperatingMode> findByProjectId(Long projectId);
}

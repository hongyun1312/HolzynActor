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

package com.holzyn.actor.life.memory.repository;

import com.holzyn.actor.life.memory.entity.LifeOpenLoop;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * 未完成结构仓库：开着的承诺/债务/邀请/秘密/争执。
 */
public interface LifeOpenLoopRepository extends JpaRepository<LifeOpenLoop, Long> {

    /** 某角色开着的条目（按显著度倒序，搭话与召回用）。 */
    List<LifeOpenLoop> findByProjectIdAndCharacterRefAndStatusOrderBySalienceDesc(
            Long projectId, String characterRef, String status);

    /** 某角色与某人的未完成条目（见面对话时优先提）。 */
    List<LifeOpenLoop> findByProjectIdAndCharacterRefAndWithRefAndStatusOrderBySalienceDesc(
            Long projectId, String characterRef, String withRef, String status);

    /** 某角色未完成条目数（日记 unresolvedCount）。 */
    long countByProjectIdAndCharacterRefAndStatus(Long projectId, String characterRef, String status);

    /** 项目内某状态条目数（健康度统计）。 */
    long countByProjectIdAndStatus(Long projectId, String status);

    /** 某角色某类未完成条目（去重判定：同一承诺不重复开）。 */
    List<LifeOpenLoop> findByProjectIdAndCharacterRefAndKindAndStatusOrderByOpenedGameSecondDesc(
            Long projectId, String characterRef, String kind, String status);
}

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

import com.holzyn.actor.life.memory.entity.LifeIdentity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * 自我叙事块仓库。
 */
public interface LifeIdentityRepository extends JpaRepository<LifeIdentity, Long> {

    /** 某角色全部未删块（按重要度倒序）。 */
    List<LifeIdentity> findByProjectIdAndCharacterRefAndDeletedOrderByImportanceDesc(
            Long projectId, String characterRef, Boolean deleted);

    /** 某角色的某个块（唯一键，用于改写而非新增）。 */
    Optional<LifeIdentity> findByProjectIdAndCharacterRefAndBlockKeyAndDeleted(
            Long projectId, String characterRef, String blockKey, Boolean deleted);
}

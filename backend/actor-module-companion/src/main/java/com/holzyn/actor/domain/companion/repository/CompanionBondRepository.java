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

package com.holzyn.actor.domain.companion.repository;

import com.holzyn.actor.domain.companion.entity.CompanionBond;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

/**
 * 养成状态仓储（一个角色一行）。
 */
public interface CompanionBondRepository extends JpaRepository<CompanionBond, Long> {

    /**
     * 取某角色的养成状态。
     *
     * @param companionId 角色 ID
     *
     * @return 状态行（从未写过时为空）
     */
    Optional<CompanionBond> findByCompanionId(Long companionId);

    /**
     * 删除某角色的养成状态（档案覆盖导入用）。
     *
     * @param companionId 角色 ID
     */
    void deleteByCompanionId(Long companionId);
}

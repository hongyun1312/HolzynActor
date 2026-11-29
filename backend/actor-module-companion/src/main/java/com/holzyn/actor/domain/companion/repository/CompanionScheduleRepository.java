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

import com.holzyn.actor.domain.companion.entity.CompanionSchedule;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

/**
 * 陪伴作息仓储（一角色一行）。
 */
public interface CompanionScheduleRepository extends JpaRepository<CompanionSchedule, Long> {

    /**
     * 按角色取作息。
     *
     * @param companionId 角色 ID
     *
     * @return 作息；尚未配置时为空（服务层回落到模板默认值）
     */
    Optional<CompanionSchedule> findByCompanionId(Long companionId);
}

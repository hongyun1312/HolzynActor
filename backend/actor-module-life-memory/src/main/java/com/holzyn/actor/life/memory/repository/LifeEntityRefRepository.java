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

import com.holzyn.actor.life.memory.entity.LifeEntityRef;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * 实体索引仓库：线索召回的名字字典。
 */
public interface LifeEntityRefRepository extends JpaRepository<LifeEntityRef, Long> {

    /** 按引用取实体（唯一键）。 */
    Optional<LifeEntityRef> findByProjectIdAndEntityRef(Long projectId, String entityRef);

    /** 某项目全部实体（线索匹配时一次性载入，按显著度倒序）。 */
    List<LifeEntityRef> findByProjectIdOrderBySalienceDesc(Long projectId);

    /** 某项目某类型实体（地点/人物分类型匹配）。 */
    List<LifeEntityRef> findByProjectIdAndEntityTypeOrderBySalienceDesc(Long projectId, String entityType);
}

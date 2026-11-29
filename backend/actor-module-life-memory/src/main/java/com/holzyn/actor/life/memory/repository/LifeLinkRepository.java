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

import com.holzyn.actor.life.memory.entity.LifeLink;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

/**
 * 联想边仓库：实体 → 情节/时刻的一跳扩散。
 */
public interface LifeLinkRepository extends JpaRepository<LifeLink, Long> {

    /** 某实体挂到的全部载体（按权重倒序）。 */
    List<LifeLink> findByEntityIdOrderByWeightDesc(Long entityId);

    /** 某实体的多条并发查询合并（线索召回）。 */
    List<LifeLink> findByEntityIdInOrderByWeightDesc(Collection<Long> entityIds);

    /** 某载体的实体链接（渲染参与人/地点/话题）。 */
    List<LifeLink> findByOwnerTypeAndOwnerIdOrderByWeightDesc(String ownerType, Long ownerId);

    /** 批量取多个载体的链接（避免 N+1）。 */
    List<LifeLink> findByOwnerTypeAndOwnerIdIn(String ownerType, Collection<Long> ownerIds);

    /** 载体的链接清理（情节合并时重建）。 */
    void deleteByOwnerTypeAndOwnerId(String ownerType, Long ownerId);

    /** 同一载体与同一实体是否已经连过（避免一场戏里每句话都加一条重复边）。 */
    boolean existsByOwnerTypeAndOwnerIdAndEntityId(String ownerType, Long ownerId, Long entityId);
}

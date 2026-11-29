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

import com.holzyn.actor.life.memory.entity.LifeImpression;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * 有向印象仓库：我对某人的记忆（方向不可对称）。
 */
public interface LifeImpressionRepository extends JpaRepository<LifeImpression, Long> {

    /** 一对有向关系的印象（唯一键）。 */
    Optional<LifeImpression> findByProjectIdAndSubjectRefAndTargetRef(
            Long projectId, String subjectRef, String targetRef);

    /** 某人对所有人的印象（按最近更新倒序）。 */
    List<LifeImpression> findByProjectIdAndSubjectRefOrderByGameSecondDesc(Long projectId, String subjectRef);

    /** 项目内印象条数（健康度统计）。 */
    long countByProjectId(Long projectId);
}

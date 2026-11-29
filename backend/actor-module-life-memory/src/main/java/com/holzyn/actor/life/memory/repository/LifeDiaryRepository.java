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

import com.holzyn.actor.life.memory.entity.LifeDiary;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * 日记仓库：按游戏日唯一，取最近几篇供语气与心事参考。
 */
public interface LifeDiaryRepository extends JpaRepository<LifeDiary, Long> {

    /** 某角色某天的日记（唯一键）。 */
    Optional<LifeDiary> findByProjectIdAndCharacterRefAndGameDay(
            Long projectId, String characterRef, Long gameDay);

    /** 某角色最近几篇日记（倒序）。 */
    List<LifeDiary> findTop7ByProjectIdAndCharacterRefOrderByGameDayDesc(
            Long projectId, String characterRef);

    /** 项目内日记篇数（健康度统计）。 */
    long countByProjectId(Long projectId);
}

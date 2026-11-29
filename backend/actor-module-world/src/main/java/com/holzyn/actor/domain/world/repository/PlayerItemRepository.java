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

import com.holzyn.actor.domain.world.entity.PlayerItem;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * 玩家轻量背包仓库。
 *
 * <p>查询口径只有两种：整包（按项目）与单件（按项目 + 定义键）。背包不提供分页与检索——
 * 「我身上有什么」永远是一屏能看完的东西，做成可分页的检索入口会让人以为它是个物品库。</p>
 */
public interface PlayerItemRepository extends JpaRepository<PlayerItem, Long> {

    /**
     * 整包读取（按定义键排序，界面上顺序稳定）。
     *
     * @param projectId 项目 ID
     *
     * @return 物品行（无物品时为空列表）
     */
    List<PlayerItem> findByProjectIdOrderByDefKeyAsc(Long projectId);

    /**
     * 读单件（uk）。
     *
     * @param projectId 项目 ID
     *
     * @param defKey 物品定义键
     *
     * @return 物品行；没有这件东西时为空
     */
    Optional<PlayerItem> findByProjectIdAndDefKey(Long projectId, String defKey);
}

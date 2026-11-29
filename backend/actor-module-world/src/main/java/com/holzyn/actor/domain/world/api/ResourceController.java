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

package com.holzyn.actor.domain.world.api;

import com.holzyn.actor.domain.world.ledger.ResourceReconciler;
import com.holzyn.actor.domain.world.vo.ResourceReconcileReport;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 资源账本对账接口（P4：`资源账本首条链` 的只读验收面）。
 *
 * <p>只读、无副作用：不修账、不写事件、不推进时间。存在的理由是把「账实是否相符、
 * 每一笔物资变化有没有归因、归因的计划有没有结论」变成一个可以随时打的 GET，
 * 而不是靠人肉 SQL。</p>
 *
 * <ul>
 *   <li>GET /api/worlds/{id}/resources/reconcile?itemKey=&amp;limit=&amp;flowLimit=
 *       —— 给了 {@code itemKey} 对一种，否则按账本条数对前 {@code limit} 种；</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/worlds/{id}/resources")
@RequiredArgsConstructor
public class ResourceController {

    private final ResourceReconciler resourceReconciler;

    /**
     * 资源对账（物品域未装配时返回一条「无法对账」报告，而不是空列表）。
     *
     * @param projectId 项目 ID
     *
     * @param itemKey 物品键（可空=全量前 N 种）
     *
     * @param limit 全量时最多几种（可空=20）
     *
     * @param flowLimit 每个物品最多读多少条流水（可空=200）
     *
     * @return 对账报告
     */
    @GetMapping("/reconcile")
    public List<ResourceReconcileReport> reconcile(@PathVariable("id") Long projectId,
                                                   @RequestParam(required = false) String itemKey,
                                                   @RequestParam(required = false) Integer limit,
                                                   @RequestParam(required = false) Integer flowLimit) {
        if (projectId == null) {
            return List.of();
        }
        return resourceReconciler.reconcile(projectId, itemKey,
                limit == null ? 20 : limit, flowLimit == null ? 200 : flowLimit);
    }
}

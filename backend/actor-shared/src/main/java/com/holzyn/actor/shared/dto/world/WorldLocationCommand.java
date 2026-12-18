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

package com.holzyn.actor.shared.dto.world;

/**
 * 世界地点写入命令（P44 的入参）。
 *
 * <p><b>谁组装</b>：worldgen（6 维产物 → 关键地点候选）。<b>谁消费</b>：{@code world} 插件
 * （按名去重后落库，写前先过 {@code normalizeLocationName}）。</p>
 *
 * <p><b>为什么没有 {@code id}</b>：新增地点的主键由提供方生成；更新走另一条入口（当前无消费方）。
 * 把 {@code id} 放进「写入命令」会让「新增/更新」的语义混在一个方法里——那正是「部分成功」的来源。</p>
 *
 * @param projectId 项目 ID
 *
 * @param name 地点名（调用方已归一；≤100 字）
 *
 * @param type 类型（≤50 字，可空）
 *
 * @param intro 简介（≤2000 字，可空）
 *
 * @param importance 重要度 1~5（{@code null}=3）
 *
 * @param sortOrder 展示排序（{@code null}=0）
 */
public record WorldLocationCommand(
        long projectId,
        String name,
        String type,
        String intro,
        Integer importance,
        Integer sortOrder
) {
}

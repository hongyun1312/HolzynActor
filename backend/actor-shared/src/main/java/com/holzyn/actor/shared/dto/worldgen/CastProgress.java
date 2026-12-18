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

package com.holzyn.actor.shared.dto.worldgen;

/**
 * 角色阵容生成任务的进度快照（P48 的返回值）。
 *
 * <p><b>谁提供</b>：worldgen（character 工作流的任务行 + 节点尝试行）。
 * <b>谁消费</b>：project（世界初始化的第 3 步要边等边推进度条）。</p>
 *
 * <p><b>为什么只带「成功节点数 + 最后一个成功节点名」</b>：消费方只需要两件事——
 * 「还在跑吗」（{@link #status}）和「跑到哪了」（{@code succeededNodes}/{@code totalNodes} +
 * {@code lastSucceededLabel}）。把整张节点列表搬进契约，等于让 project 有权解释世界生成的
 * 内部节点语义（重试/CAS/跳过），那是 worldgen 的实现细节。</p>
 *
 * <p><b>为什么 {@code status} 是字符串而不是枚举</b>：这是<b>既有 HTTP 契约</b>的状态字面量
 * （{@code running}/{@code succeeded}/{@code failed}/{@code canceled}），前端与 SSE 都按字面量匹配。
 * 换成枚举就要在每个消费方写一次映射，且新增状态会变成契约破坏性变更。</p>
 *
 * @param status 任务状态字面量（{@code running}/{@code succeeded}/{@code failed}/{@code canceled}）
 *
 * @param succeededNodes 已成功节点数
 *
 * @param totalNodes 节点总数（未知为 0）
 *
 * @param lastSucceededLabel 最后一个成功节点的显示名（尚无成功节点为 {@code null}）
 */
public record CastProgress(
        String status,
        int succeededNodes,
        int totalNodes,
        String lastSucceededLabel
) {
}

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

package com.holzyn.actor.shared.port;

import com.holzyn.actor.shared.dto.WorldInitResult;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 世界生命周期契约（P17 的后半）。
 *
 * <p><b>谁提供</b>：{@code project} 插件（{@code WorldInitService}）。<b>谁消费</b>：worldgen
 * （完整项目流水线第 3 步「世界初始化 6 步」）、后续 platform/ops 的手动重跑。</p>
 *
 * <p><b>为什么与 {@link ProjectPort} 分成两个契约</b>：{@code ProjectPort} 是<b>只读</b>
 * （项目在不在、属于谁、有哪些），memory/unity 这些只读消费者依赖它；建世界/初始化会<b>写</b>
 * 世界库（建档、居民、关系、时钟、向量化）。读写合一会让「记忆维护」在依赖图上看起来能建世界，
 * 也会让只读消费者的 fixture 被迫 mock 一个会写库的实现。</p>
 *
 * <p><b>为什么 {@code rebuild} 是布尔而不是枚举</b>：它对应既有 HTTP 参数
 * {@code rebuild=true/false}（「已存在也重建」），语义只有两态；枚举化会让调用方开始猜
 * 「第三种模式是什么」。</p>
 *
 * <p><b>事务边界</b>：实现<b>自己管理事务</b>（6 步各自短事务 + 步骤间无长事务），
 * 且 AI 调用必须在事务外（AGENTS §8.1.1）。调用方不得把本方法包进自己的事务——
 * 初始化分钟级，H2 行锁会超时并丢掉已付费的 AI 结果。</p>
 *
 * <p><b>异常语义</b>：单步失败不回滚已完成步骤（幂等重跑语义），整体以运行时异常冒泡；
 * 调用方据异常决定「中断流水线并提示手动重跑」。</p>
 */
@FrozenApi(since = "1.2.0", owner = "project", status = FrozenApi.Status.DRAFT,
        note = "P17 后半；建世界/初始化是写侧，与只读 ProjectPort 分离")
public interface WorldLifecyclePort {

    /**
     * 执行世界初始化 6 步（建档 / 普通 NPC / 关系拓扑 / 世界时间 / 知识向量化等）。
     *
     * @param userId 归属用户 ID（异步线程不再依赖请求上下文，故显式传入）
     *
     * @param projectId 项目 ID
     *
     * @param rebuild 已存在时是否重建（{@code false}=两段式幂等续跑）
     *
     * @param progress 进度回调（可为 {@code null}=不推送）
     *
     * @return 初始化结果（计数 + 历时文本）
     */
    WorldInitResult runInit(long userId, long projectId, boolean rebuild, WorkflowProgress progress);
}

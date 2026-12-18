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

package com.holzyn.actor.shared.dto.project;

import java.time.LocalDateTime;

/**
 * 项目基础视图（P17 的只读投影）。
 *
 * <p><b>谁提供</b>：project（{@code actor_project} 一行）。<b>谁消费</b>：world（时钟起算点取
 * 项目创建时刻、AI 调用归属取项目 owner）。</p>
 *
 * <p><b>为什么不是把 {@code ActorProject} 交出去</b>：那是 JPA 实体（含软删除标记、封面、摘要、
 * 初始化进度等 20+ 列）。跨模块只要「谁的、什么时候建的、叫什么」三个事实，交出实体等于让世界侧
 * 有权解释「项目是否已删除」这类 project 的知识。</p>
 *
 * <p><b>为什么 {@code createdAt} 可空</b>：历史行允许为空（早期迁移数据），而调用方
 * （时钟起算点）对空值的处理是「用当前时刻」——把空值抹成 {@code now()} 会掩盖数据问题，
 * 也会让「这个世界的起点为什么是今天」变得不可追。</p>
 *
 * @param id 项目 ID
 *
 * @param userId 归属用户 ID（可空：历史行/系统项目）
 *
 * @param name 项目名（可空）
 *
 * @param createdAt 创建时间（可空）
 */
public record ProjectView(
        long id,
        Long userId,
        String name,
        LocalDateTime createdAt
) {
}

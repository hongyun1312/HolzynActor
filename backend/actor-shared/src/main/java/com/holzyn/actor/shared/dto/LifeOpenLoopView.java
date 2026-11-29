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

package com.holzyn.actor.shared.dto;

/**
 * 未完成结构视图：一件"过去对现在仍有约束"的事。
 *
 * <p>与普通记忆的区别是它有状态：{@code open} 表示还欠着/还没去/还没说开；{@code closed}
 * 表示已兑现；{@code expired} 表示过期未兑现。消费方（对话/决策/主动行为）只该处理
 * {@code open} 的行。</p>
 *
 * @param id 主键
 *
 * @param kind 类型：promise/debt/invitation/secret/grudge/self_promise
 *
 * @param withRef 对方引用（可空=对自己）
 *
 * @param withName 对方名字（可空）
 *
 * @param what 一句话（"答应十五日去集市"）
 *
 * @param dueGameSecond 约定时刻（可空）
 *
 * @param status open/closed/expired
 *
 * @param salience 显著度 0~1（越靠近、越重要越高）
 */
public record LifeOpenLoopView(
        Long id,
        String kind,
        String withRef,
        String withName,
        String what,
        Long dueGameSecond,
        String status,
        double salience) {
}

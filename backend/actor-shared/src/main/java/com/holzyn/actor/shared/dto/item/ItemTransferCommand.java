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

package com.holzyn.actor.shared.dto.item;

/**
 * 物品转移命令（P18 {@code ItemQueryPort.transfer} 的入参）。
 *
 * <p><b>为什么是命令 record 而不是 9 个平铺参数</b>：转移的语义（来源→目标、幂等键、
 * 事件来源）是一组不可拆的上下文；平铺会让每个调用方各抄一遍顺序，也让日志只能
 * 逐字段拼。record 的 {@code toString} 天然可审计，且新增字段不动调用方签名。</p>
 *
 * @param projectId      项目 ID
 *
 * @param itemKey        物品键
 *
 * @param qty            数量（正数；上限由提供方配置）
 *
 * @param fromRef        来源持有者引用
 *
 * @param toRef          目标持有者引用
 *
 * @param reason         原因（trade / gift / loot …）
 *
 * @param eventId        来源事件 ID（可空）
 *
 * @param gameSecond     游戏秒
 *
 * @param idempotencyKey 幂等键（可空；非空时同一键只落一次账）
 */
public record ItemTransferCommand(
        long projectId,
        String itemKey,
        int qty,
        String fromRef,
        String toRef,
        String reason,
        Long eventId,
        long gameSecond,
        String idempotencyKey) {
}

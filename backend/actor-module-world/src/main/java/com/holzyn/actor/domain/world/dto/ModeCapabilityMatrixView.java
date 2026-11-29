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

package com.holzyn.actor.domain.world.dto;

import com.holzyn.actor.shared.util.ModeCapabilityState;

import java.util.List;
import java.util.Map;

/**
 * 三模式能力矩阵视图（前端裁剪菜单与守卫的<b>唯一</b>数据来源）。
 *
 * <p><b>为什么每个模式只给一张三态表，不再另给「可用列表」</b>：可用列表是这张表的投影，
 * 同时下发两份等于让调用方在「两份应该一致的数据」之间做选择——一旦某天它们不一致，
 * 排查会从「谁写错了矩阵」变成「谁读错了字段」。投影由消费方自己做，成本是一行过滤。</p>
 *
 * @param capabilities 能力词表（顺序即界面矩阵行序，新增能力追加在末尾）
 *
 * @param modes        模式 → （能力 → 三态），模式按声明序
 */
public record ModeCapabilityMatrixView(
        List<String> capabilities,
        List<ModeEntry> modes
) {

    /**
     * 单个模式的一行矩阵。
     *
     * @param mode   模式取值（{@code world} / {@code chat} / {@code companion}）
     *
     * @param states 能力标识 → 三态（键集与 {@link #capabilities()} 一致）
     */
    public record ModeEntry(
            String mode,
            Map<String, ModeCapabilityState> states
    ) {
    }
}

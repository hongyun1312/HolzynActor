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
 * 编年史追加命令（剩余次批：agent 的决策台账不再直连 {@code actor_world_chronicle} 实体）。
 *
 * <p><b>为什么要一个命令对象</b>：编年史有 9 个必填/可填列，逐个当方法参数会出现
 * 「5 个 String 里哪个是 title」的阅读成本，且新增一列就改签名。命令对象让「写一条编年史」
 * 的意图一次成型，也让将来的列扩展只改 record 的一行。</p>
 *
 * <p><b>为什么 {@code involvedCharacters} 是 JSON 文本</b>：列里存的就是 JSON 数组字符串
 * （{@code ["npc:1","npc:2"]}）。在契约层再定义一个 {@code List<String>} 只会让每个实现
 * 都写一遍序列化，且序列化口径（是否转义、是否排序）会在两个实现之间分叉。</p>
 *
 * @param projectId 项目 ID
 *
 * @param gameDay 游戏日（{@code floorDiv(gameSecond, 86400)}）
 *
 * @param gameHour 游戏小时（{@code floorDiv(gameSecond, 3600)}）
 *
 * @param title 标题
 *
 * @param content 正文
 *
 * @param importance 重要度 1~5
 *
 * @param source 来源（{@code decision_missing} / {@code daily} …）
 *
 * @param decisionSource 决策源（{@code DECISION_MISSING} 等枚举名；可空）
 *
 * @param involvedCharacters 涉及角色 ref 的 JSON 数组文本（可空）
 */
public record WorldChronicleCommand(
        Long projectId,
        Long gameDay,
        Long gameHour,
        String title,
        String content,
        Integer importance,
        String source,
        String decisionSource,
        String involvedCharacters
) {
}

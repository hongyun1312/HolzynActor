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

package com.holzyn.actor.shared.dto.agent;

/**
 * 世界引擎到点决策命令（P151；{@code AgentDecisionPort} 的唯一入参）。
 *
 * <p><b>为什么收一个 command 而不是六个参数</b>：{@code projectId/userId/characterRef/
 * gameSecond/situation/retry} 是同一次决策的完整输入，六个裸参数在调用点容易错位；
 * record 还能让测试用一个 captor 一次断言全部字段。</p>
 *
 * <p><b>为什么没有 trigger / reason</b>：这个入口只服务「世界引擎每游戏小时决策机会」，
 * 触发源固定为 {@code ENGINE_TICK}、理由固定由提供方补齐；把它们放进命令，会让调用方
 * 误以为可以驱动手动/刺激等其他触发源——那些入口不属于世界推进。</p>
 *
 * @param projectId 项目 ID
 *
 * @param userId 项目所属用户 ID（可空：重试作业可能没有归属用户）
 *
 * @param characterRef 统一角色引用（{@code npc:{id}}）
 *
 * @param gameSecond 决策感知时刻（游戏秒；重试=原定决策时刻）
 *
 * @param situation 情境文本（感知 + 独处段；可空=由决策链自行组装）
 *
 * @param retry 是否决策重试补算（true=决策循环打标 {@code AI_RETRY}）
 */
public record EngineDecisionCommand(
        long projectId,
        Long userId,
        String characterRef,
        long gameSecond,
        String situation,
        boolean retry) {
}

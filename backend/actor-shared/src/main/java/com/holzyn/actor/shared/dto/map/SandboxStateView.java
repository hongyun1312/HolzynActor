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

package com.holzyn.actor.shared.dto.map;
import com.holzyn.actor.shared.dto.character.NpcStateView;

/**
 * 沙盘状态行的一列投影（P11 的只读扩展）。
 *
 * <p><b>谁提供</b>：{@code map} 插件（{@code actor_sandbox_state}）。<b>谁消费</b>：agent 的个性注入
 * （「当前这件事持续了多久」读 {@code gameSecond}）、npc 的状态评估（场景人数门控读 {@code sceneId}）、
 * agent 的感知（沙盘坐标兜底读 {@code posX/posZ}）。</p>
 *
 * <p><b>为什么只带六列</b>：这张表有 20+ 列（生理/情绪/动作/朝向），跨模块真正被读到的只有
 * 「在哪个场景、站在哪、从什么时候开始、在干什么、怎么动的」。整表搬进契约等于让每个消费方都能读
 * 任意一列，npc 的状态口径会在别的模块里长出第二份理解（的 {@code NpcStateView} 同一条裁定）。</p>
 *
 * @param npcRef 角色引用
 *
 * @param sceneId 所在沙盘场景 ID（可空=未分场景）
 *
 * @param posX 沙盘坐标 X（格制，可空）
 *
 * @param posZ 沙盘坐标 Z（格制，可空）
 *
 * @param gameSecond 当前行动开始/最近更新的游戏秒（可空）
 *
 * @param moveState 移动状态（{@code idle}/{@code walking}…）
 */
public record SandboxStateView(
        String npcRef,
        Long sceneId,
        Double posX,
        Double posZ,
        Long gameSecond,
        String moveState
) {
}

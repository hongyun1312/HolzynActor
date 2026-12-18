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

/**
 * 沙盘内某个角色的坐标投影（P40 加宽）。
 *
 * <p><b>谁提供</b>：map（{@code actor_sandbox_state.pos_x/pos_z}）。<b>谁消费</b>：world（信息扩散
 * 把「NPC 当前所在地」折算成地点代表坐标）。</p>
 *
 * <p><b>为什么只给三个字段</b>：沙盘状态行有 12 个生理/情绪/想法列，而这条链路的唯一用途是
 * 「ref → 点坐标」。把整行投影出去会让「沙盘加一列」变成契约变更；而调用方需要的语义
 * （这个角色在哪）本来就只有两个数。</p>
 *
 * <p><b>为什么坐标可空</b>：状态行刚落库、位置还没算出来时 {@code posX}/{@code posZ} 是
 * {@code null}。这是正常中间态，不是错误——调用方跳过即可，不该让整批坐标化失败。</p>
 *
 * @param npcRef 角色引用（{@code npc:{id}}）
 *
 * @param posX X（沙盘坐标；可空）
 *
 * @param posZ Z（沙盘坐标；可空）
 */
public record SandboxNpcPosition(
        String npcRef,
        Double posX,
        Double posZ
) {
}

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

package com.holzyn.actor.domain.world.model;

/**
 * NPC 三维过滤后可见的信息包（含失真文本与到达上下文，供注入与调试预览）。
 *
 * <p><b>为什么从 {@code InfoPerceptionService} 的内嵌 record 提出来</b>：它原本是
 * {@code public record PerceivedPacket}，被 {@code domain.world.vo.NpcVisiblePacketVO#from} 直接引用。
 * 于是 {@code vo} 包对 {@code service} 包产生了<b>唯一一条</b>依赖——一条纯粹由「类型放错位置」
 * 造成的依赖，却让整个 {@code vo} 包无法随 B5 首批迁出 legacy（迁出的前提是本包不 import 本域
 * 其它包）。把它放进 {@code model}（纯数据，零依赖）后：{@code vo → service} 消失，
 * {@code service → model} 与 {@code vo → model} 都是正常方向。</p>
 *
 * <p><b>形状不变</b>：字段、顺序、类型与嵌套时的声明逐字一致，唯一变化是全限定名
 * （{@code InfoPerceptionService.PerceivedPacket} → {@code model.PerceivedPacket}）。
 * 4 个引用点（1 个服务 + 1 个 VO + 1 个单测 + 本文件）各自只改 import。</p>
 *
 * @param packetId 信息包行 ID
 *
 * @param infoId 信息业务 ID
 *
 * @param origin 源头（人物/事件/环境）
 *
 * @param region 区域
 *
 * @param content 包内原始正文
 *
 * @param perceivedText 失真后正文（NPC 实际读到的版本）
 *
 * @param reliability 可信度（0–1）
 *
 * @param relayedBy 转述者引用（直达时为 {@code null}）
 *
 * @param reachedGameSecond 到达游戏秒
 *
 * @param distanceKm 空间距离（公里）
 */
public record PerceivedPacket(Long packetId, String infoId, String origin, String region,
                              String content, String perceivedText, Double reliability,
                              String relayedBy, Long reachedGameSecond, Double distanceKm) {
}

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

import java.time.LocalDateTime;

/**
 * 感知刺激日志一行的只读投影（P141）。
 *
 * <p><b>它是什么</b>：agent 每收到一次刺激（感知/环境/空闲跳过/护栏拦截）就在内存环形缓冲里
 * 记一行，调试台的「NPC 全息详情」把某个角色的最近若干行摆出来，回答
 * <b>「为什么这次没触发 AI」</b>——这是排查决策静默的唯一直观证据。</p>
 *
 * <p><b>为什么读它不算业务读</b>：这行数据不在任何业务表里（进程内缓冲，重启即空），
 * 它的语义是「运行时诊断窗口」而不是「世界状态」；因此端口只给{@code recent(limit)}，
 * 不给按 ID 查、不给写——写入口在 agent 自己手里（{@code StimulusLogService#log}）。</p>
 *
 * @param id            自增序号（时间线顺序）
 *
 * @param gameSecond    游戏时刻（秒，可空）
 *
 * @param realTime      真实记录时刻
 *
 * @param type          刺激类型编码（{@code stimulus_type} / {@code environment} / {@code idle_skip} 等）
 *
 * @param npcRef        角色引用（{@code npc:{id}}）
 *
 * @param stimulusText  刺激正文（可空；已按实现上限截断）
 *
 * @param result        判定结果编码（可空）
 *
 * @param detail        判定细节（可空：护栏命中的原因、跳过理由）
 */
public record StimulusLogView(long id, Long gameSecond, LocalDateTime realTime,
                              String type, String npcRef, String stimulusText,
                              String result, String detail) {
}

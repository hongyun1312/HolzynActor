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

package com.holzyn.actor.shared.dto.character;

/**
 * 角色落库命令（P47 的入参）。
 *
 * <p><b>谁组装</b>：worldgen（roster 结构信息 + depth 四维深度合并）。
 * <b>谁消费</b>：{@code npc} 插件（{@code actor_profile} 单写入口）。</p>
 *
 * <p><b>为什么 {@code protagonist} 是 boolean 而库里是 {@code is_protagonist} 0/1</b>：
 * 契约层不用 0/1 表达布尔——那会让每个消费方都写一次 {@code == 1}，写错也不会编译失败。
 * 0/1 的存储口径由提供方在适配器里转换（与 {@code paused}/{@code worldRunning} 保留 0/1
 * 的理由不同：那两个是<b>既有 HTTP 契约的字段</b>，改了客户端就坏）。</p>
 *
 * <p><b>为什么没有 {@code detail} 之外的自由字段</b>：{@code detail} 是「两段式建档」的锚定输入
 * （一大段文本），不再拆列——拆列等于替 growth 的建档流程决定它需要哪些维度。</p>
 *
 * @param projectId 项目 ID
 *
 * @param name 角色名（必填，≤50 字）
 *
 * @param title 头衔/职位（可空）
 *
 * @param gender 性别（可空）
 *
 * @param race 种族（可空）
 *
 * @param subRace 亚种（可空）
 *
 * @param affiliation 所属势力（可空）
 *
 * @param occupation 职业（可空）
 *
 * @param age 年龄（可空）
 *
 * @param importance 重要度 1~5
 *
 * @param protagonist 是否主角
 *
 * @param status 状态码（1=在世，沿用库口径）
 *
 * @param detail 详细档案文本（四维深度合并结果）
 */
public record CharacterSeedCommand(
        long projectId,
        String name,
        String title,
        String gender,
        String race,
        String subRace,
        String affiliation,
        String occupation,
        Integer age,
        Integer importance,
        boolean protagonist,
        int status,
        String detail
) {
}

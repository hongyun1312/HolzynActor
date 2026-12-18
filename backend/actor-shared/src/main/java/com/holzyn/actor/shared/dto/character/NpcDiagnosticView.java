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

import java.time.LocalDateTime;

/**
 * 角色档案的<b>诊断全景</b>投影（入边批次；P108 的载荷）。
 *
 * <p><b>谁提供</b>：{@code npc} 插件（{@code actor_profile} 一行）。
 * <b>谁消费</b>：{@code ops} 的调试/开发控制台与评估台——开发者模式「NPC 全息详情」
 * 的档案块、角色列表、评估采样、全局检索、时间审计的角色名解析。</p>
 *
 * <p><b>为什么不复用 {@link CharacterProfileView}</b>：那个视图是<b>判断面</b>
 * （world 决定「这个人是谁、在哪、是不是玩家」），21 列已够；本视图是<b>展示面</b>
 * （开发者把一行档案原样摊开给人看），要的是「档案页上有的每一列」，包括
 * {@code avatarUrl}/{@code subRace}/{@code birthGameSecond}/{@code brainTier}/
 * {@code status}/{@code personaVersion}/{@code updatedAt}/{@code deleted} 这 8 列那个视图故意不给的。
 *
 * <p><b>为什么不能直接加宽 {@code CharacterProfileView}</b>：它是 record，加一个组件就打断
 * <b>30 多个构造点</b>（world/map/worldgen/item/decision 的测试各自拼过它）。改一个只为调试台服务的
 * 视图，代价是十几个模块重新编译与回归——这不是「加宽」，是「让所有读者为一个人的新需求买单」。
 * 按读者裁剪投影是本仓既有的裁定（{@link NpcStateView} 4 列 / {@link NpcInnerStateView} 14 列
 * 也是同一来由）。</p>
 *
 * <p><b>为什么 {@code personaJson} 是原文而不是解析后的结构</b>：解析规则归消费方
 * （调试台要把它折叠成树给人看，换个页面可能只要摘要）；契约只负责搬原文，与
 * {@code CharacterProfileView#personaJson} 同口径。</p>
 *
 * <p><b>为什么 {@code isProtagonist}/{@code status}/{@code deleted} 是 {@code Integer} 而不是
 * {@code boolean}</b>：它们落库就是 0/1，调试台按「列里是什么就显示什么」核对数据；转成布尔会把
 * 「历史行的 NULL」和「0」合并，而这类页面存在的意义正是看见这种差别。</p>
 *
 * @param characterId 角色 ID（{@code npc:{id}} 的数字部分）
 *
 * @param projectId 归属项目 ID
 *
 * @param name 角色姓名
 *
 * @param type 角色类型（{@code special}=特殊型 / {@code common}=普通型）
 *
 * @param title 头衔/职位（可空）
 *
 * @param detail 深度档案文本（可空）
 *
 * @param avatarUrl 头像 URL（可空）
 *
 * @param gender 性别（可空）
 *
 * @param race 一级种族（可空）
 *
 * @param subRace 次级种族（可空）
 *
 * @param affiliation 归属势力/组织（可空）
 *
 * @param occupation 职业（可空）
 *
 * @param age 年龄（游戏年，可空）
 *
 * @param birthGameSecond 出生时刻（可空）
 *
 * @param stage 发育阶段码（可空）
 *
 * @param brainTier 认知 LOD 档位（{@code dormant}/{@code ambient}/{@code focus}，可空）
 *
 * @param importance 重要度 1~5（可空）
 *
 * @param isProtagonist 是否主角：0否/1是（可空）
 *
 * @param status 状态：0草稿/1正常（可空）
 *
 * @param personaVersion 档案版本号（可空）
 *
 * @param personaJson 11 维结构化档案 JSON 原文（未建档为 {@code null}）
 *
 * @param currentActivity 当前行动描述（可空）
 *
 * @param location 当前地点名（可空）
 *
 * @param locationId 归一化地点 ID（可空）
 *
 * @param createdAt 建档时间（可空）
 *
 * @param updatedAt 更新时间（可空）
 *
 * @param deleted 软删除标记：0未删/1已删（可空）
 */
public record NpcDiagnosticView(
        Long characterId,
        Long projectId,
        String name,
        String type,
        String title,
        String detail,
        String avatarUrl,
        String gender,
        String race,
        String subRace,
        String affiliation,
        String occupation,
        Integer age,
        Long birthGameSecond,
        String stage,
        String brainTier,
        Integer importance,
        Integer isProtagonist,
        Integer status,
        Integer personaVersion,
        String personaJson,
        String currentActivity,
        String location,
        Long locationId,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        Integer deleted
) {
}

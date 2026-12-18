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
 * 新生角色登记入参（入边批次；`growth -> npc` 的生育写入面）。
 *
 * <p><b>谁提供</b>：{@code npc} 插件（{@code CharacterCommandPort#registerNewborn}）。
 * <b>谁消费</b>：{@code growth} 的 {@code OffspringGenerator}（生育落地）。</p>
 *
 * <p><b>为什么不用 {@link CharacterDraft}</b>：建档草稿没有「出生」这个概念——它的六个字段是
 * 导入/世界解析要写的列。新生儿必须一次写对 {@code stage=infant} + {@code age=0} +
 * {@code birth_game_second=当前世界时刻} 三列，否则阶段机会把刚落地的婴儿当成「已经过了
 * 好几个阶段的老角色」，第一次 tick 就把它推成成人。两条动词、两个调用方家族，
 * 比给 {@link CharacterDraft} 加五个可空字段更不容易被误用（加字段后，导入链也会被迫思考
 * 「导入的角色出生时刻是什么」——而它没有答案）。</p>
 *
 * <p><b>为什么种族/亚种/势力/地点由调用方给</b>：它们来自父母的显式遗传规则
 * （母方优先、父方兜底），是 growth 的判定；npc 只负责落库，不重新推断一遍——否则
 * 「孩子长得像谁」会同时存在两份规则。</p>
 *
 * <p><b>为什么 {@code locationId} 可空</b>：父母的地点可能尚未归一（历史数据），
 * 此时只写 {@code location} 文本，等启动期的地点补齐再去归一。</p>
 *
 * @param projectId 项目 ID
 *
 * @param type 角色类型（{@code null}=由提供方按 {@code common} 兜底）
 *
 * @param name 姓名（必填）
 *
 * @param gender 性别（{@code 男}/{@code 女}）
 *
 * @param race 种族（可空；由调用方按父母规则给出）
 *
 * @param subRace 亚种（可空）
 *
 * @param affiliation 所属势力（可空）
 *
 * @param location 出生地自由文本（可空）
 *
 * @param locationId 出生地地点 ID（可空=未归一）
 *
 * @param birthGameSecond 出生游戏时刻（秒；非空）
 *
 * @param age 初始年龄（通常 0）
 *
 * @param stage 初始成长阶段（通常 {@code infant}）
 *
 * @param importance 重要度 1~5（{@code null}=由提供方按 1 兜底）
 *
 * @param status 状态码（{@code null}=由提供方按 1 兜底；1=存活）
 *
 * @param currentActivity 当前活动文本（可空；如「襁褓中安睡」）
 */
public record NewbornDraft(
        Long projectId,
        String type,
        String name,
        String gender,
        String race,
        String subRace,
        String affiliation,
        String location,
        Long locationId,
        Long birthGameSecond,
        Integer age,
        String stage,
        Integer importance,
        Integer status,
        String currentActivity
) {
}

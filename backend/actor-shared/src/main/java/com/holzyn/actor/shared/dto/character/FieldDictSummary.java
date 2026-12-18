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
 * 字段字典摘要（入边批次；P02 的居民供给面）。
 *
 * <p><b>谁提供</b>：{@code npc} 插件（世界初始化第 ③ 步 AI 拟定并入库的字段字典）。
 * <b>谁消费</b>：project 的世界初始化日志与「已存在则跳过」的判定。</p>
 *
 * <p><b>为什么给计数而不是字段字典本体</b>：调用方只做两件事——判「race 与 affiliation 都非空」
 * 和往控制台打一行「race=12 / affiliation=5 / occupation=9，主分类=种族，次分类=归属」。
 * 把 {@code Map<String, List<FieldDictVO>>}（三层泛型 + VO）搬过去，等于把字段字典的
 * 读模型也搬进契约，而契约签名本来就禁止 {@code Map}。</p>
 *
 * <p><b>为什么 {@code occupationCount} 只用于日志</b>：跳过判定只认 race/affiliation（历史的
 * 「字段字典已存在」口径）；职业是可选分类，缺它也算已拟定。把它写进判定会改变既有幂等行为。</p>
 *
 * @param raceCount 种族条目数
 *
 * @param affiliationCount 归属条目数
 *
 * @param occupationCount 职业条目数
 *
 * @param primaryField 主分类字段名（{@code race}/{@code affiliation}/{@code occupation}）
 *
 * @param secondaryField 次分类字段名
 */
public record FieldDictSummary(
        int raceCount,
        int affiliationCount,
        int occupationCount,
        String primaryField,
        String secondaryField
) {
}

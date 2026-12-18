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
 * 关系拓扑生成结果（入边批次；P05 的供给面）。
 *
 * <p><b>谁提供</b>：{@code npc} 插件（AI 识别关系草稿 → 去重入库）。
 * <b>谁消费</b>：project 的世界初始化第 ④ 步（进度日志与完成度累计）。</p>
 *
 * <p><b>为什么两个数都要</b>：「识别 12 条、入库 3 条」是世界初始化控制台上唯一的可见结论。
 * 只给 {@code added} 时，用户看到「入库 0 条」无法区分「AI 没识别出关系」与「识别出的全是重复」——
 * 这两种情况下一步该做什么完全不同（前者要补角色，后者什么都不用做）。</p>
 *
 * @param recognized AI 识别并清洗后的关系草稿条数
 *
 * @param added 实际写入的关系条数（去重/幂等后）
 */
public record RelationGenerationSummary(
        int recognized,
        int added
) {
}

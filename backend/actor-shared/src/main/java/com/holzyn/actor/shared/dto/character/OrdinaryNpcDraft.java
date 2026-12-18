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
 * 普通居民草稿（入边批次；P02 的居民供给面）。
 *
 * <p><b>谁提供</b>：{@code npc} 插件（AI 批量拟定的居民草稿）。
 * <b>谁消费</b>：project 的世界初始化——收集草稿后经同一个端口批量入库。</p>
 *
 * <p><b>为什么草稿要跨模块传</b>：世界初始化的语义是「先让 AI 拟 N 个居民，用户能看到每个人
 * 的名字/种族/归属，再决定入库」。若把「拟 + 入库」合成一个调用，初始化日志里就再也说不出
 * 「这次生成了哪几个人」——而那正是用户在控制台里唯一能看到的东西。</p>
 *
 * <p><b>为什么不是 {@code OrdinaryNpcDraftVO}</b>：VO 属于 crowd 的渲染面（前端字段名/顺序即协议），
 * 契约只搬「入库真正要写的九列」，model 换名字不会连带改前端。</p>
 *
 * @param name 姓名（必填）
 *
 * @param gender 性别（可空）
 *
 * @param race 种族（可空）
 *
 * @param subRace 亚种（可空）
 *
 * @param age 年龄（可空）
 *
 * @param affiliation 归属势力（可空）
 *
 * @param location 常用地点自由文本（可空）
 *
 * @param occupation 职业（可空）
 *
 * @param detail 详情文本（可空）
 */
public record OrdinaryNpcDraft(
        String name,
        String gender,
        String race,
        String subRace,
        Integer age,
        String affiliation,
        String location,
        String occupation,
        String detail
) {
}

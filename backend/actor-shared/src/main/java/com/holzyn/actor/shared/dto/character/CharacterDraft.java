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
 * 新建角色入参（入边批次；P04 的写入面扩展）。
 *
 * <p><b>谁提供</b>：{@code npc} 插件（{@code CharacterCommandPort#createCharacter}）。
 * <b>谁消费</b>：project 的两条建档链——文件导入（{@code ProjectImportService}）
 * 与世界解析分段（{@code WorldParseService}）。</p>
 *
 * <p><b>为什么不直接用 {@code CharacterDTO}</b>：那是 HTTP 入参（带 jakarta 校验注解），
 * 契约层不允许依赖 jakarta.validation，也不该把「前端表单字段」当成跨模块协议——
 * 前端加一个可选字段，所有模块的编译期契约都跟着动。这里的字段是「建档真正要写的列」，
 * 少一个都不行，多一个都没有。</p>
 *
 * <p><b>为什么 {@code importance} 与 {@code isProtagonist} 是装箱类型</b>：{@code null}
 * 有语义——「调用方没给，由提供方按是否主角推默认值」（npc 侧的
 * {@code CharacterService.resolveDefaultImportance}）。用原始类型会把「没给」变成 0，
 * 于是主角默认值 4 永远不会生效（AI 行动门槛是 importance≥3，这条线一断，
 * 导入出来的角色全都不会自己动）。</p>
 *
 * @param type 角色类型（{@code special}/{@code common}；{@code null}=由提供方按 {@code special} 兜底）
 *
 * @param name 角色姓名（必填）
 *
 * @param title 头衔（可空）
 *
 * @param detail 角色详细信息（可空；角色卡生成的核心输入）
 *
 * @param avatarUrl 头像 URL（可空）
 *
 * @param isProtagonist 是否主角（0/1，可空）
 *
 * @param importance 重要度 1~5（可空=按是否主角推默认）
 *
 * @param location 常用地点自由文本（可空；写入时由提供方归一到地点表）
 */
public record CharacterDraft(
        String type,
        String name,
        String title,
        String detail,
        String avatarUrl,
        Integer isProtagonist,
        Integer importance,
        String location
) {
}

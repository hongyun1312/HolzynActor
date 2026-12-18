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
 * 角色档案摘要视图（P01 的扩展只读投影）。
 *
 * <p><b>谁提供</b>：{@code npc} 插件（{@code actor_profile} 未删除行）。
 * <b>谁消费</b>：worldgen 的 story-plan 注入（把既有角色压缩成一段「角色档案」文本）。</p>
 *
 * <p><b>为什么不复用 {@link CharacterView}</b>：{@code CharacterView} 只有 name/race/occupation/
 * affiliation/location/detail 六列，缺 story-plan 需要的 title/gender/age/importance/主角标记，
 * 也缺 {@code persona_json}（结构化人格，优先于 detail 使用）。给它加字段会同时影响
 * memory/dialogue/agent 等既有消费者（它们不需要这些列，却要为契约变更重新编译与回归）。</p>
 *
 * <p><b>为什么带着 {@code personaJson} 原文</b>：它是「已建档」的结构化人格（dims 各维），
 * 由 growth 的建档流程写入。story-plan 要做的是<b>按维度摘取</b>（traitsSummary/coreDesires…），
 * 这层解析属于消费方（它知道要哪些维度）；契约只负责把原文搬过去，不理解结构。</p>
 *
 * <p><b>加宽（world 侧收口）</b>：world 的 13 个服务要读 {@code actor_profile} 的
 * {@code type/location/location_id/current_activity/stage/created_at}（谁在什么地方、当前在干什么、
 * 是不是普通 NPC），这些列原先只存在于实体上。加宽它们而不是新建
 * {@code CharacterCardView}：同一个被咨询对象（一行 {@code actor_profile}）分两个视图，只会让
 * 「换个调用方就看到不同的角色」成为可能。</p>
 *
 * @param characterId 角色 ID
 *
 * @param name 角色名
 *
 * @param title 头衔/职位（可空）
 *
 * @param gender 性别（可空）
 *
 * @param race 种族（可空）
 *
 * @param age 年龄（可空）
 *
 * @param affiliation 所属势力（可空）
 *
 * @param occupation 职业（可空）
 *
 * @param importance 重要度 1~5（可空）
 *
 * @param protagonist 是否主角
 *
 * @param personaJson 结构化人格 JSON 原文（未建档为 {@code null}）
 *
 * @param detail 深度档案文本（可空）
 *
 * @param type 角色类型（{@code special}=特殊 NPC / {@code common}=普通居民）
 *
 * @param location 常用地点名（可空）
 *
 * @param locationId 常用地点 ID（可空：未归一化到地点表）
 *
 * @param currentActivity 当前活动文本（可空）
 *
 * @param stage 成长阶段（可空；{@code infant}/{@code child}/… ）
 *
 * @param createdAt 建档时间
 *
 * @param deceased 是否已故（{@code stage=DECEASED}；判定只在 npc 侧实现一处，见
 *        {@code ActorCharacter#isDeceased}——这里搬的是<b>结论</b>，不是规则）
 *
 * @param player 是否玩家角色（{@code controller=player}；同上，判定只在 npc 侧）
 *
 * @param projectId 所属项目 ID（加宽：裁决层只拿到 {@code characterId}，
 *        要判「这个角色属于哪个世界」只能由投影给出；让调用方再查一次是本该由提供方回答的问题）
 *
 * @param subRace 亚种/部族（可空；加宽：{@code agent} 的知识卡要拼身份行
 *        「头衔姓名（性别·种族·亚种·归属·职业）」——四个标签里只有这一列此前不在投影上，
 *        为一行文案再开一个窄视图不划算，故追加在尾部）
 *
 * @param deleted 是否已软删（加宽：行动执行入口要拦「已删除角色的存量计划」。
 *        软删是 {@code deleted=1} 而不是删行，所以读到的行仍在——没有这一列，
 *        执行器无法区分「这个角色被删了」与「这个角色还在」）
 */
public record CharacterProfileView(
        Long characterId,
        String name,
        String title,
        String gender,
        String race,
        Integer age,
        String affiliation,
        String occupation,
        Integer importance,
        boolean protagonist,
        String personaJson,
        String detail,
        String type,
        String location,
        Long locationId,
        String currentActivity,
        String stage,
        LocalDateTime createdAt,
        boolean deceased,
        boolean player,
        Long projectId,
        String subRace,
        boolean deleted
) {

    /**
     * 22 列兼容构造（{@code deleted} 缺省为 {@code false}）。
     *
     * <p>与 21 列重载同理：尾部追加 + 兼容构造让既有构造点保持原义。</p>
     */
    public CharacterProfileView(Long characterId, String name, String title, String gender, String race,
                                Integer age, String affiliation, String occupation, Integer importance,
                                boolean protagonist, String personaJson, String detail, String type,
                                String location, Long locationId, String currentActivity, String stage,
                                java.time.LocalDateTime createdAt, boolean deceased, boolean player,
                                Long projectId, String subRace) {
        this(characterId, name, title, gender, race, age, affiliation, occupation, importance, protagonist,
                personaJson, detail, type, location, locationId, currentActivity, stage, createdAt, deceased,
                player, projectId, subRace, false);
    }

    /**
     * 21 列兼容构造（{@code subRace} 缺省为 {@code null}，{@code deleted}=false）。
     *
 * <p><b>为什么留这个重载</b>：给投影追加 {@code subRace} 时，全仓已有 26 处
     * 位置构造点（提供方 1 处 + 25 个测试夹具）。给每一处补一个 {@code null} 只能证明
     * 「编译能过」，却会把 25 个测试的 diff 搅进一次加列；而尾部追加 + 兼容构造恰好让
     * 既有构造点保持原义。需要这一列的调用方（知识卡）走 22 列版本。</p>
     */
    public CharacterProfileView(Long characterId, String name, String title, String gender, String race,
                                Integer age, String affiliation, String occupation, Integer importance,
                                boolean protagonist, String personaJson, String detail, String type,
                                String location, Long locationId, String currentActivity, String stage,
                                java.time.LocalDateTime createdAt, boolean deceased, boolean player,
                                Long projectId) {
        this(characterId, name, title, gender, race, age, affiliation, occupation, importance, protagonist,
                personaJson, detail, type, location, locationId, currentActivity, stage, createdAt, deceased,
                player, projectId, null, false);
    }
}

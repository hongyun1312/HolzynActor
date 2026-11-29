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

package com.holzyn.actor.shared.dto;

import java.time.LocalDateTime;

/**
 * 角色运行态（{@code actor_npc_state} 一行）的<b>诊断全景</b>投影（入边批次；P108 的载荷）。
 *
 * <p><b>谁提供</b>：{@code npc} 插件。<b>谁消费</b>：{@code ops} 的开发者模式
 * 「NPC 全息详情」状态块——需求八条、PAD 双份（内在 + 表达）、紧急度、生理基线 JSON、
 * 当日计划、面具快照，全部摊开给人看。</p>
 *
 * <p><b>为什么表里已经有三个状态视图还要第四个</b>：三者的读者各不相同，且这是本仓既有的裁定
 * （见 {@link NpcStateView} 与 {@link NpcInnerStateView} 的类注释）——
 * {@code NpcStateView}（4 列）服务 world 的<b>判断</b>；
 * {@code NpcInnerStateView}（14 列）服务沙盘的<b>渲染</b>；
 * 本视图（33 列）服务调试台的<b>核对</b>：它要能让开发者一眼看出「这一行的哪一列跟预期不一样」，
 * 所以不能裁——少一列，那一列就永远查不了。把 33 列塞进沙盘视图会让沙盘顺手读到 33 列，
 * 判断口径又在别的模块里长出第二份，正是三个视图分开的理由。</p>
 *
 * <p><b>为什么带四个 JSON 原文</b>（{@code physioJson}/{@code physioCoefJson}/
 * {@code dailyPlanJson}/{@code maskSnapshotJson}）：它们的结构由 npc/growth 各自演进，
 * 调试台的职责是「把落库的原文摊开」，不是理解它。与 {@code CharacterProfileView#personaJson}
 * 同一裁定。历史行可能是空串或缺列，投影不做 0 兜底——「没有值」与「等于 0」在核对时是两件事。</p>
 *
 * @param npcRef 角色引用（{@code npc:{id}}，状态表的主键口径）
 *
 * @param npcType 角色类型（{@code special}/{@code common}）
 *
 * @param activityState 活动状态（{@code idle}/{@code walk}/{@code work}…）
 *
 * @param lastAction 最近行动文本（可空）
 *
 * @param hunger 饥饿 0~100（可空）
 *
 * @param thirst 口渴 0~100（可空）
 *
 * @param energy 精力 0~100（可空）
 *
 * @param bladder 排泄 0~100（可空）
 *
 * @param hygiene 清洁 0~100（可空）
 *
 * @param social 社交 0~100（可空）
 *
 * @param fun 趣味 0~100（可空）
 *
 * @param comfort 舒适 0~100（可空）
 *
 * @param mood 心情值（可空）
 *
 * @param health 健康 0~100（可空）
 *
 * @param emotionPleasure 内在 PAD 的 P（可空）
 *
 * @param emotionArousal 内在 PAD 的 A（可空）
 *
 * @param emotionDominance 内在 PAD 的 D（可空）
 *
 * @param dominantEmotion 主导情绪（可空）
 *
 * @param emotionIntensity 情绪强度 0~100（可空）
 *
 * @param expressedPleasure 表达 PAD 的 P（可空）
 *
 * @param expressedArousal 表达 PAD 的 A（可空）
 *
 * @param expressedDominance 表达 PAD 的 D（可空）
 *
 * @param urgencyLevel 紧急度档位（可空）
 *
 * @param urgencyText 紧急度文案（可空）
 *
 * @param envModifier 环境修正值（可空）
 *
 * @param gameSecond 状态快照时刻（游戏秒，可空）
 *
 * @param lastEatGameSecond 上次进食时刻（可空）
 *
 * @param lastSleepGameSecond 上次睡眠时刻（可空）
 *
 * @param physioJson 生理基线 JSON 原文（可空）
 *
 * @param physioCoefJson 生理系数 JSON 原文（可空）
 *
 * @param dailyPlanJson 当日计划 JSON 原文（可空）
 *
 * @param maskSnapshotJson 面具快照 JSON 原文（可空）
 *
 * @param updatedAt 行更新时间（可空）
 *
 * @param stageAtLastTick 上次阶段机 tick 时认定的阶段码（可空；growth 阶段跨越判定用）
 *
 * @param pregnancyFromRef 妊娠来源方引用（可空；未孕为 {@code null}）
 *
 * @param pregnancyStartGameSecond 受孕时刻（可空）
 *
 * @param pregnancyDueGameSecond 预产时刻（可空）
 *
 * @param lastBirthGameSecond 上次分娩时刻（可空；产假/恢复判定用）
 *
 * @param deleted 软删除标记：0未删/1已删（可空）
 *
 * <p><b>2026-11-14（入边批次 · growth 段）为什么补后 6 列</b>：growth 的阶段机、妊娠、分娩
 * 三段逻辑读的就是这 6 列（{@code stage_at_last_tick} 是「同一个角色不要被重复跨阶」的去重依据，
 * 妊娠三列 + 上次分娩时刻是产假与恢复的全部输入）。它们不能放进 {@code NpcInnerStateView}
 * （那是渲染面，多一列就多一个条），也不能让 growth 读实体。按「同一行只留一个原样投影」的裁定
 * 追加到本视图尾部——追加<b>只能加在末尾</b>，否则所有按位置构造的地方都会静默错位。</p>
 */
public record NpcStateDiagnosticView(
        String npcRef,
        String npcType,
        String activityState,
        String lastAction,
        Integer hunger,
        Integer thirst,
        Integer energy,
        Integer bladder,
        Integer hygiene,
        Integer social,
        Integer fun,
        Integer comfort,
        Integer mood,
        Integer health,
        Double emotionPleasure,
        Double emotionArousal,
        Double emotionDominance,
        String dominantEmotion,
        Integer emotionIntensity,
        Double expressedPleasure,
        Double expressedArousal,
        Double expressedDominance,
        Integer urgencyLevel,
        String urgencyText,
        Integer envModifier,
        Long gameSecond,
        Long lastEatGameSecond,
        Long lastSleepGameSecond,
        String physioJson,
        String physioCoefJson,
        String dailyPlanJson,
        String maskSnapshotJson,
        LocalDateTime updatedAt,
        String stageAtLastTick,
        String pregnancyFromRef,
        Long pregnancyStartGameSecond,
        Long pregnancyDueGameSecond,
        Long lastBirthGameSecond,
        Integer deleted
) {
}

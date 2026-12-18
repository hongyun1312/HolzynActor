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

package com.holzyn.actor.shared.port.world;

import com.holzyn.actor.shared.contract.FrozenApi;


/**
 * 宏观社会演化入账端口（P49）。
 *
 * <p><b>谁提供</b>：{@code world} 插件（{@code MacroLedgerService}：人群行动 → 指标增量的规则映射，
 * 提交后异步 AI 判定）。<b>谁消费</b>：npc（普通居民调度：驱动路径与程序化作息路径）。</p>
 *
 * <p><b>为什么只有两个入账方法</b>：跨模块只有两条写入路径——npc（普通居民调度：驱动路径与程序化作息
 * 路径）走 {@link #recordCrowdAction}，agent（特殊角色行动执行）走 {@link #recordAction}。
 * {@code afterCommit}（提交后判定）的调用方在 world 内部，不外露。端口面越小，越不容易变成
 * 「world 内部的第二张门面」。</p>
 *
 * <p><b>为什么 {@code actionType} 可以是 {@code null}</b>：程序化作息路径只有行动文本（没有决策
 * 分类），映射靠文本关键词；传 {@code null} 是既有口径，不是「调用方忘了」。契约如实表达这一点，
 * 避免调用方为了「不为 null」硬编一个 {@code "work"} 污染规则映射。</p>
 *
 * <p><b>为什么入账是 {@code void} 且不抛</b>：这是旁路增强——入账失败只该记 warn，绝不能阻断
 * 居民调度（历史事故：宏观入账异常导致整轮调度中断）。实现内部 try/catch 兜住，调用方也保留
 * 自己的 try/catch（双保险），端口不声明受检异常。</p>
 *
 * <p><b>事务边界</b>：实现<b>不开事务</b>（§5.4 T2）；写入落在调用方事务里，提交后判定由实现
 * 自己挂 after-commit。</p>
 */
@FrozenApi(since = "1.2.0", owner = "world", status = FrozenApi.Status.DRAFT,
        note = "P49；人群行动 → 宏观指标增量的唯一入账入口")
public interface WorldMacroLedgerPort {

    /**
     * 普通居民一次行动入账（规则映射指标增量）。
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 居民引用（{@code npc:{id}} 口径）
     *
     * @param npcName 居民姓名
     *
     * @param actionText 行动文本
     *
     * @param actionType 行动类型（可空：按文本关键词映射）
     *
     * @param gameSecond 行动发生的游戏秒（可空：由实现按世界时钟取）
     */
    void recordCrowdAction(Long projectId, String npcRef, String npcName, String actionText,
                           String actionType, Long gameSecond);

    /**
     * 特殊角色的行动入账（宏观层「谁做了什么」的主账本）。
     *
     * <p><b>与 {@link #recordCrowdAction} 的区别</b>：人群行动只有文本与类型；特殊角色还要带
     * <b>目标</b>与<b>紧迫度</b>（紧迫度影响宏观层的议题升温与事件触发阈值）。两个入口共用同一张
     * 账本，但入账字段不同——合并成一个方法会让人群行动被迫编造目标与紧迫度。</p>
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 角色引用（{@code npc:{id}} 口径）
     *
     * @param npcName 角色姓名
     *
     * @param actionText 行动文本
     *
     * @param actionType 行动类型（可空：按文本关键词映射）
     *
     * @param target 行动目标（可空）
     *
     * @param urgency 紧迫度 1~5
     *
     * @param gameSecond 行动发生的游戏秒（可空：由实现按世界时钟取）
     */
    void recordAction(Long projectId, String npcRef, String npcName, String actionText,
                      String actionType, String target, int urgency, Long gameSecond);
}

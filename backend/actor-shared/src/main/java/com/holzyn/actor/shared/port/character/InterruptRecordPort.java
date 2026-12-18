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

package com.holzyn.actor.shared.port.character;

import com.holzyn.actor.shared.dto.character.InterruptRecordView;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 打断记录契约（入边批次 · agent 段；P115）。
 *
 * <p><b>谁提供</b>：{@code npc} 插件（{@code actor_interrupt_record} 表）。
 * <b>谁消费</b>：{@code agent} 的打断恢复服务（被搭话时存快照、恢复决断后结算）。</p>
 *
 * <p><b>为什么「取最新一条 active」由提供方实现</b>：一个角色理论上只会有一条 active 记录，
 * 但历史数据里出现过重复（两次打断之间没结算）。排序 + 取第一条这条规则如果写在每个调用方，
 * 就会出现「有的地方取最新、有的地方取最旧」，恢复的可能是很早以前那件事。
 * 让提供方固定「按 id 倒序取第一条」，语义只剩一份。</p>
 *
 * <p><b>为什么结算只有一个动词</b>：{@code restored}/{@code adjusted}/{@code discarded}
 * 三种结局写的是同一组列（{@code status} + {@code consumed_at_game_second}）。
 * 拆成三个动词只会让调用方在 if/else 里选名字，实际行写入完全一样。</p>
 */
@FrozenApi(since = "1.3.0", owner = "npc", status = FrozenApi.Status.DRAFT,
        note = "P115；agent 侧打断快照存取唯一入口")
public interface InterruptRecordPort {

    /**
     * 某角色最新一条 {@code active} 打断记录。
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 角色引用（{@code npc:{id}}）
     *
     * @return 记录视图；无 active 返回 {@code null}
     */
    InterruptRecordView latestActiveInterrupt(long projectId, String npcRef);

    /**
     * 开一条打断记录（{@code status=active}），返回主键。
     *
     * @param projectId 项目 ID
     *
     * @param npcType 智能体类型（{@code special}/{@code ordinary}）
     *
     * @param npcRef 角色引用
     *
     * @param planId 对应计划 ID（可空）
     *
     * @param interruptedActivity 被打断的活动文本（超长由提供方截断）
     *
     * @param interruptedLocation 被打断时的地点（可空）
     *
     * @param interruptedAtGameSecond 被打断的游戏时刻（可空）
     *
     * @param expireAtGameSecond 过期游戏时刻（可空=不过期）
     *
     * @return 记录 ID
     */
    Long openInterrupt(long projectId, String npcType, String npcRef, Long planId,
                       String interruptedActivity, String interruptedLocation,
                       Long interruptedAtGameSecond, Long expireAtGameSecond);

    /**
     * 结算一条打断记录（写 {@code status} + {@code consumed_at_game_second}）。
     *
     * @param recordId 记录 ID
     *
     * @param status 结局（{@code restored}/{@code adjusted}/{@code discarded}）
     *
     * @param consumedAtGameSecond 结算游戏时刻（可空）
     */
    void settleInterrupt(long recordId, String status, Long consumedAtGameSecond);
}

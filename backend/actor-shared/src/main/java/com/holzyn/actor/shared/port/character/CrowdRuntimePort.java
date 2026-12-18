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

import com.holzyn.actor.shared.contract.FrozenApi;


/**
 * 人群调度运行时契约（入边批次；P110）。
 *
 * <p><b>谁提供</b>：{@code npc} 插件（{@code actor_crowd_runtime} 一行）。
 * <b>谁消费</b>：{@code dialogue}（会话上下文要带一句「此刻人群环境如何」）与
 * {@code ops}（调试总览要显示「人群调度开没开」）。</p>
 *
 * <p><b>为什么单独一个端口而不是塞进 {@code NpcProvisionPort}</b>：那个端口（P105）是
 * <b>写</b>面——生成字段字典、生成草稿、落库。本端口是<b>读</b>面——「这个项目的普通人群
 * 现在有没有在跑、上一轮调度总结说了什么」。两个读者（对话上下文、调试总览）都不写库，
 * 混进写端口会让「谁能改这张表」重新变模糊。</p>
 *
 * <p><b>为什么只暴露两列</b>：{@code actor_crowd_runtime} 还有 {@code primary_field} /
 * {@code secondary_field} / {@code last_schedule_at} 三列，但它们各自已有读者（世界初始化读字典、
 * 调度器自己读时刻），跨模块面只需要「开没开」与「总结」。给全行等于把这张表的形状变成公共 API。</p>
 */
@FrozenApi(since = "1.2.0", owner = "npc", status = FrozenApi.Status.DRAFT,
        note = "P110；人群调度的只读开关与总结（不写库）")
public interface CrowdRuntimePort {

    /**
     * 项目是否开启了人群调度。
     *
     * @param projectId 项目 ID
     *
     * @return true=运行时行存在且 {@code enabled=1}；无运行时行返回 false
     */
    boolean scheduled(long projectId);

    /**
     * 普通居民的程序化状态机调度（按引擎传入的游戏小时推进）。
     *
     * <p>世界引擎每游戏小时调一次：让没有 AI 决策的居民仍按日程走动/干活，并把聚合结果
     * 写进 {@code actor_crowd_runtime.latest_summary}。返回值是给人看的摘要（控制台/日志），
     * 契约不收——调用方（世界引擎）只关心「这一步做完了」。</p>
     *
     * @param projectId 项目 ID
     *
     * @param hour 当日游戏小时（0~23）
     *
     * @param gameHour 引擎推进到的绝对游戏小时（{@code null}=按世界时钟）
     */
    void scheduleProgrammatic(long projectId, int hour, Long gameHour);

    /**
     * 上一轮人群调度的总结文本（供对话上下文当「当前环境」背景板）。
     *
     * @param projectId 项目 ID
     *
     * @return 总结文本；无运行时行或无总结时返回空串（永不 {@code null}）
     */
    String latestSummary(long projectId);
}

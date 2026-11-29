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

package com.holzyn.actor.shared.port;

import com.holzyn.actor.shared.contract.FrozenApi;


/**
 * 世界单轮推进契约（手动推进端点不再直连世界引擎实现类）。
 *
 * <p><b>为什么返回 JSON 文本而不是 Map 或 DTO</b>：推进结果是<b>面向界面的账目</b>
 * （{@code status/advancedHours/paused/...}），字段随运维口径演进；把它固化成 record，
 * 每加一项运行指标都要动契约。而 {@code Map} 在契约层是被禁的（V1.2.0 §5.2）。
 * JSON 文本在这里同时满足三件事：契约保持窄、实现保持自由、调用方仍能原样透出给前端。</p>
 *
 * <p><b>{@code force} 为什么在签名里</b>：{@code force=true} 表示「用户显式操作，绕过实时决策闸门」，
 * 这是<b>调用方语义</b>（手动推进 vs 后台自动推进），不是实现细节——藏进实现会让两条通道的
 * 暂停判定分叉。</p>
 */
@FrozenApi(since = "1.2.0", owner = "world", status = FrozenApi.Status.DRAFT,
        note = "第 141 次：WorldClockController 不再直连 WorldEngine；"
                + "第 158 次（R4a-A2）：世界 tick 的触发迁入容器，补 advanceRunningWorlds；"
                + "P1 引擎边界地基：owner 由 agent 改为 world（目标归属），"
                + "当前实现仍在 agent（WorldAdvancePortAdapter），见 engine-boundary-baseline.txt，P2 迁移")
public interface WorldAdvancePort {

    /**
     * 推进所有「持续运行」的项目一轮（后台定时器入口；R4a-A2）。
     *
     * <p><b>为什么无参</b>：该扫哪些项目、怎么跳过暂停的，是<b>世界域的判断</b>
     * （{@code world_running} 筛选 + {@code paused} 统一跳过），容器只负责「到点了，跑一轮」。
     * 让容器传项目列表，等于把「哪些世界在跑」这条规则复制到容器里——那正是 R4a 要消除的
     * 「两个推进入口」的温床。</p>
     *
     * <p><b>为什么无返回值</b>：推进账目（推进了几天几小时、状态是什么）由引擎自己落库与打日志；
     * 定时器不发回执。而 {@link #advanceProjectForce} 有返回值，是因为它面向界面——
     * 用户点了按钮要立刻看到结果。两者的返回值形状不同，正是「谁在调用」不同的结果。</p>
     *
     * <p><b>与另外两个推进方法的区别</b>：本方法是<b>批量、按速率、后台</b>；
     * {@code advanceProjectForce} 是单项目、手动；{@code advanceProjectTo} 是单项目、到绝对秒
     * （外部时钟权威路径）。三者对应引擎的三个入口，合并会让暂停/闸门语义重新分叉。</p>
     */
    void advanceRunningWorlds();

    /**
     * 强制推进单个项目一轮（{@code force=true} 绕过实时决策激活闸门）。
     *
     * @param projectId 项目 ID
     *
     * @param force 是否绕过实时决策激活闸门（手动推进=true）
     *
     * @return 推进结果 JSON（{@code status/advancedHours/...}；失败抛运行时异常，不走返回值表达）
     */
    String advanceProjectForce(long projectId, boolean force);

    /**
     * 把世界推进到指定游戏秒（外部时钟上报的权威路径； 剩余次批补）。
     *
     * <p><b>与 {@link #advanceProjectForce} 的区别</b>：那个是「手动推进一轮」（由引擎按速率决定
     * 推进多少），这个是「推进到某个绝对位置」（目标由外部时钟给定）。两者的引擎入口不同
     * （{@code advanceProjectForce} / {@code advanceProjectExternal}），因此不能合并。</p>
     *
     * @param projectId 项目 ID
     *
     * @param targetGameSecond 目标游戏秒
     *
     * @return 引擎状态（{@code advanced} / {@code unity_clock} / {@code paused} / {@code skipped}…）
     */
    String advanceProjectTo(long projectId, long targetGameSecond);
}

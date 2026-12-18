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

package com.holzyn.actor.shared.port.agent;

import com.holzyn.actor.shared.dto.agent.ActionPlanView;

import java.time.LocalDateTime;
import java.util.List;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 角色行动计划只读契约。
 *
 * <p><b>为什么 {@code actionJsonOf} 只返回字符串</b>：两个调用方（记忆蒸馏的相关性判定、记忆路由的
 * 紧迫度信号）都只做一件事——把 JSON 里的字段读出来或算文本重合度。<b>结构化它</b>需要把
 * {@code urgency}/{@code goal} 等字段固化进契约，而行动计划的 JSON 结构还在演进（会重构计划层），
 * 固化一个正在变的 schema 只会让 之后再加一次迁移。字符串 + 调用方自解，是此刻唯一诚实的形状。</p>
 *
 * <p><b>为什么又补了带列的两个查询</b>：世界侧的裁决/时间线需要的是<b>行</b>（状态、来源、
 * 排程时刻、事件挂载点），不是 JSON 片段。这些列是计划表的稳定骨架，和会变的 {@code action_json}
 * 内容物不是一回事——前者值得固化，后者不值得。</p>
 *
 * <p><b>为什么按 status 过滤而不是提供枚举</b>：状态集合属于 goal 域（{@code planned/executing/…}），
 * 契约层再造一份枚举就会出现两份真值；调用方传的是自己业务里的状态名，意义清楚。</p>
 */
@FrozenApi(since = "1.2.0", owner = "npc", status = FrozenApi.Status.DRAFT,
        note = "R3-B2b 读 actionJson；第 141 次补 actionPlanOf/plansOfCharacters（世界侧收口）；"
                + "第 150 次补 plansOfCharacter/dueRealTimePlans/dueGameSecondPlans（agent 侧调度收口）")
public interface ActionPlanPort {

    /**
     * 某角色指定状态集合下的计划（按 id 倒序）。
     *
     * @param characterId 角色 ID
     *
     * @param statuses 计划状态集合（如 {@code ["planned", "executing"]}；空集合返回空列表）
     *
     * @param limit 最多返回条数（{@code <=0} 按 1 处理）
     *
     * @return {@code action_json} 文本列表（永不 {@code null}；空字段按空串返回）
     */
    List<String> actionJsonOf(long characterId, List<String> statuses, int limit);

    /**
     * 单个计划的行投影（裁决/效果结算按 ID 直取）。
     *
     * @param planId 计划 ID
     *
     * @return 计划视图；不存在返回 {@code null}
     */
    ActionPlanView actionPlanOf(long planId);

    /**
     * 一批角色的全部计划（按 id 倒序；时间线用）。
     *
     * <p>不按状态过滤：时间线要展示「发生过什么」，包括已取消的计划——
     * 取消本身也是世界史的一部分。</p>
     *
     * @param characterIds 角色 ID 列表（空集合返回空列表）
     *
     * @return 计划视图列表（永不 {@code null}）
     */
    List<ActionPlanView> plansOfCharacters(List<Long> characterIds);

    /**
 * 延迟生成计划（world 效果层 {@code schedule.plan} 的唯一入口）。
     *
     * <p><b>为什么写面挂在只读端口上而不另开一个 port</b>：两者操作的是同一张计划表、
     * 同一套状态机（{@code planned} → 到点重决策），拆成两个端口会让「计划是什么」在契约层
     * 出现两处定义。端口名里的「读」是历史包袱，语义以方法为准。</p>
     *
     * <p><b>为什么延迟单位是游戏分钟</b>：写入的是 {@code planned_game_second}，由世界时钟到点触发，
     * 不是真实时间定时器——真实分钟数会让暂停的世界也「到点」（历史事故：暂停期间计划被执行）。</p>
     *
     * @param projectId    项目 ID
     *
     * @param actorRef     角色引用（{@code npc:{id}} / {@code player:{id}}）
     *
     * @param actionJson   计划动作 JSON
     *
     * @param delayMinutes 延迟游戏分钟（提供方钳制到 1~10080）
     *
     * @param gameSecond   当前游戏秒（{@code null}=由提供方读世界时钟）
     *
     * @param eventId      来源事件 ID（可空）
     *
     * @return 计划 ID；角色/时钟不可用返回 {@code null}（调用方按「未排程」继续）
     */
    Long planLater(long projectId, String actorRef, String actionJson, int delayMinutes,
                   Long gameSecond, Long eventId);

    /**
     * 某角色的全部计划（按 id 倒序）。
     *
     * <p><b>为什么不按状态过滤</b>：管理端列表与时间线都要看全量（含已取消/已释放），
     * 状态过滤是消费方一句话的事；提供方每加一个过滤维度就要多一条查询。</p>
     *
     * @param characterId 角色 ID
     *
     * @return 计划视图列表（永不 {@code null}）
     */
    List<ActionPlanView> plansOfCharacter(long characterId);

    /**
     * 真实时间口径的到期计划（{@code status} 匹配且 {@code planned_time <= now}）。
     *
     * <p><b>为什么由提供方过滤而不是给全量让调用方筛</b>：到期扫描是每 60 秒跑一次的热路径，
     * 全量拉取会把「几十万条历史计划」搬进内存；而且 {@code plannedGameSecond != null} 的行
     * 必须被排除（等待类计划由游戏时刻口径处理），这条排除规则属于计划语义，不能外泄给调度壳。</p>
     *
     * @param status 目标状态（如 {@code planned}）
     *
     * @param upTo 真实时刻上界（含）
     *
     * @return 计划视图列表（永不 {@code null}；已排除 {@code planned_game_second} 非空的行）
     */
    List<ActionPlanView> dueRealTimePlans(String status, LocalDateTime upTo);

    /**
     * 游戏时刻口径的到期计划（{@code status} 匹配且 {@code planned_game_second <= gameSecond}）。
     *
     * <p>与 {@link #dueRealTimePlans} 分开是因为两种「到点」是两个时间源：
     * 真实时间是定时器，游戏时间是引擎推进位置。混在一个方法里，暂停语义就会失效
     * （历史事故：暂停期间真实时间计划照跑）。</p>
     *
     * @param status 目标状态（如 {@code planned}）
     *
     * @param gameSecond 游戏时刻上界（含）
     *
     * @return 计划视图列表（永不 {@code null}）
     */
    List<ActionPlanView> dueGameSecondPlans(String status, long gameSecond);
}

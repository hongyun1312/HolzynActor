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

import com.holzyn.actor.shared.dto.agent.SpaceChoiceView;
import com.holzyn.actor.shared.dto.agent.SpaceDecisionQuery;
import com.holzyn.actor.shared.dto.agent.SpacePickQuery;
import com.holzyn.actor.shared.dto.agent.SpacePickView;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 成长空间决策契约（P103）。
 *
 * <p><b>它是什么</b>：把「这个 NPC 此刻有哪几件事可做（空间文档的 {@code possible_actions} +
 * 社交聚集候选 + 生理低值候选）」经程序化前置条件过滤后，交给判定层做一次选择，返回选中项。
 * 这是普通 NPC 与人群调度的主决策路径，整条链原本住在 growth（{@code GrowthSpaceService} /
 * {@code SpaceDecisionCandidates} / {@code SpacePreconditionEvaluator} / {@code SpaceTriggerJudge} /
 * {@code SpaceDecisionServiceUtils}）。</p>
 *
 * <p><b>为什么是一个「整条链」的方法而不是五段</b>：这五步之间传的是 growth 的内部结构
 * （空间文档、前置条件上下文、候选记录），任何一段跨界都要把这些结构做成契约 DTO；而它们的
 * 组合顺序本身就是语义（先保证空间存在 → 解析 → 组装候选 → 程序化过滤 → 语义判定 → 复核）。
 * 拆开只会把「顺序」这个最重要的知识复制到调用方。</p>
 *
 * <p><b>为什么入参只有四元组</b>：当前行动、在场者、天气、时刻、生理低值候选全部可由
 * {@code projectId + characterId + gameSecond} 推导。传推导结果等于让 npc 替 growth 决定
 * 「判定看什么」，规则一改两边改——这正是 要消掉的那类耦合。</p>
 *
 * <p><b>零阻断</b>：空间缺失、候选不足、判定不可用、任何异常——一律返回 {@code null}
 * （调用方回退程序化候选集），绝不抛出。这条路径在状态推进的主链路上，判定失败不能
 * 让世界停摆。</p>
 */
@FrozenApi(since = "1.2.0", owner = "growth", status = FrozenApi.Status.DRAFT,
        note = "P103；B7 替代 npc 直接调用 GrowthSpace / SpaceDecisionCandidates / SpaceDecisionServiceUtils")
public interface SpaceDecisionPort {

    /**
     * 走一遍空间决策链，返回选中项。
     *
     * @param query 判定请求（项目/角色/时刻/环境文本）
     *
     * @return 选中项；空间不可用/候选不足/判定未采纳/任何异常返回 {@code null}
     */
    SpaceChoiceView decideCrowdSpace(SpaceDecisionQuery query);

    /**
     * 情绪评估后的空间触发钩子（情绪变化可能让「想做的事」变掉 → 重排空间触发）。
     *
     * <p><b>为什么与 {@link #decideCrowdSpace} 同端口</b>：两者是同一个领域对象（空间触发器）的两个
     * 阶段——一次是「评估后要不要重排」，一次是「重排后选哪件」。拆开会让 npc 多注入一个 bean，
     * 并在两次调用之间重复同一段装配判断。</p>
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 角色引用（{@code npc:{id}}）
     *
     * @param emotionBefore 评估前的情绪
     *
     * @param gameSecond 评估时刻
     */
    void onEmotionEvaluated(long projectId, String npcRef, String emotionBefore, long gameSecond);

    /**
     * 关系跳变后的空间触发钩子（好感跨越档位 → 「想做的事」可能整体换掉 → 重排空间触发）。
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 角色引用（{@code npc:{id}}）
     *
     * @param oldState 跳变前关系状态（可空）
     *
     * @param newState 跳变后关系状态（可空）
     *
     * @param changeText 变化说明（可空）
     *
     * @param gameSecond 跳变时刻（可空=未知）
     */
    void onRelationJump(long projectId, String npcRef, String oldState, String newState,
                        String changeText, Long gameSecond);

    /**
     * 关系变化量判定（异步；{@code relation_delta} 场景：幅度 score + 方向 choice）。
     *
     * <p><b>为什么是 void 且带 {@code Async}</b>：一次群体事件会产生上百对需要评估的组合，
     * 同步等判定会把订阅方的事务拖死（历史事故：360 次调用 260 次超时）。实现自己负责
     * 线程池与限流，调用方只「提交」，失败时实现内部回退固定增量。</p>
     *
     * @param projectId 项目 ID
     *
     * @param refA 角色引用 A（{@code npc:{id}}）
     *
     * @param refB 角色引用 B（{@code npc:{id}}）
     *
     * @param eventTitle 共同经历的事件标题
     *
     * @param eventContent 事件内容（可空）
     *
     * @param fallbackDelta 判定失败时的固定增量（判定不可用时用它，保证关系不丢更新）
     *
     * @param gameSecond 事件时刻（可空=未知）
     */
    void evaluateRelationDeltaAsync(Long projectId, String refA, String refB, String eventTitle,
                                    String eventContent, int fallbackDelta, Long gameSecond);

    /**
     * 空间文档里的「主导内心念头」（判定情境文本要用；无空间/无念头返回空串）。
     *
     * <p><b>为什么单独开一个动词</b>：决策链拼的判定情境文本必须含这一句（「内心念头：…」
     * 是快判能否读懂角色动机的关键）。让调用方拿整份空间文档就是让 growth 的内部结构过界，
     * 而只给这一句是调用方真正需要的东西。</p>
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 角色引用（{@code npc:{id}}）
     *
     * @return 主导念头（无空间/无念头返回空串，永不 {@code null}）
     */
    String innerThoughtOf(long projectId, String npcRef);

    /**
     * 完整空间候选挑选（决策链专用：情境文本与额外候选都由调用方提供）。
     *
     * <p><b>与 {@link #decideCrowdSpace} 的分工</b>：那个是「什么都不知道，全交给你」的人群调度
     * 路径；这个是「情境已拼好、额外候选已查好，只差候选池与判定」的决策链路径。两条路径
     * 共用同一份候选组装/前置条件/判定实现——这正是本条契约存在的理由：以前是两份。</p>
     *
     * @param query 挑选请求（含情境文本与额外候选）
     *
     * @return 挑选结果（永不 {@code null}；未采纳时 {@code chosen=null}）
     */
    SpacePickView pickSpace(SpacePickQuery query);
}

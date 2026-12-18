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

import com.holzyn.actor.shared.dto.agent.ActionPlanView;

import java.time.LocalDateTime;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 行动计划写入契约（P05）。
 *
 * <p><b>写面分成两组，语义不能混</b>：</p>
 * <ol>
 *   <li><b>生命周期动词</b>（{@code markExecuting}/{@code markDone}/{@code markCancelled}/
 *       {@code attachEvent}/{@code transitionTo}）：归计划表的属主（npc 的执行服务）解释，
 *       世界侧只在「裁决结论要求取消/挂事件」时调用；</li>
 *   <li><b>结论三列</b>（{@link #recordVerdict}）：{@code verdict}/{@code reason_code}/
 *       {@code effects_json} 是<b>世界侧裁决的产物</b>，由世界侧产出文本、本端口落库。</li>
 * </ol>
 *
 * <p><b>P4 收窄：删掉 {@code recordEffects}</b>。效果结果与结论是<b>同一次判断</b>的两面，
 * 分两个动词写会让「判了但效果还没落」的中间态短暂可见（而且第二个动词会覆盖第一个写的
 * {@code effects_json}，顺序写反就丢结果）。现在 {@code recordVerdict} 一次写三列，
 * 世界侧一次事务只调它一次——「谁写结论」在编译期就只有一个答案。</p>
 */
@FrozenApi(since = "1.2.0", owner = "npc", status = FrozenApi.Status.DRAFT,
        note = "第 141 次；第 150 次补 createPlan 与五个生命周期动词（agent 侧行动执行收口）；"
                + "第 177 次（P4）删 recordEffects——effects_json 随 recordVerdict 一次写")
public interface ActionPlanCommandPort {

    /**
     * 建一条计划行（状态 {@code planned}），返回主键。
     *
     * <p><b>为什么参数是一串具名位置参数而不是「整行草稿」</b>：调用方是行动的<b>发起方</b>
     * （对话触发、事件触发、等待重排、效果延迟），它只知道「谁、因为什么、做什么、什么时候」；
     * {@code executedAt}/{@code verdict}/{@code effectsJson} 这些是执行期的产物，不该出现在建行入参里。
     * 把整行开出来等于让发起方能预置结论。</p>
     *
     * @param characterId 角色 ID（必填）
     *
     * @param conversationId 触发会话 ID（可空）
     *
     * @param actionJson 决策 JSON 原文
     *
     * @param triggerType 触发源（{@code manual}/{@code after_dialog}/{@code scheduled}/{@code event}…）
     *
     * @param plannedTime 真实时间口径的排程时刻（可空=立即）
     *
     * @param plannedGameSecond 游戏时刻口径的排程时刻（可空；非空时真实时间定时器会跳过该行）
     *
     * @return 新计划的行投影（含 ID；发起方立刻要用它执行/排期，所以直接回投影而非裸 ID）
     */
    ActionPlanView createPlan(long characterId, Long conversationId, String actionJson, String triggerType,
                              LocalDateTime plannedTime, Long plannedGameSecond);

    /**
     * 计划进入执行（{@code → executing}，同时写 {@code executed_at}）。
     *
     * @param planId 计划 ID
     */
    void markExecuting(long planId);

    /**
     * 计划完成（{@code → done}）。
     *
     * @param planId 计划 ID
     */
    void markDone(long planId);

    /**
     * 计划取消（{@code → cancelled}，同时写 {@code executed_at} 与原因码）。
     *
     * <p>原因是执行失败/放弃的唯一留痕：只改状态不留原因，事后无法区分
     * 「角色不想做了」与「解析出错/路由不通」。</p>
     *
     * @param planId 计划 ID
     *
     * @param reasonCode 原因码（可空；超过 40 字符由提供方截断）
     */
    void markCancelled(long planId, String reasonCode);

    /**
     * 挂接行动结果事件 ID（发布事件后回填，供后续按 {@code plan:<id>} 反查）。
     *
     * @param planId 计划 ID
     *
     * @param eventId 事件 ID（可空=清空）
     */
    void attachEvent(long planId, Long eventId);

    /**
     * 回写裁决结论三列（{@code verdict}/{@code reasonCode}/{@code effects_json}）。
     *
     * <p>三列一次写完：裁决层产出的是一份完整判断，拆成三个动词会让「判了但没落效果」
     * 这种中间态短暂可见。</p>
     *
     * @param planId 计划 ID
     *
     * @param verdict 结论（{@code success}/{@code partial}/{@code fail}）
     *
     * @param reasonCode 原因码（可空）
     *
     * @param effectsJson 效果结果 JSON（可空=按空数组落库）
     */
    void recordVerdict(long planId, String verdict, String reasonCode, String effectsJson);

    /**
     * 状态单列流转（占用类计划 {@code active}/{@code released}、管理端手动改状态）。
     *
     * <p><b>为什么不叫 {@code setStatus}</b>：这个名字明确它只动状态一列，
     * 不会顺带改 {@code executed_at}/结论——调用方不会误以为自己在「更新计划」。</p>
     *
     * @param planId 计划 ID
     *
     * @param status 目标状态
     */
    void transitionTo(long planId, String status);
}

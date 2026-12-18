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

package com.holzyn.actor.shared.dto.decision;
import com.holzyn.actor.shared.dto.world.ClockView;

/**
 * 决策账本一行的只读投影（P142）。
 *
 * <p><b>为什么需要它</b>：时间轴审计（{@code TemporalAuditService}）要把某一批游戏日内的
 * 「角色做了什么」整段拉出来做因果链、分布、衰减三类度量——它读的是决策账本的
 * <b>行为证据</b>（谁、在第几游戏秒、说了什么动作、解析出的目标是什么），不是决策过程。</p>
 *
 * <p><b>为什么不是实体</b>：账本实体带 {@code projectId}/{@code triggerType}/{@code decisionSource}
 * 等编排列与 JPA 生命周期，交给消费方等于让它有机会 {@code save}——审计是只读的，
 * 投影里任何可变面都是多余的。这里只留六个审计真的读的字段。</p>
 *
 * @param id            账本行 ID（升序时间线的稳定序）
 *
 * @param characterRef  角色引用（{@code npc:{id}}；普通居民可能为空）
 *
 * @param characterId   角色 ID（普通居民为空）
 *
 * @param actionText    动作文本（审计的「真值」——以账本里写下的为准，不是 {@code resolvedJson}）
 *
 * @param gameSecond    游戏秒（可空：早期账本行没有位置）
 *
 * @param gameDay       游戏日（可空；审计按日窗口聚合）
 *
 * @param resolvedJson  解析结果 JSON（可空；目标引用可能过期，见审计注释）
 */
public record DecisionLogView(Long id, String characterRef, Long characterId,
                              String actionText, Long gameSecond, Long gameDay,
                              String resolvedJson) {

    // ==================== 过渡期 bean 别名（收口时删） ====================

    /*
     * 为什么 record 上还留一组 getXxx()：时间性审计（1,600 行）原先把账本实体当值对象用，
     * 十几处调用点写的是 getActionText()/getGameSecond()/getGameDay()/getResolvedJson()/getCharacterRef()。
     * 把归属收口（ops 不再 import agent 实体）与「逐个重写访问器」捆在一次提交里，
     * 等于让一次纯搬移夹带十几处机械改动的风险面。
     * 这与 ClockView 的处置完全一致（那个 record 同时有 lastGameSecond() 与 getLastGameSecond()）：
 * 别名只做转发，不引入任何状态， 把审计改成 record 访问器后即可删除。
     */

    /** 账本行 ID（{@link #id()} 的 bean 别名）。 */
    public Long getId() {
        return id;
    }

    /** 角色引用（{@link #characterRef()} 的 bean 别名）。 */
    public String getCharacterRef() {
        return characterRef;
    }

    /** 动作文本（{@link #actionText()} 的 bean 别名）。 */
    public String getActionText() {
        return actionText;
    }

    /** 游戏秒（{@link #gameSecond()} 的 bean 别名）。 */
    public Long getGameSecond() {
        return gameSecond;
    }

    /** 游戏日（{@link #gameDay()} 的 bean 别名）。 */
    public Long getGameDay() {
        return gameDay;
    }

    /** 解析结果 JSON（{@link #resolvedJson()} 的 bean 别名）。 */
    public String getResolvedJson() {
        return resolvedJson;
    }
}

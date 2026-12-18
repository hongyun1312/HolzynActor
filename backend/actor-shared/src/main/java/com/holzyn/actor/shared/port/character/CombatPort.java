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

import com.holzyn.actor.shared.dto.character.CombatStrikeResult;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 战斗结算契约（P07）。
 *
 * <p><b>为什么归 npc 而不是 item</b>：{@code domain.combat} 与 {@code domain.npc} 同属 npc 构件
 * （见 {@code module-dependencies.yaml}），战斗读的是角色身体状态与装备，本质是「人」的能力，
 * 不是「物」的。世界侧的效果结算只调这一个入口，装备/耐久细节留在战斗域。</p>
 *
 * <p><b>为什么 {@code enabled()} 在契约里</b>：战斗域可以整体关闭（{@code wear.enabled=false}），
 * 关着时世界侧的 {@code combat.strike} 必须走「降级跳过」而不是「打了一拳什么也没发生」。
 * 让调用方能先问一句，比让它猜「返回 reason=DISABLED 算不算成功」清楚。</p>
 *
 * <p><b>为什么参数是扁平的 7 个而不是一个请求对象</b>：请求对象会带来第二个契约类型
 * （{@code CombatStrikeCommand}），而它只是把 7 个字段从调用方搬到提供方，中间没有任何判定。
 * 扁平参数让「谁传了什么」在这一行就能读完。</p>
 */
@FrozenApi(since = "1.2.0", owner = "npc", status = FrozenApi.Status.DRAFT,
        note = "第 141 次；世界效果结算 combat.strike 的唯一入口")
public interface CombatPort {

    /**
     * 战斗域是否生效（{@code wear.enabled} 且装备/物品依赖齐备）。
     *
     * @return true=可以结算
     */
    boolean enabled();

    /**
     * 结算一次攻击。
     *
     * <p>入参缺失（项目/攻击者/目标为空）不抛异常，返回 {@code reason=BAD_REQUEST}
     * 的结果——理由是这一击来自 AI 决策，脏数据是常态，不应升级成异常。</p>
     *
     * @param projectId 项目 ID（可空）
     *
     * @param attackerRef 攻击者引用（{@code npc:{id}}）
     *
     * @param targetRef 目标引用（{@code npc:{id}}）
     *
     * @param weaponItemKey 指定武器键（{@code null}=用手上/身上最好的那把）
     *
     * @param gameSecond 游戏秒
     *
     * @param eventId 来源事件 ID（可空）
     *
     * @param idempotencyKey 幂等键（重放不重复扣血、不重复磨损）
     *
     * @return 结算结果（{@code reason} 非空=没打出去）
     */
    CombatStrikeResult strike(Long projectId, String attackerRef, String targetRef,
                              String weaponItemKey, long gameSecond, Long eventId,
                              String idempotencyKey);
}

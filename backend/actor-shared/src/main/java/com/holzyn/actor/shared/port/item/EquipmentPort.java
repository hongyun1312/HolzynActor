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

package com.holzyn.actor.shared.port.item;

import com.holzyn.actor.shared.dto.item.EquipmentView;

import java.util.List;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 装备契约（P37）。
 *
 * <p><b>为什么读写同端口</b>：读（{@code equipmentOf}）和写（{@code equip}/{@code unequip}）
 * 落在同一张 {@code actor_item_equipment}，且「谁可以改这行」只有一个答案（物品域）。
 * 拆两个端口只会让 world 多注入一个 bean。</p>
 *
 * <p><b>为什么 {@code equip} 不返回装备视图</b>：调用方（{@code item.equip} 效果结算）
 * 只关心「这次穿上了没有」，异常即失败。返回视图会诱使调用方再拿它做判断，
 * 而那时的数据已经不在同一个事务里了。</p>
 */
@FrozenApi(since = "1.2.0", owner = "item", status = FrozenApi.Status.DRAFT,
        note = "第 141 次；world 侧 I4 装备上下文与 item.equip 结算的唯一入口")
public interface EquipmentPort {

    /**
     * 装备域是否启用。
     *
     * @return true=可读装备/可穿脱
     */
    boolean enabled();

    /**
     * 某持有者当前身上穿着的装备。
     *
     * @param projectId 项目 ID
     *
     * @param holderRef 持有者引用（{@code npc:{id}}）
     *
     * @return 装备列表（按槽位；无装备返回空列表）
     */
    List<EquipmentView> equipmentOf(Long projectId, String holderRef);

    /**
     * 穿上一件。
     *
     * @param projectId 项目 ID
     *
     * @param holderRef 持有者引用
     *
     * @param slot 槽位（{@code hand} / {@code body}）
     *
     * @param itemKey 物品键
     *
     * @param gameSecond 游戏秒
     */
    void equip(Long projectId, String holderRef, String slot, String itemKey, long gameSecond);

    /**
     * 脱下某个槽位。
     *
     * @param projectId 项目 ID
     *
     * @param holderRef 持有者引用
     *
     * @param slot 槽位
     *
     * @param gameSecond 游戏秒
     */
    void unequip(Long projectId, String holderRef, String slot, long gameSecond);

    /**
     * 手上那件装备（战斗结算的「顺手抽刀」）。
     *
     * <p><b>为什么单开而不是让调用方从 {@link #equipmentOf} 里筛</b>：槽位常量
     * （{@code HAND}）与「手上可能是空」的判定属于装备域；调用方自筛就要 import 槽位枚举，
     * 而那个枚举住在 {@code equip} 包。</p>
     *
     * @param projectId 项目 ID
     *
     * @param holderRef 持有者引用
     *
     * @return 手上的装备；空手返回 {@code Optional.empty()}
     */
    java.util.Optional<EquipmentView> handOf(Long projectId, String holderRef);
}

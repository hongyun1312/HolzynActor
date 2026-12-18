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

import com.holzyn.actor.shared.dto.item.ItemDefView;
import com.holzyn.actor.shared.dto.item.ItemTransferCommand;
import com.holzyn.actor.shared.dto.item.ItemView;

import java.util.List;
import java.util.Optional;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 物品查询与转移契约（设计文档 §5.1 P18； 落地）。
 *
 * <p><b>为什么现在才落地</b>：P18 在 的规划表里就写了，但当时没有调用方——
 * 世界侧的背包/柜台读取已经走了 {@link InventoryPort}，硬造一个空端口违反 S4
 * 「先有真实调用方再抽契约」。 把 item 域整域推进构件后，agent 的主动性扫描
 * 需要一个「看某人背包」的稳定读口，P18 才成立。</p>
 *
 * <p><b>与 {@link InventoryPort} 的分工</b>：{@code InventoryPort} 是<b>世界效果结算</b>的
 * 执行面（转移/消耗/产出/磨损，调用方是裁决与效果链）；本端口是<b>决策层</b>的读面
 * 加一个语义相同的转移命令（调用方是 agent 的候选扫描与赠予）。两者的写入最终都落到
 * {@code InventoryService} 这一个写入口，不存在第二套记账。</p>
 *
 * <p><b>为什么 transfer 收一个命令对象</b>：背包转移有 9 个参数，平铺进契约会让
 * 每个新调用方都抄一遍参数顺序；命令对象是 record（不可变、可整体打日志），
 * 也让 {@code InventoryPort} 的长签名不必再复制一份到新契约。</p>
 */
@FrozenApi(since = "1.2.0", owner = "item", status = FrozenApi.Status.DRAFT,
        note = "P18；B10 落地（agent 主动性扫描为首个真实消费方）")
public interface ItemQueryPort {

    /**
     * 某持有者的全部物品（一个状态层一条；品质/耐久不同即不同行）。
     *
     * @param projectId 项目 ID
     * @param holderRef 持有者引用（{@code npc:12} / {@code player:1} / {@code place:3}）
     *
     * @return 物品视图列表（无物品时为空列表，永不 {@code null}）
     */
    List<ItemView> stacksOf(long projectId, String holderRef);

    /**
     * 查物品定义（先本项目、再全局）。
     *
     * @param projectId 项目 ID
     * @param itemKey   物品键
     *
     * @return 定义；未登记返回 empty
     */
    Optional<ItemDefView> defOf(long projectId, String itemKey);

    /**
     * 转移物品（幂等；来源不足整批拒绝，永不写负库存）。
     *
     * @param command 转移命令
     */
    void transfer(ItemTransferCommand command);
}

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

package com.holzyn.actor.domain.item.plugin;

import com.holzyn.actor.domain.item.entity.ActorItemDef;
import com.holzyn.actor.domain.item.service.InventoryService;
import com.holzyn.actor.shared.dto.item.ItemDefView;
import com.holzyn.actor.shared.dto.item.ItemTransferCommand;
import com.holzyn.actor.shared.dto.item.ItemView;
import com.holzyn.actor.shared.port.item.ItemQueryPort;
import org.springframework.beans.factory.ObjectProvider;

import java.util.List;
import java.util.Optional;

/**
 * 物品查询与转移的过渡实现（随 item 构件收口）。
 *
 * <p><b>为什么走 {@link ObjectProvider}</b>：{@code InventoryService} 只在
 * {@code holzyn.actor.item.enabled=true} 时装配；端口在关闭时给空结果、拒绝转移，
 * 不允许把「物品域关着」翻译成启动失败。</p>
 *
 * <p><b>为什么 transfer 直接委派</b>：写入必须只有一个实现（{@code InventoryService}），
 * 适配器不重写校验/幂等/记账——那正是「两个写入口」的开始。</p>
 */
public class ItemQueryPortAdapter implements ItemQueryPort {

    private final ObjectProvider<InventoryService> inventoryProvider;

    /**
     * 构造。
     *
     * @param inventoryProvider 库存服务（可能不存在）
     */
    public ItemQueryPortAdapter(ObjectProvider<InventoryService> inventoryProvider) {
        this.inventoryProvider = inventoryProvider;
    }

    @Override
    public List<ItemView> stacksOf(long projectId, String holderRef) {
        InventoryService inventory = inventoryProvider.getIfAvailable();
        if (inventory == null) {
            return List.of();
        }
        return inventory.list(projectId, holderRef);
    }

    @Override
    public Optional<ItemDefView> defOf(long projectId, String itemKey) {
        InventoryService inventory = inventoryProvider.getIfAvailable();
        if (inventory == null) {
            return Optional.empty();
        }
        return inventory.findDef(projectId, itemKey).map(ItemQueryPortAdapter::viewOf);
    }

    @Override
    public void transfer(ItemTransferCommand command) {
        InventoryService inventory = inventoryProvider.getIfAvailable();
        if (inventory == null) {
            throw new IllegalStateException("物品域未启用（holzyn.actor.item.enabled=false），不能转移物品");
        }
        inventory.transfer(command.projectId(), command.itemKey(), command.qty(),
                command.fromRef(), command.toRef(), command.reason(), command.eventId(),
                command.gameSecond(), command.idempotencyKey());
    }

    private static ItemDefView viewOf(ActorItemDef def) {
        return new ItemDefView(def.getItemKey(), def.getName(), def.getCategory(),
                def.getStackMax() == null ? 0 : def.getStackMax(),
                def.getBasePrice() == null ? 0 : def.getBasePrice(),
                def.getDecayHours(), def.getEquipSlot());
    }
}

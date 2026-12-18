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

import com.holzyn.actor.domain.equip.service.EquipmentService;
import com.holzyn.actor.shared.dto.item.EquipmentView;
import com.holzyn.actor.shared.port.item.EquipmentPort;
import org.springframework.beans.factory.ObjectProvider;

import java.util.List;
import java.util.Optional;

/**
 * {@link EquipmentPort} 的过渡实现。
 *
 * <p>服务可能不存在（损耗域整体未装配）时按「未启用 + 空装备」降级：调用方据此走旧口径，
 * 而不是拿到 {@code null} 去 NPE。</p>
 */
public class EquipmentPortAdapter implements EquipmentPort {

    private final ObjectProvider<EquipmentService> equipmentServiceProvider;

    public EquipmentPortAdapter(ObjectProvider<EquipmentService> equipmentServiceProvider) {
        this.equipmentServiceProvider = equipmentServiceProvider;
    }

    private EquipmentService service() {
        return equipmentServiceProvider.getIfAvailable();
    }

    @Override
    public boolean enabled() {
        EquipmentService service = service();
        return service != null && service.enabled();
    }

    @Override
    public List<EquipmentView> equipmentOf(Long projectId, String holderRef) {
        EquipmentService service = service();
        return service == null ? List.of() : service.equipmentOf(projectId, holderRef);
    }

    @Override
    public void equip(Long projectId, String holderRef, String slot, String itemKey, long gameSecond) {
        EquipmentService service = service();
        if (service == null) {
            throw new IllegalStateException("损耗域未装配，item.equip 不能落地");
        }
        service.equip(projectId, holderRef, slot, itemKey, gameSecond);
    }

    @Override
    public void unequip(Long projectId, String holderRef, String slot, long gameSecond) {
        EquipmentService service = service();
        if (service == null) {
            throw new IllegalStateException("损耗域未装配，item.equip 不能落地");
        }
        service.unequip(projectId, holderRef, slot, gameSecond);
    }

    @Override
    public Optional<EquipmentView> handOf(Long projectId, String holderRef) {
        EquipmentService service = service();
        if (service == null) {
            return Optional.empty();
        }
        Optional<EquipmentView> hand = service.handOf(projectId, holderRef);
        return hand == null ? Optional.empty() : hand;
    }
}

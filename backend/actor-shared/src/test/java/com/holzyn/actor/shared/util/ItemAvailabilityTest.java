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

package com.holzyn.actor.shared.util;

import com.holzyn.actor.shared.dto.item.DurabilityChange;
import com.holzyn.actor.shared.dto.item.ItemView;
import com.holzyn.actor.shared.dto.item.WearPolicyView;
import com.holzyn.actor.shared.port.item.InventoryPort;
import com.holzyn.actor.shared.port.item.ItemPolicyPort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

// Pins the one place that decides whether the item domain may be touched: presence and switch are one fact.
class ItemAvailabilityTest {

    @Test
    @DisplayName("端口与开关都没有：不可用")
    void nothingAssembledIsUnavailable() {
        assertFalse(ItemAvailability.inventoryAvailable(null, null));
    }

    @Test
    @DisplayName("端口在、没有开关读取方（单测/瘦装配）：按装配与否判定")
    void portWithoutPolicyFallsBackToPresence() {
        assertTrue(ItemAvailability.inventoryAvailable(new StubInventory(), null));
    }

    @Test
    @DisplayName("端口在、开关关：不可用")
    void disabledSwitchWins() {
        assertFalse(ItemAvailability.inventoryAvailable(new StubInventory(), new StubPolicy(false, false)));
    }

    @Test
    @DisplayName("端口在、开关开：可用")
    void enabledSwitchIsAvailable() {
        assertTrue(ItemAvailability.inventoryAvailable(new StubInventory(), new StubPolicy(true, false)));
    }

    @Test
    @DisplayName("开关开但端口缺席：仍不可用（两者是同一事实的两半）")
    void enabledSwitchWithoutPortIsUnavailable() {
        assertFalse(ItemAvailability.inventoryAvailable(null, new StubPolicy(true, true)));
    }

    @Test
    @DisplayName("损耗域：要开关读取方、物品域与损耗域同时开")
    void wearNeedsBothSwitchesAndAPolicyReader() {
        StubInventory inventory = new StubInventory();
        assertFalse(ItemAvailability.wearAvailable(inventory, null), "没有开关读取方时不能假定损耗域开着");
        assertFalse(ItemAvailability.wearAvailable(inventory, new StubPolicy(true, false)));
        assertFalse(ItemAvailability.wearAvailable(inventory, new StubPolicy(false, true)));
        assertTrue(ItemAvailability.wearAvailable(inventory, new StubPolicy(true, true)));
    }

    // The item port returns nothing here: these cases are about the availability decision, not about items.
    private static final class StubInventory implements InventoryPort {

        @Override
        public void transfer(Long projectId, String itemKey, int qty, String fromRef, String toRef,
                             String reason, Long eventId, long gameSecond, String idempotencyKey) {
        }

        @Override
        public int quantityOf(Long projectId, String holderRef, String itemKey) {
            return 0;
        }

        @Override
        public boolean has(Long projectId, String holderRef, String itemKey, int qty) {
            return false;
        }

        @Override
        public List<ItemView> list(Long projectId, String holderRef) {
            return List.of();
        }

        @Override
        public void consume(Long projectId, String itemKey, int qty, String holderRef, String reason,
                            Long eventId, long gameSecond, String idempotencyKey) {
        }

        @Override
        public void produce(Long projectId, String itemKey, int qty, String holderRef, String reason,
                            Long eventId, long gameSecond, String idempotencyKey) {
        }

        @Override
        public DurabilityChange wear(Long projectId, String holderRef, String itemKey, int points,
                                     Long eventId, long gameSecond, String idempotencyKey) {
            return null;
        }

        @Override
        public DurabilityChange restore(Long projectId, String holderRef, String itemKey, int points,
                                        Long eventId, long gameSecond, String idempotencyKey) {
            return null;
        }

        @Override
        public Optional<ItemView> bestLayerOf(Long projectId, String holderRef, String itemKey) {
            return Optional.empty();
        }
    }

    private static final class StubPolicy implements ItemPolicyPort {

        private final boolean itemEnabled;

        private final boolean wearEnabled;

        private StubPolicy(boolean itemEnabled, boolean wearEnabled) {
            this.itemEnabled = itemEnabled;
            this.wearEnabled = wearEnabled;
        }

        @Override
        public boolean itemEnabled() {
            return itemEnabled;
        }

        @Override
        public boolean wearEnabled() {
            return wearEnabled;
        }

        @Override
        public int bluntThreshold() {
            return 25;
        }

        @Override
        public int repairPoints() {
            return 25;
        }

        @Override
        public WearPolicyView wearPolicy() {
            return WearPolicyView.disabled();
        }
    }
}

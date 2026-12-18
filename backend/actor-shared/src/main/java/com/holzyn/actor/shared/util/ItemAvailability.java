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

import com.holzyn.actor.shared.port.item.InventoryPort;
import com.holzyn.actor.shared.port.item.ItemPolicyPort;

// Single place that answers "may this caller touch the item domain".
//
// The item domain is switch-gated: when `holzyn.actor.item.enabled=false` no InventoryPort bean exists.
// Consumers used to answer that question twice - `inventoryPort == null` for "no bean" plus
// `itemPolicyPort.itemEnabled()` for "switch off" - which are the same fact once the switch is off. Two
// spellings of one fact drift: a site that checks only the first turns a disabled domain into a crash,
// a site that checks only the second still dereferences a missing bean.
//
// Callers ask availability here and nowhere else. Keeping the null knowledge in this class is what lets
// business code stop branching on `null` without pretending an absent domain is an empty one: the
// skipped/applied distinction stays with the caller, which is the only place that can express it.
public final class ItemAvailability {

    private ItemAvailability() {
    }

    // Presence only, for callers that own no policy reader (they must not guess the switch state).
    public static boolean inventoryPresent(InventoryPort inventory) {
        return inventory != null;
    }

    // Item domain usable: the port is assembled and, when the policy port is present, the switch is on.
    // A null policy means "no policy reader in this process" (unit tests, slim slices): presence decides.
    public static boolean inventoryAvailable(InventoryPort inventory, ItemPolicyPort policy) {
        return inventory != null && (policy == null || policy.itemEnabled());
    }

    // Wear/durability usable: needs the switch reader plus both domains on, because durability is stored
    // on inventory rows and has no meaning without them.
    public static boolean wearAvailable(InventoryPort inventory, ItemPolicyPort policy) {
        return inventoryAvailable(inventory, policy) && policy != null && policy.wearEnabled();
    }
}

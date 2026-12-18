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

package com.holzyn.actor.domain.memory.service;

import com.holzyn.actor.shared.port.decision.DecisionActivationPort;
import com.holzyn.actor.shared.port.project.ProjectPort;
import com.holzyn.actor.shared.port.project.WorldGatePort;
import org.mockito.Mockito;

import java.util.List;
import java.util.function.Supplier;

/**
 * Port stubs for the memory unit tests that build their service by hand.
 *
 * Every maintenance entry point reads its ports without null checks, because the container always
 * injects them. These factories name the two states those entries distinguish instead of leaving a
 * field empty: a mounted world, where the maintenance body runs, and an unmounted one, where it does
 * not. A test that only cares about the body's effect uses {@link #worldMounted()} and never has to
 * reason about the gate.
 */
final class MemoryTestPorts {

    private MemoryTestPorts() {
    }

    /** Gate of a mounted world: the maintenance body runs and the gate reports that it did. */
    static WorldGatePort worldMounted() {
        WorldGatePort gate = Mockito.mock(WorldGatePort.class);
        Mockito.when(gate.tryMaintenance(Mockito.anyString(), Mockito.any(Runnable.class)))
                .thenAnswer(invocation -> {
                    ((Runnable) invocation.getArgument(1)).run();
                    return true;
                });
        Mockito.when(gate.tryMaintenanceWithResult(Mockito.anyString(), Mockito.any()))
                .thenAnswer(invocation -> ((Supplier<?>) invocation.getArgument(1)).get());
        return gate;
    }

    /** Gate of an unmounted world: the maintenance body never runs and the gate reports the skip. */
    static WorldGatePort worldAbsent() {
        return Mockito.mock(WorldGatePort.class);
    }

    /** Runtime activation gate, answering the same way for every project. */
    static DecisionActivationPort activation(boolean active) {
        DecisionActivationPort gate = Mockito.mock(DecisionActivationPort.class);
        Mockito.when(gate.isActive(Mockito.any())).thenReturn(active);
        return gate;
    }

    /** Project list of a reachable world; access is granted so guarded entries do not fail. */
    static ProjectPort projects(Long... ids) {
        ProjectPort port = Mockito.mock(ProjectPort.class);
        Mockito.when(port.allProjectIds()).thenReturn(List.of(ids));
        Mockito.when(port.existsForUser(Mockito.anyLong(), Mockito.anyLong())).thenReturn(true);
        return port;
    }
}

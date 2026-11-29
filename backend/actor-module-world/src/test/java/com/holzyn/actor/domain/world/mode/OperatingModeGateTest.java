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

package com.holzyn.actor.domain.world.mode;

import com.holzyn.actor.shared.util.OperatingMode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

/**
 * 世界推进闸门的判定口径。
 *
 * <p>闸门只有一条规则，但它必须只存在于一个地方：世界模式下放行，其余模式一律拦截。
 * 这条断言存在的意义是钉住「拦截时返回的是哪个模式」——调用方要据此写清「是谁停的」。</p>
 */
class OperatingModeGateTest {

    private final OperatingModeService service = Mockito.mock(OperatingModeService.class);

    private final OperatingModeGate gate = new OperatingModeGate(service);

    @Test
    @DisplayName("世界模式放行")
    void worldModeAllows() {
        when(service.modeOf(1L)).thenReturn(OperatingMode.WORLD);
        assertTrue(gate.allowsWorldAdvance(1L));
        assertEquals(Optional.empty(), gate.blockingModeOf(1L));
    }

    @Test
    @DisplayName("聊天/陪伴模式拦截，并把模式作为原因返回")
    void otherModesBlock() {
        when(service.modeOf(2L)).thenReturn(OperatingMode.CHAT);
        when(service.modeOf(3L)).thenReturn(OperatingMode.COMPANION);
        assertFalse(gate.allowsWorldAdvance(2L));
        assertEquals(Optional.of(OperatingMode.CHAT), gate.blockingModeOf(2L));
        assertEquals(Optional.of(OperatingMode.COMPANION), gate.blockingModeOf(3L));
    }
}

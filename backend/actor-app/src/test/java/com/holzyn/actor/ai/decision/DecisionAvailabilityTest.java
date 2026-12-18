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

package com.holzyn.actor.ai.decision;

import com.holzyn.actor.shared.dto.ai.AiProviderConfig;
import com.holzyn.actor.shared.port.platform.AiProviderPort;
import com.holzyn.actor.shared.port.IdentityPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 判定层自动开启判据（{@link DecisionAvailability}）。
 *
 * <p>本轮修的病：设置页把 {@code local-eval} 配成决策模型后，判定层仍因
 * {@code holzyn.actor.ai.decision.enabled=false} 整层关闭——「配上」不等于「启用」。
 * 现在的口径是：手工开关 <b>或</b> 模型配置里有决策模型，二者其一即可用。</p>
 *
 * <p>所属模块：test/ai/decision</p>
 */
class DecisionAvailabilityTest {

    /** 供应商配置端口（模型配置读口） */
    private AiProviderPort providerPort;

    /** 当前用户端口 */
    private IdentityPort identityPort;

    /** 判定层配置（手工开关） */
    private DecisionProperties properties;

    /** 被测对象 */
    private DecisionAvailability availability;

    @BeforeEach
    void setUp() {
        providerPort = mock(AiProviderPort.class);
        identityPort = mock(IdentityPort.class);
        when(identityPort.currentUserId()).thenReturn(1L);
        properties = new DecisionProperties();
        availability = new DecisionAvailability(properties, provider(providerPort), provider(identityPort));
    }

    /** 把 mock 包成 ObjectProvider（getIfAvailable 直接返回 mock）。 */
    @SuppressWarnings("unchecked")
    private static <T> ObjectProvider<T> provider(T bean) {
        ObjectProvider<T> p = mock(ObjectProvider.class);
        when(p.getIfAvailable()).thenReturn(bean);
        return p;
    }

    @Test
    @DisplayName("手工开关打开：不查模型配置也直接可用")
    void explicitSwitchWins() {
        properties.setEnabled(true);

        assertTrue(availability.enabled());
        verify(providerPort, never()).decisionEndpointProvider(anyLong(), any());
    }

    @Test
    @DisplayName("手工开关关闭 + 模型配置里有决策模型 → 自动可用，并交出该端点")
    void autoEnabledByModelConfig() {
        properties.setEnabled(false);
        AiProviderConfig config = new AiProviderConfig(9L, "https://gw.example/v1", "k", "local-eval", false);
        when(providerPort.decisionEndpointProvider(1L, null)).thenReturn(config);

        assertTrue(availability.enabled());
        assertEquals("local-eval", availability.configuredModel().model());
        assertEquals("https://gw.example/v1", availability.configuredModel().baseUrl());
    }

    @Test
    @DisplayName("手工开关关闭 + 模型配置查不到决策模型 → 保持关闭（fail-closed）")
    void staysDisabledWithoutModel() {
        properties.setEnabled(false);
        when(providerPort.decisionEndpointProvider(anyLong(), any()))
                .thenThrow(new com.holzyn.actor.shared.error.AiCallException("未配置决策模型"));

        assertFalse(availability.enabled());
        assertNull(availability.configuredModel());
    }

    @Test
    @DisplayName("配置缺 baseUrl 或 Key：视为没有决策模型（半配状态不能让判定层空跑）")
    void incompleteConfigTreatedAsMissing() {
        properties.setEnabled(false);
        when(providerPort.decisionEndpointProvider(1L, null))
                .thenReturn(new AiProviderConfig(9L, "", "k", "local-eval", false));

        assertFalse(availability.enabled());
        assertNull(availability.configuredModel());
    }

    @Test
    @DisplayName("5 秒缓存：连续判定不反复查库（设置页改完 5 秒内生效）")
    void cachesLookup() {
        properties.setEnabled(false);
        when(providerPort.decisionEndpointProvider(1L, null))
                .thenReturn(new AiProviderConfig(9L, "https://gw.example/v1", "k", "local-eval", false));

        availability.enabled();
        availability.enabled();
        availability.configuredModel();

        verify(providerPort, times(1)).decisionEndpointProvider(1L, null);
        availability.invalidate();
        availability.configuredModel();
        verify(providerPort, times(2)).decisionEndpointProvider(1L, null);
    }
}

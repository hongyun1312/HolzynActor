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

package com.holzyn.actor.domain.agent.plugin;

import com.holzyn.actor.domain.agent.runtime.service.DecisionLedgerService;
import com.holzyn.actor.shared.dto.character.CharacterProfileView;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * Unit tests for DecisionLedgerPortAdapter (P153).
 *
 * Both methods are on the write side, so only two things are verified here: arguments are forwarded unchanged, and an
 * absent service is a no-op. Transactions and failure isolation belong to the tests of DecisionLedgerService itself,
 * and the adapter does not duplicate them.
 */
class DecisionLedgerPortAdapterTest {

    @Test
    @DisplayName("台账存在：tick 统计与缺失留痕原样转发")
    void delegatesToLedgerService() {
        DecisionLedgerService service = mock(DecisionLedgerService.class);
        DecisionLedgerPortAdapter adapter = new DecisionLedgerPortAdapter(
                com.holzyn.actor.testsupport.ViewFixtures.provider(service));
        CharacterProfileView character = mock(CharacterProfileView.class);

        adapter.persistTickStat(1L, 0L, 3600L, 5, 2);
        adapter.recordMissing(1L, character, 3600L, "AI 不可用");

        verify(service).persistTickStat(1L, 0L, 3600L, 5, 2);
        verify(service).recordMissing(1L, character, 3600L, "AI 不可用");
    }

    @Test
    @DisplayName("台账缺失：两个方法都 no-op（世界推进不停）")
    void noOpsWhenLedgerMissing() {
        DecisionLedgerPortAdapter adapter = new DecisionLedgerPortAdapter(
                com.holzyn.actor.testsupport.ViewFixtures.provider(null));

        adapter.persistTickStat(1L, 0L, 3600L, 5, 0);
        adapter.recordMissing(1L, null, 0L, "x");
        // There is no collaborator to interact with, so reaching this point proves that nothing was thrown.
    }
}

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

package com.holzyn.actor.domain.growth.romance;

import com.holzyn.actor.domain.growth.config.GrowthProperties;
import com.holzyn.actor.domain.growth.genetic.OffspringGenerator;
import com.holzyn.actor.shared.dto.character.CharacterProfileView;
import com.holzyn.actor.shared.dto.character.NpcDiagnosticView;
import com.holzyn.actor.shared.dto.character.NpcStateDiagnosticView;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.port.character.NpcDiagnosticsPort;
import com.holzyn.actor.shared.port.character.NpcStatePort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests of the gender precondition in PregnancyService.
 *
 * They guard the fact that only a woman can conceive, which the caller must not have to ensure. Matching, lineage
 * planning and profile completion can all write a spouse row of the same sex or get the gender wrong, and once such a
 * row is persisted it produces hard, player-visible confusion such as a male character carrying a child, which was
 * observed in both modes on the characters Zhao Laoliu and Zhao Changshun.
 */
class PregnancyServiceGenderTest {

    private static final Long PROJECT = 1L;
    private static final String MOTHER_REF = "npc:2";
    private static final String FATHER_REF = "npc:3";
    private static final Long NOW = 10_000L;

    private NpcDiagnosticsPort npcDiagnosticsPort;
    private NpcStatePort npcStatePort;
    private CharacterQueryPort characterQueryPort;
    private OffspringGenerator offspringGenerator;
    private PregnancyService service;

    @BeforeEach
    void setUp() {
        npcDiagnosticsPort = mock(NpcDiagnosticsPort.class);
        npcStatePort = mock(NpcStatePort.class);
        characterQueryPort = mock(CharacterQueryPort.class);
        offspringGenerator = mock(OffspringGenerator.class);
        GrowthProperties props = new GrowthProperties();
        props.getReproduction().setEnabled(true);
        service = new PregnancyService(npcDiagnosticsPort, npcStatePort, characterQueryPort,
                props, offspringGenerator);
        when(npcDiagnosticsPort.stateOf(PROJECT, MOTHER_REF)).thenReturn(state(MOTHER_REF));
    }

    @Test
    @DisplayName("母方是男性 → 拒绝受孕，不落孕期状态")
    void rejectsMaleMother() {
        when(npcDiagnosticsPort.characterOf(2L)).thenReturn(character(2L, "赵老六", "男"));
        when(npcDiagnosticsPort.characterOf(3L)).thenReturn(character(3L, "刘氏", "女"));

        assertFalse(service.startPregnancy(PROJECT, MOTHER_REF, FATHER_REF, NOW));
        verify(npcStatePort, never()).beginPregnancy(anyLong(), anyString(), anyString(), anyLong(), anyLong());
    }

    @Test
    @DisplayName("父方是女性 → 同样拒绝（同性配偶不进入生育链路）")
    void rejectsFemaleFather() {
        when(npcDiagnosticsPort.characterOf(2L)).thenReturn(character(2L, "白小满", "女"));
        when(npcDiagnosticsPort.characterOf(3L)).thenReturn(character(3L, "李翠花", "女"));

        assertFalse(service.startPregnancy(PROJECT, MOTHER_REF, FATHER_REF, NOW));
        verify(npcStatePort, never()).beginPregnancy(anyLong(), anyString(), anyString(), anyLong(), anyLong());
    }

    @Test
    @DisplayName("女 + 男 → 正常受孕（原有行为不变）")
    void acceptsFemaleMotherAndMaleFather() {
        when(npcDiagnosticsPort.characterOf(2L)).thenReturn(character(2L, "白小满", "女"));
        when(npcDiagnosticsPort.characterOf(3L)).thenReturn(character(3L, "沈砚秋", "男"));

        assertTrue(service.startPregnancy(PROJECT, MOTHER_REF, FATHER_REF, NOW));
        verify(npcStatePort).beginPregnancy(anyLong(), anyString(), anyString(), anyLong(), anyLong());
    }

    @Test
    @DisplayName("存量错乱止血：男性「在孕」的分娩被跳过")
    void skipsBirthForMaleMother() {
        when(npcDiagnosticsPort.statesOfProject(PROJECT)).thenReturn(List.of(pregnantState(MOTHER_REF)));
        when(characterQueryPort.profileInProject(2L, PROJECT)).thenReturn(profile(2L, "赵老六", "男"));

        assertEquals(0, service.checkBirths(PROJECT, 99_999_999L), "男性「在孕」的存量行不分娩");
        verify(offspringGenerator, never()).createOffspring(anyLong(), anyString(), anyString(), anyLong());
    }

    private static NpcStateDiagnosticView state(String ref) {
        return stateView(ref, null, null);
    }

    private static NpcStateDiagnosticView pregnantState(String ref) {
        return stateView(ref, FATHER_REF, 99_000L);
    }

    /** A 39-column state projection, filling only npcRef and the three pregnancy columns and leaving the rest null, which stands for a character without a profile. */
    private static NpcStateDiagnosticView stateView(String ref, String pregnancyFromRef, Long dueSecond) {
        return new NpcStateDiagnosticView(ref, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null, null,
                pregnancyFromRef, pregnancyFromRef == null ? null : NOW, dueSecond, null, null);
    }

    private static NpcDiagnosticView character(Long id, String name, String gender) {
        return new NpcDiagnosticView(id, PROJECT, name, "special", null, null, null, gender, null, null,
                null, null, 25, null, "PRIME", null, 3, null, null, null, null, null, null, null,
                null, null, null);
    }

    private static CharacterProfileView profile(Long id, String name, String gender) {
        return new CharacterProfileView(id, name, null, gender, null, 25, null, null, 3, false,
                null, null, "special", null, null, null, "PRIME", null, false, false, PROJECT, null, false);
    }
}

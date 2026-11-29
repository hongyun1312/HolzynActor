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

package com.holzyn.actor.domain.service;

import com.holzyn.actor.domain.project.model.WorldInitStep;
import com.holzyn.actor.domain.project.service.WorldInitStatusService;
import com.holzyn.actor.shared.dto.CharacterProfileView;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.port.LocationQueryPort;
import com.holzyn.actor.shared.port.WorldRuntimePort;
import com.holzyn.actor.shared.port.WorldSeedPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

/**
 * 「角色卡」这一步的实时判据：**认档案（{@code persona_json}），不认角色行**。
 *
 * <p>为什么值得单独守一条：这一步原来按「项目里有角色行」判满足，而角色行在「生成角色」那一步
 * 必然已经 >0，于是本步在正常流程里永远被判「已完成」、整步跳过——实测后果是 12 位角色里
 * 7 位没有 11 维档案。这条用例锁死「部分建档 = 未满足」，否则修复会被下一次重构悄悄抹掉。</p>
 */
@ExtendWith(MockitoExtension.class)
class WorldInitStatusServiceCardTest {

    @Mock
    private WorldSeedPort worldSeedPort;
    @Mock
    private LocationQueryPort worldLocationRepository;
    @Mock
    private CharacterQueryPort characterRepository;
    @Mock
    private WorldRuntimePort worldRuntimePort;

    private WorldInitStatusService service;

    private static final long PROJECT = 7L;

    @BeforeEach
    void setUp() {
        service = new WorldInitStatusService(worldSeedPort, worldLocationRepository, characterRepository,
                worldRuntimePort);
    }

    /** 造一个只带档案字段的视图（其余字段本判据不读） */
    private static CharacterProfileView view(long id, String persona) {
        return new CharacterProfileView(id, "角色" + id, null, null, null, null, null, null, 1, false,
                persona, null, "special", null, null, null, null, null, false, false, PROJECT, null, false);
    }

    @Test
    @DisplayName("全部角色都有档案 → 本步满足")
    void allArchivedSatisfies() {
        when(characterRepository.profilesOfProject(PROJECT))
                .thenReturn(List.of(view(1L, "{\"dims\":{}}"), view(2L, "{\"dims\":{}}")));
        assertTrue(service.liveSatisfied(PROJECT, WorldInitStep.CHARACTERS));
    }

    @Test
    @DisplayName("有角色但一位都没档案 → 不满足（不能按角色行数判）")
    void noneArchivedNotSatisfied() {
        when(characterRepository.profilesOfProject(PROJECT))
                .thenReturn(List.of(view(1L, null), view(2L, "  ")));
        assertFalse(service.liveSatisfied(PROJECT, WorldInitStep.CHARACTERS));
    }

    @Test
    @DisplayName("部分建档 → 不满足（本步会重跑，只补缺的）")
    void partiallyArchivedNotSatisfied() {
        when(characterRepository.profilesOfProject(PROJECT))
                .thenReturn(List.of(view(1L, "{\"dims\":{}}"), view(2L, null)));
        assertFalse(service.liveSatisfied(PROJECT, WorldInitStep.CHARACTERS));
    }

    @Test
    @DisplayName("项目里还没有角色 → 不满足（前置步骤未完成，本步无建档对象）")
    void noCharacterNotSatisfied() {
        when(characterRepository.profilesOfProject(PROJECT)).thenReturn(List.of());
        assertFalse(service.liveSatisfied(PROJECT, WorldInitStep.CHARACTERS));
    }
}

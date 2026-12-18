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

package com.holzyn.actor.domain.growth.lineage;

import com.holzyn.actor.domain.growth.config.GrowthProperties;
import com.holzyn.actor.domain.growth.genetic.GenomeData;
import com.holzyn.actor.domain.growth.genetic.GenomeService;
import com.holzyn.actor.shared.dto.character.CharacterRelationView;
import com.holzyn.actor.shared.dto.character.NpcDiagnosticView;
import com.holzyn.actor.shared.kernel.DeterministicRandom;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.port.character.NpcDiagnosticsPort;
import com.holzyn.actor.shared.port.world.WorldClockReadPort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Two archive scopes of the family service.
 *
 * The point of the split is the difference the initialisation step relies on: the archive pass files genomes
 * and writes no kinship edge, while the full pass still does both. A test that only counted genomes would
 * pass even if the archive pass quietly started marrying people again, so the "no edge" assertions are the
 * real subject here.
 */
class FamilyGenesisServiceTest {

    private static final long PROJECT = 1L;
    private static final long NOW = 32_628_096_000L;

    private final NpcDiagnosticsPort diagnostics = mock(NpcDiagnosticsPort.class);
    private final CharacterQueryPort characterQuery = mock(CharacterQueryPort.class);
    private final LineageService lineage = mock(LineageService.class);
    private final ProfileCompletionService profiles = mock(ProfileCompletionService.class);
    private final GenomeService genomes = mock(GenomeService.class);
    private final WorldClockReadPort clock = mock(WorldClockReadPort.class);
    private final DeterministicRandom random = mock(DeterministicRandom.class);
    private final FamilyGenesisService service = new FamilyGenesisService(diagnostics, characterQuery, lineage,
            profiles, genomes, new GrowthProperties(), clock, random);

    public FamilyGenesisServiceTest() {
        when(random.randomOf(anyLong())).thenReturn(new Random(7L));
    }

    /** 27-column projection: only the columns these tests read, everything else null. */
    private static NpcDiagnosticView ch(Long id, String name, String gender, Integer age) {
        return new NpcDiagnosticView(id, PROJECT, name, "special", null, null, null, gender,
                null, null, null, null, age, null, "PRIME", null, 2, null, null, null,
                null, null, null, null, null, null, null);
    }

    private void givenCharacters(NpcDiagnosticView... chars) {
        when(diagnostics.charactersOfProject(PROJECT)).thenReturn(List.of(chars));
    }

    private void givenNoExistingGenome() {
        when(genomes.find(eq(PROJECT), anyString())).thenReturn(Optional.empty());
        when(genomes.ensureInferred(eq(PROJECT), any())).thenReturn(mock(GenomeData.class));
    }

    private void givenNoKin() {
        when(lineage.fatherOf(eq(PROJECT), anyString())).thenReturn(Optional.empty());
        when(lineage.motherOf(eq(PROJECT), anyString())).thenReturn(Optional.empty());
    }

    @Test
    @DisplayName("归档口径：只补档案与基因，不建婚姻/亲子边，也不做姓氏聚类")
    void archivePassWritesGenomesButNoKinshipEdges() {
        givenCharacters(ch(1L, "沈伯远", "男", 68), ch(2L, "阿苔", "女", 62));
        givenNoExistingGenome();
        givenNoKin();
        when(profiles.complete(any(), eq(PROJECT), any(), anyLong())).thenReturn(2);

        FamilyGenesisService.Result r = service.ensureProfileAndGenome(null, PROJECT, NOW);

        assertEquals(2, r.profilesFixed());
        assertEquals(2, r.genomes());
        assertEquals(0, r.families(), "归档口径不识别家族簇");
        assertEquals(0, r.marriages());
        assertEquals(0, r.parentEdges());
        verify(lineage, never()).marry(any(), anyString(), anyString(), anyLong());
        verify(lineage, never()).addParentChild(any(), anyString(), anyString(), anyString(), anyLong());
        verify(characterQuery, never()).relationsOfProject(anyLong());
    }

    @Test
    @DisplayName("归档口径：已有基因行不重复计数，也不重复建")
    void archivePassCountsOnlyNewGenomes() {
        givenCharacters(ch(1L, "沈伯远", "男", 68));
        givenNoKin();
        when(profiles.complete(any(), eq(PROJECT), any(), anyLong())).thenReturn(0);
        when(genomes.find(eq(PROJECT), anyString())).thenReturn(Optional.of(mock(com.holzyn.actor.domain.growth.genetic.ActorGrowthGenome.class)));
        when(genomes.ensureInferred(eq(PROJECT), any())).thenReturn(mock(GenomeData.class));

        FamilyGenesisService.Result r = service.ensureProfileAndGenome(null, PROJECT, NOW);

        assertEquals(0, r.genomes(), "幂等复跑不应报出新增基因");
    }

    @Test
    @DisplayName("归档口径：档案补齐失败也继续建基因，不抛给初始化")
    void archivePassSurvivesProfileFailure() {
        givenCharacters(ch(1L, "沈伯远", "男", 68));
        givenNoExistingGenome();
        givenNoKin();
        when(profiles.complete(any(), eq(PROJECT), any(), anyLong())).thenThrow(new IllegalStateException("模型超时"));

        FamilyGenesisService.Result r = service.ensureProfileAndGenome(null, PROJECT, NOW);

        assertEquals(0, r.profilesFixed());
        assertEquals(1, r.genomes(), "档案失败不该连基因一起丢");
    }

    @Test
    @DisplayName("归档口径：没有角色或没有项目时返回空结果")
    void archivePassWithoutCharactersReturnsEmpty() {
        when(diagnostics.charactersOfProject(PROJECT)).thenReturn(List.of());

        assertEquals(FamilyGenesisService.Result.EMPTY, service.ensureProfileAndGenome(null, PROJECT, NOW));
        assertEquals(FamilyGenesisService.Result.EMPTY, service.ensureProfileAndGenome(null, null, NOW));
    }

    @Test
    @DisplayName("完整口径仍在：同族两人会成婚并建基因（归档口径的对照）")
    void fullPassStillWritesKinshipEdges() {
        givenCharacters(ch(1L, "沈伯远", "男", 68), ch(2L, "阿苔", "女", 62));
        givenNoExistingGenome();
        givenNoKin();
        when(profiles.complete(any(), eq(PROJECT), any(), anyLong())).thenReturn(0);
        when(characterQuery.relationsOfProject(PROJECT)).thenReturn(List.of(
                new CharacterRelationView(null, null, "npc:1", "npc:2", null, null, "同族",
                        null, null, null, null, null)));
        when(lineage.isMarried(any(), anyString())).thenReturn(false);
        when(lineage.isBloodRelated(any(), anyString(), anyString())).thenReturn(false);

        FamilyGenesisService.Result r = service.ensure(null, PROJECT, NOW);

        assertEquals(1, r.marriages(), "完整口径应把同族异性配成一对");
        verify(lineage).marry(eq(PROJECT), anyString(), anyString(), anyLong());
        assertEquals(2, r.genomes());
    }
}

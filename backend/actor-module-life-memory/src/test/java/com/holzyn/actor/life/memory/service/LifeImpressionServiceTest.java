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

package com.holzyn.actor.life.memory.service;

import com.holzyn.actor.life.memory.entity.LifeEpisode;
import com.holzyn.actor.life.memory.entity.LifeImpression;
import com.holzyn.actor.life.memory.repository.LifeImpressionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 有向印象：留下印象要有分量，寒暄不该覆盖旧印象。
 */
class LifeImpressionServiceTest {

    private LifeImpressionRepository repository;

    private LifeImpressionService service;

    @BeforeEach
    void setUp() {
        repository = mock(LifeImpressionRepository.class);
        service = new LifeImpressionService(repository);
        when(repository.findByProjectIdAndSubjectRefAndTargetRef(anyLong(), anyString(), anyString()))
                .thenReturn(Optional.empty());
        when(repository.save(any(LifeImpression.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    private LifeEpisode episode(int importance, int affect, String eventKind) {
        LifeEpisode episode = new LifeEpisode();
        episode.setId(1L);
        episode.setImportance(importance);
        episode.setAffect(affect);
        episode.setEventKind(eventKind);
        episode.setSummary("茶馆里说了几句话");
        return episode;
    }

    @Test
    @DisplayName("寒暄里提到名字：不写印象，避免覆盖多年印象")
    void trivialMentionDoesNotOverwrite() {
        Optional<LifeImpression> result = service.observe(1L, "npc:1", "npc:2",
                episode(2, 0, "observation"), 100L);
        assertTrue(result.isEmpty());
        verify(repository, never()).save(any(LifeImpression.class));
    }

    @Test
    @DisplayName("冲突留下冷印象；同一对话重复出现只更新同一条（有向）")
    void conflictLeavesColdImpression() {
        Optional<LifeImpression> result = service.observe(1L, "npc:1", "npc:2",
                episode(4, -1, "conflict"), 100L);
        assertTrue(result.isPresent());
        assertEquals("cold", result.get().getMood());
        assertEquals("npc:1", result.get().getSubjectRef());
        assertEquals("npc:2", result.get().getTargetRef());
    }

    @Test
    @DisplayName("自己对自己不留印象")
    void selfImpressionSkipped() {
        assertTrue(service.observe(1L, "npc:1", "npc:1", episode(5, 2, "help"), 100L).isEmpty());
    }
}

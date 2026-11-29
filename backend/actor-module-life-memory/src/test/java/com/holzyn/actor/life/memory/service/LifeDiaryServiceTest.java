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

import com.holzyn.actor.life.memory.entity.LifeDiary;
import com.holzyn.actor.life.memory.entity.LifeEpisode;
import com.holzyn.actor.life.memory.entity.LifeOpenLoop;
import com.holzyn.actor.life.memory.repository.LifeDiaryRepository;
import com.holzyn.actor.life.memory.repository.LifeEpisodeRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 日记：按游戏日收束成第一人称，可重复触发但只写一篇。
 */
class LifeDiaryServiceTest {

    private LifeDiaryRepository diaryRepository;

    private LifeEpisodeRepository episodeRepository;

    private LifeOpenLoopService openLoopService;

    private LifeDiaryService service;

    @BeforeEach
    void setUp() {
        diaryRepository = mock(LifeDiaryRepository.class);
        episodeRepository = mock(LifeEpisodeRepository.class);
        openLoopService = mock(LifeOpenLoopService.class);
        service = new LifeDiaryService(diaryRepository, episodeRepository, openLoopService);
        when(diaryRepository.save(any(LifeDiary.class))).thenAnswer(invocation -> invocation.getArgument(0));
    }

    private LifeEpisode episode(long id, int importance, int affect, String summary, String place) {
        LifeEpisode episode = new LifeEpisode();
        episode.setId(id);
        episode.setImportance(importance);
        episode.setAffect(affect);
        episode.setSummary(summary);
        episode.setPlaceName(place);
        return episode;
    }

    @Test
    @DisplayName("日记：地点 + 事件 + 心情 + 没放下的事")
    void composesDiaryFromEpisodesAndLoops() {
        when(diaryRepository.findByProjectIdAndCharacterRefAndGameDay(anyLong(), anyString(), anyLong()))
                .thenReturn(Optional.empty());
        when(episodeRepository
                .findByProjectIdAndCharacterRefAndGameDayAndDeletedOrderByGameSecondStartAsc(
                        anyLong(), anyString(), anyLong(), anyBoolean()))
                .thenReturn(List.of(
                        episode(1L, 4, 1, "和沈砚说了会儿话", "茶馆"),
                        episode(2L, 2, 1, "买了两斤米", "米铺")));
        LifeOpenLoop loop = new LifeOpenLoop();
        loop.setKind("promise");
        loop.setWhat("明天带你去集市");
        when(openLoopService.openOf(anyLong(), anyString())).thenReturn(List.of(loop));

        LifeDiary diary = service.writeForDay(7L, "npc:1", 9L);

        assertTrue(diary.getText().startsWith("今天在茶馆"), diary.getText());
        assertTrue(diary.getText().contains("和沈砚说了会儿话"), diary.getText());
        assertTrue(diary.getText().contains("心里是松快的"), diary.getText());
        assertTrue(diary.getText().contains("还有1件事没放下"), diary.getText());
        assertEquals("light", diary.getMood());
        assertEquals(1, diary.getUnresolvedCount());
        assertEquals("1,2", diary.getSourceEpisodeIds());
    }

    @Test
    @DisplayName("同一天重复触发：返回已有日记，不再写第二篇")
    void writeIsIdempotentPerDay() {
        LifeDiary existing = new LifeDiary();
        existing.setGameDay(9L);
        when(diaryRepository.findByProjectIdAndCharacterRefAndGameDay(anyLong(), anyString(), anyLong()))
                .thenReturn(Optional.of(existing));

        LifeDiary diary = service.writeForDay(7L, "npc:1", 9L);

        assertSame(existing, diary);
        verify(diaryRepository, never()).save(any(LifeDiary.class));
    }

    @Test
    @DisplayName("什么都没有的一天也有一句话，不产出空日记")
    void emptyDayStillHasText() {
        when(diaryRepository.findByProjectIdAndCharacterRefAndGameDay(anyLong(), anyString(), anyLong()))
                .thenReturn(Optional.empty());
        when(episodeRepository
                .findByProjectIdAndCharacterRefAndGameDayAndDeletedOrderByGameSecondStartAsc(
                        anyLong(), anyString(), anyLong(), anyBoolean()))
                .thenReturn(List.of());
        when(openLoopService.openOf(anyLong(), anyString())).thenReturn(List.of());

        LifeDiary diary = service.writeForDay(7L, "npc:1", 9L);

        assertTrue(diary.getText().contains("没什么特别的"), diary.getText());
        assertEquals("plain", diary.getMood());
    }
}

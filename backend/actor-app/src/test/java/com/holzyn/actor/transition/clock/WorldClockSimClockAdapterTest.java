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

package com.holzyn.actor.app.plugin.clock;

import com.holzyn.actor.domain.world.entity.ActorWorldClock;
import com.holzyn.actor.domain.world.repository.ActorWorldClockRepository;
import com.holzyn.actor.domain.world.plugin.WorldClockSimClockAdapter;
import com.holzyn.actor.domain.world.service.WorldClockService;
import com.holzyn.actor.shared.kernel.ClockSnapshot;
import com.holzyn.actor.shared.kernel.WorldClockUnavailableException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Behaviour tests for WorldClockSimClockAdapter.
 *
 * No Spring context is started because the whole logic of the adapter is the mapping from one row to one snapshot;
 * using a real database would only turn this into a test of whether H2 can store a Long. Real wiring is covered by
 * ApplicationContextSmokeTest for bean assembly and by the world clock baseline for real data.
 *
 * The "never writes" case is asserted explicitly because a read-only contract that quietly calls save turns a single
 * time read into a new clock row in some other world, and such a defect can take weeks to show up in production.
 */
class WorldClockSimClockAdapterTest {

    private static final long PROJECT_ID = 7L;

    /** Real-world frozen baseline recorded in the acceptance report, file refactor-baseline.md: Chenjiang town from 33 years ago has run up to here. */
    private static final long BASELINE_GAME_SECOND = 62_287_774_161L;

    private ActorWorldClockRepository repository;
    private WorldClockService worldClockService;
    private WorldClockSimClockAdapter adapter;

    @BeforeEach
    void setUp() {
        repository = mock(ActorWorldClockRepository.class);
        worldClockService = mock(WorldClockService.class);
        adapter = new WorldClockSimClockAdapter(repository, worldClockService);
    }

    private static ActorWorldClock clock(Long gameSecond, Long gameHour, Integer rate, Integer paused) {
        ActorWorldClock clock = new ActorWorldClock();
        clock.setProjectId(PROJECT_ID);
        clock.setLastGameSecond(gameSecond);
        clock.setLastGameHour(gameHour);
        clock.setRate(rate);
        clock.setPaused(paused);
        return clock;
    }

    @Test
    @DisplayName("快照 = 权威秒 + 派生小时 + 归一化速率 + 未暂停")
    void snapshotReflectsAuthoritativeColumns() {
        when(repository.findByProjectId(PROJECT_ID))
                .thenReturn(Optional.of(clock(BASELINE_GAME_SECOND, 17_302_159L, 24, 0)));

        ClockSnapshot snapshot = adapter.snapshot(PROJECT_ID);

        assertEquals(PROJECT_ID, snapshot.projectId());
        assertEquals(BASELINE_GAME_SECOND, snapshot.gameSecond());
        assertEquals(BASELINE_GAME_SECOND / 3600L, snapshot.gameHour());
        assertEquals(24, snapshot.rate());
        assertTrue(snapshot.running(), "paused=0 应判定为运行中");
        verify(repository, never()).save(any());
    }

    @Test
    @DisplayName("paused=1 → running=false，但时钟仍可读（暂停不是不可读）")
    void pausedWorldIsStillReadable() {
        when(repository.findByProjectId(PROJECT_ID))
                .thenReturn(Optional.of(clock(BASELINE_GAME_SECOND, null, 24, 1)));

        ClockSnapshot snapshot = adapter.snapshot(PROJECT_ID);

        assertEquals(BASELINE_GAME_SECOND, snapshot.gameSecond());
        assertFalse(snapshot.running());
    }

    @Test
    @DisplayName("存量行 last_game_second 为空 → 按 last_game_hour×3600 派生（不写回库）")
    void deriveFromLegacyHourColumn() {
        when(repository.findByProjectId(PROJECT_ID)).thenReturn(Optional.of(clock(null, 100L, 24, 0)));

        ClockSnapshot snapshot = adapter.snapshot(PROJECT_ID);

        assertEquals(100L * 3600L, snapshot.gameSecond());
        assertEquals(100L, snapshot.gameHour());
        verify(repository, never()).save(any());
    }

    @Test
    @DisplayName("速率 null / 0 / 负数一律归一为 24（与 WorldClockService.rateOf 同口径）")
    void rateIsNormalized() {
        for (Integer rate : new Integer[] {null, 0, -3}) {
            when(repository.findByProjectId(PROJECT_ID))
                    .thenReturn(Optional.of(clock(BASELINE_GAME_SECOND, null, rate, 0)));
            assertEquals(24, adapter.snapshot(PROJECT_ID).rate(), "rate=" + rate);
        }
    }

    @Test
    @DisplayName("没有时钟行 → 抛 WorldClockUnavailableException（不许静默返回 0）")
    void missingClockThrows() {
        when(repository.findByProjectId(PROJECT_ID)).thenReturn(Optional.empty());

        WorldClockUnavailableException error =
                assertThrows(WorldClockUnavailableException.class, () -> adapter.snapshot(PROJECT_ID));

        assertEquals(PROJECT_ID, error.projectId());
        assertTrue(error.getMessage().contains("没有时钟行"), error.getMessage());
    }

    @Test
    @DisplayName("秒与小时同时为空 → 抛（0 是纪元起点，不能拿来当「读不到」）")
    void bothColumnsNullThrows() {
        when(repository.findByProjectId(PROJECT_ID)).thenReturn(Optional.of(clock(null, null, 24, 0)));

        assertThrows(WorldClockUnavailableException.class, () -> adapter.gameSecond(PROJECT_ID));
    }

    @Test
    @DisplayName("读取失败（数据源异常）→ 包装成契约异常并保留 cause")
    void readFailureIsWrapped() {
        when(repository.findByProjectId(PROJECT_ID)).thenThrow(new IllegalStateException("connection closed"));

        WorldClockUnavailableException error =
                assertThrows(WorldClockUnavailableException.class, () -> adapter.rate(PROJECT_ID));

        assertEquals(PROJECT_ID, error.projectId());
        assertTrue(error.getCause() instanceof IllegalStateException, "必须保留原始 cause 便于定位");
    }

    @Test
    @DisplayName("四个便捷方法都走同一快照口径（gameSecond/gameHour/rate/running 互不矛盾）")
    void convenienceMethodsShareOneResolution() {
        when(repository.findByProjectId(PROJECT_ID))
                .thenReturn(Optional.of(clock(BASELINE_GAME_SECOND, null, 12, 0)));

        assertEquals(BASELINE_GAME_SECOND, adapter.gameSecond(PROJECT_ID));
        assertEquals(BASELINE_GAME_SECOND / 3600L, adapter.gameHour(PROJECT_ID));
        assertEquals(12, adapter.rate(PROJECT_ID));
        assertTrue(adapter.running(PROJECT_ID));
    }

    @Test
    @DisplayName("真实时刻 → 游戏秒：未来/此刻返回引擎位置（不虚跑），过去按真实流逝 × 速率反推")
    void gameSecondAtIsAnchoredOnEnginePosition() {
        long engine = 10_000_000L;
        when(repository.findByProjectId(PROJECT_ID)).thenReturn(Optional.of(clock(engine, null, 24, 0)));

        assertEquals(engine, adapter.gameSecondAt(PROJECT_ID, LocalDateTime.now().plusMinutes(5)),
                "未来时刻必须返回当前位置，不能推算成「世界跑到前面去了」");

        long hourAgo = adapter.gameSecondAt(PROJECT_ID, LocalDateTime.now().minusHours(1));
        long expected = engine - 3600L * 24L;
        assertTrue(hourAgo <= expected && hourAgo >= expected - 24L,
                "过去 1 真实小时 × rate=24 应约等于 86,400 游戏秒（允许 1 秒级抖动），实际 " + hourAgo);
    }

    @Test
    @DisplayName("真实时刻 → 游戏小时：与游戏秒同源整除（截断，不用 floorDiv 的负向语义）")
    void gameHourAtDividesGameSecondAt() {
        when(repository.findByProjectId(PROJECT_ID)).thenReturn(Optional.of(clock(10_000_000L, null, 1, 0)));

        long hour = adapter.gameHourAt(PROJECT_ID, LocalDateTime.now().minusHours(2));
        assertEquals((10_000_000L - 3600L * 2L) / 3600L, hour);
    }

    @Test
    @DisplayName("游戏小时 → 世界历文本：历法名来自世界杯配置，缺失回落「世界历」")
    void gameTimeTextOfHourRendersCalendarName() {
        when(worldClockService.calendarNameOf(PROJECT_ID)).thenReturn("星历");

        String text = adapter.gameTimeTextOfHour(PROJECT_ID, 5L);

        assertTrue(text.startsWith("星历 "), text);
        assertTrue(text.endsWith("05时00分"), text);
    }

    @Test
    @DisplayName("历法名读取失败 → 包装成契约异常（不许把「读不到」渲染成默认历法）")
    void gameTimeTextOfHourWrapsCalendarFailure() {
        when(worldClockService.calendarNameOf(PROJECT_ID)).thenThrow(new IllegalStateException("db down"));

        WorldClockUnavailableException error = assertThrows(WorldClockUnavailableException.class,
                () -> adapter.gameTimeTextOfHour(PROJECT_ID, 5L));

        assertEquals(PROJECT_ID, error.projectId());
    }

    @Test
    @DisplayName("真实时刻为空 → IllegalArgumentException（空时间戳是调用方的事，不是时钟读不到）")
    void gameSecondAtRejectsNullTime() {
        when(repository.findByProjectId(PROJECT_ID)).thenReturn(Optional.of(clock(1L, null, 24, 0)));

        assertThrows(IllegalArgumentException.class, () -> adapter.gameSecondAt(PROJECT_ID, null));
    }
}

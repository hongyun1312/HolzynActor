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

package com.holzyn.actor.domain.world.view;

import com.holzyn.actor.domain.world.service.EnvironmentContextService;
import com.holzyn.actor.domain.world.service.MacroContextService;
import com.holzyn.actor.domain.world.service.WorldClockService;
import com.holzyn.actor.shared.view.EnvironmentContextVO;
import com.holzyn.actor.shared.view.WorldViewSnapshot;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link WorldViewService} 单元测试（P3 世界视图单一入口）。
 *
 * <p>钉死四条判据：① 同一 tick 两次取快照 = 同版本同对象（同 tick 同视图）；② 跨 tick 必重算
 * （不泄漏）；③ 入参秒为空时按引擎推进位置（不读真实时间）；④ 单段失败不拖垮整份视图。</p>
 */
class WorldViewServiceTest {

    /** 世界时钟（mock：时间文本 + 引擎推进位置） */
    private WorldClockService worldClockService;

    /** 环境上下文服务（mock：环境 VO + 注入段） */
    private EnvironmentContextService environmentContextService;

    /** 宏观段服务（mock：宏观/生计两段） */
    private MacroContextService macroContextService;

    /** 被测服务 */
    private WorldViewService service;

    @BeforeEach
    void setUp() {
        worldClockService = mock(WorldClockService.class);
        environmentContextService = mock(EnvironmentContextService.class);
        macroContextService = mock(MacroContextService.class);
        service = new WorldViewService(worldClockService, environmentContextService, macroContextService);
    }

    @Test
    @DisplayName("同一 tick 两次取快照：同版本、同对象、只组装一次")
    void sameTickSharesOneSnapshot() {
        when(worldClockService.gameTimeTextOf(1L, 2L)).thenReturn("世界历 0001年01月01日 02时00分");
        when(environmentContextService.computeContext(1L, 7200L)).thenReturn(environment("rain", "冬"));
        when(environmentContextService.injectionSegment(1L, 7200L, 120)).thenReturn("【当前环境】冬夜的雨");
        when(macroContextService.macroDynamicsSegment(1L)).thenReturn("【宏观环境】米价涨了三成");
        when(macroContextService.livelihoodSegment(1L)).thenReturn("【生计压力】存粮见底");

        WorldViewSnapshot first = service.snapshot(1L, 7200L);
        WorldViewSnapshot second = service.snapshot(1L, 7200L);

        assertSame(first, second, "同一 tick 必须复用同一份快照（同视图不是「碰巧一致」）");
        assertEquals(7200L, first.version(), "版本 = 基准游戏秒");
        assertEquals(7200L, first.gameSecond());
        assertEquals(2L, first.gameHour());
        assertEquals("世界历 0001年01月01日 02时00分", first.gameTimeText());
        assertEquals("rain", first.weather());
        assertEquals("【当前环境】冬夜的雨", first.environmentSegment());
        assertEquals("【宏观环境】米价涨了三成", first.macroSegment());
        assertEquals("【生计压力】存粮见底", first.livelihoodSegment());
        assertTrue(first.sameVersionAs(second));
        verify(environmentContextService, times(1)).computeContext(1L, 7200L);
        verify(macroContextService, times(1)).macroDynamicsSegment(1L);
    }

    @Test
    @DisplayName("跨 tick：版本变化、内容重算（不泄漏）")
    void crossTickRebuilds() {
        when(worldClockService.gameTimeTextOf(1L, 2L)).thenReturn("第一刻");
        when(worldClockService.gameTimeTextOf(1L, 3L)).thenReturn("第二刻");
        when(environmentContextService.computeContext(1L, 7200L)).thenReturn(environment("rain", "冬"));
        when(environmentContextService.computeContext(1L, 10800L)).thenReturn(environment("snow", "冬"));
        when(environmentContextService.injectionSegment(anyLong(), anyLong(), anyInt())).thenReturn("【当前环境】…");
        when(macroContextService.macroDynamicsSegment(1L)).thenReturn("【宏观环境】…");
        when(macroContextService.livelihoodSegment(1L)).thenReturn("【生计压力】…");

        WorldViewSnapshot first = service.snapshot(1L, 7200L);
        WorldViewSnapshot next = service.snapshot(1L, 10800L);

        assertNotSame(first, next, "跨 tick 必须重建，不能复用上一刻的视图");
        assertFalse(first.sameVersionAs(next), "跨 tick 版本必须不同");
        assertEquals(10800L, next.version());
        assertEquals(3L, next.gameHour());
        assertEquals("第二刻", next.gameTimeText());
        assertEquals("snow", next.weather());
        verify(environmentContextService, times(1)).computeContext(1L, 10800L);
    }

    @Test
    @DisplayName("入参秒为空：按引擎推进位置（不读真实时间）")
    void nullGameSecondUsesEnginePosition() {
        when(worldClockService.currentEngineGameSecond(1L)).thenReturn(86400L);
        when(worldClockService.gameTimeTextOf(1L, 24L)).thenReturn("世界历 0001年01月02日 00时00分");

        WorldViewSnapshot view = service.snapshot(1L, null);

        assertEquals(86400L, view.version());
        assertEquals(24L, view.gameHour());
        assertEquals("世界历 0001年01月02日 00时00分", view.gameTimeText());
        verify(worldClockService).currentEngineGameSecond(1L);
    }

    @Test
    @DisplayName("单段失败独立降级：环境/宏观/生计各自空串，时间与版本仍在")
    void segmentsDegradeIndependently() {
        when(worldClockService.gameTimeTextOf(1L, 2L)).thenReturn("世界历 0001年01月01日 02时00分");
        when(environmentContextService.computeContext(1L, 7200L)).thenThrow(new IllegalStateException("无帧"));
        when(environmentContextService.injectionSegment(1L, 7200L, 120))
                .thenThrow(new IllegalStateException("渲染失败"));
        when(macroContextService.macroDynamicsSegment(1L)).thenThrow(new IllegalStateException("无宏观"));
        when(macroContextService.livelihoodSegment(1L)).thenThrow(new IllegalStateException("无宏观"));

        WorldViewSnapshot view = service.snapshot(1L, 7200L);

        assertNotNull(view, "单段失败不能让整份视图消失");
        assertEquals(7200L, view.version());
        assertEquals("世界历 0001年01月01日 02时00分", view.gameTimeText());
        assertNull(view.environment(), "环境计算失败 → 字段缺席而不是抛给调用方");
        assertNull(view.weather());
        assertEquals("", view.environmentSegment());
        assertEquals("", view.macroSegment());
        assertEquals("", view.livelihoodSegment());
    }

    @Test
    @DisplayName("null 段归一为空串；清缓存后重建但版本不变")
    void nullSegmentsBecomeEmptyAndCacheCanBeCleared() {
        when(worldClockService.gameTimeTextOf(anyLong(), anyLong())).thenReturn("时刻");
        when(environmentContextService.computeContext(1L, 7200L)).thenReturn(null);
        when(environmentContextService.injectionSegment(1L, 7200L, 120)).thenReturn(null);
        when(macroContextService.macroDynamicsSegment(1L)).thenReturn(null);
        when(macroContextService.livelihoodSegment(1L)).thenReturn(null);

        WorldViewSnapshot first = service.snapshot(1L, 7200L);
        assertEquals("", first.environmentSegment());
        assertEquals("", first.macroSegment());
        assertEquals("", first.livelihoodSegment());
        assertNull(first.environment());

        service.clearCache();
        WorldViewSnapshot rebuilt = service.snapshot(1L, 7200L);

        assertNotSame(first, rebuilt);
        assertEquals(first.version(), rebuilt.version(), "清缓存只影响对象复用，不影响版本");
    }

    /**
     * 造一份环境上下文。
     *
     * @param weather 天气代码
     *
     * @param seasonName 季节中文名
     *
     * @return 环境上下文读模型
     */
    private static EnvironmentContextVO environment(String weather, String seasonName) {
        EnvironmentContextVO vo = new EnvironmentContextVO();
        vo.setWeather(weather);
        vo.setSeasonName(seasonName);
        vo.setProjectId(1L);
        return vo;
    }
}

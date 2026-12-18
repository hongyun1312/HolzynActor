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

package com.holzyn.actor.domain.world.event;

import com.holzyn.actor.domain.world.entity.ActorEvent;
import com.holzyn.actor.domain.world.entity.ActorEventArchive;
import com.holzyn.actor.domain.world.repository.ActorEventArchiveRepository;
import com.holzyn.actor.domain.world.repository.ActorEventRepository;
import com.holzyn.actor.domain.world.service.WorldClockService;
import com.holzyn.actor.shared.dto.world.WorldEventCommand;
import com.holzyn.actor.shared.dto.world.WorldEventQuery;
import com.holzyn.actor.shared.dto.world.WorldEventView;
import com.holzyn.actor.shared.port.world.WorldEventListener;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.Pageable;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import com.holzyn.actor.domain.world.event.service.WorldEventService;

/**
 * 世界事件总线实现测试（遗留项：实现从 {@code agent.event.WorldEventBusImpl} 搬进
 * {@code domain.world.event.WorldEventService} 后，原 543 行 {@code WorldEventBusTest} 的
 * 可见性/时间窗/过滤/滚动/幂等断言没有在新位置重建）。
 *
 * <p>本测试只覆盖搬迁后实现真正负责的五类行为：
 * <ul>
 *   <li>写侧：落库字段、幂等键命中、发布开关；</li>
 *   <li>滚动保护：超限先归档再删除，归档失败不删除；</li>
 *   <li>读侧：global/location/private 可见性、游戏时间窗、kind/source/location 过滤、limit。</li>
 * </ul>
 * 翻译门面（{@code WorldEventBus}）的字段搬运仍由 legacy 的 {@code WorldEventBusTest} 看守，
 * 不在这里重复。
 */
class WorldEventServiceTest {

    private static final long PROJECT_ID = 1L;

    private ActorEventRepository eventRepository;
    private WorldClockService worldClockService;
    private WorldEventSseHub sseHub;
    private WorldEventWsHub wsHub;
    private ActorEventArchiveRepository archiveRepository;
    private ObjectProvider<WorldEventListener> listenerProvider;
    private com.holzyn.actor.shared.kernel.EventJournal eventJournal;
    private com.holzyn.actor.shared.kernel.SimClock simClock;
    private WorldEventService service;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        eventRepository = mock(ActorEventRepository.class);
        worldClockService = mock(WorldClockService.class);
        sseHub = mock(WorldEventSseHub.class);
        wsHub = mock(WorldEventWsHub.class);
        archiveRepository = mock(ActorEventArchiveRepository.class);
        listenerProvider = mock(ObjectProvider.class);
        when(listenerProvider.orderedStream()).thenReturn(Stream.empty());

        ObjectProvider<com.holzyn.actor.domain.world.service.TimelineService> timelineProvider =
                mock(ObjectProvider.class);
        // 世界事件双写账本 + 秒级时刻来源（两者都是契约；本测试只关心「调没调、参数对不对」）
        eventJournal = mock(com.holzyn.actor.shared.kernel.EventJournal.class);
        simClock = mock(com.holzyn.actor.shared.kernel.SimClock.class);
        when(simClock.gameSecond(PROJECT_ID)).thenReturn(3600L);
        service = new WorldEventService(eventRepository, worldClockService, sseHub, wsHub,
                timelineProvider, listenerProvider, eventJournal, simClock, null);
        ReflectionTestUtils.setField(service, "eventsEnabled", true);
        ReflectionTestUtils.setField(service, "eventsMaxPerProject", 0);
        ReflectionTestUtils.setField(service, "eventArchiveRepository", archiveRepository);
    }

    // ==================== 写侧 ====================

    @Test
    @DisplayName("发布：落库归一字段并回填根事件 correlation")
    void publishPersistsNormalizedEventAndBackfillsCorrelation() {
        when(eventRepository.findTopByProjectIdAndSourceKey(PROJECT_ID, "plan:7"))
                .thenReturn(Optional.empty());
        when(eventRepository.save(any(ActorEvent.class))).thenAnswer(invocation -> {
            ActorEvent event = invocation.getArgument(0);
            if (event.getId() == null) {
                event.setId(11L);
            }
            return event;
        });

        WorldEventView view = service.publish(9L, PROJECT_ID,
                new WorldEventCommand("ACTION", "ENGINE", null, "标题", "正文",
                        9, 12L, "plan:7"));

        assertEquals(11L, view.id());
        assertEquals("action", view.kind());
        assertEquals("engine", view.source());
        assertEquals("location", view.visibility());
        assertEquals(5, view.importance());
        assertEquals(12L, view.gameHour());
        assertEquals("plan:7", view.sourceKey());
        assertEquals("11", view.correlationId());
        assertEquals(0, view.depth());
        verify(eventRepository, org.mockito.Mockito.times(2)).save(any(ActorEvent.class));
    }

    @Test
    @DisplayName("幂等：同一 projectId + sourceKey 不重复落库")
    void publishIsIdempotentOnSourceKey() {
        ActorEvent existing = event(42L, "action", "engine", "location", "已有事件", 10L, 7L, null);
        when(eventRepository.findTopByProjectIdAndSourceKey(PROJECT_ID, "plan:7"))
                .thenReturn(Optional.of(existing));

        WorldEventView view = service.publish(9L, PROJECT_ID,
                new WorldEventCommand("action", "engine", "global", "重复", "正文",
                        3, 10L, "plan:7"));

        assertEquals(42L, view.id());
        assertEquals("已有事件", view.title());
        verify(eventRepository, never()).save(any(ActorEvent.class));
    }

    @Test
    @DisplayName("开关关闭：不落库、不广播")
    void publishSkippedWhenDisabled() {
        ReflectionTestUtils.setField(service, "eventsEnabled", false);

        WorldEventView view = service.publish(9L, PROJECT_ID,
                new WorldEventCommand("action", "engine", "global", "标题", "正文", 3, 10L, null));

        assertNull(view);
        verify(eventRepository, never()).save(any(ActorEvent.class));
        verify(sseHub, never()).broadcast(anyLong(), any());
    }

    @Test
    @DisplayName("滚动保护：超限时先归档最旧一条，再删除")
    void retentionArchivesOldestBeforeDelete() {
        ReflectionTestUtils.setField(service, "eventsMaxPerProject", 2);
        when(eventRepository.findTopByProjectIdAndSourceKey(anyLong(), any()))
                .thenReturn(Optional.empty());
        when(eventRepository.save(any(ActorEvent.class))).thenAnswer(invocation -> {
            ActorEvent event = invocation.getArgument(0);
            if (event.getId() == null) {
                event.setId(100L);
            }
            return event;
        });
        ActorEvent oldest = event(1L, "event", "manual", "location", "最旧", 1L, null, null);
        when(eventRepository.countByProjectId(PROJECT_ID)).thenReturn(3L);
        // 淘汰只取本轮要删的那几条（分页查询），不再全量正序后截断
        when(eventRepository.findByProjectIdOrderByIdAsc(eq(PROJECT_ID), any(Pageable.class)))
                .thenReturn(List.of(oldest));

        service.publish(9L, PROJECT_ID,
                new WorldEventCommand("event", "manual", "global", "新事件", "正文", 3, 4L, null));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<ActorEventArchive>> archived = ArgumentCaptor.forClass(List.class);
        verify(archiveRepository).saveAll(archived.capture());
        assertEquals(1, archived.getValue().size());
        assertEquals(1L, archived.getValue().get(0).getEventId());
        verify(eventRepository).deleteAll(List.of(oldest));
    }

    @Test
    @DisplayName("滚动保护：归档失败时本轮不删除，宁可胀不丢")
    void retentionKeepsRowsWhenArchiveFails() {
        ReflectionTestUtils.setField(service, "eventsMaxPerProject", 1);
        when(eventRepository.findTopByProjectIdAndSourceKey(anyLong(), any()))
                .thenReturn(Optional.empty());
        when(eventRepository.save(any(ActorEvent.class))).thenAnswer(invocation -> {
            ActorEvent event = invocation.getArgument(0);
            if (event.getId() == null) {
                event.setId(100L);
            }
            return event;
        });
        ActorEvent oldest = event(1L, "event", "manual", "location", "最旧", 1L, null, null);
        when(eventRepository.countByProjectId(PROJECT_ID)).thenReturn(2L);
        when(eventRepository.findByProjectIdOrderByIdAsc(eq(PROJECT_ID), any(Pageable.class)))
                .thenReturn(List.of(oldest));
        when(archiveRepository.saveAll(anyList())).thenThrow(new IllegalStateException("archive down"));

        service.publish(9L, PROJECT_ID,
                new WorldEventCommand("event", "manual", "global", "新事件", "正文", 3, 3L, null));

        verify(eventRepository, never()).deleteAll(anyList());
    }

    // ==================== 读侧 ====================

    @Test
    @DisplayName("可见性：global 全可见，private 仅当事人，location 当事人或同地点在场")
    void queryFiltersByVisibility() {
        ActorEvent global = event(1L, "event", "manual", "global", "global", 10L, 8L, null);
        ActorEvent privateSelf = event(2L, "event", "manual", "private", "private-self", 10L, 8L, "special:1");
        ActorEvent privateOther = event(3L, "event", "manual", "private", "private-other", 10L, 8L, "special:2");
        ActorEvent locationSelf = event(4L, "event", "manual", "location", "loc-self", 10L, 8L, "special:1");
        ActorEvent locationSame = event(5L, "event", "manual", "location", "loc-same", 10L, 7L, "special:2");
        ActorEvent locationOther = event(6L, "event", "manual", "location", "loc-other", 10L, 8L, "special:2");
        ActorEvent locationDefault = event(7L, "event", "manual", null, "loc-default", 10L, 7L, null);
        when(eventRepository.findByProjectIdOrderByIdDesc(PROJECT_ID))
                .thenReturn(List.of(global, privateSelf, privateOther, locationSelf,
                        locationSame, locationOther, locationDefault));

        List<String> titles = titles(service.query(PROJECT_ID,
                WorldEventQuery.forCharacter("special:1", 7L, null, 20)));

        assertTrue(titles.containsAll(List.of("global", "private-self", "loc-self", "loc-same", "loc-default")));
        assertFalse(titles.contains("private-other"));
        assertFalse(titles.contains("loc-other"));
    }

    @Test
    @DisplayName("游戏时间窗：含两端，无 gameHour 的事件始终保留")
    void queryFiltersByGameHourWindow() {
        when(eventRepository.findByProjectIdOrderByIdDesc(PROJECT_ID))
                .thenReturn(List.of(
                        event(1L, "event", "manual", "global", "五时", 5L, null, null),
                        event(2L, "event", "manual", "global", "十时", 10L, null, null),
                        event(3L, "event", "manual", "global", "十五时", 15L, null, null),
                        event(4L, "event", "manual", "global", "无时刻", null, null, null)));

        List<String> titles = titles(service.query(PROJECT_ID, WorldEventQuery.window(8L, 12L, 20)));

        assertEquals(List.of("十时", "无时刻"), titles);
    }

    @Test
    @DisplayName("kind/source：按归一化后的值过滤，大小写不敏感")
    void queryFiltersByKindAndSource() {
        when(eventRepository.findByProjectIdOrderByIdDesc(PROJECT_ID))
                .thenReturn(List.of(
                        event(1L, "dialog", "ai", "global", "对话AI", 10L, null, null),
                        event(2L, "dialog", "manual", "global", "对话手动", 10L, null, null),
                        event(3L, "action", "ai", "global", "行动AI", 10L, null, null)));

        List<String> titles = titles(service.query(PROJECT_ID,
                new WorldEventQuery("DIALOG", "AI", null, null, null, null, 20)));

        assertEquals(List.of("对话AI"), titles);
    }

    @Test
    @DisplayName("地点过滤：无角色视角时严格匹配 locationId，null 地点不命中")
    void queryFiltersByLocationWithoutCharacter() {
        when(eventRepository.findByProjectIdOrderByIdDesc(PROJECT_ID))
                .thenReturn(List.of(
                        event(1L, "event", "manual", "global", "地点七", 10L, 7L, null),
                        event(2L, "event", "manual", "global", "地点八", 10L, 8L, null),
                        event(3L, "event", "manual", "global", "无地点", 10L, null, null)));

        List<String> titles = titles(service.query(PROJECT_ID,
                new WorldEventQuery(null, null, 7L, null, null, null, 20)));

        assertEquals(List.of("地点七"), titles);
    }

    @Test
    @DisplayName("limit：按条数截断，默认上限 100")
    void queryAppliesLimit() {
        when(eventRepository.findByProjectIdOrderByIdDesc(PROJECT_ID))
                .thenReturn(List.of(
                        event(1L, "event", "manual", "global", "一", 1L, null, null),
                        event(2L, "event", "manual", "global", "二", 2L, null, null),
                        event(3L, "event", "manual", "global", "三", 3L, null, null)));

        assertEquals(2, service.query(PROJECT_ID, WorldEventQuery.recent(2)).size());
    }

    @Test
    @DisplayName("空关键字搜索：不查库直接返回空列表")
    void searchBlankReturnsEmptyWithoutQuery() {
        assertTrue(service.search(PROJECT_ID, "  ", 10).isEmpty());
        verify(eventRepository, never()).searchByKeyword(anyLong(), any(), any());
    }

    @Test
    @DisplayName("空 sourceKey 查询：直接返回 null")
    void bySourceKeyBlankReturnsNull() {
        assertNull(service.bySourceKey(PROJECT_ID, " "));
        verify(eventRepository, never()).findTopByProjectIdAndSourceKey(anyLong(), any());
    }

    @Test
    @DisplayName("归一化：非法 kind/source/visibility 回退既定缺省")
    void normalizationFallsBackToDefaults() {
        assertEquals("event", WorldEventService.normalizeKind("不存在的类别"));
        assertEquals("manual", WorldEventService.normalizeSource("不存在的来源"));
        assertEquals("location", WorldEventService.normalizeVisibility(null));
        assertEquals("private", WorldEventService.normalizeVisibility("PRIVATE"));
    }

    @Test
    @DisplayName("参与角色拼接：refs 与 characterId 去重合并")
    void joinRefsDeduplicates() {
        assertEquals("npc:1", WorldEventService.joinRefs(List.of("npc:1"), 1L));
        assertEquals("special:2,npc:2", WorldEventService.joinRefs(List.of("special:2"), 2L));
        assertNull(WorldEventService.joinRefs(List.of(), null));
    }

    // ==================== 夹具 ====================

    private static List<String> titles(List<WorldEventView> views) {
        return views.stream().map(WorldEventView::title).toList();
    }

    private static ActorEvent event(long id, String kind, String source, String visibility,
                                    String title, Long gameHour, Long locationId, String characterIds) {
        ActorEvent event = new ActorEvent();
        event.setId(id);
        event.setProjectId(PROJECT_ID);
        event.setKind(kind);
        event.setSource(source);
        event.setVisibility(visibility);
        event.setTitle(title);
        event.setGameHour(gameHour);
        event.setLocationId(locationId);
        event.setCharacterIds(characterIds);
        return event;
    }
}

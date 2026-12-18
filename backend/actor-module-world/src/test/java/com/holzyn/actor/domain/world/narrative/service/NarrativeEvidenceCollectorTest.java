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

package com.holzyn.actor.domain.world.narrative.service;

import com.holzyn.actor.domain.world.narrative.config.NarrativeProperties;
import com.holzyn.actor.domain.world.narrative.entity.NarrativeBeat;
import com.holzyn.actor.domain.world.narrative.entity.NarrativeThread;
import com.holzyn.actor.domain.world.narrative.repository.NarrativeBeatRepository;
import com.holzyn.actor.shared.dto.world.WorldEventView;
import com.holzyn.actor.shared.port.world.WorldEventPublishPort;
import com.holzyn.actor.shared.port.world.WorldEventQueryPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Evidence matching and payoff: a line closes only when the world actually produced the payoff
 * keywords, never because time passed.
 */
class NarrativeEvidenceCollectorTest {

    private NarrativeBeatRepository beats;
    private NarrativeThreadService threadService;
    private NarrativeBeatInjector injector;
    private WorldEventPublishPort publishPort;
    private NarrativeEvidenceCollector collector;

    @BeforeEach
    void setUp() {
        NarrativeProperties properties = new NarrativeProperties();
        beats = mock(NarrativeBeatRepository.class);
        threadService = mock(NarrativeThreadService.class);
        injector = mock(NarrativeBeatInjector.class);
        publishPort = mock(WorldEventPublishPort.class);
        collector = new NarrativeEvidenceCollector(properties, beats, threadService, injector,
                publishPort, mock(WorldEventQueryPort.class));
    }

    @Test
    @DisplayName("payload 里的 threadId 被读出；坏 JSON 返回 null")
    void readsThreadIdFromPayload() {
        assertEquals(5L, NarrativeEvidenceCollector.threadIdOf("{\"threadId\":5,\"beatId\":9}"));
        assertNull(NarrativeEvidenceCollector.threadIdOf("{\"beatId\":9}"));
        assertNull(NarrativeEvidenceCollector.threadIdOf("not json"));
        assertNull(NarrativeEvidenceCollector.threadIdOf(null));
    }

    @Test
    @DisplayName("收束关键词按中英文标点切分，过短的丢弃")
    void splitsKeywords() {
        assertEquals(List.of("界碑", "镇公所"),
                NarrativeEvidenceCollector.keywordsOf("界碑,镇公所"));
        assertEquals(List.of("界碑", "镇公所"),
                NarrativeEvidenceCollector.keywordsOf("界碑；镇公所"));
        assertTrue(NarrativeEvidenceCollector.keywordsOf("x").isEmpty());
        assertTrue(NarrativeEvidenceCollector.containsAny("界碑被抬到镇公所", List.of("界碑")));
        assertFalse(NarrativeEvidenceCollector.containsAny("集市收摊", List.of("界碑")));
    }

    @Test
    @DisplayName("同线事件只回填证据，不收束；命中收束关键词才收束并写收束事件")
    void closesOnlyOnPayoffKeywords() {
        NarrativeBeat beat = beat("界碑,镇公所");
        when(beats.findByProjectIdAndGameDayAndStatusIn(eq(7L), eq(3L), any())).thenReturn(List.of(beat));
        when(threadService.close(anyLong(), anyLong())).thenReturn(true);
        NarrativeThread thread = new NarrativeThread();
        thread.setId(5L);
        thread.setTitle("分水之争");
        when(threadService.thread(7L, 5L)).thenReturn(thread);

        // Same-thread event, no payoff keyword: evidence only.
        collector.onEvent(event("上游在闸口清淤", "{\"threadId\":5,\"beatId\":1}", 72L));
        verify(threadService, never()).close(anyLong(), anyLong());

        // Keyword hit: the line closes and a climax event is published.
        collector.onEvent(event("界碑被抬到镇公所，下游农户围了上来", "{\"threadId\":5}", 72L));
        verify(threadService).close(5L, 3L);
        verify(publishPort).publish(any(), eq(7L), any());
        verify(injector).closeGoal(eq(7L), eq(thread), eq(beat), eq(3L));
        assertTrue(beat.getEvidenceEventIds().contains("2"));
    }

    @Test
    @DisplayName("节拍自己发布的 narrative 事件不算证据")
    void ignoresOwnBeatEvents() {
        collector.onEvent(event("节拍事件", "{\"threadId\":5}", 72L, "narrative"));
        verify(beats, never()).findByProjectIdAndGameDayAndStatusIn(anyLong(), anyLong(), any());
    }

    /**
     * D-04: a two-keyword payoff condition needs both hits.
     *
     * <p>Live run evidence: the line "上游争水的事" closed 23 seconds after its beat was injected,
     * paid off by an ordinary event that merely mentioned 分水, and a closed line cannot carry a hook
     * into the next day - which is why every day ended with {@code hooks=0}.</p>
     */
    @Test
    @DisplayName("D-04：两条关键词的收束条件只命中一条 → 只回填证据，不收束")
    void singleKeywordHitOnTwoKeywordPayoffDoesNotClose() {
        NarrativeBeat beat = beat("界碑,镇公所");
        when(beats.findByProjectIdAndGameDayAndStatusIn(eq(7L), eq(3L), any())).thenReturn(List.of(beat));

        collector.onEvent(event("界碑附近有人议论分水的事", "{\"threadId\":5}", 72L));

        verify(threadService, never()).close(anyLong(), anyLong());
        assertEquals("2", beat.getEvidenceEventIds(), "证据仍要回填，供下一次编排参考");
    }

    /**
     * D-04: evidence that already existed when the beat was planned cannot be its payoff.
     */
    @Test
    @DisplayName("D-04：先于节拍存在的事件不能兑现收束条件（事件 ID 早于节拍）")
    void evidencePredatingTheBeatCannotPayOff() {
        NarrativeBeat beat = beat("界碑,镇公所");
        beat.setEventId(99L);
        when(beats.findByProjectIdAndGameDayAndStatusIn(eq(7L), eq(3L), any())).thenReturn(List.of(beat));

        collector.onEvent(event("界碑被抬到镇公所，下游农户围了上来", "{\"threadId\":5}", 72L));

        verify(threadService, never()).close(anyLong(), anyLong());
    }

    /**
     * D-06: the event that satisfies the payoff is often a ledger row; the climax copy must not be one.
     */
    @Test
    @DisplayName("D-06：账本行触发收束时，高潮正文写线索转折而不是数值账本")
    void climaxBodyPrefersTheLinesTurnOverALedgerRow() {
        NarrativeBeat beat = beat("好感,信任");
        beat.setTurnHint("他把分水册子摊在桌上，等人先开口");
        when(beats.findByProjectIdAndGameDayAndStatusIn(eq(7L), eq(3L), any())).thenReturn(List.of(beat));
        when(threadService.close(anyLong(), anyLong())).thenReturn(true);
        NarrativeThread thread = new NarrativeThread();
        thread.setId(5L);
        thread.setTitle("分水之争");
        when(threadService.thread(7L, 5L)).thenReturn(thread);

        collector.onEvent(event("好感 17→27（累计 Δ10，5 次往来），信任 0→3", "{\"threadId\":5}", 72L, "relation"));

        org.mockito.ArgumentCaptor<com.holzyn.actor.shared.dto.world.WorldEventCommand> published =
                org.mockito.ArgumentCaptor.forClass(com.holzyn.actor.shared.dto.world.WorldEventCommand.class);
        verify(publishPort).publish(any(), eq(7L), published.capture());
        String body = published.getValue().content();
        assertTrue(body.contains("他把分水册子摊在桌上"), "收束正文应是场景句：" + body);
        assertFalse(body.contains("Δ10"), "不得把好感/信任账本行当结局：" + body);
    }

    @Test
    @DisplayName("已收束的线不再重复收束（close 返回 false 时不写收束事件）")
    void doesNotPublishClimaxTwice() {
        NarrativeBeat beat = beat("界碑");
        when(beats.findByProjectIdAndGameDayAndStatusIn(eq(7L), eq(3L), any())).thenReturn(List.of(beat));
        when(threadService.close(anyLong(), anyLong())).thenReturn(false);

        collector.onEvent(event("界碑倒了", "{\"threadId\":5}", 72L));

        verify(publishPort, never()).publish(any(), anyLong(), any());
    }

    private static NarrativeBeat beat(String payoff) {
        NarrativeBeat beat = new NarrativeBeat();
        beat.setId(1L);
        beat.setProjectId(7L);
        beat.setThreadId(5L);
        beat.setGameDay(3L);
        beat.setBeatType(NarrativeBeat.TYPE_ESCALATE);
        beat.setIntent("清淤");
        beat.setPayoffCondition(payoff);
        beat.setStatus(NarrativeBeat.STATUS_INJECTED);
        beat.setEventId(1L);
        return beat;
    }

    private static WorldEventView event(String content, String payload, long gameHour) {
        return event(content, payload, gameHour, "event");
    }

    private static WorldEventView event(String content, String payload, long gameHour, String kind) {
        return new WorldEventView(2L, 7L, kind, "engine", "global", "闸口动了", content, payload,
                List.of("npc:1"), null, null, 4, gameHour, "key", null, null, null, null, null, 0, null);
    }

    @Test
    @DisplayName("结算：当日无节拍时直接返回，不读事件")
    void settleWithoutBeatsDoesNothing() {
        when(beats.findByProjectIdAndGameDayOrderByIdAsc(7L, 3L)).thenReturn(List.of());
        collector.settle(7L, 3L);
        verify(beats, never()).findByProjectIdAndGameDayAndStatusIn(anyLong(), anyLong(), any());
    }
}

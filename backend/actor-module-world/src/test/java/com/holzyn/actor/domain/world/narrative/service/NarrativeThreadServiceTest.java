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
import com.holzyn.actor.domain.world.narrative.model.NarrativeCandidate;
import com.holzyn.actor.domain.world.narrative.model.ScoredCandidate;
import com.holzyn.actor.domain.world.narrative.repository.NarrativeBeatRepository;
import com.holzyn.actor.domain.world.narrative.repository.NarrativeThreadRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Selection and the thread state machine: deterministic, explainable, idempotent.
 */
class NarrativeThreadServiceTest {

    private NarrativeThreadRepository threads;
    private NarrativeBeatRepository beats;
    private NarrativeCandidateSources sources;
    private NarrativeThreadService service;

    @BeforeEach
    void setUp() {
        threads = mock(NarrativeThreadRepository.class);
        beats = mock(NarrativeBeatRepository.class);
        sources = mock(NarrativeCandidateSources.class);
        service = new NarrativeThreadService(threads, beats, sources, new NarrativeProperties());
        when(threads.save(any(NarrativeThread.class))).thenAnswer(invocation -> {
            NarrativeThread thread = invocation.getArgument(0);
            if (thread.getId() == null) {
                thread.setId(100L);
            }
            return thread;
        });
    }

    @Test
    @DisplayName("空世界：没有任何候选也能在当日建出一条主线")
    void createsFallbackThreadInEmptyWorld() {
        when(threads.findByProjectIdAndStatusInOrderBySalienceDesc(anyLong(), any())).thenReturn(List.of());
        when(sources.gather(anyLong(), anyLong(), any(), anyInt())).thenReturn(List.of());
        when(threads.findFirstByProjectIdAndStartDayAndTitle(anyLong(), anyLong(), any())).thenReturn(Optional.empty());

        NarrativeThreadService.Selection selection = service.selectOrCreate(7L, 3L);

        assertTrue(selection.created());
        assertEquals(1, selection.thread().getMainFlag());
        assertEquals("镇上的暗流", selection.thread().getTitle());
        assertEquals(3L, selection.thread().getStartDay());
    }

    @Test
    @DisplayName("候选标题清洗：去掉列表符号与世界设定的小节名前缀")
    void cleanTitleStripsStructure() {
        assertEquals("春汛迟来，盐船争渡，落雁渡的日常",
                NarrativeThreadService.cleanTitle("- 时空地理：春汛迟来，盐船争渡，落雁渡的日常"));
        assertEquals("渠口的旧账", NarrativeThreadService.cleanTitle("1. 渠口的旧账"));
        assertEquals("丹峰云炉殿", NarrativeThreadService.cleanTitle("③丹峰云炉殿：峰主闭关，丹房试火，炉殿众人各怀心思"));
        assertEquals("渠口的旧账", NarrativeThreadService.cleanTitle("第三章 渠口的旧账"));
        assertEquals("渠口的旧账", NarrativeThreadService.cleanTitle("（二）渠口的旧账"));
        assertEquals("镇上的一桩旧事", NarrativeThreadService.cleanTitle("   "));
    }

    @Test
    @DisplayName("DEF-WLD-033：前情清洗去掉编号、重复标题与旧标题片段")
    void cleanPremiseDropsLegacyHeadingEcho() {
        assertEquals("峰主闭关，丹房试火，炉殿众人各怀心思",
                NarrativeThreadService.cleanPremise(
                        "③丹峰云炉殿：峰主闭关，丹房试火，炉殿众人各怀心思", "丹峰云炉殿"));
        assertEquals("", NarrativeThreadService.cleanPremise("③丹峰云炉殿", "丹峰云炉殿"));
        assertEquals("上游筑坝，下游断水",
                NarrativeThreadService.cleanPremise("上游筑坝，下游断水", "分水之争"));
        assertEquals("", NarrativeThreadService.cleanPremise("   ", "分水之争"));
    }

    @Test
    @DisplayName("DEF-WLD-033：新建主线落库的 premise 不再带有编号与重复标题")
    void createFromStoresCleanPremise() {
        when(threads.findByProjectIdAndStatusInOrderBySalienceDesc(anyLong(), any())).thenReturn(List.of());
        NarrativeCandidate candidate = NarrativeCandidate.fresh(
                "③丹峰云炉殿：峰主闭关，丹房试火，炉殿众人各怀心思",
                "③丹峰云炉殿：峰主闭关，丹房试火，炉殿众人各怀心思", null,
                NarrativeThread.ORIGIN_SEED, 30, List.of(), null, null);
        when(sources.gather(anyLong(), anyLong(), any(), anyInt())).thenReturn(List.of(candidate));
        when(threads.findFirstByProjectIdAndStartDayAndTitle(anyLong(), anyLong(), any())).thenReturn(Optional.empty());

        service.selectOrCreate(7L, 4L);

        ArgumentCaptor<NarrativeThread> saved = ArgumentCaptor.forClass(NarrativeThread.class);
        verify(threads).save(saved.capture());
        assertEquals("丹峰云炉殿", saved.getValue().getTitle());
        assertEquals("峰主闭关，丹房试火，炉殿众人各怀心思", saved.getValue().getPremise());
    }

    @Test
    @DisplayName("DEF-WLD-033：落库稿件仅有旧标题时用清洗后的标题兜底，不写回长标题")
    void createFromFallsBackToCleanTitleWhenPremiseWasOnlyHeading() {
        when(threads.findByProjectIdAndStatusInOrderBySalienceDesc(anyLong(), any())).thenReturn(List.of());
        NarrativeCandidate candidate = NarrativeCandidate.fresh(
                "③丹峰云炉殿", "③丹峰云炉殿", null,
                NarrativeThread.ORIGIN_SEED, 30, List.of(), null, null);
        when(sources.gather(anyLong(), anyLong(), any(), anyInt())).thenReturn(List.of(candidate));
        when(threads.findFirstByProjectIdAndStartDayAndTitle(anyLong(), anyLong(), any())).thenReturn(Optional.empty());

        service.selectOrCreate(7L, 4L);

        ArgumentCaptor<NarrativeThread> saved = ArgumentCaptor.forClass(NarrativeThread.class);
        verify(threads).save(saved.capture());
        assertEquals("丹峰云炉殿", saved.getValue().getTitle());
        assertEquals("丹峰云炉殿", saved.getValue().getPremise());
    }

    @Test
    @DisplayName("延续加分只给当前非停滞主线，新线仍可凭明显高分替换")
    void continuityBonusAppliesOnlyToCurrentMainLine() {
        NarrativeThread main = thread(42L, 3L);
        main.setMainFlag(1);
        NarrativeThread old = thread(43L, 3L);
        old.setMainFlag(0);
        when(threads.findByProjectIdAndStatusInOrderBySalienceDesc(anyLong(), any())).thenReturn(List.of(main, old));
        NarrativeCandidate continuation = new NarrativeCandidate("炉殿旧约", "前情", null,
                NarrativeThread.ORIGIN_OPEN_THREAD, 35, List.of("npc:1"), null, null, 42L, 1L, 4L);
        NarrativeCandidate oldLine = new NarrativeCandidate("海上旧事", "前情", null,
                NarrativeThread.ORIGIN_OPEN_THREAD, 35, List.of("npc:2"), null, null, 43L, 1L, 4L);
        NarrativeCandidate fresh = NarrativeCandidate.fresh("秋雨换线", "前情", null,
                NarrativeThread.ORIGIN_WORLD_EVENT, 37, List.of("npc:3"), null, null);
        when(sources.gather(anyLong(), anyLong(), any(), anyInt())).thenReturn(List.of(continuation, oldLine, fresh));
        when(threads.findByProjectIdOrderByStartDayDescIdDesc(7L)).thenReturn(List.of());
        when(threads.save(any(NarrativeThread.class))).thenAnswer(inv -> inv.getArgument(0));

        NarrativeThreadService.Selection selection = service.selectOrCreate(7L, 4L);

        assertEquals(42L, selection.thread().getId());
        assertEquals(48, selection.ranked().get(0).score());
        assertTrue(selection.ranked().get(0).reason().contains("延续10"));
    }

    @Test
    @DisplayName("新线明显更高分时可以替换当前主线")
    void clearlyHigherNewLineReplacesCurrentMain() {
        NarrativeThread main = thread(42L, 3L);
        main.setMainFlag(1);
        when(threads.findByProjectIdAndStatusInOrderBySalienceDesc(anyLong(), any())).thenReturn(List.of(main));
        NarrativeCandidate continuation = new NarrativeCandidate("炉殿旧约", "前情", null,
                NarrativeThread.ORIGIN_OPEN_THREAD, 35, List.of("npc:1"), null, null, 42L, 1L, 4L);
        NarrativeCandidate fresh = NarrativeCandidate.fresh("秋雨换线", "前情", null,
                NarrativeThread.ORIGIN_WORLD_EVENT, 50, List.of("npc:3"), null, null);
        when(sources.gather(anyLong(), anyLong(), any(), anyInt())).thenReturn(List.of(continuation, fresh));
        when(threads.findByProjectIdOrderByStartDayDescIdDesc(7L)).thenReturn(List.of());
        when(threads.findFirstByProjectIdAndStartDayAndTitle(anyLong(), anyLong(), any())).thenReturn(Optional.empty());

        NarrativeThreadService.Selection selection = service.selectOrCreate(7L, 4L);

        assertEquals("秋雨换线", selection.thread().getTitle());
        assertTrue(selection.created());
    }

    @Test
    @DisplayName("现有主线候选不被最近标题过滤，只有新候选同名时才让位")
    void recentTitleFilterOnlyAffectsNewCandidates() {
        NarrativeThread main = thread(42L, 3L);
        main.setTitle("炉殿旧约");
        main.setMainFlag(1);
        when(threads.findByProjectIdAndStatusInOrderBySalienceDesc(anyLong(), any())).thenReturn(List.of(main));
        NarrativeCandidate continuation = new NarrativeCandidate("炉殿旧约", "前情", null,
                NarrativeThread.ORIGIN_OPEN_THREAD, 35, List.of("npc:1"), null, null, 42L, 1L, 4L);
        NarrativeCandidate newSame = NarrativeCandidate.fresh("炉殿旧约", "前情", null,
                NarrativeThread.ORIGIN_SEED, 50, List.of(), null, null);
        NarrativeCandidate fresh = NarrativeCandidate.fresh("东码头新税", "前情", null,
                NarrativeThread.ORIGIN_WORLD_EVENT, 30, List.of("npc:2"), null, null);
        when(sources.gather(anyLong(), anyLong(), any(), anyInt())).thenReturn(List.of(continuation, newSame, fresh));
        when(threads.findByProjectIdOrderByStartDayDescIdDesc(7L)).thenReturn(List.of(main));

        NarrativeThreadService.Selection selection = service.selectOrCreate(7L, 4L);

        assertEquals(42L, selection.thread().getId());
        assertEquals("炉殿旧约", selection.thread().getTitle());
        assertFalse(selection.ranked().stream().anyMatch(s -> s.candidate().threadId() == null
                && "炉殿旧约".equals(s.candidate().title())));
    }

    @Test
    @DisplayName("已有主线且当日已有节拍：重复 tick 不再建线、不再写库")
    void repeatedTickKeepsSameThread() {
        NarrativeThread thread = thread(42L, 3L);
        thread.setMainFlag(1);
        when(threads.findByProjectIdAndStatusInOrderBySalienceDesc(anyLong(), any())).thenReturn(List.of(thread));
        NarrativeBeat beat = new NarrativeBeat();
        beat.setId(9L);
        when(beats.findFirstByProjectIdAndGameDayAndThreadId(7L, 3L, 42L)).thenReturn(Optional.of(beat));

        NarrativeThreadService.Selection selection = service.selectOrCreate(7L, 3L);

        assertEquals(42L, selection.thread().getId());
        assertFalse(selection.created());
        verify(threads, never()).save(any());
    }

    @Test
    @DisplayName("打分：参与人数 ×3，停滞线扣 15 分且原因可读")
    void scoresParticipantsAndStallPenalty() {
        NarrativeCandidate stalled = new NarrativeCandidate("旧债", "前情", null,
                NarrativeThread.ORIGIN_OPEN_THREAD, 40, List.of("npc:1", "npc:2"), null, null,
                5L, 6L, 1L);
        NarrativeCandidate fresh = NarrativeCandidate.fresh("新事", "前情", null,
                NarrativeThread.ORIGIN_WORLD_EVENT, 30, List.of("npc:3"), null, null);

        List<ScoredCandidate> ranked = service.score(List.of(stalled, fresh), 5L);

        assertEquals(33, ranked.get(0).score());
        assertEquals("基础30+参与3=33", ranked.get(0).reason());
        assertEquals(31, ranked.get(1).score());
        assertTrue(ranked.get(1).reason().contains("停滞15"));
    }

    @Test
    @DisplayName("选线：最高分候选胜出并落成主线")
    void picksHighestScore() {
        when(threads.findByProjectIdAndStatusInOrderBySalienceDesc(anyLong(), any())).thenReturn(List.of());
        NarrativeCandidate first = NarrativeCandidate.fresh("分水之争", "上游筑坝", "下游断水",
                NarrativeThread.ORIGIN_SEED, 35, List.of("npc:1", "npc:2"), null, null);
        NarrativeCandidate second = NarrativeCandidate.fresh("送活鲤", "承诺未兑现", null,
                NarrativeThread.ORIGIN_PROMISE, 30, List.of(), null, null);
        when(sources.gather(anyLong(), anyLong(), any(), anyInt())).thenReturn(List.of(first, second));
        when(threads.findFirstByProjectIdAndStartDayAndTitle(anyLong(), anyLong(), any())).thenReturn(Optional.empty());

        NarrativeThreadService.Selection selection = service.selectOrCreate(7L, 4L);

        ArgumentCaptor<NarrativeThread> saved = ArgumentCaptor.forClass(NarrativeThread.class);
        verify(threads).save(saved.capture());
        assertEquals("分水之争", saved.getValue().getTitle());
        assertEquals(1, saved.getValue().getMainFlag());
        assertEquals(41.0d, saved.getValue().getSalience(), 0.001d);
        assertEquals(41, selection.ranked().get(0).score());
    }

    @Test
    @DisplayName("结算：两日无证据的线转 stalled，超过归档天数转 archived")
    void settlesStalledAndArchived() {
        NarrativeThread silent = thread(1L, 1L);
        silent.setLastEvidenceDay(1L);
        silent.setMainFlag(1);
        NarrativeThread stale = thread(2L, 0L);
        stale.setLastEvidenceDay(0L);
        stale.setStatus(NarrativeThread.STATUS_STALLED);
        when(threads.findByProjectIdAndStatusInOrderBySalienceDesc(anyLong(), any())).thenReturn(List.of(silent));
        when(threads.findByProjectIdAndStatusOrderByStartDayDescIdDesc(7L, NarrativeThread.STATUS_STALLED))
                .thenReturn(List.of(stale));

        int changed = service.settle(7L, 10L);

        assertEquals(2, changed);
        assertEquals(NarrativeThread.STATUS_STALLED, silent.getStatus());
        assertEquals(0, silent.getMainFlag(), "转 stalled 时必须同时失去主线标记");
        assertEquals(NarrativeThread.STATUS_ARCHIVED, stale.getStatus());
    }

    @Test
    @DisplayName("DEF-WLD-034：选线切换时清除包括停滞与归档在内的全部旧主线")
    void selectionClearsMainFlagsOutsideLiveSet() {
        NarrativeThread old = thread(42L, 3L);
        old.setMainFlag(1);
        NarrativeThread stalled = thread(43L, 2L);
        stalled.setStatus(NarrativeThread.STATUS_STALLED);
        stalled.setMainFlag(1);
        NarrativeThread archived = thread(44L, 1L);
        archived.setStatus(NarrativeThread.STATUS_ARCHIVED);
        archived.setMainFlag(1);
        when(threads.findByProjectIdAndStatusInOrderBySalienceDesc(anyLong(), any())).thenReturn(List.of(old));
        when(threads.findByProjectIdOrderByStartDayDescIdDesc(7L)).thenReturn(List.of(old, stalled, archived));
        NarrativeCandidate fresh = NarrativeCandidate.fresh("秋雨换线", "前情", null,
                NarrativeThread.ORIGIN_WORLD_EVENT, 50, List.of("npc:3"), null, null);
        when(sources.gather(anyLong(), anyLong(), any(), anyInt())).thenReturn(List.of(fresh));
        when(threads.findFirstByProjectIdAndStartDayAndTitle(anyLong(), anyLong(), any())).thenReturn(Optional.empty());

        NarrativeThreadService.Selection selection = service.selectOrCreate(7L, 4L);

        assertEquals("秋雨换线", selection.thread().getTitle());
        assertEquals(1, selection.thread().getMainFlag());
        assertEquals(0, old.getMainFlag());
        assertEquals(0, stalled.getMainFlag());
        assertEquals(0, archived.getMainFlag());
    }

    @Test
    @DisplayName("DEF-WLD-034：幂等命中时也修复历史遗留的重复主线")
    void repeatedTickRepairsDuplicateMainFlags() {
        NarrativeThread chosen = thread(42L, 3L);
        chosen.setMainFlag(1);
        NarrativeThread stale = thread(43L, 1L);
        stale.setStatus(NarrativeThread.STATUS_STALLED);
        stale.setMainFlag(1);
        when(threads.findByProjectIdAndStatusInOrderBySalienceDesc(anyLong(), any())).thenReturn(List.of(chosen));
        NarrativeBeat beat = new NarrativeBeat();
        beat.setId(9L);
        when(beats.findFirstByProjectIdAndGameDayAndThreadId(7L, 3L, 42L)).thenReturn(Optional.of(beat));
        when(threads.findByProjectIdOrderByStartDayDescIdDesc(7L)).thenReturn(List.of(chosen, stale));

        NarrativeThreadService.Selection selection = service.selectOrCreate(7L, 3L);

        assertEquals(42L, selection.thread().getId());
        assertEquals(1, chosen.getMainFlag());
        assertEquals(0, stale.getMainFlag());
        verify(threads, never()).save(any());
    }

    @Test
    @DisplayName("DEF-WLD-034：停滞后被转折拍回活的旧线不得自行恢复主线标记")
    void revivingStalledThreadDoesNotRestoreMainFlag() {
        NarrativeThread stalled = thread(45L, 1L);
        stalled.setStatus(NarrativeThread.STATUS_STALLED);
        stalled.setMainFlag(1);
        when(threads.findById(45L)).thenReturn(Optional.of(stalled));

        service.markTurning(45L, 8L);

        assertEquals(NarrativeThread.STATUS_TURNING, stalled.getStatus());
        assertEquals(0, stalled.getMainFlag());
    }

    @Test
    @DisplayName("证据回填把 open 推进到 escalating 并刷新最后证据日")
    void recordsEvidence() {
        NarrativeThread thread = thread(3L, 2L);
        when(threads.findById(3L)).thenReturn(Optional.of(thread));

        service.recordEvidence(3L, 5L);

        assertEquals(NarrativeThread.STATUS_ESCALATING, thread.getStatus());
        assertEquals(5L, thread.getLastEvidenceDay());
    }

    /**
     * D-05: a title used inside the recent window must not win again tomorrow.
     *
     * <p>Live run evidence: day 1 and day 2 both opened with "上游争水的事，传到镇上就成了要械斗",
     * because seeds score every day the same way. The higher-scoring repeat now yields to a fresh line.</p>
     */
    @Test
    @DisplayName("D-05：近窗同名候选让位，避免次日重建同名线索")
    void deprioritisesTitleUsedInsideRecentWindow() {
        when(threads.findByProjectIdAndStatusInOrderBySalienceDesc(anyLong(), any())).thenReturn(List.of());
        NarrativeCandidate repeated = NarrativeCandidate.fresh("上游争水的事，传到镇上就成了要械斗", "前情",
                null, NarrativeThread.ORIGIN_SEED, 45, List.of("npc:1", "npc:2"), null, null);
        NarrativeCandidate fresh = NarrativeCandidate.fresh("盐仓换了新掌柜", "前情", null,
                NarrativeThread.ORIGIN_WORLD_EVENT, 30, List.of("npc:3"), null, null);
        when(sources.gather(anyLong(), anyLong(), any(), anyInt())).thenReturn(List.of(repeated, fresh));
        when(threads.findFirstByProjectIdAndStartDayAndTitle(anyLong(), anyLong(), any())).thenReturn(Optional.empty());
        NarrativeThread yesterday = thread(9L, 3L);
        yesterday.setTitle("上游争水的事，传到镇上就成了要械斗");
        when(threads.findByProjectIdOrderByStartDayDescIdDesc(7L)).thenReturn(List.of(yesterday));

        NarrativeThreadService.Selection selection = service.selectOrCreate(7L, 4L);

        assertEquals("盐仓换了新掌柜", selection.thread().getTitle(), "45 分的同名候选让位给 30 分的新候选");
        assertEquals(1, selection.ranked().size(), "同名候选已被剔除");
        assertEquals(33, selection.ranked().get(0).score(), "保留候选得分 30+参与3");
    }

    @Test
    @DisplayName("收束：closed 线不重复收束，目标日固定为收束当日")
    void closesOnce() {
        NarrativeThread thread = thread(4L, 2L);
        thread.setStatus(NarrativeThread.STATUS_OPEN);
        when(threads.findById(4L)).thenReturn(Optional.of(thread));

        assertTrue(service.close(4L, 6L));
        assertEquals(NarrativeThread.STATUS_CLOSED, thread.getStatus());
        assertEquals(6L, thread.getTargetDay());
        assertFalse(service.close(4L, 7L));
    }

    private static NarrativeThread thread(long id, long startDay) {
        NarrativeThread thread = new NarrativeThread();
        thread.setId(id);
        thread.setProjectId(7L);
        thread.setStartDay(startDay);
        thread.setTitle("线" + id);
        thread.setPremise("前情" + id);
        return thread;
    }
}

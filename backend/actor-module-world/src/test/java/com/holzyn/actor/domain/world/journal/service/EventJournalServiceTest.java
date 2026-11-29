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

package com.holzyn.actor.domain.world.journal.service;

import com.holzyn.actor.domain.world.journal.entity.ActorSimJournal;
import com.holzyn.actor.domain.world.journal.repository.ActorSimJournalRepository;
import com.holzyn.actor.shared.kernel.EventJournal;
import com.holzyn.actor.shared.kernel.JournalEntry;
import com.holzyn.actor.shared.kernel.JournalStats;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Pageable;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import com.holzyn.actor.domain.world.journal.service.EventJournalService;

/**
 * 账本实现（R4a-A3）的单元测试：落库映射、去重、fail-open、载荷截断、回放、水位、保留。
 *
 * <p><b>为什么这几条必须有用例</b>：账本的四条承诺全是<b>负向</b>的——「重复不会多一行」
 * 「写失败不会把业务带走」「回放只读不写」「保留不会删到今天的数据」。它们在正常路径上
 * 完全看不出来，失效的方式又都很安静：多一行只会让回放播两遍，写失败被吞只会让账本悄悄变薄。
 * 所以每条承诺都得有一个会红的断言。</p>
 *
 * <p><b>为什么不用真库</b>：本类只用 mock 仓储测「实现做了什么决定」（映射、钳制、降级）；
 * 「写入是否跟着调用方事务回滚」是事务语义，必须真库证明，见 {@code JournalRollbackTest}。
 * 一个测试类里混两种口径，失败时看不出是逻辑错还是环境错。</p>
 */
class EventJournalServiceTest {

    private static final long PROJECT_ID = 7L;

    private ActorSimJournalRepository repository;

    private EventJournalService service;

    @BeforeEach
    void setUp() {
        repository = mock(ActorSimJournalRepository.class);
        service = service(true, 30, 200_000, 32_768, 5_000);
    }

    /**
     * 构造被测实现。
     *
     * @param enabled 总开关
     *
     * @param retentionDays 保留天数
     *
     * @param maxRows 单世界行数上限
     *
     * @param payloadMaxBytes 载荷字节上限
     *
     * @param replayMaxRows 回放条数上限
     *
     * @return 账本实现
     */
    private EventJournalService service(boolean enabled, int retentionDays, int maxRows,
                                        int payloadMaxBytes, int replayMaxRows) {
        return new EventJournalService(repository, enabled, retentionDays, maxRows, payloadMaxBytes, replayMaxRows);
    }

    /** 一条世界事件账本行。 */
    private static JournalEntry worldEntry(String payload) {
        return new JournalEntry(PROJECT_ID, 3600L, EventJournal.SOURCE_WORLD, "action",
                "npc:12", "42", payload, "88", "W:88");
    }

    /** 一条域事件账本行。 */
    private static JournalEntry domainEntry(String payload) {
        return new JournalEntry(PROJECT_ID, 7200L, EventJournal.SOURCE_DOMAIN, "ActivityChanged",
                null, null, payload, null, "D:ActivityChanged:7:7200:-:abcdef0123456789");
    }

    /** 已落账的实体行（回放/水位打桩用）。 */
    private static ActorSimJournal row(long id, long gameSecond, String source, String type) {
        ActorSimJournal row = new ActorSimJournal();
        row.setId(id);
        row.setProjectId(PROJECT_ID);
        row.setGameSecond(gameSecond);
        row.setSource(source);
        row.setEventType(type);
        row.setAggregateRef("npc:12");
        row.setCorrelationId("42");
        row.setPayloadJson("{}");
        row.setSourceRef(String.valueOf(id));
        row.setDedupeKey("W:" + id);
        row.setCreatedAt(LocalDateTime.now());
        return row;
    }

    // ==================== 写 ====================

    @Test
    @DisplayName("开关关闭：append 一次仓储都不碰（零开销承诺）")
    void appendIsNoOpWhenDisabled() {
        service(false, 30, 200_000, 32_768, 5_000).append(worldEntry("{}"));

        verify(repository, never()).save(any());
    }

    @Test
    @DisplayName("落库：契约行按列映射（含 created_at 由实现打戳、去重键原样保留）")
    void appendMapsEntryToEntity() {
        LocalDateTime before = LocalDateTime.now();
        service.append(domainEntry("{\"a\":1}"));

        ArgumentCaptor<ActorSimJournal> captor = ArgumentCaptor.forClass(ActorSimJournal.class);
        verify(repository).save(captor.capture());
        ActorSimJournal saved = captor.getValue();
        assertEquals(PROJECT_ID, saved.getProjectId().longValue());
        assertEquals(7200L, saved.getGameSecond().longValue());
        assertEquals(EventJournal.SOURCE_DOMAIN, saved.getSource());
        assertEquals("ActivityChanged", saved.getEventType());
        assertNull(saved.getAggregateRef(), "域事件没有通用聚合，必须留空而不是猜");
        assertNull(saved.getSourceRef());
        assertEquals("{\"a\":1}", saved.getPayloadJson());
        assertEquals("D:ActivityChanged:7:7200:-:abcdef0123456789", saved.getDedupeKey());
        assertNotNull(saved.getCreatedAt());
        assertFalse(saved.getCreatedAt().isBefore(before), "created_at 由实现取当前真实时刻");
    }

    @Test
    @DisplayName("去重：唯一键冲突被吞掉且<b>不</b>记降级（幂等重发不是故障）")
    void duplicateKeyIsSwallowedWithoutDegrading() {
        when(repository.save(any())).thenThrow(new DataIntegrityViolationException(
                "uk_sim_journal_dedupe", new IllegalStateException("unique index violation")));

        assertDoesNotThrow(() -> service.append(worldEntry("{}")));

        assertFalse(service.degraded(), "幂等重发不该把账本判成降级");
        assertEquals(0L, service.stats(PROJECT_ID).failedAppends());
    }

    @Test
    @DisplayName("fail-open：真故障被吞掉并置降级位（业务方看不到异常）")
    void realFailureDegradesWithoutThrowing() {
        when(repository.save(any())).thenThrow(new IllegalStateException("table missing"));
        when(repository.countByProjectId(PROJECT_ID)).thenReturn(0L);

        assertDoesNotThrow(() -> service.append(worldEntry("{}")));

        assertTrue(service.degraded());
        assertEquals(1L, service.stats(PROJECT_ID).failedAppends());
    }

    @Test
    @DisplayName("空去重键：跳过且不落库（否则去重彻底失效），也不记降级")
    void blankDedupeKeyIsSkipped() {
        JournalEntry bad = new JournalEntry(PROJECT_ID, 1L, EventJournal.SOURCE_WORLD, "action",
                null, null, "{}", null, "  ");

        assertDoesNotThrow(() -> service.append(bad));

        verify(repository, never()).save(any());
        assertFalse(service.degraded());
    }

    @Test
    @DisplayName("载荷超限：换成可解析的截断信封（不把 JSON 从中间切断）")
    void oversizePayloadBecomesParsableEnvelope() {
        EventJournalService small = service(true, 30, 200_000, 1_024, 5_000);
        String huge = "{\"content\":\"" + "汉".repeat(2_000) + "\"}";

        small.append(worldEntry(huge));

        ArgumentCaptor<ActorSimJournal> captor = ArgumentCaptor.forClass(ActorSimJournal.class);
        verify(repository).save(captor.capture());
        String stored = captor.getValue().getPayloadJson();
        assertTrue(stored.length() < huge.length(), "必须真的变小");

        // 关键断言：截断后的文本仍是合法 JSON，且能被解析出「截断过」这个事实
        var tree = new tools.jackson.databind.ObjectMapper().readTree(stored);
        assertTrue(tree.path("truncated").asBoolean(false), "截断信封必须自带 truncated=true：" + stored);
        assertTrue(tree.path("originalBytes").asInt(0) > 1_024);
        assertFalse(tree.path("prefix").asText("").isEmpty());
    }

    @Test
    @DisplayName("未超限的载荷原样保留（不要为了统一形状改写在限额内的数据）")
    void payloadUnderLimitIsUntouched() {
        service.append(worldEntry("{\"content\":\"短\"}"));

        ArgumentCaptor<ActorSimJournal> captor = ArgumentCaptor.forClass(ActorSimJournal.class);
        verify(repository).save(captor.capture());
        assertEquals("{\"content\":\"短\"}", captor.getValue().getPayloadJson());
    }

    // ==================== 回放 ====================

    @Test
    @DisplayName("回放：按仓储返回顺序逐行回调，回调内 replaying()=true、结束后复位")
    void replayWalksRowsAndFlagsThread() {
        when(repository.findByProjectIdAndGameSecondBetweenOrderByGameSecondAscIdAsc(
                eq(PROJECT_ID), eq(100L), eq(200L), any(Pageable.class)))
                .thenReturn(List.of(row(1L, 100L, "WORLD", "action"), row(2L, 200L, "DOMAIN", "ActivityChanged")));
        List<Long> seen = new ArrayList<>();
        List<Boolean> flags = new ArrayList<>();

        service.replay(PROJECT_ID, 100L, 200L, 10, entry -> {
            seen.add(entry.gameSecond());
            flags.add(service.replaying());
        });

        assertEquals(List.of(100L, 200L), seen);
        assertEquals(List.of(true, true), flags);
        assertFalse(service.replaying(), "回调结束后必须复位，否则同线程后续写入会被误判成回放");
        verify(repository, never()).save(any());
    }

    @Test
    @DisplayName("回放条数被钳制到配置上限（调用方要 10 万，只取 5000）")
    void replayLimitIsClamped() {
        EventJournalService capped = service(true, 30, 200_000, 32_768, 5_000);
        when(repository.findByProjectIdAndGameSecondBetweenOrderByGameSecondAscIdAsc(
                anyLong(), anyLong(), anyLong(), any(Pageable.class))).thenReturn(List.of());

        capped.replay(PROJECT_ID, 0L, Long.MAX_VALUE, 100_000, entry -> { });

        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(repository).findByProjectIdAndGameSecondBetweenOrderByGameSecondAscIdAsc(
                anyLong(), anyLong(), anyLong(), captor.capture());
        assertEquals(5_000, captor.getValue().getPageSize());
    }

    @Test
    @DisplayName("回放窗口非法（to < from）：直接返回，不查库")
    void replayRejectsInvertedWindow() {
        service.replay(PROJECT_ID, 500L, 100L, 10, entry -> { });

        verify(repository, never())
                .findByProjectIdAndGameSecondBetweenOrderByGameSecondAscIdAsc(anyLong(), anyLong(), anyLong(), any());
    }

    @Test
    @DisplayName("回放消费者抛异常时 replaying() 也必须复位（不能把线程永久标成回放中）")
    void replayResetsFlagWhenConsumerThrows() {
        when(repository.findByProjectIdAndGameSecondBetweenOrderByGameSecondAscIdAsc(
                anyLong(), anyLong(), anyLong(), any(Pageable.class))).thenReturn(List.of(row(1L, 1L, "WORLD", "a")));

        try {
            service.replay(PROJECT_ID, 0L, 10L, 10, entry -> {
                throw new IllegalStateException("consumer boom");
            });
        } catch (IllegalStateException expected) {
            // 消费者异常不吞：回放工具的断言失败要能被看见
        }

        assertFalse(service.replaying());
    }

    // ==================== 水位 ====================

    @Test
    @DisplayName("水位：总数 + 最早/最晚游戏秒（空账本时水位为 null，不是 0）")
    void statsReportCountAndWatermarks() {
        when(repository.countByProjectId(PROJECT_ID)).thenReturn(3L);
        when(repository.findFirstByProjectIdOrderByGameSecondAscIdAsc(PROJECT_ID))
                .thenReturn(Optional.of(row(1L, 3600L, "WORLD", "a")));
        when(repository.findFirstByProjectIdOrderByGameSecondDescIdDesc(PROJECT_ID))
                .thenReturn(Optional.of(row(3L, 10800L, "WORLD", "a")));

        JournalStats stats = service.stats(PROJECT_ID);

        assertEquals(3L, stats.totalRows());
        assertEquals(3600L, stats.minGameSecond().longValue());
        assertEquals(10800L, stats.maxGameSecond().longValue());
        assertFalse(stats.degraded());
    }

    @Test
    @DisplayName("水位：空账本的水位是 null（0 会被读成「第 0 秒有一条」）")
    void emptyLedgerHasNullWatermarks() {
        when(repository.countByProjectId(PROJECT_ID)).thenReturn(0L);
        when(repository.findFirstByProjectIdOrderByGameSecondAscIdAsc(PROJECT_ID)).thenReturn(Optional.empty());
        when(repository.findFirstByProjectIdOrderByGameSecondDescIdDesc(PROJECT_ID)).thenReturn(Optional.empty());

        JournalStats stats = service.stats(PROJECT_ID);

        assertEquals(0L, stats.totalRows());
        assertNull(stats.minGameSecond());
        assertNull(stats.maxGameSecond());
    }

    @Test
    @DisplayName("水位读取失败（V219 未执行）：按空账本回报，不让运维端点 500")
    void statsFallBackWhenTableMissing() {
        when(repository.countByProjectId(PROJECT_ID)).thenThrow(new IllegalStateException("table not found"));

        JournalStats stats = service.stats(PROJECT_ID);

        assertEquals(0L, stats.totalRows());
        assertNull(stats.minGameSecond());
    }

    // ==================== 保留 ====================

    @Test
    @DisplayName("保留：先按真实时间删超期行，再按单世界上限削最旧一批（每次最多 10%）")
    void maintainDeletesExpiredThenTrimsOversize() {
        EventJournalService capped = service(true, 30, 200, 32_768, 5_000);
        when(repository.deleteCreatedBefore(any(LocalDateTime.class))).thenReturn(5);
        when(repository.distinctProjectIds()).thenReturn(List.of(PROJECT_ID, 9L));
        // 世界 7：超限（250 > 200）→ 删 min(50, 20) = 20 行；世界 9：未超限
        when(repository.countByProjectId(PROJECT_ID)).thenReturn(250L);
        when(repository.countByProjectId(9L)).thenReturn(10L);
        when(repository.findByProjectIdOrderByGameSecondAscIdAsc(eq(PROJECT_ID), any(Pageable.class)))
                .thenReturn(List.of(row(1L, 1L, "WORLD", "a"), row(2L, 2L, "WORLD", "a")));

        int deleted = capped.maintain();

        assertEquals(7, deleted, "5 行超期 + 2 行削峰");
        ArgumentCaptor<LocalDateTime> cutoff = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(repository).deleteCreatedBefore(cutoff.capture());
        assertTrue(cutoff.getValue().isBefore(LocalDateTime.now().minusDays(29)),
                "截断点必须是「现在往前 30 天」，不是游戏时间");
        ArgumentCaptor<Pageable> page = ArgumentCaptor.forClass(Pageable.class);
        verify(repository).findByProjectIdOrderByGameSecondAscIdAsc(eq(PROJECT_ID), page.capture());
        assertEquals(20, page.getValue().getPageSize(), "单次最多削上限的 10%");
    }

    @Test
    @DisplayName("保留：开关关闭时一次都不删（默认不写的人也不该悄悄删）")
    void maintainIsNoOpWhenDisabled() {
        assertEquals(0, service(false, 30, 200_000, 32_768, 5_000).maintain());

        verify(repository, never()).deleteCreatedBefore(any());
        verify(repository, never()).distinctProjectIds();
    }

    @Test
    @DisplayName("保留：0 天/0 行表示不限，不删任何东西")
    void maintainRespectsUnlimitedSettings() {
        when(repository.distinctProjectIds()).thenReturn(List.of());

        assertEquals(0, service(true, 0, 0, 32_768, 5_000).maintain());

        verify(repository, never()).deleteCreatedBefore(any());
    }

    @Test
    @DisplayName("保留：某一步失败被隔离，其余步骤照常（维护不该全有全无）")
    void maintainIsolatesStepFailures() {
        when(repository.deleteCreatedBefore(any(LocalDateTime.class)))
                .thenThrow(new IllegalStateException("delete boom"));
        when(repository.distinctProjectIds()).thenReturn(List.of(PROJECT_ID));
        when(repository.countByProjectId(PROJECT_ID)).thenReturn(10L);

        assertEquals(0, service.maintain());

        verify(repository, times(1)).deleteCreatedBefore(any(LocalDateTime.class));
        verify(repository).distinctProjectIds();
    }
}

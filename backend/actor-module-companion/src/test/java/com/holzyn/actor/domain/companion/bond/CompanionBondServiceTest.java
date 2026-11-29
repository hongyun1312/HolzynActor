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

package com.holzyn.actor.domain.companion.bond;

import com.holzyn.actor.domain.companion.entity.CompanionBond;
import com.holzyn.actor.domain.companion.entity.CompanionBondLog;
import com.holzyn.actor.domain.companion.entity.CompanionProfile;
import com.holzyn.actor.domain.companion.persona.CompanionMemoryService;
import com.holzyn.actor.domain.companion.repository.CompanionBondLogRepository;
import com.holzyn.actor.domain.companion.repository.CompanionBondRepository;
import com.holzyn.actor.domain.companion.repository.CompanionProfileRepository;
import com.holzyn.actor.shared.port.PresenceClockPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 养成的服务端规则：钳制、日上限、阶段跨跃、里程碑门槛。
 *
 * <p>这些规则不能只靠提示词——模型会回 −20，也会在刚认识时说「第一次说想你」。
 * 测试守的是"无论模型给什么，落库的值都在产品允许的范围内"。</p>
 */
class CompanionBondServiceTest {

    private static final long COMPANION_ID = 3L;

    /** 2026-11-28 21:00（她的本地时间，Asia/Shanghai）。 */
    private static final long NOW = LocalDateTime.of(2026, 11, 28, 21, 0)
            .atZone(ZoneId.of("Asia/Shanghai")).toInstant().toEpochMilli();

    private CompanionProfileRepository profiles;
    private CompanionBondRepository bonds;
    private CompanionBondLogRepository logs;
    private CompanionMemoryService memories;
    private PresenceClockPort clock;
    private CompanionBondService service;

    /** 模拟数据库里那一行（save 之后下一次 find 要能读到）。 */
    private final CompanionBond[] stored = new CompanionBond[1];

    @BeforeEach
    void setUp() {
        profiles = mock(CompanionProfileRepository.class);
        bonds = mock(CompanionBondRepository.class);
        logs = mock(CompanionBondLogRepository.class);
        memories = mock(CompanionMemoryService.class);
        clock = mock(PresenceClockPort.class);

        CompanionProfile profile = new CompanionProfile();
        profile.setId(COMPANION_ID);
        profile.setName("鲸鲸");
        profile.setTimezone("Asia/Shanghai");
        profile.setCreatedAt(LocalDateTime.of(2026, 11, 26, 20, 0));
        when(profiles.findById(COMPANION_ID)).thenReturn(Optional.of(profile));
        when(clock.localDayOf(anyString(), anyLong())).thenReturn(LocalDate.of(2026, 11, 28));
        when(clock.nowEpochMilli()).thenReturn(NOW);

        when(bonds.findByCompanionId(COMPANION_ID)).thenAnswer(invocation -> Optional.ofNullable(stored[0]));
        when(bonds.save(any(CompanionBond.class))).thenAnswer(invocation -> {
            CompanionBond saved = invocation.getArgument(0);
            stored[0] = saved;
            return saved;
        });
        // 默认：她已经记住了三件事（「第一次被记住」的证据门槛在这条基线上是满足的）
        when(memories.count(COMPANION_ID)).thenReturn(3L);

        service = new CompanionBondService(profiles, bonds, logs, memories, clock);
    }

    @Test
    @DisplayName("阶段阈值：19/20、44/45、69/70、89/90 各跨一级")
    void stageThresholds() {
        assertEquals("初识", CompanionBondStages.of(0));
        assertEquals("初识", CompanionBondStages.of(19));
        assertEquals("熟络", CompanionBondStages.of(20));
        assertEquals("熟络", CompanionBondStages.of(44));
        assertEquals("亲近", CompanionBondStages.of(45));
        assertEquals("亲密", CompanionBondStages.of(70));
        assertEquals("知己", CompanionBondStages.of(90));
        assertEquals("知己", CompanionBondStages.of(100));
        assertEquals("", CompanionBondStages.nextOf(95));
        assertEquals(45, CompanionBondStages.nextThreshold(30));
    }

    @Test
    @DisplayName("规则兜底：被夸 +1、被凶 −2、长倾诉 +1 默契")
    void rulesFallback() {
        assertEquals(1, CompanionBondRules.judge("你今天真好看，谢谢你").intimacyDelta());
        assertEquals(-2, CompanionBondRules.judge("烦死了，别烦我").intimacyDelta());
        CompanionBondRules.Verdict share = CompanionBondRules.judge(
                "今天开会被领导当众说了一顿，回来路上一直在想是不是自己真的不适合这行，越想越难受");
        assertEquals(1, share.rapportDelta());
        assertFalse(CompanionBondRules.judge("在吗").changed());
    }

    @Test
    @DisplayName("单轮钳制：模型给 +99 只落 +4，给 −99 只落 −6")
    void clampsPerTurn() {
        CompanionBondService.Result up = service.apply(COMPANION_ID, NOW, 99, 99, null, "", 1L,
                CompanionBondLog.SOURCE_CHAT);
        assertEquals(4, up.intimacy());
        assertEquals(3, up.rapport());

        CompanionBondService.Result down = service.apply(COMPANION_ID, NOW, -99, -99, null, "", 2L,
                CompanionBondLog.SOURCE_CHAT);
        assertEquals(0, down.intimacy());
        assertEquals(0, down.rapport());
    }

    @Test
    @DisplayName("单日上限：三轮各 +4 只累计到 12，第四轮被截断并留痕")
    void dailyCapTruncates() {
        for (int i = 0; i < 3; i++) {
            service.apply(COMPANION_ID, NOW, 4, 0, null, "", (long) i, CompanionBondLog.SOURCE_CHAT);
        }
        CompanionBondService.Result fourth = service.apply(COMPANION_ID, NOW, 4, 0, null, "", 9L,
                CompanionBondLog.SOURCE_CHAT);
        assertEquals(12, fourth.intimacy());
        assertTrue(fourth.truncated(), "第四轮应被日上限截断");
        assertTrue(fourth.changed(), "被截断也要落一行痕迹，而不是静默返回");
    }

    @Test
    @DisplayName("阶段跨跃：18 + 4 = 22，结果里带回旧阶段与新阶段")
    void stageCrossing() {
        seed(18, 5);
        CompanionBondService.Result result = service.apply(COMPANION_ID, NOW, 4, 0, null, "他夸我了", 7L,
                CompanionBondLog.SOURCE_CHAT);
        assertEquals(22, result.intimacy());
        assertEquals("初识", result.beforeStage());
        assertEquals("熟络", result.stage());
        assertTrue(result.stageChanged());
    }

    @Test
    @DisplayName("里程碑按事件解锁：初识阶段发生「第一次说想你」也要解锁")
    void milestoneUnlocksOnEvent() {
        seed(10, 0);
        CompanionBondService.Result early = service.apply(COMPANION_ID, NOW, 2, 0, "first_miss", "想你了", 1L,
                CompanionBondLog.SOURCE_CHAT);
        assertEquals("first_miss", early.milestone(), "事件发生即解锁，不再被关系阶段卡住");
    }

    @Test
    @DisplayName("「第一次被记住」要有记忆作证据：她一件事都没记住时不解锁")
    void milestoneNeedsMemoryEvidence() {
        when(memories.count(COMPANION_ID)).thenReturn(0L);
        seed(10, 0);
        CompanionBondService.Result empty = service.apply(COMPANION_ID, NOW, 2, 0, "first_remembered",
                "他记得团子", 1L, CompanionBondLog.SOURCE_CHAT);
        assertNull(empty.milestone(), "没有任何记忆时，「他记得」只能是模型编的");

        when(memories.count(COMPANION_ID)).thenReturn(2L);
        seed(10, 0);
        CompanionBondService.Result real = service.apply(COMPANION_ID, NOW, 2, 0, "first_remembered",
                "他记得我说过的猫", 2L, CompanionBondLog.SOURCE_CHAT);
        assertEquals("first_remembered", real.milestone());
    }

    @Test
    @DisplayName("流水记下模型的原始提议：提议 +99 也留 99，与生效值可区分")
    void logKeepsProposedValues() {
        ArgumentCaptor<CompanionBondLog> captor = ArgumentCaptor.forClass(CompanionBondLog.class);
        service.apply(COMPANION_ID, NOW, 99, 99, null, "", 1L, CompanionBondLog.SOURCE_CHAT);
        verify(logs).save(captor.capture());
        CompanionBondLog row = captor.getValue();
        assertEquals(99, row.getProposedIntimacy());
        assertEquals(99, row.getProposedRapport());
        assertEquals(4, row.getIntimacyDelta(), "生效值仍受单轮钳制");
        assertEquals(3, row.getRapportDelta());
    }

    @Test
    @DisplayName("里程碑不重复解锁")
    void milestoneUnlocksOnce() {
        seed(70, 0);
        service.apply(COMPANION_ID, NOW, 2, 0, "first_miss", "想你了", 1L, CompanionBondLog.SOURCE_CHAT);
        CompanionBondService.Result second = service.apply(COMPANION_ID, NOW, 2, 0, "first_miss", "又想你了", 2L,
                CompanionBondLog.SOURCE_CHAT);
        assertNull(second.milestone());
    }

    @Test
    @DisplayName("凌晨仍在聊：阶段够时自动解锁「第一次熬夜」")
    void lateNightAutoUnlock() {
        seed(25, 0);
        long twoAm = LocalDateTime.of(2026, 11, 28, 2, 10)
                .atZone(ZoneId.of("Asia/Shanghai")).toInstant().toEpochMilli();
        CompanionBondService.Result result = service.apply(COMPANION_ID, twoAm, 2, 0, null, "还不想睡", 1L,
                CompanionBondLog.SOURCE_CHAT);
        assertEquals("first_late_night", result.milestone());
    }

    @Test
    @DisplayName("快照：认识天数、阶段与 24 小时内新解锁的里程碑")
    void snapshotCarriesRecentMilestone() {
        seed(25, 3);
        CompanionBondService.Snapshot snapshot = service.snapshot(COMPANION_ID);
        assertEquals("熟络", snapshot.stage());
        assertEquals(25, snapshot.intimacy());
        assertEquals(3, snapshot.daysKnown());
        assertEquals("第一次见面", snapshot.recentMilestone());
    }

    /** 直接铺一行历史（不经过 apply 的钳制与上限）。 */
    private void seed(int intimacy, int rapport) {
        CompanionBond bond = new CompanionBond();
        bond.setCompanionId(COMPANION_ID);
        bond.setIntimacy(intimacy);
        bond.setRapport(rapport);
        bond.setStage(CompanionBondStages.of(intimacy));
        bond.setMilestonesJson("[{\"key\":\"first_meet\",\"at\":\"2026-11-28T20:30\",\"note\":\"她来到你身边的那天\"}]");
        bond.setDayKey("2026-11-28");
        bond.setDayIntimacyGain(0);
        bond.setDayRapportGain(0);
        bond.setVersion(1);
        bond.setCreatedAt(LocalDateTime.of(2026, 11, 26, 20, 0));
        bond.setUpdatedAt(LocalDateTime.of(2026, 11, 28, 20, 30));
        stored[0] = bond;
    }
}

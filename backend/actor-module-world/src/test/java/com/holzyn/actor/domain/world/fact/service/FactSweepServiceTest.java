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

package com.holzyn.actor.domain.world.fact.service;

import com.holzyn.actor.domain.world.fact.entity.ActorWorldFact;
import com.holzyn.actor.domain.world.fact.repository.ActorWorldFactRepository;
import com.holzyn.actor.shared.dto.character.ActionLogView;
import com.holzyn.actor.shared.port.character.ActionLogPort;
import com.holzyn.actor.shared.port.world.FactDecayHook;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class FactSweepServiceTest {

    /** 空仓仓库（默认无到期契约）。 */
    private static ActorWorldFactRepository emptyRepo() {
        ActorWorldFactRepository repo = mock(ActorWorldFactRepository.class);
        when(repo.findByProjectIdAndStatusAndValidToGameSecondLessThanEqualOrderByIdAsc(anyLong(), anyString(), anyLong()))
                .thenReturn(List.of());
        return repo;
    }

    /** 空行动流水（默认没人做过任何事）。 */
    private static ActionLogPort emptyLogs() {
        ActionLogPort port = mock(ActionLogPort.class);
        when(port.logsOfCharacter(anyLong())).thenReturn(List.of());
        return port;
    }

    @Test
    @DisplayName("小时 sweep：先到期扫描，再依次调用腐坏钩子；单个钩子失败不阻断后续")
    void hourlyRunsSweepAndIsolatesHooks() {
        WorldFactService facts = mock(WorldFactService.class);
        FactDecayHook bad = mock(FactDecayHook.class);
        FactDecayHook good = mock(FactDecayHook.class);
        doThrow(new IllegalStateException("boom")).when(bad).onHour(7L, 72000L);
        FactSweepService service = new FactSweepService(facts, emptyRepo(), emptyLogs());
        ReflectionTestUtils.setField(service, "decayHooks", List.of(bad, good));

        service.hourly(7L, 72000L);

        verify(facts).sweepExpired(7L, 72000L);
        verify(bad).onHour(7L, 72000L);
        verify(good).onHour(7L, 72000L);
    }

    @Test
    @DisplayName("projectId 为空时直接返回（不扫库）")
    void nullProjectNoop() {
        WorldFactService facts = mock(WorldFactService.class);
        new FactSweepService(facts, emptyRepo(), emptyLogs()).hourly(null, 1L);
        verify(facts, never()).sweepExpired(null, 1L);
    }

    // ==================== D33：承诺履行终态 ====================

    /** 造一条到期的契约事实（promisor 是承诺人 ref，落在 parties[0]）。 */
    private static ActorWorldFact contract(String stateText, String promisor) {
        ActorWorldFact f = new ActorWorldFact();
        f.setId(11L);
        f.setProjectId(40L);
        f.setFactType("contract");
        f.setFactKey("contract:abc");
        f.setName("留豆腐");
        f.setStateText(stateText);
        f.setAttributesJson("{\"parties\":[\"" + promisor + "\",\"npc:12\"],\"terms\":\"" + stateText + "\"}");
        f.setVisibility("private");
        f.setStatus("active");
        f.setCreatedAt(LocalDateTime.of(2026, 11, 28, 8, 0));
        return f;
    }

    /** 造一条行动流水。 */
    private static ActionLogView log(String summary, LocalDateTime at) {
        return new ActionLogView(1L, 3L, at, summary, null);
    }

    @Test
    @DisplayName("到期契约 + 承诺人真做了 → 写 fulfilled 并带行动证据")
    void dueContractFulfilledWhenOwnerActed() {
        WorldFactService facts = mock(WorldFactService.class);
        ActorWorldFactRepository repo = mock(ActorWorldFactRepository.class);
        ActionLogPort logs = mock(ActionLogPort.class);
        ActorWorldFact c = contract("明日头一板豆腐给旅行者留着，点上卤水。", "npc:3");
        when(repo.findByProjectIdAndStatusAndValidToGameSecondLessThanEqualOrderByIdAsc(eq(40L), eq("active"), anyLong()))
                .thenReturn(List.of(c));
        when(logs.logsOfCharacter(3L)).thenReturn(List.of(
                log("把第一板豆腐留出来，端给旅行者。", LocalDateTime.of(2026, 11, 28, 9, 30))));

        new FactSweepService(facts, repo, logs).hourly(40L, 90000L);

        verify(facts).fulfill(any(), contains("行动印证"));
        verify(facts).sweepExpired(40L, 90000L);
    }

    @Test
    @DisplayName("到期契约 + 承诺人没做 → 不写 fulfilled（交给过期扫描）")
    void dueContractNotFulfilledWithoutEvidence() {
        WorldFactService facts = mock(WorldFactService.class);
        ActorWorldFactRepository repo = mock(ActorWorldFactRepository.class);
        ActionLogPort logs = mock(ActionLogPort.class);
        ActorWorldFact c = contract("明日头一板豆腐给旅行者留着，点上卤水。", "npc:3");
        when(repo.findByProjectIdAndStatusAndValidToGameSecondLessThanEqualOrderByIdAsc(eq(40L), eq("active"), anyLong()))
                .thenReturn(List.of(c));
        when(logs.logsOfCharacter(3L)).thenReturn(List.of(
                log("在院子里晒了会儿太阳。", LocalDateTime.of(2026, 11, 28, 9, 30))));

        new FactSweepService(facts, repo, logs).hourly(40L, 90000L);

        verify(facts, never()).fulfill(any(), anyString());
        verify(facts).sweepExpired(40L, 90000L);
    }

    @Test
    @DisplayName("非契约类到期事实不参与履行判定")
    void nonContractFactsSkipped() {
        WorldFactService facts = mock(WorldFactService.class);
        ActorWorldFactRepository repo = mock(ActorWorldFactRepository.class);
        ActionLogPort logs = mock(ActionLogPort.class);
        ActorWorldFact c = contract("一转手就把这批香料卖掉。", "npc:3");
        c.setFactType("stock");
        when(repo.findByProjectIdAndStatusAndValidToGameSecondLessThanEqualOrderByIdAsc(eq(40L), eq("active"), anyLong()))
                .thenReturn(List.of(c));

        new FactSweepService(facts, repo, logs).hourly(40L, 90000L);

        verify(facts, never()).fulfill(any(), anyString());
        verify(logs, never()).logsOfCharacter(anyLong());
    }

    @Test
    @DisplayName("行动流水读取失败 → 降级为只过期（不抛、不误判履行）")
    void logQueryFailureDegradesToExpire() {
        WorldFactService facts = mock(WorldFactService.class);
        ActorWorldFactRepository repo = mock(ActorWorldFactRepository.class);
        ActionLogPort logs = mock(ActionLogPort.class);
        ActorWorldFact c = contract("明日头一板豆腐给旅行者留着。", "npc:3");
        when(repo.findByProjectIdAndStatusAndValidToGameSecondLessThanEqualOrderByIdAsc(eq(40L), eq("active"), anyLong()))
                .thenReturn(List.of(c));
        when(logs.logsOfCharacter(3L)).thenThrow(new IllegalStateException("db down"));

        new FactSweepService(facts, repo, logs).hourly(40L, 90000L);

        verify(facts, never()).fulfill(any(), anyString());
        verify(facts).sweepExpired(40L, 90000L);
    }
}

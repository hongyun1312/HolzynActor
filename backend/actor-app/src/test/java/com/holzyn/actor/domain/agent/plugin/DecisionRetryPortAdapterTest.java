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

package com.holzyn.actor.domain.agent.plugin;

import com.holzyn.actor.domain.agent.runtime.entity.ActorDecisionRetry;
import com.holzyn.actor.domain.agent.runtime.service.DecisionRetryService;
import com.holzyn.actor.shared.dto.decision.DecisionRetryJobView;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for DecisionRetryPortAdapter (P154).
 *
 * The core rule is that no entity leaves the agent module. dueJobs maps entities to views, while claim and the mark
 * methods turn a contract id back into an entity through the read-only jobById and hand it to the service to write.
 * When the row is missing or the service is absent the result is false or an empty list, so world advancement never
 * fails because of the retry side path.
 */
class DecisionRetryPortAdapterTest {

    private static ActorDecisionRetry job() {
        ActorDecisionRetry job = new ActorDecisionRetry();
        job.setId(5L);
        job.setProjectId(1L);
        job.setCharacterId(9L);
        job.setCharacterRef("npc:9");
        job.setUserId(42L);
        job.setGameSecond(3600L);
        job.setAttemptCount(2);
        return job;
    }

    @Test
    @DisplayName("dueJobs 把实体映射为视图（字段逐项一致）")
    void mapsDueJobsToViews() {
        DecisionRetryService service = mock(DecisionRetryService.class);
        when(service.dueJobs(1L, LocalDateTime.of(2026, 1, 1, 0, 0), 10))
                .thenReturn(List.of(job()));
        DecisionRetryPortAdapter adapter = new DecisionRetryPortAdapter(
                com.holzyn.actor.testsupport.ViewFixtures.provider(service));

        List<DecisionRetryJobView> views = adapter.dueJobs(1L, LocalDateTime.of(2026, 1, 1, 0, 0), 10);

        assertEquals(1, views.size());
        DecisionRetryJobView view = views.get(0);
        assertEquals(5L, view.id());
        assertEquals(1L, view.projectId());
        assertEquals(9L, view.characterId());
        assertEquals("npc:9", view.characterRef());
        assertEquals(42L, view.userId());
        assertEquals(3600L, view.gameSecond());
        assertEquals(2, view.attemptCount());
    }

    @Test
    @DisplayName("claim 用 jobId 回表后委托服务的原子认领")
    void claimLoadsEntityAndDelegates() {
        DecisionRetryService service = mock(DecisionRetryService.class);
        ActorDecisionRetry job = job();
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 0, 0);
        when(service.jobById(5L)).thenReturn(Optional.of(job));
        when(service.claim(job, now)).thenReturn(true);
        DecisionRetryPortAdapter adapter = new DecisionRetryPortAdapter(
                com.holzyn.actor.testsupport.ViewFixtures.provider(service));

        assertTrue(adapter.claim(5L, now));
        verify(service).claim(job, now);
    }

    @Test
    @DisplayName("enqueue/mark 系列按契约参数收口；行不存在时不误写")
    void marksGoThroughServiceOrNoOp() {
        DecisionRetryService service = mock(DecisionRetryService.class);
        ActorDecisionRetry job = job();
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 0, 0);
        when(service.jobById(5L)).thenReturn(Optional.of(job));
        when(service.jobById(9L)).thenReturn(Optional.empty());
        when(service.enqueue(1L, 9L, "npc:9", 42L, 3600L, "AI 不可用")).thenReturn(true);
        when(service.markFailed(job, "e", now, false)).thenReturn(true);
        DecisionRetryPortAdapter adapter = new DecisionRetryPortAdapter(
                com.holzyn.actor.testsupport.ViewFixtures.provider(service));

        assertTrue(adapter.enqueue(1L, 9L, "npc:9", 42L, 3600L, "AI 不可用"));
        assertTrue(adapter.markFailed(5L, "e", now, false));
        adapter.markSucceeded(5L);
        adapter.markAbandoned(5L, "角色已故");
        assertFalse(adapter.claim(9L, now), "行不存在时认领失败");
        adapter.markSucceeded(9L);

        verify(service).markSucceeded(job);
        verify(service).markAbandoned(job, "角色已故");
    }

    @Test
    @DisplayName("重试服务缺失：入队 false、到点空列表、收口 no-op")
    void degradesWhenServiceMissing() {
        DecisionRetryPortAdapter adapter = new DecisionRetryPortAdapter(
                com.holzyn.actor.testsupport.ViewFixtures.provider(null));
        LocalDateTime now = LocalDateTime.of(2026, 1, 1, 0, 0);

        assertFalse(adapter.enqueue(1L, 9L, "npc:9", null, 0L, "x"));
        assertTrue(adapter.dueJobs(1L, now, 10).isEmpty());
        assertFalse(adapter.claim(5L, now));
        assertFalse(adapter.markFailed(5L, "e", now, false));
        adapter.reclaimStale(1L, now);
        adapter.markSucceeded(5L);
        adapter.markAbandoned(5L, "x");
        // There is no collaborator to interact with, so reaching this point proves that nothing was thrown.
    }
}

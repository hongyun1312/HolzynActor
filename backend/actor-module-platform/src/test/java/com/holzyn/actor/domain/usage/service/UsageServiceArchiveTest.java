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

package com.holzyn.actor.domain.usage.service;

import com.holzyn.actor.domain.usage.entity.ActorUsageLog;
import com.holzyn.actor.domain.usage.repository.ActorUsageLogRepository;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.port.project.ProjectPort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Gallery usage aggregation over the cross-world archive.
 *
 * The live world path already has its own tests; this one asserts that archive rows still produce
 * scene/model/date groups plus cache and latency counters, and that the detail cap never shrinks the
 * totals.
 */
class UsageServiceArchiveTest {

    @Test
    @DisplayName("archive rows keep every dimension and cache/latency counters")
    @SuppressWarnings("unchecked")
    void archiveAggregatesAllDimensions() {
        ActorUsageLog a = log(1L, 1L, 1L, "dialog", "deepseek", 100, 10, 40, 60, 1000,
                LocalDateTime.of(2026, 12, 1, 9, 0));
        ActorUsageLog b = log(2L, 1L, 1L, "action", "deepseek", 200, 20, 50, 150, 800,
                LocalDateTime.of(2026, 12, 1, 10, 0));
        UsageArchiveService archive = mock(UsageArchiveService.class);
        when(archive.read(anyLong(), any(), any(), any()))
                .thenReturn(new UsageArchiveService.Slice(List.of(a, b), Map.of(1L, "沈守拙"), true));

        UsageService service = service(archive);
        Map<String, Object> result = service.stats(7L, null, null, null, null, null);

        assertEquals("archive", result.get("mode"));
        Map<String, Object> summary = (Map<String, Object>) result.get("summary");
        assertEquals(2, summary.get("count"));
        assertEquals(300, summary.get("tokenIn"));
        assertEquals(90, summary.get("cacheHit"));
        assertEquals(210, summary.get("cacheMiss"));
        assertEquals(30.0, (double) summary.get("cacheHitRate"), 0.01);
        assertEquals(1800, summary.get("durationMs"));

        assertEquals(2, ((List<?>) result.get("byScene")).size());
        assertEquals(1, ((List<?>) result.get("byModel")).size());
        assertEquals(1, ((List<?>) result.get("byDate")).size());

        List<Map<String, Object>> byCharacter = (List<Map<String, Object>>) result.get("byCharacter");
        assertEquals(1, byCharacter.size());
        assertEquals("沈守拙", byCharacter.get(0).get("label"));
        assertEquals(2, byCharacter.get(0).get("count"));
    }

    @Test
    @DisplayName("detail is capped while totals keep counting every row")
    @SuppressWarnings("unchecked")
    void detailCapDoesNotChangeTotals() {
        List<ActorUsageLog> rows = new ArrayList<>();
        for (int i = 0; i < UsageService.DETAIL_LIMIT + 5; i++) {
            rows.add(log((long) i, 1L, 1L, "dialog", "deepseek", 10, 1, 5, 5, 10,
                    LocalDateTime.of(2026, 12, 1, 9, 0)));
        }
        UsageArchiveService archive = mock(UsageArchiveService.class);
        when(archive.read(anyLong(), any(), any(), any()))
                .thenReturn(new UsageArchiveService.Slice(rows, Map.of(1L, "沈守拙"), true));

        Map<String, Object> result = service(archive).stats(7L, null, null, null, null, null);

        Map<String, Object> summary = (Map<String, Object>) result.get("summary");
        assertEquals(UsageService.DETAIL_LIMIT + 5, summary.get("count"));
        assertEquals(UsageService.DETAIL_LIMIT, ((List<?>) result.get("detail")).size());
        assertTrue((boolean) result.get("detailTruncated"));
    }

    private static UsageService service(UsageArchiveService archive) {
        return new UsageService(mock(ActorUsageLogRepository.class),
                mock(ProjectPort.class), mock(CharacterQueryPort.class), archive);
    }

    private static ActorUsageLog log(Long id, Long userId, Long projectId, String scene, String model,
                                     int tokenIn, int tokenOut, int hit, int miss, int duration,
                                     LocalDateTime createdAt) {
        ActorUsageLog l = new ActorUsageLog();
        l.setId(id);
        l.setUserId(userId);
        l.setProjectId(projectId);
        l.setCharacterId(1L);
        l.setScene(scene);
        l.setModel(model);
        l.setTokenIn(tokenIn);
        l.setTokenOut(tokenOut);
        l.setCacheHitTokens(hit);
        l.setCacheMissTokens(miss);
        l.setDurationMs(duration);
        l.setCreatedAt(createdAt);
        return l;
    }
}

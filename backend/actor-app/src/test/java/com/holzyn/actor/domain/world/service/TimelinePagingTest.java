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

package com.holzyn.actor.domain.world.service;

import com.holzyn.actor.ai.spring.AiSpringChatGateway;
import com.holzyn.actor.domain.account.CurrentUserProvider;
import com.holzyn.actor.domain.agent.event.WorldEventBus;
import com.holzyn.actor.domain.settings.service.PromptService;
import com.holzyn.actor.domain.npc.action.repository.ActorActionLogRepository;
import com.holzyn.actor.domain.npc.goal.repository.ActorActionPlanRepository;
import com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository;
import com.holzyn.actor.domain.usage.service.UsageLogService;
import com.holzyn.actor.domain.world.entity.ActorEvent;
import com.holzyn.actor.domain.world.repository.ActorEventRepository;
import com.holzyn.actor.domain.world.repository.ActorWorldClockRepository;
import com.holzyn.actor.domain.world.repository.ActorWorldSettingRepository;
import com.holzyn.actor.shared.port.dialogue.DialoguePort;
import com.holzyn.actor.shared.port.memory.MemoryPort;
import com.holzyn.actor.shared.port.character.ActionLogPort;
import com.holzyn.actor.shared.port.agent.ActionPlanPort;
import com.holzyn.actor.shared.port.AiGateway;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.shared.port.project.ProjectPort;
import com.holzyn.actor.shared.port.PromptCatalog;
import com.holzyn.actor.shared.port.TraceContextPort;
import com.holzyn.actor.shared.port.UsageMeter;
import com.holzyn.actor.shared.port.world.WorldEventPublishPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import com.holzyn.actor.domain.world.service.TimelineService;

/**
 * Timeline paging assertions, covering the contract of a hundred items on first paint and continued loading at the
 * bottom.
 *
 * Three easy mistakes are pinned down: the default and the cap on item count, so a value like 25 that loads too little
 * per batch cannot quietly come back; total is the count after filtering rather than the size of this batch, which the
 * frontend relies on for its shown X of Y label; and hasMore has to be false on the last page, otherwise the frontend
 * keeps requesting empty pages forever.
 */
class TimelinePagingTest {

    private static final Long PROJECT_ID = 9L;

    private ActorEventRepository eventRepository;
    private ProjectPort projectPort;
    private TimelineService service;

    @BeforeEach
    void setUp() {
        eventRepository = Mockito.mock(ActorEventRepository.class);
        projectPort = Mockito.mock(ProjectPort.class);
        Mockito.when(projectPort.existsForUser(Mockito.anyLong(), Mockito.anyLong())).thenReturn(true);
        service = new TimelineService(
                eventRepository,
                projectPort,
                Mockito.mock(CharacterQueryPort.class),
                Mockito.mock(DialoguePort.class),
                Mockito.mock(ActionPlanPort.class),
                Mockito.mock(ActionLogPort.class),
                Mockito.mock(MemoryPort.class),
                Mockito.mock(ActorWorldClockRepository.class),
                Mockito.mock(ActorWorldSettingRepository.class),
                Mockito.mock(PromptCatalog.class),
                Mockito.mock(org.springframework.beans.factory.ObjectProvider.class),
                Mockito.mock(AiGateway.class),
                Mockito.mock(UsageMeter.class),
                Mockito.mock(TraceContextPort.class),
                Mockito.mock(IdentityPort.class),
                Mockito.mock(WorldEventPublishPort.class),
                new ObjectMapper());
    }

    /** Builds five events where a larger id is newer and also later in time. */
    private void stubEvents(int count) {
        List<ActorEvent> events = new ArrayList<>();
        LocalDateTime base = LocalDateTime.of(2026, 1, 1, 8, 0);
        for (int i = 1; i <= count; i++) {
            ActorEvent e = new ActorEvent();
            e.setId((long) i);
            e.setProjectId(PROJECT_ID);
            e.setKind("event");
            e.setTitle("事件" + i);
            e.setContent("内容" + i);
            e.setSource("manual");
            e.setCreatedAt(base.plusMinutes(i));
            events.add(e);
        }
        // The repository returns rows in descending id order, matching ActorEventRepository.findByProjectIdOrderByIdDesc
        List<ActorEvent> desc = new ArrayList<>(events);
        desc.sort((a, b) -> Long.compare(b.getId(), a.getId()));
        Mockito.when(eventRepository.findByProjectIdOrderByIdDesc(PROJECT_ID)).thenReturn(desc);
    }

    @Test
    @DisplayName("第一批：只返回 limit 条，total 是总条数，hasMore=true")
    void firstPage() {
        stubEvents(5);
        Map<String, Object> page = service.aggregatePage(PROJECT_ID, null, null, null, null, 2, 0);

        assertEquals(5, page.get("total"));
        assertEquals(2, page.get("limit"));
        assertEquals(0, page.get("offset"));
        assertEquals(Boolean.TRUE, page.get("hasMore"));
        List<?> nodes = (List<?>) page.get("nodes");
        assertNotNull(nodes);
        assertEquals(2, nodes.size());
        // Newest first, so the first item has to be event 5 with id 5
        assertEquals("事件5", ((Map<?, ?>) nodes.get(0)).get("title"));
    }

    @Test
    @DisplayName("最后一页：条数不足一批，hasMore=false")
    void lastPage() {
        stubEvents(5);
        Map<String, Object> page = service.aggregatePage(PROJECT_ID, null, null, null, null, 2, 4);

        assertEquals(5, page.get("total"));
        assertEquals(4, page.get("offset"));
        assertEquals(Boolean.FALSE, page.get("hasMore"));
        assertEquals(1, ((List<?>) page.get("nodes")).size());
    }

    @Test
    @DisplayName("offset 越界：返回空批且 hasMore=false（不抛异常、不重复给最后一条）")
    void offsetBeyondTotal() {
        stubEvents(3);
        Map<String, Object> page = service.aggregatePage(PROJECT_ID, null, null, null, null, 100, 999);

        assertEquals(3, page.get("offset"));
        assertEquals(Boolean.FALSE, page.get("hasMore"));
        assertTrue(((List<?>) page.get("nodes")).isEmpty());
    }

    @Test
    @DisplayName("空数据：total=0、nodes 空、hasMore=false")
    void emptyTimeline() {
        stubEvents(0);
        Map<String, Object> page = service.aggregatePage(PROJECT_ID, null, null, null, null, null, null);

        assertEquals(0, page.get("total"));
        assertEquals(100, page.get("limit"));
        assertFalse((Boolean) page.get("hasMore"));
        assertTrue(((List<?>) page.get("nodes")).isEmpty());
    }

    @Test
    @DisplayName("分页条数归一化：空/≤0 → 100，超上限 → 500")
    void clampLimit() {
        assertEquals(100, TimelineService.clampLimit(null));
        assertEquals(100, TimelineService.clampLimit(0));
        assertEquals(100, TimelineService.clampLimit(-7));
        assertEquals(100, TimelineService.clampLimit(100));
        assertEquals(300, TimelineService.clampLimit(300));
        assertEquals(500, TimelineService.clampLimit(1000));
        assertEquals(500, TimelineService.clampLimit(Integer.MAX_VALUE));
    }
}

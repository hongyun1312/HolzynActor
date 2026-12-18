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

package com.holzyn.actor.domain.observability.service;

import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.dto.memory.KnowledgeDocBrief;
import com.holzyn.actor.shared.dto.character.NpcDiagnosticView;
import com.holzyn.actor.shared.port.character.NpcDiagnosticsPort;
import com.holzyn.actor.domain.observability.vo.GlobalSearchVO;
import com.holzyn.actor.domain.project.entity.ActorProject;
import com.holzyn.actor.domain.project.repository.ActorProjectRepository;
import com.holzyn.actor.domain.world.entity.ActorEvent;
import com.holzyn.actor.domain.world.entity.ActorWorldLocation;
import com.holzyn.actor.domain.world.repository.ActorEventRepository;
import com.holzyn.actor.domain.world.repository.WorldLocationRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for GlobalSearchService, asserting the behaviour of the read-only observability endpoint.
 *
 * Covers the five groups and their order, type filtering and the fallback for an unknown type, empty and over long
 * keywords, the limit truncation flag, isolation of a single failing type, snippet truncation, the navigation routes,
 * and the per-type cap passed down to the repositories.
 */
class GlobalSearchServiceTest {

    private NpcDiagnosticsPort npcDiagnosticsPort;
    private com.holzyn.actor.shared.port.world.LocationQueryPort locationRepository;
    private com.holzyn.actor.shared.port.world.WorldEventQueryPort eventRepository;
    private com.holzyn.actor.shared.port.memory.CharacterKnowledgePort characterKnowledgePort;
    private com.holzyn.actor.shared.port.project.ProjectPort projectPort;
    private GlobalSearchService service;

    @BeforeEach
    void setUp() {
        npcDiagnosticsPort = Mockito.mock(NpcDiagnosticsPort.class);
        locationRepository = Mockito.mock(com.holzyn.actor.shared.port.world.LocationQueryPort.class);
        eventRepository = Mockito.mock(com.holzyn.actor.shared.port.world.WorldEventQueryPort.class);
        characterKnowledgePort = Mockito.mock(com.holzyn.actor.shared.port.memory.CharacterKnowledgePort.class);
        projectPort = Mockito.mock(com.holzyn.actor.shared.port.project.ProjectPort.class);
        service = new GlobalSearchService(npcDiagnosticsPort, locationRepository, eventRepository,
                characterKnowledgePort, projectPort);
    }

    /** Builds a character diagnostic row. */
    private NpcDiagnosticView character(Long id, String name, String detail) {
        return character(id, name, detail, "青禾村村民");
    }

    /** Builds a character diagnostic row with an explicit title. */
    private NpcDiagnosticView character(Long id, String name, String detail, String title) {
        return new NpcDiagnosticView(id, 1L, name, "special", title, detail, null, null, null, null,
                null, "药铺掌柜", null, null, null, null, null, null, null, null, null, null, null, null,
                null, null, 0);
    }

    /** Builds a location. */
    private com.holzyn.actor.shared.dto.world.WorldLocationView location(Long id, String name, String intro) {
        return new com.holzyn.actor.shared.dto.world.WorldLocationView(
                id, name, "outdoor", intro, null, null, null, null, null, null);
    }

    /** Builds an event. */
    private ActorEvent event(Long id, String title, String content) {
        ActorEvent e = new ActorEvent();
        e.setId(id);
        e.setTitle(title);
        e.setContent(content);
        e.setGameHour(48L);
        return e;
    }

    /** Builds a knowledge document. */
    private com.holzyn.actor.shared.dto.memory.KnowledgeDocBrief knowledge(Long id, String title, String content) {
        return new com.holzyn.actor.shared.dto.memory.KnowledgeDocBrief(id, null, title, content);
    }

    /** Builds a project; from global search reads the detail projection of P17. */
    private com.holzyn.actor.shared.dto.project.ProjectDetailView project(Long id, String name, String summary) {
        return new com.holzyn.actor.shared.dto.project.ProjectDetailView(id, 5L, name, "qinghe", 0, summary, null, null);
    }

    /** All five types hit, with the group order fixed at character, location, event, knowledge and project. */
    @Test
    void returnsGroupedHitsInTypeOrder() {
        Mockito.when(npcDiagnosticsPort.searchCharacters(Mockito.anyLong(), Mockito.any(), Mockito.anyInt()))
                .thenReturn(List.of(character(1L, "沈砚秋", "青禾村药铺掌柜")));
        Mockito.when(locationRepository.search(Mockito.anyLong(), Mockito.any(), Mockito.anyInt()))
                .thenReturn(List.of(location(2L, "药铺", "村东的药铺")));
        Mockito.when(eventRepository.search(Mockito.anyLong(), Mockito.any(), Mockito.anyInt()))
                .thenReturn(List.of(event(3L, "药铺进货", "沈砚秋去了药铺").toView()));
        Mockito.when(characterKnowledgePort.searchDocs(Mockito.anyLong(), Mockito.any(), Mockito.anyInt()))
                .thenReturn(List.of(knowledge(4L, "药铺规矩", "药铺的规矩")));
        Mockito.when(projectPort.searchByKeyword(Mockito.anyLong(), Mockito.any(), Mockito.anyInt()))
                .thenReturn(List.of(project(5L, "青禾村·测试村庄", "药铺林立的村庄")));

        GlobalSearchVO vo = service.search(5L, "药铺", null, null);

        assertEquals(5, vo.total());
        assertEquals(List.of("character", "location", "event", "knowledge", "project"), vo.types());
        assertEquals("character", vo.groups().get(0).type());
        assertEquals("角色", vo.groups().get(0).label());
        assertEquals(1, vo.groups().get(0).count());
        assertEquals(1L, vo.groups().get(0).items().get(0).id());
        assertEquals("沈砚秋", vo.groups().get(0).items().get(0).title());
        assertEquals("/world/5/characters", vo.groups().get(0).items().get(0).route());
        assertEquals("/world/5/world", vo.groups().get(1).items().get(0).route());
        assertEquals("/world/5/timeline", vo.groups().get(2).items().get(0).route());
        assertEquals("/world/5/knowledge", vo.groups().get(3).items().get(0).route());
        assertEquals("/world/5/dashboard", vo.groups().get(4).items().get(0).route());
        assertFalse(vo.truncated());
    }

    /** Type filtering queries only the requested types and leaves the other repositories untouched. */
    @Test
    void typesFilterRestrictsSearch() {
        Mockito.when(npcDiagnosticsPort.searchCharacters(Mockito.anyLong(), Mockito.any(), Mockito.anyInt()))
                .thenReturn(List.of(character(1L, "沈砚秋", null)));

        GlobalSearchVO vo = service.search(5L, "沈", "character", null);

        assertEquals(List.of("character"), vo.types());
        Mockito.verify(locationRepository, Mockito.never())
                .search(Mockito.anyLong(), Mockito.any(), Mockito.anyInt());
        Mockito.verify(eventRepository, Mockito.never())
                .search(Mockito.anyLong(), Mockito.any(), Mockito.anyInt());
    }

    /** An unknown type literal falls back to every type, so a mistyped type never leaves the user with no results. */
    @Test
    void unknownTypesFallBackToAll() {
        GlobalSearchVO vo = service.search(5L, "沈", "npc,foobar", null);
        // Every repository is queried and returns nothing, so there are no groups and no exception is thrown
        Mockito.verify(npcDiagnosticsPort).searchCharacters(Mockito.anyLong(), Mockito.any(), Mockito.anyInt());
        Mockito.verify(eventRepository).search(Mockito.anyLong(), Mockito.any(), Mockito.anyInt());
        assertEquals(0, vo.total());
        assertTrue(vo.groups().isEmpty());
    }

    /** A blank keyword raises a business exception that maps to HTTP 400. */
    @Test
    void blankQueryRejected() {
        assertThrows(BizException.class, () -> service.search(5L, null, null, null));
        assertThrows(BizException.class, () -> service.search(5L, "   ", null, null));
    }

    /** Whitespace around the keyword is trimmed and an over long keyword is cut to 64 characters without an error. */
    @Test
    void keywordIsTrimmedAndTruncated() {
        GlobalSearchVO vo = service.search(5L, "  沈砚秋  ", null, null);
        assertEquals("沈砚秋", vo.q());

        String longQ = "甲".repeat(200);
        GlobalSearchVO vo2 = service.search(5L, longQ, "character", null);
        assertEquals(64, vo2.q().length());
    }

    /** The limit applies: a single type is capped at eight items and the total quota truncates the result as well. */
    @Test
    void limitCapsTotalAndMarksTruncated() {
        List<NpcDiagnosticView> many = java.util.stream.IntStream.rangeClosed(1, 20)
                .mapToObj(i -> character((long) i, "角色" + i, null))
                .collect(Collectors.toList());
        Mockito.when(npcDiagnosticsPort.searchCharacters(Mockito.anyLong(), Mockito.any(), Mockito.anyInt()))
                .thenReturn(many);

        GlobalSearchVO capped = service.search(5L, "角色", "character", 3);
        assertEquals(3, capped.groups().get(0).count());
        assertTrue(capped.truncated(), "命中数用满配额 → truncated=true");

        GlobalSearchVO perType = service.search(5L, "角色", "character", 50);
        assertEquals(GlobalSearchService.DEFAULT_PER_TYPE, perType.groups().get(0).count(),
                "单类型最多 8 条（避免单类型淹没其它类型）");
        assertFalse(perType.truncated());
    }

    /** The per-type cap is passed down to the repository, because the limit has to reach the query and never loads a whole table. */
    @Test
    void pageableLimitPassedDown() {
        service.search(5L, "角色", "character", 2);
        Mockito.verify(npcDiagnosticsPort).searchCharacters(Mockito.eq(5L), Mockito.eq("角色"), Mockito.eq(2));
    }

    /** A failing repository for one type drops only that group while the other types still return normally. */
    @Test
    void singleTypeFailureIsIsolated() {
        Mockito.when(npcDiagnosticsPort.searchCharacters(Mockito.anyLong(), Mockito.any(), Mockito.anyInt()))
                .thenThrow(new IllegalStateException("character table locked"));
        Mockito.when(eventRepository.search(Mockito.anyLong(), Mockito.any(), Mockito.anyInt()))
                .thenReturn(List.of(event(9L, "药铺进货", null).toView()));

        GlobalSearchVO vo = service.search(5L, "药铺", null, null);

        assertEquals(List.of("event"), vo.types(), "角色组失败被隔离，事件组仍返回");
        assertEquals(1, vo.total());
    }

    /** Snippets drop line breaks and truncate long text to 120 characters plus an ellipsis, while empty text becomes null. */
    @Test
    void snippetIsFlattenedAndTruncated() {
        // The title is left empty so that detail becomes the snippet, since a present title takes priority
        NpcDiagnosticView c = character(1L, "沈砚秋", "第一行\n第二行\t第三行 " + "字".repeat(300), null);
        Mockito.when(npcDiagnosticsPort.searchCharacters(Mockito.anyLong(), Mockito.any(), Mockito.anyInt()))
                .thenReturn(List.of(c));
        Mockito.when(locationRepository.search(Mockito.anyLong(), Mockito.any(), Mockito.anyInt()))
                .thenReturn(List.of(location(2L, "药铺", null)));

        GlobalSearchVO vo = service.search(5L, "药铺", null, null);
        String snippet = vo.groups().get(0).items().get(0).snippet();
        assertNotNull(snippet);
        assertFalse(snippet.contains("\n"), "换行已压平");
        assertTrue(snippet.length() <= 121, "截断到 120 + 省略号，实际 " + snippet.length());
        assertTrue(snippet.endsWith("…"));
        // With no intro the snippet is null rather than an empty string
        assertEquals(null, vo.groups().get(1).items().get(0).snippet());
    }

    /** Meta concatenation skips blank values and removes duplicates. */
    @Test
    void metaSkipsBlanks() {
        Mockito.when(npcDiagnosticsPort.searchCharacters(Mockito.anyLong(), Mockito.any(), Mockito.anyInt()))
                .thenReturn(List.of(character(1L, "沈砚秋", null)));
        GlobalSearchVO vo = service.search(5L, "沈", "character", null);
        assertEquals("特殊角色 · 药铺掌柜", vo.groups().get(0).items().get(0).meta());

        // For the project type the meta carries the code
        Mockito.when(projectPort.searchByKeyword(Mockito.anyLong(), Mockito.any(), Mockito.anyInt()))
                .thenReturn(List.of(project(5L, "青禾村", null)));
        GlobalSearchVO vo2 = service.search(5L, "青禾", "project", null);
        assertEquals("qinghe", vo2.groups().get(0).items().get(0).meta());
    }

    /** No hits produce an empty group list, a total of 0 and a false truncated flag. */
    @Test
    void noHitsProducesEmptyResult() {
        GlobalSearchVO vo = service.search(5L, "不存在的词", null, null);
        assertEquals(0, vo.total());
        assertTrue(vo.groups().isEmpty());
        assertFalse(vo.truncated());
        assertEquals(5L, vo.projectId());
    }

    /** Event meta falls back to the location name when there is no game hour. */
    @Test
    void eventMetaFallsBackToLocation() {
        ActorEvent e = new ActorEvent();
        e.setId(1L);
        e.setTitle("集市");
        e.setLocationName("村口石牌坊");
        Mockito.when(eventRepository.search(Mockito.anyLong(), Mockito.any(), Mockito.anyInt()))
                .thenReturn(List.of(e.toView()));
        GlobalSearchVO vo = service.search(5L, "集市", "event", null);
        assertEquals("村口石牌坊", vo.groups().get(0).items().get(0).meta());
    }
}

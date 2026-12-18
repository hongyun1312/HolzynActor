package com.holzyn.actor.domain.agent.memory;

import com.holzyn.actor.domain.memory.entity.ActorMemory;
import com.holzyn.actor.domain.memory.repository.ActorMemoryRepository;
import com.holzyn.actor.domain.memory.service.AgentMemoryService;
import com.holzyn.actor.domain.memory.service.MemoryInjectorService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for AgentMemoryService, the F5 writer that turns actions and events into memories and the F18 writer of
 * project-level memories, in the same package as the implementation, domain/agent/memory.
 *
 * It verifies the deposition of non-dialogue experiences, namely the special dual track, the crowd track with only a
 * ref, deduplication and budget eviction including the ref; the writing of the project-level chronicle with
 * characterId=null and ref=null, its deduplication and its budget eviction; retrieval with the exponential recency
 * score, the textual relevance degradation and the refresh of last_access_at and access_count on a hit; and the static
 * scoring functions.
 *
 * The test points follow section 4.2 of the system framework V2.0: storing and reading several kinds, the two ref types,
 * the recency boundaries, the relevance degradation, deduplication of action deposition through isDuplicate, budget
 * eviction including the ref, and project-level memory writes.
 */
class AgentMemoryServiceTest {

    private ActorMemoryRepository memoryRepository;
    private AgentMemoryService service;

    @BeforeEach
    void setUp() {
        memoryRepository = Mockito.mock(ActorMemoryRepository.class);
        service = new AgentMemoryService(memoryRepository);
        // @Value fields are not injected in unit tests, so the production defaults are filled in explicitly.
        ReflectionTestUtils.setField(service, "budget", 50);
        ReflectionTestUtils.setField(service, "dedupThreshold", 0.6);
        ReflectionTestUtils.setField(service, "retrievalTopK", 8);
        ReflectionTestUtils.setField(service, "recencyDecayHours", 24);
        when(memoryRepository.save(any(ActorMemory.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    // ==================== recordObservation (F5 action experience) ====================

    /**
     * The experience memory of a special NPC, referenced as special:{id}, is persisted on both tracks: character_id and
     * character_ref are written together.
     */
    @Test
    void recordObservationForSpecialWritesDualTrack() {
        when(memoryRepository.findByProjectIdAndCharacterRefAndDeletedOrderByCreatedAtDesc(anyLong(), anyString(), eq(0)))
                .thenReturn(List.of());

        service.recordObservation(100L, "npc:3", "前往城东市场采购药材", 4);

        ArgumentCaptor<ActorMemory> cap = ArgumentCaptor.forClass(ActorMemory.class);
        verify(memoryRepository).save(cap.capture());
        ActorMemory m = cap.getValue();
        assertEquals(Long.valueOf(100L), m.getProjectId());
        assertEquals(Long.valueOf(3L), m.getCharacterId(), "特殊 NPC 应双写 character_id");
        assertEquals("npc:3", m.getCharacterRef(), "特殊 NPC 应双写 character_ref");
        assertEquals("episodic", m.getType(), "M1 起 observation→episodic");
        assertEquals("前往城东市场采购药材", m.getContent());
        assertEquals(Integer.valueOf(4), m.getImportance());
    }

    /**
     * The experience memory of an ordinary NPC: after the single-table change both character_id, which equals
     * actor_profile.id, and character_ref are written.
     *
 * G1a changed the semantics. In the dual-track era an ordinary NPC had only character_ref and a null
     * character_id, because ordinary rows lived in another table and actor_profile_ordinary.id did not share its source
     * with actor_profile.id, so writing it would have crossed the identifiers. After the single main table the numeric
     * part of npc:{id} is the primary key itself, so character_id can always be written; the criterion is
     * NpcRefs.idOf(ref) in AgentMemoryService.
     */
    @Test
    void recordObservationForCommonNpcWritesBothTracks() {
        when(memoryRepository.findByProjectIdAndCharacterRefAndDeletedOrderByCreatedAtDesc(anyLong(), anyString(), eq(0)))
                .thenReturn(List.of());

        service.recordObservation(100L, "npc:12", "在集市吆喝叫卖", 3);

        ArgumentCaptor<ActorMemory> cap = ArgumentCaptor.forClass(ActorMemory.class);
        verify(memoryRepository).save(cap.capture());
        ActorMemory m = cap.getValue();
        assertEquals(Long.valueOf(12L), m.getCharacterId(),
                "G1a 单表后 character_id 恒可写（= actor_profile.id），不再有普通型 null 特例");
        assertEquals("npc:12", m.getCharacterRef(), "统一引用 npc:{id}");
        assertEquals("episodic", m.getType(), "M1 起 observation→episodic");
    }

    /**
     * Deduplication through MemoryService.isDuplicate: when the overlap with an existing memory text is too high, the
     * new memory is dropped and not persisted.
     */
    @Test
    void recordObservationDedupedAgainstExisting() {
        ActorMemory existing = mem(1L, 5, LocalDateTime.now(), "前往城东市场采购药材");
        when(memoryRepository.findByProjectIdAndCharacterRefAndDeletedOrderByCreatedAtDesc(100L, "npc:3", 0))
                .thenReturn(List.of(existing));

        service.recordObservation(100L, "npc:3", "前往城东市场采购药材（目标：城东市场）", 5);

        verify(memoryRepository, never()).save(any(ActorMemory.class));
    }

    /**
     * Budget eviction including the ref, through MemoryService.evictToBudget: when the memories of one ref exceed the
     * budget, the low-value old ones are soft-deleted.
     */
    @Test
    void recordObservationEvictsOverBudgetIncludingRef() {
        // The in-memory repository makes new rows visible through reload after a save, like a real database, so budget
        // eviction can be verified.
        List<ActorMemory> store = new java.util.ArrayList<>(List.of(
                mem(1L, 1, LocalDateTime.now().minusDays(2), "旧低价值"),
                mem(2L, 3, LocalDateTime.now().minusHours(1), "较高价值")));
        when(memoryRepository.findByProjectIdAndCharacterRefAndDeletedOrderByCreatedAtDesc(100L, "npc:12", 0))
                .thenAnswer(inv -> store);
        when(memoryRepository.save(any(ActorMemory.class))).thenAnswer(inv -> {
            ActorMemory m = inv.getArgument(0);
            if (m.getId() == null) {
                m.setId(100L);
                store.add(m);
            }
            return m;
        });
        // The budget is 2, so writing a third memory exceeds it by one and the low-importance, old one is evicted.
        ReflectionTestUtils.setField(service, "budget", 2);

        service.recordObservation(100L, "npc:12", "新经历", 4);

        // The first save writes the new memory and the second soft-deletes the old low-value one with deleted=1.
        ArgumentCaptor<ActorMemory> cap = ArgumentCaptor.forClass(ActorMemory.class);
        verify(memoryRepository, times(2)).save(cap.capture());
        List<ActorMemory> all = cap.getAllValues();
        assertEquals("新经历", all.get(0).getContent());
        ActorMemory evicted = all.get(all.size() - 1);
        assertEquals(Integer.valueOf(1), evicted.getDeleted(), "超预算应软删低价值旧记忆");
        assertEquals("旧低价值", evicted.getContent());
    }

    // ==================== recordProjectMemory (F18 project-level chronicle) ====================

    /**
     * The project-level chronicle uses characterId=null and character_ref=null, so every character sees it, with
     * kind=fact.
     */
    @Test
    void recordProjectMemoryWritesProjectLevel() {
        when(memoryRepository.findByProjectIdAndCharacterIdIsNullAndDeletedOrderByCreatedAtDesc(anyLong(), eq(0)))
                .thenReturn(List.of());

        service.recordProjectMemory(100L, "第3日：城东集市发生异动，商旅传闻四起。", 4);

        ArgumentCaptor<ActorMemory> cap = ArgumentCaptor.forClass(ActorMemory.class);
        verify(memoryRepository).save(cap.capture());
        ActorMemory m = cap.getValue();
        assertEquals(Long.valueOf(100L), m.getProjectId());
        assertNull(m.getCharacterId(), "项目级记忆 characterId 必须为 null");
        assertNull(m.getCharacterRef(), "项目级记忆 character_ref 必须为 null");
        assertEquals("semantic", m.getType(), "M1 起 fact→semantic");
        assertEquals(Integer.valueOf(4), m.getImportance());
    }

    /**
     * Project-level chronicle deduplication: when the text overlaps an existing project-level memory, the new one is
     * dropped and not persisted.
     */
    @Test
    void recordProjectMemoryDeduped() {
        ActorMemory existing = mem(9L, 4, LocalDateTime.now(), "第3日：城东集市发生异动，商旅传闻四起。");
        when(memoryRepository.findByProjectIdAndCharacterIdIsNullAndDeletedOrderByCreatedAtDesc(100L, 0))
                .thenReturn(List.of(existing));

        service.recordProjectMemory(100L, "第3日：城东集市发生异动，商旅传闻四起。", 4);

        verify(memoryRepository, never()).save(any(ActorMemory.class));
    }

    /**
     * Project-level budget eviction: when the budget is exceeded, the low-value project-level memories are soft-deleted,
     * since F18 memories share the budget with the existing project-level ones.
     */
    @Test
    void recordProjectMemoryEvictsOverBudget() {
        List<ActorMemory> store = new java.util.ArrayList<>(List.of(
                mem(1L, 1, LocalDateTime.now().minusDays(1), "旧日常琐事"),
                mem(2L, 5, LocalDateTime.now(), "重要事件")));
        when(memoryRepository.findByProjectIdAndCharacterIdIsNullAndDeletedOrderByCreatedAtDesc(100L, 0))
                .thenAnswer(inv -> store);
        when(memoryRepository.save(any(ActorMemory.class))).thenAnswer(inv -> {
            ActorMemory m = inv.getArgument(0);
            if (m.getId() == null) {
                m.setId(100L);
                store.add(m);
            }
            return m;
        });
        ReflectionTestUtils.setField(service, "budget", 2);

        service.recordProjectMemory(100L, "新增大事记", 4);

        // The first save writes the new memory and the second soft-deletes the old daily trivia with deleted=1.
        ArgumentCaptor<ActorMemory> cap = ArgumentCaptor.forClass(ActorMemory.class);
        verify(memoryRepository, times(2)).save(cap.capture());
        List<ActorMemory> all = cap.getAllValues();
        assertEquals("新增大事记", all.get(0).getContent());
        ActorMemory evicted = all.get(all.size() - 1);
        assertEquals(Integer.valueOf(1), evicted.getDeleted());
        assertEquals("旧日常琐事", evicted.getContent());
    }

    // ==================== Retrieval (Smallville scoring) ====================

    /**
     * Recency baseline selection from V1.1.4: an event uses the time it happened, so an old memory does not get younger
     * just because it is retrieved repeatedly, while access keeps the old behaviour, preferring the last hit and falling
     * back to the creation time when there is none.
     */
    @Test
    void recencyBasisSelectsEventOrAccess() {
        LocalDateTime created = LocalDateTime.of(2026, 8, 1, 12, 0);
        LocalDateTime accessed = LocalDateTime.of(2026, 8, 21, 12, 0);
        assertEquals(created, AgentMemoryService.recencyBase("event", created, accessed), "event=创建时间");
        assertEquals(created, AgentMemoryService.recencyBase(null, created, accessed), "缺省=event");
        assertEquals(accessed, AgentMemoryService.recencyBase("access", created, accessed), "access=最近命中");
        assertEquals(created, AgentMemoryService.recencyBase("access", created, null), "无命中回退创建时间");
    }

    /**
     * Exponential recency decay: no baseline gives 0, something that just happened gives 1, half way through the decay
     * gives about e to the power of minus one, and a negative age is clamped to 1.
     */
    @Test
    void recencyScoreDecaysExponentially() {
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        assertEquals(0, AgentMemoryService.recencyScore(null, now, 24), 1e-9, "无基准=0");
        assertEquals(1, AgentMemoryService.recencyScore(now, now, 24), 1e-9, "刚发生=1");
        assertEquals(1, AgentMemoryService.recencyScore(now.plusHours(1), now, 24), 1e-9, "now 早于基准钳制 1");
        double afterDay = AgentMemoryService.recencyScore(now.minusHours(24), now, 24);
        assertEquals(Math.exp(-1), afterDay, 1e-9, "24 小时=衰减半程 e^-1");
        double after2Days = AgentMemoryService.recencyScore(now.minusHours(48), now, 24);
        assertTrue(after2Days < afterDay, "越久远新近度越低");
    }

    /**
     * The total retrieval score is dominated by importance and adds recency and relevance.
     */
    @Test
    void retrievalScoreWeights() {
        // An old high-importance memory against a new low-importance one: importance dominates, since 2 times 5 beats 2
        // times 1 plus 3, so the high-importance one still wins.
        double highOld = AgentMemoryService.retrievalScore(5, 0.1, 0);
        double lowNew = AgentMemoryService.retrievalScore(1, 1.0, 0);
        assertTrue(highOld > lowNew, "重要度主导：高重要度旧记忆仍高于低重要度新记忆");
        // Relevance adds points: with equal importance and equal recency, the memory related to the query scores
        // higher.
        double related = AgentMemoryService.retrievalScore(3, 0.5, 0.8);
        double unrelated = AgentMemoryService.retrievalScore(3, 0.5, 0);
        assertTrue(related > unrelated, "relevance 加分");
    }

    /**
     * Retrieval with recency decay and relevance degradation sorts by score, takes the top K and refreshes
     * last_access_at and access_count on a hit.
     */
    @Test
    void retrieveRanksByScoreAndTouches() {
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        ActorMemory imp5 = mem(1L, 5, now.minusHours(1), "昨日与城主密谈边境战事");
        ActorMemory imp1 = mem(2L, 1, now.minusMinutes(5), "今晨在集市买了三个馒头");
        ActorMemory imp3 = mem(3L, 3, now.minusDays(2), "三天前参与城防巡视");
        when(memoryRepository.findByProjectIdAndCharacterRefAndDeletedOrderByCreatedAtDesc(100L, "npc:3", 0))
                .thenReturn(List.of(imp5, imp1, imp3));

        List<ActorMemory> result = service.retrieve(100L, "npc:3", "密谈边境战事", 2);

        assertEquals(2, result.size(), "topK=2");
        assertEquals("昨日与城主密谈边境战事", result.get(0).getContent(),
                "重要度最高且 query 相关（relevance 命中）应排第一");
        // A hit refreshes last_access_at and access_count.
        ArgumentCaptor<ActorMemory> touched = ArgumentCaptor.forClass(ActorMemory.class);
        verify(memoryRepository, times(2)).save(touched.capture());
        for (ActorMemory t : touched.getAllValues()) {
            assertEquals(1, t.getAccessCount());
        }
    }

    /**
     * Retrieval without a query sorts by importance and recency only, and an empty argument or an illegal ref yields an
     * empty list.
     */
    @Test
    void retrieveWithoutQueryAndInvalidRef() {
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        ActorMemory imp5 = mem(1L, 5, now.minusDays(3), "旧高重要");
        ActorMemory imp1 = mem(2L, 1, now.minusMinutes(1), "新低重要");
        when(memoryRepository.findByProjectIdAndCharacterRefAndDeletedOrderByCreatedAtDesc(100L, "npc:9", 0))
                .thenReturn(List.of(imp5, imp1));

        List<ActorMemory> result = service.retrieve(100L, "npc:9", null, 5);
        assertEquals(2, result.size());
        assertEquals("旧高重要", result.get(0).getContent(), "无 query 时重要度优先");

        assertTrue(service.retrieve(null, "npc:1", "q", 5).isEmpty());
        assertTrue(service.retrieve(100L, "  ", "q", 5).isEmpty());
        verify(memoryRepository, never()).findByProjectIdAndCharacterRefAndDeletedOrderByCreatedAtDesc(eq(1L), anyString(), eq(0));
    }

    /**
     * Retrieval for a special character stays compatible with existing data: old memories that have only a character_id
 * and no ref, as written before, are included as well.
     */
    @Test
    void retrieveMergesLegacyCharacterIdMemories() {
        LocalDateTime now = LocalDateTime.of(2026, 8, 21, 12, 0);
        ActorMemory legacy = mem(9L, 4, now.minusHours(2), "存量旧记忆仅 character_id");
        when(memoryRepository.findByProjectIdAndCharacterRefAndDeletedOrderByCreatedAtDesc(100L, "npc:3", 0))
                .thenReturn(List.of());
        when(memoryRepository.findByProjectIdAndCharacterIdAndTypeInAndDeletedOrderByCreatedAtDesc(
                eq(100L), eq(3L), anyList(), eq(0))).thenReturn(List.of(legacy));

        List<ActorMemory> result = service.retrieve(100L, "npc:3", null, 5);
        assertEquals(1, result.size());
        assertEquals("存量旧记忆仅 character_id", result.get(0).getContent());
    }

    // ==================== scenario-specific injector integration through the MemoryInjectorService field ====================

    /**
 * With the injector available, the dialogue scenario of memoryContext goes through the unified injector, using
     * build and render, instead of the old rankForInjection path.
     */
    @Test
    void memoryContextUsesInjectorWhenAvailable() {
        ReflectionTestUtils.setField(service, "memoryEnabled", true);
        MemoryInjectorService injector = Mockito.mock(MemoryInjectorService.class);
        ReflectionTestUtils.setField(service, "injectorService", injector);
        MemoryInjectorService.InjectionResult result = new MemoryInjectorService.InjectionResult(
                Map.of("l2", new MemoryInjectorService.Segment("l2", "【长期记忆】L2", "【长期记忆】注入文本", 10, List.of())),
                "dialog");
        when(injector.build(eq(100L), eq("npc:3"), eq("dialog"), isNull(), isNull())).thenReturn(result);
        when(injector.render(result)).thenReturn("【长期记忆】注入文本");

        String out = service.memoryContext(1L, 100L, 3L, null);
        assertEquals("【长期记忆】注入文本", out);
        verify(injector).build(100L, "npc:3", "dialog", null, null);
        verify(memoryRepository, never())
                .findByProjectIdAndCharacterIdAndTypeInAndDeletedOrderByCreatedAtDesc(anyLong(), anyLong(), anyList(), eq(0));
    }

    /**
 * When the injector returns nothing, because it is unavailable or has no content, the old rankForInjection path
     * takes over and keeps the previous behaviour.
     */
    @Test
    void memoryContextFallsBackWhenInjectorReturnsEmpty() {
        ReflectionTestUtils.setField(service, "memoryEnabled", true);
        // The old rankForInjection path uses the topK field, which is independent of retrievalTopK used by retrieve.
        ReflectionTestUtils.setField(service, "topK", 8);
        MemoryInjectorService injector = Mockito.mock(MemoryInjectorService.class);
        ReflectionTestUtils.setField(service, "injectorService", injector);
        when(injector.build(anyLong(), anyString(), anyString(), isNull(), any())).thenReturn(
                MemoryInjectorService.InjectionResult.empty("dialog"));
        when(injector.render(any())).thenReturn("");
        LocalDateTime now = LocalDateTime.of(2026, 9, 1, 12, 0);
        when(memoryRepository.findByProjectIdAndCharacterIdAndTypeInAndDeletedOrderByCreatedAtDesc(
                eq(100L), eq(3L), anyList(), eq(0)))
                .thenReturn(List.of(mem(1L, 5, now, "罗小黑擅长酿酒")));
        when(memoryRepository.findByProjectIdAndCharacterIdIsNullAndDeletedOrderByCreatedAtDesc(anyLong(), eq(0)))
                .thenReturn(List.of());

        String out = service.memoryContext(1L, 100L, 3L, null);
        assertTrue(out.contains("罗小黑擅长酿酒"), "注入器空结果应回退旧路径注入角色级记忆");
    }

    /**
     * The overload that takes a query passes it through to the injector as the situational text for the tier decision
     * and the semantic L2 retrieval. This fixes the defect where dialogue injection used an empty query, so memory_tier
 * ran on nothing and L2 relevance stayed at 0, as measured in the long run.
     */
    @Test
    void memoryContextThreadsQueryToInjector() {
        ReflectionTestUtils.setField(service, "memoryEnabled", true);
        MemoryInjectorService injector = Mockito.mock(MemoryInjectorService.class);
        ReflectionTestUtils.setField(service, "injectorService", injector);
        MemoryInjectorService.InjectionResult result = new MemoryInjectorService.InjectionResult(
                Map.of("l2", new MemoryInjectorService.Segment("l2", "【长期记忆】L2", "【长期记忆】注入文本", 10, List.of())),
                "dialog");
        when(injector.build(eq(100L), eq("npc:3"), eq("dialog"), eq("今日集市上发生了什么"), isNull()))
                .thenReturn(result);
        when(injector.render(result)).thenReturn("【长期记忆】注入文本");

        String out = service.memoryContext(1L, 100L, 3L, "今日集市上发生了什么", null);

        assertEquals("【长期记忆】注入文本", out);
        verify(injector).build(100L, "npc:3", "dialog", "今日集市上发生了什么", null);
    }

    /**
     * Memory text hygiene: transport markers stripped, and the source mapped to action by the decision marker, where the
     * old implementation wrote the table default dialog for every row.
     */
    @Test
    void recordObservationStripsTransportAndMapsSource() {
        when(memoryRepository.findByProjectIdAndCharacterRefAndDeletedOrderByCreatedAtDesc(anyLong(), anyString(), eq(0)))
                .thenReturn(List.of());

        service.recordObservation(100L, "npc:3",
                "沈伯年：途中交互（周春妮）：停下与周春妮搭话：春妮，这么晚了还往祠里来？", 3, "AI");

        ArgumentCaptor<ActorMemory> cap = ArgumentCaptor.forClass(ActorMemory.class);
        verify(memoryRepository).save(cap.capture());
        ActorMemory m = cap.getValue();
        assertEquals("停下与周春妮搭话：春妮，这么晚了还往祠里来？", m.getContent());
        assertEquals("action", m.getSource(), "决策来源标记应归为 action 来源");
        assertEquals("AI", m.getDecisionSource());
    }

    /**
     * A daily plan is stored as one readable "what happens at which hour" line, not the raw plan JSON.
     */
    @Test
    void recordPlanStoresReadableDigest() {
        when(memoryRepository.findByProjectIdAndCharacterRefAndDeletedOrderByCreatedAtDesc(anyLong(), anyString(), eq(0)))
                .thenReturn(List.of());
        String json = "{\"date_game_day\":377712,\"items\":[{\"hour\":6,\"action\":\"起身烧水。\",\"target\":\"\"},"
                + "{\"hour\":8,\"action\":\"巡渠\",\"target\":\"\"}]}";

        service.recordPlan(100L, "npc:3", json, 3);

        ArgumentCaptor<ActorMemory> cap = ArgumentCaptor.forClass(ActorMemory.class);
        verify(memoryRepository, org.mockito.Mockito.atLeastOnce()).save(cap.capture());
        ActorMemory plan = cap.getAllValues().stream()
                .filter(x -> "plan".equals(x.getType())).findFirst().orElseThrow();
        assertEquals("Today's plan: 6:00 起身烧水; 8:00 巡渠。", plan.getContent());
    }

    // ==================== Helpers ====================

    /** Builds a memory entity. */
    private ActorMemory mem(long id, int importance, LocalDateTime createdAt, String content) {
        ActorMemory m = new ActorMemory();
        m.setId(id);
        m.setProjectId(100L);
        m.setImportance(importance);
        m.setCreatedAt(createdAt);
        m.setContent(content);
        m.setDeleted(0);
        return m;
    }
}

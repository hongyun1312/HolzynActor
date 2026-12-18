package com.holzyn.actor.domain.knowledge.service;

import com.holzyn.actor.domain.knowledge.entity.ActorKnowledgeDoc;
import com.holzyn.actor.domain.knowledge.repository.ActorKnowledgeDocRepository;
import com.holzyn.actor.domain.project.entity.ActorProject;
import com.holzyn.actor.domain.project.repository.ActorProjectRepository;
import com.holzyn.actor.domain.world.service.WorldClockService;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import com.holzyn.actor.domain.knowledge.service.KnowledgeLifecycleService;

/**
 * Unit tests of the knowledge-layer lifecycle, P1 item 2.2.
 *
 * They cover the four-state decision with the hot, warm, stale and archived threshold boundaries and their protection, the
 * periodical sweep that migrates by game-day difference so that no access decays one level at a time, archived documents
 * never migrate automatically and a missing clock skips the sweep instead of decaying by mistake, the reference-rate
 * driver where recordAccess increments the count, refreshes the time and revives a stale document, the decay and rise of
 * confidence, manual archiving and restoration, and the switch gate.
 *
 * The wiring constructs the service directly from a mocked repository, which is its only constructor argument, and injects
 * worldClock with ReflectionTestUtils.setField, with gameHourAt converting a real day difference into 24 hours each, so
 * that a baseline of game day 100 minus N days drives the thresholds against the current game day of 101 directly.
 */
class KnowledgeLifecycleServiceTest {

    private static final long PROJECT_ID = 100L;

    private final ActorKnowledgeDocRepository docRepo = mock(ActorKnowledgeDocRepository.class);
    private final com.holzyn.actor.shared.port.project.ProjectPort projectPort = mock(com.holzyn.actor.shared.port.project.ProjectPort.class);
    private final WorldClockService clock = mock(WorldClockService.class);
    private final KnowledgeLifecycleService service = new KnowledgeLifecycleService(docRepo, projectPort);

    /** Baseline of the current game day, day 101 at zero hour, with last_game_second at 101 times 86400. */
    private static final long NOW_GAME_DAY = 101L;

    private void stubClock() {
        // The current engine second is day 101 at zero hour, with a rate of 4 game seconds per real second, so N real days
        // equal N times 4 game days
        when(clock.currentEngineGameSecond(PROJECT_ID)).thenReturn(NOW_GAME_DAY * 86400L);
        when(clock.rateOf(PROJECT_ID)).thenReturn(4);
        ReflectionTestUtils.setField(service, "worldClockService", clock);
    }

    private ActorKnowledgeDoc doc(Long id, String state, LocalDateTime lastAccessAt, Double confidence, Integer accessCount) {
        ActorKnowledgeDoc d = new ActorKnowledgeDoc();
        d.setId(id);
        d.setProjectId(PROJECT_ID);
        d.setTitle("知识-" + id);
        d.setContent("内容-" + id);
        d.setLifecycleState(state);
        d.setConfidence(confidence);
        d.setAccessCount(accessCount);
        d.setLastAccessAt(lastAccessAt);
        d.setCreatedAt(LocalDateTime.now().minusDays(30));
        return d;
    }

    // ==================== Pure logic of the state decision ====================

    @Test
    void evaluateStateBoundaries() {
        // The default thresholds are 3, 7 and 14
        assertEquals(KnowledgeLifecycleService.STATE_HOT, KnowledgeLifecycleService.evaluateState(0, 3, 7, 14));
        assertEquals(KnowledgeLifecycleService.STATE_HOT, KnowledgeLifecycleService.evaluateState(2, 3, 7, 14));
        assertEquals(KnowledgeLifecycleService.STATE_WARM, KnowledgeLifecycleService.evaluateState(3, 3, 7, 14));
        assertEquals(KnowledgeLifecycleService.STATE_WARM, KnowledgeLifecycleService.evaluateState(6, 3, 7, 14));
        assertEquals(KnowledgeLifecycleService.STATE_STALE, KnowledgeLifecycleService.evaluateState(7, 3, 7, 14));
        assertEquals(KnowledgeLifecycleService.STATE_STALE, KnowledgeLifecycleService.evaluateState(13, 3, 7, 14));
        assertEquals(KnowledgeLifecycleService.STATE_ARCHIVED, KnowledgeLifecycleService.evaluateState(14, 3, 7, 14));
        assertEquals(KnowledgeLifecycleService.STATE_ARCHIVED, KnowledgeLifecycleService.evaluateState(99, 3, 7, 14));
    }

    /** Threshold protection: a non-increasing or illegal threshold is forced to increase, keeping h plus 1 and s plus 1 monotonic so that a negative window cannot cause a wrong migration. */
    @Test
    void evaluateStateProtectsThresholds() {
        // Equal values are protected into h=3, s=4 and a=5
        assertEquals(KnowledgeLifecycleService.STATE_HOT, KnowledgeLifecycleService.evaluateState(2, 3, 3, 3));
        assertEquals(KnowledgeLifecycleService.STATE_WARM, KnowledgeLifecycleService.evaluateState(3, 3, 3, 3));
        assertEquals(KnowledgeLifecycleService.STATE_STALE, KnowledgeLifecycleService.evaluateState(4, 3, 3, 3));
        assertEquals(KnowledgeLifecycleService.STATE_ARCHIVED, KnowledgeLifecycleService.evaluateState(5, 3, 3, 3));
        // Zero values are protected into h=1, s=2 and a=3
        assertEquals(KnowledgeLifecycleService.STATE_HOT, KnowledgeLifecycleService.evaluateState(0, 0, 0, 0));
        assertEquals(KnowledgeLifecycleService.STATE_WARM, KnowledgeLifecycleService.evaluateState(1, 0, 0, 0));
        assertEquals(KnowledgeLifecycleService.STATE_STALE, KnowledgeLifecycleService.evaluateState(2, 0, 0, 0));
        assertEquals(KnowledgeLifecycleService.STATE_ARCHIVED, KnowledgeLifecycleService.evaluateState(3, 0, 0, 0));
    }

    /** Confidence rises on bridge confirmation, revival by access or restoration up to a cap of 1.0, and decays down to a floor of 0.1. */
    @Test
    void confidenceBounds() {
        assertEquals(1.0, KnowledgeLifecycleService.boostConfidence(0.95), 1e-9);
        assertEquals(0.6, KnowledgeLifecycleService.boostConfidence(0.5), 1e-9);
    }

    // ==================== Reference-rate driver through recordAccess ====================

    /** A hit counts as a reference: access_count rises by one and last_access_at is refreshed. */
    @Test
    void recordAccessCountsAndRefreshes() {
        ActorKnowledgeDoc d = doc(1L, KnowledgeLifecycleService.STATE_HOT, LocalDateTime.now().minusDays(10), 0.5, 3);
        when(docRepo.findAllById(List.of(1L))).thenReturn(List.of(d));
        stubClock();

        int n = service.recordAccess(PROJECT_ID, List.of(1L));

        assertEquals(1, n);
        assertEquals(4, d.getAccessCount(), "计数 +1");
        assertNotNull(d.getLastAccessAt(), "时间刷新");
        assertEquals(KnowledgeLifecycleService.STATE_HOT, d.getLifecycleState(), "hot 保持");
    }

    /** Revival by access: a stale document referenced again becomes warm and its confidence rises. */
    @Test
    void recordAccessRevivesStale() {
        ActorKnowledgeDoc d = doc(2L, KnowledgeLifecycleService.STATE_STALE, LocalDateTime.now().minusDays(20), 0.2, 0);
        when(docRepo.findAllById(List.of(2L))).thenReturn(List.of(d));
        stubClock();

        service.recordAccess(PROJECT_ID, List.of(2L));

        assertEquals(KnowledgeLifecycleService.STATE_WARM, d.getLifecycleState(), "stale→warm 复活");
        assertEquals(0.3, d.getConfidence(), 1e-9, "置信度提升");
    }

    /** A docId belonging to another project is not counted, because ownership is checked. */
    @Test
    void recordAccessIgnoresOtherProject() {
        ActorKnowledgeDoc d = doc(3L, KnowledgeLifecycleService.STATE_HOT, LocalDateTime.now(), 0.5, 0);
        d.setProjectId(999L);
        when(docRepo.findAllById(List.of(3L))).thenReturn(List.of(d));
        stubClock();

        assertEquals(0, service.recordAccess(PROJECT_ID, List.of(3L)), "非本项目不计");
        assertEquals(0, d.getAccessCount());
    }

    // ==================== Decay sweep through scanProject ====================

    /** Every interval, with a rate of 4 where one real day equals 4 game days: 0 days stays hot, 1 day moves hot to warm, 2 days move warm to stale and 4 days move stale to archived. */
    @Test
    void scanProjectMigratesAllLevels() {
        ActorKnowledgeDoc hot = doc(1L, KnowledgeLifecycleService.STATE_HOT, LocalDateTime.now(), 0.6, 5);
        ActorKnowledgeDoc toWarm = doc(2L, KnowledgeLifecycleService.STATE_HOT, LocalDateTime.now().minusDays(1), 0.5, 2);
        ActorKnowledgeDoc toStale = doc(3L, KnowledgeLifecycleService.STATE_WARM, LocalDateTime.now().minusDays(2), 0.4, 1);
        ActorKnowledgeDoc toArchived = doc(4L, KnowledgeLifecycleService.STATE_STALE, LocalDateTime.now().minusDays(4), 0.2, 0);
        when(docRepo.findByProjectIdOrderByIdAsc(PROJECT_ID)).thenReturn(List.of(hot, toWarm, toStale, toArchived));
        stubClock();

        KnowledgeLifecycleService.ScanResult r = service.scanProject(PROJECT_ID);

        assertEquals(4, r.evaluated());
        assertEquals(3, r.migrated());
        assertEquals(KnowledgeLifecycleService.STATE_HOT, hot.getLifecycleState(), "近期访问保持 hot");
        assertEquals(KnowledgeLifecycleService.STATE_WARM, toWarm.getLifecycleState(), "hot→warm");
        assertEquals(KnowledgeLifecycleService.STATE_STALE, toStale.getLifecycleState(), "warm→stale");
        assertEquals(KnowledgeLifecycleService.STATE_ARCHIVED, toArchived.getLifecycleState(), "stale→archived");
        assertEquals(1, r.byState().getOrDefault(KnowledgeLifecycleService.STATE_WARM, 0));
        assertEquals(1, r.byState().getOrDefault(KnowledgeLifecycleService.STATE_STALE, 0));
        assertEquals(1, r.byState().getOrDefault(KnowledgeLifecycleService.STATE_ARCHIVED, 0));
    }

    /** Decay also lowers the confidence by 0.1 per level, down to a floor of 0.1. */
    @Test
    void scanProjectDecaysConfidence() {
        ActorKnowledgeDoc toArchived = doc(4L, KnowledgeLifecycleService.STATE_STALE, LocalDateTime.now().minusDays(4), 0.15, 0);
        when(docRepo.findByProjectIdOrderByIdAsc(PROJECT_ID)).thenReturn(List.of(toArchived));
        stubClock();

        service.scanProject(PROJECT_ID);

        assertEquals(KnowledgeLifecycleService.STATE_ARCHIVED, toArchived.getLifecycleState());
        assertEquals(0.1, toArchived.getConfidence(), 1e-9, "衰减至下限 0.1");
    }

    /** An archived document never migrates automatically, since restoration goes through the manual endpoint. */
    @Test
    void scanProjectSkipsArchived() {
        ActorKnowledgeDoc archived = doc(5L, KnowledgeLifecycleService.STATE_ARCHIVED, LocalDateTime.now().minusDays(99), 0.1, 0);
        when(docRepo.findByProjectIdOrderByIdAsc(PROJECT_ID)).thenReturn(List.of(archived));
        stubClock();

        KnowledgeLifecycleService.ScanResult r = service.scanProject(PROJECT_ID);

        assertEquals(0, r.evaluated(), "archived 不参与评估");
        assertEquals(0, r.migrated());
        assertEquals(KnowledgeLifecycleService.STATE_ARCHIVED, archived.getLifecycleState());
    }

    /** A document never referenced, with last_access_at null and access_count 0, does not decay and stays hot, which keeps the existing documents from being archived in bulk by mistake. */
    @Test
    void scanProjectNeverAccessedStaysHot() {
        ActorKnowledgeDoc neverUsed = doc(9L, KnowledgeLifecycleService.STATE_HOT, null, 0.5, 0);
        neverUsed.setCreatedAt(LocalDateTime.now().minusDays(60)); // created long ago and still never used
        when(docRepo.findByProjectIdOrderByIdAsc(PROJECT_ID)).thenReturn(List.of(neverUsed));
        stubClock();

        KnowledgeLifecycleService.ScanResult r = service.scanProject(PROJECT_ID);

        assertEquals(1, r.evaluated());
        assertEquals(0, r.migrated(), "从未被引用不衰减");
        assertEquals(KnowledgeLifecycleService.STATE_HOT, neverUsed.getLifecycleState());
    }

    /** With the world clock missing, everything is skipped instead of decaying by mistake. */
    @Test
    void scanProjectWithoutClockSkipsAll() {
        ActorKnowledgeDoc d = doc(6L, KnowledgeLifecycleService.STATE_HOT, LocalDateTime.now().minusDays(30), 0.5, 0);
        when(docRepo.findByProjectIdOrderByIdAsc(PROJECT_ID)).thenReturn(List.of(d));
        // No clock is injected, so currentGameDay is null and the sweep is skipped

        KnowledgeLifecycleService.ScanResult r = service.scanProject(PROJECT_ID);

        assertEquals(0, r.evaluated());
        assertEquals(1, r.skipped());
        assertEquals(KnowledgeLifecycleService.STATE_HOT, d.getLifecycleState(), "时钟缺失不迁移");
    }

    /** With the switch off the sweep does nothing. */
    @Test
    void scanProjectDisabledReturnsEmpty() {
        ReflectionTestUtils.setField(service, "enabled", false);
        stubClock();
        when(docRepo.findByProjectIdOrderByIdAsc(PROJECT_ID)).thenReturn(List.of(
                doc(7L, KnowledgeLifecycleService.STATE_HOT, LocalDateTime.now().minusDays(99), 0.5, 0)));

        KnowledgeLifecycleService.ScanResult r = service.scanProject(PROJECT_ID);

        assertEquals(0, r.evaluated());
        assertEquals(0, r.migrated());
    }

    // ==================== Whole-project sweep, manual archiving and restoration ====================

    /** The whole-project sweep walks every project. */
    @Test
    void scanAllProjectsIteratesProjects() {
        when(projectPort.allProjectIds()).thenReturn(List.of(PROJECT_ID));
        when(docRepo.findByProjectIdOrderByIdAsc(PROJECT_ID)).thenReturn(List.of(
                doc(1L, KnowledgeLifecycleService.STATE_STALE, LocalDateTime.now().minusDays(4), 0.2, 0)));
        stubClock();

        Map<Long, KnowledgeLifecycleService.ScanResult> out = service.scanAllProjects();

        assertEquals(1, out.size());
        assertEquals(1, out.get(PROJECT_ID).migrated());
    }

    /** Manual archiving and restoration: archiving lowers the confidence by 0.1 and restoring raises it by 0.1, back to where it started. */
    @Test
    void manualArchiveAndRestore() {
        ActorKnowledgeDoc d = doc(8L, KnowledgeLifecycleService.STATE_WARM, LocalDateTime.now(), 0.5, 1);
        when(docRepo.findById(8L)).thenReturn(java.util.Optional.of(d));
        stubClock();

        assertEquals(1, service.archiveDoc(8L), "归档成功");
        assertEquals(KnowledgeLifecycleService.STATE_ARCHIVED, d.getLifecycleState());
        assertEquals(0.4, d.getConfidence(), 1e-9, "归档衰减 -0.1");

        assertEquals(1, service.restoreDoc(8L), "还原成功");
        assertEquals(KnowledgeLifecycleService.STATE_WARM, d.getLifecycleState(), "还原为 warm");
        assertEquals(0.5, d.getConfidence(), 1e-9, "还原提升 +0.1 回到原值");

        assertEquals(0, service.restoreDoc(8L), "非 archived 不可再还原");
        assertEquals(1, service.archiveDoc(8L), "warm 可再次归档");
        assertEquals(KnowledgeLifecycleService.STATE_ARCHIVED, d.getLifecycleState());
        assertEquals(0, service.archiveDoc(8L), "已 archived 不可重复归档");
    }

    /** The switch also gates the manual operations. */
    @Test
    void manualOpsDisabled() {
        ReflectionTestUtils.setField(service, "enabled", false);
        assertEquals(0, service.archiveDoc(8L));
        assertEquals(0, service.restoreDoc(8L));
        assertEquals(0, service.recordAccess(PROJECT_ID, List.of(1L)));
    }
}

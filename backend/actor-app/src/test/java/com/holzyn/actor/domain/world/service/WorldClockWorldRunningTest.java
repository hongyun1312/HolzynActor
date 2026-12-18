package com.holzyn.actor.domain.world.service;

import com.holzyn.actor.domain.project.entity.ActorProject;
import com.holzyn.actor.shared.dto.project.ProjectView;
import com.holzyn.actor.shared.port.project.ProjectPort;
import com.holzyn.actor.domain.world.dto.WorldClockDTO;
import com.holzyn.actor.domain.world.entity.ActorWorldClock;
import com.holzyn.actor.domain.world.repository.ActorWorldClockRepository;
import com.holzyn.actor.domain.world.repository.ActorWorldSettingRepository;
import com.holzyn.actor.domain.world.vo.WorldClockVO;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import com.holzyn.actor.domain.world.service.WorldClockService;

/**
 * Unit tests for the keep world running switch of WorldClockService (F3 world_running).
 *
 * Verifies that turning the switch on for an existing row resets the engine catch-up baseline so the history before the
 * switch is not replayed, that turning it off stores 0 without writing the baseline, and that a new clock row starts
 * with the switch on, since new projects default to on by product decision.
 */
class WorldClockWorldRunningTest {

    private final ActorWorldClockRepository clockRepo = Mockito.mock(ActorWorldClockRepository.class);
    private final ProjectPort projectRepo = Mockito.mock(ProjectPort.class);
    private final ActorWorldSettingRepository settingRepo = Mockito.mock(ActorWorldSettingRepository.class);

    private WorldClockService service() {
        return new WorldClockService(clockRepo, projectRepo, settingRepo);
    }

    private ProjectView project() {
        return new ProjectView(1L, 1L, "项目", java.time.LocalDateTime.now());
    }

    private ActorWorldClock clock(int worldRunning) {
        ActorWorldClock c = new ActorWorldClock();
        c.setProjectId(1L);
        c.setRate(24);
        c.setWorldStartAt(LocalDateTime.of(2026, 1, 1, 0, 0));
        c.setWorldStartGameHour(0L);
        c.setPaused(0);
        c.setWorldRunning(worldRunning);
        c.setLastGameHour(0L);
        return c;
    }

    /**
     * Off to on: world_running becomes 1 and the engine catch-up baseline resets to now, so the backlog accumulated
     * before the switch is not replayed.
     */
    @Test
    void turnOnRunningResetsBaseline() {
        ActorWorldClock c = clock(0);
        when(projectRepo.existsForUser(1L, 1L)).thenReturn(true);
        when(clockRepo.findByProjectId(1L)).thenReturn(Optional.of(c));
        when(clockRepo.save(any(ActorWorldClock.class))).thenAnswer(inv -> inv.getArgument(0));

        WorldClockVO vo = service().updateClock(1L, 1L, new WorldClockDTO(null, null, 1, null, null));
        assertEquals(1, vo.getWorldRunning(), "开启持续运行");
        assertNotNull(c.getLastEngineRunAt(), "开启时重置回补基准");
    }

    /**
     * On to off: world_running becomes 0, which stops the engine from advancing this project at all.
     */
    @Test
    void turnOffRunning() {
        ActorWorldClock c = clock(1);
        c.setLastEngineRunAt(LocalDateTime.of(2026, 8, 21, 10, 0));
        when(projectRepo.existsForUser(1L, 1L)).thenReturn(true);
        when(clockRepo.findByProjectId(1L)).thenReturn(Optional.of(c));
        when(clockRepo.save(any(ActorWorldClock.class))).thenAnswer(inv -> inv.getArgument(0));

        WorldClockVO vo = service().updateClock(1L, 1L, new WorldClockDTO(null, null, 0, null, null));
        assertEquals(0, vo.getWorldRunning(), "关闭持续运行");
        assertNotNull(c.getLastEngineRunAt(), "关闭仅置 0，不回写基准（重新开启时再重置）");
    }

    /**
     * A new clock row starts with keep running on, since new projects default to on while an existing row keeps it off
     * through a NULL column.
     *
     * Lazy creation runs as a first lookup, a recheck under the lock, an insert and a reread. The insert itself is a
     * native SQL call on the repository, insertRow, in its own transaction, and the entity is reread afterwards, so this
     * case supplies three lookup results in call order.
     */
    @Test
    void newClockDefaultsToRunning() {
        ActorWorldClock created = clock(1);
        created.setLastGameSecond(0L);
        created.setLastEngineRunAt(LocalDateTime.now());
        when(projectRepo.existsForUser(1L, 1L)).thenReturn(true);
        when(clockRepo.findByProjectId(1L)).thenReturn(Optional.empty(), Optional.empty(),
                Optional.of(created));
        when(projectRepo.projectOf(1L)).thenReturn(project());

        WorldClockVO vo = service().getClock(1L, 1L);
        assertEquals(1, vo.getWorldRunning(), "新建时钟行默认持续运行开");
        assertNotNull(vo.getLastEngineRunAt(), "新建时钟行回补基准=创建时刻");
        verify(clockRepo).insertRow(eq(1L), eq(24), any(), any());
    }

    /**
     * An existing row with a null world_running shows as 0 in the view object, because existing rows default to off and
     * need the switch turned on by hand.
     */
    @Test
    void legacyNullRunningShowsOff() {
        ActorWorldClock c = clock(0);
        c.setWorldRunning(null);
        when(projectRepo.existsForUser(1L, 1L)).thenReturn(true);
        when(clockRepo.findByProjectId(1L)).thenReturn(Optional.of(c));
        when(clockRepo.save(any(ActorWorldClock.class))).thenAnswer(inv -> inv.getArgument(0));

        WorldClockVO vo = service().updateClock(1L, 1L, new WorldClockDTO(null, null, null, null, null));
        assertEquals(0, vo.getWorldRunning(), "存量 NULL 视为关");
        assertNull(c.getLastEngineRunAt(), "不更新则基准保持不变");
    }

    // ============ P0-6 regression for the second long run defect of config writes must go through a narrow column update ============

    /**
     * P0-6 regression one, a pure rate change: the configuration path writes only configuration columns through
     * updateConfig and no longer saves the whole entity. Writing the whole entity back used to overwrite the position
     * and baseline that the engine tick wrote concurrently with the snapshot taken before the transaction, which the
     * second long run measured: setting the rate to 8 while paused was pushed back to 6 after the world was reopened,
     * setting 6 was pushed back to 8, and the calendar offset drifted from -196s to +1207s. A pure rate change resets no
     * baseline, so lastEngineRunAt stays null and the stored value is kept instead of being overwritten by an old
     * snapshot.
     */
    @Test
    void rateOnlyChangeUsesNarrowUpdateAndKeepsBaseline() {
        ActorWorldClock c = clock(1);
        c.setLastEngineRunAt(LocalDateTime.of(2026, 8, 21, 10, 0));
        when(projectRepo.existsForUser(1L, 1L)).thenReturn(true);
        when(clockRepo.findByProjectId(1L)).thenReturn(Optional.of(c));

        WorldClockVO vo = service().updateClock(1L, 1L, new WorldClockDTO(8, null, null, null, null));

        assertEquals(8, vo.getRate(), "速率生效");
        verify(clockRepo, never()).save(any(ActorWorldClock.class));
        verify(clockRepo).updateConfig(eq(1L), eq(8), eq(0), isNull(), eq(1),
                eq(LocalDateTime.of(2026, 1, 1, 0, 0)), eq(0L), isNull());
    }

    /**
     * P0-6 regression two, resuming from a pause: only when this method really resets the catch-up baseline, which
     * happens on resume or when keep running is switched on, is last_engine_run_at written as a non-null value, so the
     * promise that the frozen period is never replayed still holds.
     */
    @Test
    void unpausePassesFreshBaselineInNarrowUpdate() {
        ActorWorldClock c = clock(1);
        c.setPaused(1);
        LocalDateTime pausedAt = LocalDateTime.of(2026, 8, 21, 10, 0);
        c.setPausedAt(pausedAt);
        c.setLastEngineRunAt(LocalDateTime.of(2026, 8, 21, 10, 0));
        when(projectRepo.existsForUser(1L, 1L)).thenReturn(true);
        when(clockRepo.findByProjectId(1L)).thenReturn(Optional.of(c));

        service().updateClock(1L, 1L, new WorldClockDTO(null, false, null, null, null));

        ArgumentCaptor<LocalDateTime> base = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(clockRepo).updateConfig(eq(1L), anyInt(), eq(0), isNull(), anyInt(), any(), any(), base.capture());
        assertNotNull(base.getValue(), "恢复时写入新基准（不补冻结期）");
        assertTrue(base.getValue().isAfter(pausedAt), "基准=恢复时刻（晚于暂停时刻）");
    }
}

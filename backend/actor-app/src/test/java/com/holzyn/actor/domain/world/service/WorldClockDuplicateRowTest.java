package com.holzyn.actor.domain.world.service;

import com.holzyn.actor.domain.world.entity.ActorWorldClock;
import com.holzyn.actor.domain.world.repository.ActorWorldClockRepository;
import com.holzyn.actor.domain.world.repository.ActorWorldSettingRepository;
import com.holzyn.actor.domain.world.vo.WorldClockVO;
import com.holzyn.actor.shared.port.project.ProjectPort;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.dao.IncorrectResultSizeDataAccessException;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Regression for the fallback read that copes with several world clock rows for one project.
 *
 * The defect being guarded: uk_world_clock_project is a unique index added later, so worlds that existed before the
 * index took effect, along with any concurrent first read before it was backfilled, left several rows in
 * wld.world_clock while every caller performs a single row query. Finding three rows threw
 * NonUniqueResultException, so each world engine tick failed, the world time step of initialisation hung outright, and
 * the clock endpoints returned 500 across the board. The fallback read only keeps a world running, and the actual
 * convergence is left to the migration.
 */
class WorldClockDuplicateRowTest {

    private final ActorWorldClockRepository clockRepo = Mockito.mock(ActorWorldClockRepository.class);
    private final ProjectPort projectRepo = Mockito.mock(ProjectPort.class);
    private final ActorWorldSettingRepository settingRepo = Mockito.mock(ActorWorldSettingRepository.class);

    private WorldClockService service() {
        return new WorldClockService(clockRepo, projectRepo, settingRepo);
    }

    /** The row at the furthest position, which is the row the migration keeps. */
    private ActorWorldClock advancedRow() {
        ActorWorldClock c = new ActorWorldClock();
        c.setProjectId(1L);
        c.setRate(24);
        c.setPaused(0);
        c.setWorldRunning(1);
        c.setWorldStartAt(LocalDateTime.now().minusDays(1));
        c.setWorldStartGameHour(0L);
        c.setLastGameHour(3L);
        c.setLastGameSecond(11_010L);
        return c;
    }

    @Test
    void duplicateRowsFallBackToMostAdvancedRowInsteadOfFailing() {
        ActorWorldClock row = advancedRow();
        when(projectRepo.existsForUser(1L, 1L)).thenReturn(true);
        when(clockRepo.findByProjectId(1L)).thenThrow(new IncorrectResultSizeDataAccessException(1, 3));
        when(clockRepo.findFirstByProjectIdOrderByLastGameSecondDescIdDesc(1L)).thenReturn(Optional.of(row));

        WorldClockVO vo = service().getClock(1L, 1L);

        assertEquals(11_010L, vo.getLastGameSecond(), "多行时取已消费位置最靠前的一行，世界时间不能倒退");
        assertEquals(1L, vo.getDay(), "对外字段仍按该行计算");
        verify(clockRepo).findFirstByProjectIdOrderByLastGameSecondDescIdDesc(1L);
    }

    @Test
    void readOnlyViewAlsoToleratesDuplicateRows() {
        ActorWorldClock row = advancedRow();
        when(clockRepo.findByProjectId(1L)).thenThrow(new IncorrectResultSizeDataAccessException(1, 3));
        when(clockRepo.findFirstByProjectIdOrderByLastGameSecondDescIdDesc(1L)).thenReturn(Optional.of(row));

        WorldClockVO vo = service().findClockView(1L);

        assertEquals(11_010L, vo.getLastGameSecond(), "只读视图同样按最靠前的一行返回");
    }
}

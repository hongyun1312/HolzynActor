package com.holzyn.actor.domain.world.service;

import com.holzyn.actor.domain.world.entity.ActorWorldClock;
import com.holzyn.actor.domain.world.repository.ActorWorldClockRepository;
import com.holzyn.actor.domain.world.repository.ActorWorldSettingRepository;
import com.holzyn.actor.domain.world.vo.WorldClockVO;
import com.holzyn.actor.shared.port.ProjectPort;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.dao.IncorrectResultSizeDataAccessException;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 世界时钟「一项目多行」兜底读回归。
 *
 * <p><b>守护的缺陷</b>：{@code uk_world_clock_project} 是后补的唯一索引。索引生效之前的存量世界
 * （以及补齐前的任何一次并发首读）会留下多行 {@code wld.world_clock}，而所有调用方都走单行查询
 * ——一旦查到 3 行就抛 {@code NonUniqueResultException}：世界引擎每轮推进失败、初始化第 9 步
 * 「世界时间」直接卡死、时钟接口整片 500。兜底读只保证「世界还能继续跑」，真正的收敛由迁移完成。</p>
 */
class WorldClockDuplicateRowTest {

    private final ActorWorldClockRepository clockRepo = Mockito.mock(ActorWorldClockRepository.class);
    private final ProjectPort projectRepo = Mockito.mock(ProjectPort.class);
    private final ActorWorldSettingRepository settingRepo = Mockito.mock(ActorWorldSettingRepository.class);

    private WorldClockService service() {
        return new WorldClockService(clockRepo, projectRepo, settingRepo);
    }

    /** 位置最靠前的一行（迁移保留的那一行口径）。 */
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

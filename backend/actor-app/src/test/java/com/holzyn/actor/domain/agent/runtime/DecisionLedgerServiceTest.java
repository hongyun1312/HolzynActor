package com.holzyn.actor.domain.agent.runtime;

import com.holzyn.actor.domain.agent.runtime.entity.ActorDecisionLog;
import com.holzyn.actor.domain.npc.profile.entity.ActorCharacter;
import com.holzyn.actor.domain.world.entity.ActorWorldChronicle;
import com.holzyn.actor.shared.port.world.WorldChroniclePort;
import com.holzyn.actor.shared.port.world.WorldEngineTickStatPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import com.holzyn.actor.domain.agent.runtime.service.DecisionLedgerService;

/**
 * Unit tests for DecisionLedgerService, the P0-03 traceable decision source and measurement base that also lands the
 * honesty fix of P0-02.
 *
 * It verifies that decision points are persisted with their source column, covering AI, fallback, budget degradation and
 * a missing source; that a missing decision leaves a trace, where the chronicle explicitly says there was no decision for
 * that period and nothing is fabricated; that the per-tick budget statistics are persisted with counts per source of the
 * window; and that the daily statistics aggregate as acceptance item 1 of audit P0-02 requires, where the sum of the
 * three kinds equals the total number of decision points of the day. It also covers the late arrival of AI decisions:
 * a window that closed with an empty count must be re-derived once its decisions reach the ledger.
 */
class DecisionLedgerServiceTest {

    private ActorDecisionLogRepository decisionLogRepository;
    private WorldEngineTickStatPort tickStatPort;
    private WorldChroniclePort chronicleRepository;
    private DecisionLedgerService service;

    @BeforeEach
    void setUp() {
        decisionLogRepository = Mockito.mock(ActorDecisionLogRepository.class);
        tickStatPort = Mockito.mock(WorldEngineTickStatPort.class);
        chronicleRepository = Mockito.mock(WorldChroniclePort.class);
        service = new DecisionLedgerService(decisionLogRepository, chronicleRepository);
        service.setTickStatPort(tickStatPort);
    }

    @Test
    void recordWritesRowWithSourceColumn() {
        service.record(1L, 10L, "npc:10", 3600L, DecisionSource.FALLBACK_PROGRAMMATIC, "继续当前行为", "engine_tick");

        ArgumentCaptor<ActorDecisionLog> cap = ArgumentCaptor.forClass(ActorDecisionLog.class);
        verify(decisionLogRepository, times(1)).save(cap.capture());
        ActorDecisionLog row = cap.getValue();
        assertEquals(1L, row.getProjectId());
        assertEquals(10L, row.getCharacterId());
        assertEquals("npc:10", row.getCharacterRef());
        assertEquals(Long.valueOf(3600L), row.getGameSecond());
        assertEquals(Long.valueOf(0L), row.getGameDay(), "3600 游戏秒 = 第 0 游戏日");
        assertEquals("FALLBACK_PROGRAMMATIC", row.getDecisionSource(), "来源列=枚举名");
        assertEquals("继续当前行为", row.getActionText());
        assertEquals("engine_tick", row.getTriggerType());
    }

    @Test
    void recordNullSourceFallsBackToAi() {
        service.record(1L, 10L, "npc:10", 7200L, null, "前往集市", "engine_tick");
        ArgumentCaptor<ActorDecisionLog> cap = ArgumentCaptor.forClass(ActorDecisionLog.class);
        verify(decisionLogRepository, times(1)).save(cap.capture());
        assertEquals("AI", cap.getValue().getDecisionSource(), "null 来源=旧路径未打标 → 视为 AI（台账完整性）");
    }

    @Test
    void recordMissingWritesLedgerAndChronicleWithoutFabrication() {
        com.holzyn.actor.shared.dto.character.CharacterProfileView ch = com.holzyn.actor.testsupport.ViewFixtures.profile()
                .id(10L).projectId(1L).name("沈砚秋").build();

        service.recordMissing(1L, ch, 3600L, "AI 不可用");

        // The ledger row records DECISION_MISSING.
        ArgumentCaptor<ActorDecisionLog> ledgerCap = ArgumentCaptor.forClass(ActorDecisionLog.class);
        verify(decisionLogRepository, times(1)).save(ledgerCap.capture());
        assertEquals("DECISION_MISSING", ledgerCap.getValue().getDecisionSource());
        assertTrue(ledgerCap.getValue().getActionText().contains("AI 不可用"), "缺失行带原因摘要");
        // The chronicle explicitly says there was no decision for that period and records DECISION_MISSING in the source
        // column, which is acceptance item 2 of P0-02.
        ArgumentCaptor<com.holzyn.actor.shared.dto.world.WorldChronicleCommand> chronicleCap =
                ArgumentCaptor.forClass(com.holzyn.actor.shared.dto.world.WorldChronicleCommand.class);
        verify(chronicleRepository, times(1)).append(chronicleCap.capture());
        com.holzyn.actor.shared.dto.world.WorldChronicleCommand entry = chronicleCap.getValue();
        assertEquals("DECISION_MISSING", entry.decisionSource());
        assertEquals("decision_missing", entry.source());
        assertTrue(entry.content().contains("本时段无决策记录"), "显式缺失记录内容");
        assertTrue(entry.content().contains("沈砚秋"), "记录当事人");
        // No contamination: no new activity text is fabricated, so no programmatic activity is written.
        assertFalse(entry.content().contains("歇息就寝"), "缺失记录不携带伪造活动文本");
    }

    @Test
    void persistTickStatAggregatesSourcesByWindow() {
        when(decisionLogRepository.countBySourceBetween(eq(1L), eq(0L), eq(86400L))).thenReturn(List.of(
                src("AI", 20L),
                src("AI_RETRY", 3L),
                src("FALLBACK_PROGRAMMATIC", 5L),
                src("BUDGET_EXHAUSTED", 2L),
                src("DECISION_MISSING", 1L)));

        service.persistTickStat(1L, 0L, 86400L, 8, 7);

        verify(tickStatPort, times(1)).record(1L, 86400L, 8, 7, 2, 23, 5, 1);
    }

    @Test
    void lateDecisionsAreCountedIntoTheWindowThatAlreadyClosed() {
        // The tick closing at 900 saw no ledger rows, as every tick does: its decisions were still
        // waiting on the model. They landed afterwards, stamped with the window they belong to.
        when(tickStatPort.recent(eq(1L), anyInt())).thenReturn(List.of(
                window(900L, 5, 2),
                window(600L, 4, 1),
                window(300L, 4, 1)));
        when(decisionLogRepository.countBySecondAndSource(eq(1L), eq(300L), eq(900L)))
                .thenReturn(List.of(second(420L, "AI", 2L), second(700L, "AI_RETRY", 1L)));
        when(decisionLogRepository.countBySourceBetween(eq(1L), eq(300L), eq(900L)))
                .thenReturn(List.of());

        service.persistTickStat(1L, 300L, 900L, 5, 2);

        // Window [300,600) belongs to the row ending at 600: two decisions, budget untouched.
        verify(tickStatPort).record(1L, 600L, 4, 1, 0, 2, 0, 0);
        // The window that just closed picks up its own late row as well.
        verify(tickStatPort).record(1L, 900L, 5, 2, 0, 1, 0, 0);
    }

    @Test
    void dayStatsSumsThreeCategoriesToTotal() {
        when(decisionLogRepository.countByProjectIdAndGameDay(1L, 3L)).thenReturn(31L);
        when(decisionLogRepository.countBySource(1L, 3L)).thenReturn(List.of(
                src("AI", 20L),
                src("AI_RETRY", 3L),
                src("FALLBACK_PROGRAMMATIC", 5L),
                src("BUDGET_EXHAUSTED", 2L),
                src("DECISION_MISSING", 1L)));

        Map<String, Object> stats = service.dayStats(1L, 3L);

        assertEquals(31L, stats.get("total"), "三类之和 = 该日决策点总数（20+3+5+2+1）");
        assertEquals(23L, stats.get("ai"));
        assertEquals(7L, stats.get("fallback"), "兜底 = 程序化兜底 + 预算耗尽降级");
        assertEquals(1L, stats.get("missing"));
        assertEquals(23L + 7L + 1L, stats.get("total"), "ai+fallback+missing = total（验收 1）");
        assertNotNull(stats.get("bySource"));
        assertNotNull(stats.get("aiRatio"));
    }

    /** The SourceCount view implementation, for tests only. */
    private static ActorDecisionLogRepository.SourceCount src(String source, long cnt) {
        return new ActorDecisionLogRepository.SourceCount() {
            @Override
            public String getSource() {
                return source;
            }

            @Override
            public Long getCnt() {
                return cnt;
            }
        };
    }

    /** One stored window with empty decision counters, fresh enough to be re-derived. */
    private static com.holzyn.actor.shared.dto.world.WorldEngineTickStatView window(long gameSecond,
                                                                                   int budgetTotal,
                                                                                   int budgetUsed) {
        return new com.holzyn.actor.shared.dto.world.WorldEngineTickStatView(gameSecond, budgetTotal,
                budgetUsed, 0, 0, 0, 0, LocalDateTime.now());
    }

    /** One per-second ledger count, for tests only. */
    private static ActorDecisionLogRepository.SecondSourceCount second(long gameSecond, String source,
                                                                      long cnt) {
        return new ActorDecisionLogRepository.SecondSourceCount() {
            @Override
            public Long getGameSecond() {
                return gameSecond;
            }

            @Override
            public String getSource() {
                return source;
            }

            @Override
            public Long getCnt() {
                return cnt;
            }
        };
    }
}

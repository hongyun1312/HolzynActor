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
import org.mockito.Mockito;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import com.holzyn.actor.domain.world.service.WorldClockService;

/**
 * Unit tests for world time as a single authority in WorldClockService, written while fixing the third long run on
 * by unifying the time reading.
 *
 * Defect background from that run: world time had two sources in parallel. One was the engine position, held in
 * last_game_second and used by the AI prompt time sense, character routines, day and night lighting and timeline
 * events. The other was a flowing conversion of real anchor times the rate, used by the world clock API, the settings
 * page and timeline memory nodes. While the world was stopped, whether because it was not activated, the application
 * was closed, or the AI slowed it down, the second kept running while the first froze, and after restoring a baseline
 * five real days old the two differed by about 120 game days. The AI saw month 1 day 1 at 00:00 while the player saw
 * month 5 day 3 at 19:00, and within one decision chain half the components read the engine clock while half read the
 * flowing one. This test locks in the invariants of the unified model:
 *
 * 1. Every outward world time field, namely gameSecond, gameHour, day, hourOfDay, periodText and gameTimeText, plus
 *    currentGameHour, always equals the engine position.
 * 2. The flowing conversion is demoted to diagnostic fields, flowingGameSecond, flowingGameHour and
 *    clockLagGameSeconds, used only to observe how far the world trails real elapsed time.
 * 3. Mapping a real instant to world time through gameSecondAt and gameHourAt extrapolates from the engine position as
 *    the base point, so at the current instant the result equals the value the world clock displays.
 * 4. Calibrating world time, through alignWorldTimeSeconds or a change of the starting game instant, moves both the
 *    authoritative position and the anchor, and an echo from the settings page where the value did not change must
 *    never wind world time back.
 */
class WorldClockUnifiedTimeTest {

    private final ActorWorldClockRepository clockRepo = Mockito.mock(ActorWorldClockRepository.class);
    private final ProjectPort projectRepo = Mockito.mock(ProjectPort.class);
    private final ActorWorldSettingRepository settingRepo = Mockito.mock(ActorWorldSettingRepository.class);

    private WorldClockService service() {
        return new WorldClockService(clockRepo, projectRepo, settingRepo);
    }

    private ProjectView project() {
        return new ProjectView(1L, 1L, "项目", java.time.LocalDateTime.now());
    }

    /** The realistic restore case: the engine position holds the frozen progress of three hours, three minutes and thirty seconds, while the anchor sits five real days back. */
    private ActorWorldClock restoredBaselineClock() {
        ActorWorldClock c = new ActorWorldClock();
        c.setProjectId(1L);
        c.setRate(24);
        c.setPaused(0);
        c.setWorldRunning(1);
        c.setLastGameSecond(11_010L);
        c.setLastGameHour(3L);
        c.setWorldStartGameHour(0L);
        c.setWorldStartAt(LocalDateTime.now().minusDays(5));
        return c;
    }

    private void stubClock(ActorWorldClock c) {
        when(projectRepo.existsForUser(1L, 1L)).thenReturn(true);
        when(projectRepo.projectOf(1L)).thenReturn(project());
        when(clockRepo.findByProjectId(1L)).thenReturn(Optional.of(c));
        when(clockRepo.save(any(ActorWorldClock.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    // ==================== 1. Outward world time fields follow the engine position ====================

    /**
     * Restoring a baseline whose anchor is five real days old: the outward time fields must show the engine position
     * rather than the flowing conversion.
     *
     * This is the direct regression for the defect. Before unification all ten fields took the flowing conversion and
     * reported month 5 day 3 at 19:00, some 120 game days ahead, which contradicted the AI prompt time sense reading
     * month 1 day 1 at 03:00 from the engine position.
     */
    @Test
    void voWorldTimeFollowsEnginePositionNotFlowingConversion() {
        ActorWorldClock c = restoredBaselineClock();
        stubClock(c);

        WorldClockVO vo = service().toVO(c);

        assertEquals(11_010L, vo.getGameSecond(), "世界时间（秒）= 引擎推进位置");
        assertEquals(3L, vo.getGameHour(), "世界时间（小时）= 引擎位置派生");
        assertEquals(1L, vo.getDay(), "第 1 日（引擎位置 3 小时）");
        assertEquals(3, vo.getHourOfDay(), "当日 03 时");
        assertEquals("深夜", vo.getPeriodText(), "03 时=深夜（与 AI 作息/光照同源）");
        assertEquals("世界历 0001年01月01日 03时03分30秒", vo.getGameTimeText(),
                "世界历文本=引擎位置（统一前为 5 真实日 × 24 = 约 0001年05月03日）");
        assertEquals(11_010L, vo.getEngineGameSecond(), "引擎位置字段与权威时间同源（前端插值口径）");
        assertEquals(3, vo.getGameMinute().intValue(), "分钟内便捷字段同源");
        assertEquals((int) (11_010L / 60L % 1440), vo.getGameDayMinute().intValue(), "当日分钟同源");
    }

    /**
     * The flowing conversion is demoted to a diagnostic reading: flowingGameSecond keeps the projection of real
     * elapsed time times the rate, and clockLagGameSeconds is the flowing value minus the authoritative one, the amount
     * by which the world trails real elapsed time, which a long run watches to see whether advancement slows down.
     */
    @Test
    void flowingConversionIsDiagnosticOnly() {
        ActorWorldClock c = restoredBaselineClock();
        stubClock(c);

        WorldClockVO vo = service().toVO(c);

        assertNotNull(vo.getFlowingGameSecond(), "流动换算值仍可取（诊断）");
        assertEquals(vo.getFlowingGameSecond(), vo.getFlowingGameHour() * 3600L,
                "流动秒/小时同源");
        assertEquals(vo.getFlowingGameSecond() - vo.getGameSecond(), vo.getClockLagGameSeconds(),
                "滞后量 = 流动值 − 引擎位置");
        assertTrue(vo.getClockLagGameSeconds() > 10_000_000L,
                "5 真实日未运行 ⇒ 滞后约 1036 万游戏秒（≈120 游戏日），断言值=" + vo.getClockLagGameSeconds());
    }

    /**
     * A trailing amount cannot be negative. When the engine drains a queued backlog in one tick after opening, or
     * when world time is calibrated forward, the engine sits ahead of the wall-clock projection and the raw
     * difference went negative - the live run read -3138 right after a reopen.
     */
    @Test
    void lagSaturatesAtZeroWhenEngineRunsAheadOfProjection() {
        ActorWorldClock c = restoredBaselineClock();
        c.setWorldStartAt(LocalDateTime.now());
        c.setWorldStartGameHour(0L);
        c.setLastGameSecond(100_000L);
        stubClock(c);

        WorldClockVO vo = service().toVO(c);

        assertEquals(100_000L, vo.getGameSecond(), "权威时间仍是引擎位置");
        assertEquals(0L, vo.getClockLagGameSeconds().longValue(),
                "引擎领先推算值时滞后量饱和为 0（负值曾读作 -3138）");
    }

    /**
     * While paused the flowing reading freezes at the pause instant, so the diagnostic value does not keep running,
     * and the authoritative time remains the engine position.
     */
    @Test
    void pausedClockFreezesFlowingDiagnostic() {
        ActorWorldClock c = restoredBaselineClock();
        // Both reference instants have to come from the same now, because separate now() calls can straddle a second
        // boundary and turn the difference into 7199 seconds instead of 7200. That once failed a full run on real
        // hardware and had nothing to do with business logic.
        LocalDateTime now = LocalDateTime.now();
        c.setPaused(1);
        c.setPausedAt(now.minusHours(2));
        c.setWorldStartAt(now.minusHours(4));
        c.setWorldStartGameHour(0L);
        stubClock(c);

        WorldClockVO vo = service().toVO(c);

        assertEquals(11_010L, vo.getGameSecond(), "权威时间=引擎位置（暂停不改变世界实际时间）");
        assertEquals(2L * 3600L * 24L, vo.getFlowingGameSecond().longValue(),
                "流动口径冻结在暂停时刻：锚点后 4 真实小时中只计到暂停时刻的 2 小时 × 24");
    }

    // ==================== 2. currentGameHour shares one source across the chain ====================

    /**
     * currentGameHour and currentEngineGameHour share one source, so every consumer, among them PlanningService,
     * DecisionService, PerceptionService, AutonomousChatService and WorldEventService, receives the same instant. The
     * second level column outranks the compatibility derived column, so the second level value wins when the two
     * disagree.
     */
    @Test
    void currentGameHourUnifiedWithEnginePosition() {
        ActorWorldClock c = restoredBaselineClock();
        c.setLastGameHour(999L); // deliberately make the compatibility column disagree with the second level one
        when(clockRepo.findByProjectId(1L)).thenReturn(Optional.of(c));

        assertEquals(3L, service().currentEngineGameHour(1L).longValue(), "秒级权威优先（11010/3600=3）");
        assertEquals(3L, service().currentGameHour(1L).longValue(), "currentGameHour 与引擎位置同源（统一口径）");
    }

    /**
     * When the compatibility column is null, as happens on existing rows, the value is derived from the second level
     * position instead of returning null, so no consumer degrades into an unknown instant.
     */
    @Test
    void currentEngineGameHourFallsBackToSecondColumn() {
        ActorWorldClock c = new ActorWorldClock();
        c.setProjectId(1L);
        c.setRate(24);
        c.setLastGameHour(null);
        c.setLastGameSecond(7_200L);
        when(clockRepo.findByProjectId(1L)).thenReturn(Optional.of(c));

        assertEquals(2L, service().currentEngineGameHour(1L).longValue(), "7200 秒=2 游戏小时");
    }

    // ==================== 3. From a real instant to world time, the unified mapping ====================

    /**
     * gameSecondAt extrapolates from the engine position as the base point, so it equals the world clock display at the
     * current instant, rolls a past instant back by real elapsed time times the rate, returns the current position for a
     * future instant and converges to 0 beyond the window it can extrapolate over.
     */
    @Test
    void gameSecondAtIsAnchoredOnEnginePosition() {
        ActorWorldClock c = restoredBaselineClock();
        c.setLastGameSecond(10_000_000L);
        when(clockRepo.findByProjectId(1L)).thenReturn(Optional.of(c));
        LocalDateTime now = LocalDateTime.now();

        Long atNow = service().gameSecondAt(1L, now);
        assertTrue(Math.abs(atNow - 10_000_000L) <= 100L,
                "at=now ⇒ 等于引擎位置（允许调用间隔秒级误差），实际=" + atNow);

        Long halfHourAgo = service().gameSecondAt(1L, now.minusMinutes(30));
        long expected = 10_000_000L - 1_800L * 24L;
        assertTrue(Math.abs(halfHourAgo - expected) <= 100L,
                "30 真实分钟 × 24 ≈ 43200 游戏秒（组合会话窗口折算），实际=" + halfHourAgo);

        assertEquals(10_000_000L, service().gameSecondAt(1L, now.plusMinutes(5)).longValue(),
                "未来时刻返回当前位置（世界时间不超前权威位置）");
        assertEquals(0L, service().gameSecondAt(1L, now.minusDays(30)).longValue(),
                "超出可反推窗口（引擎位置 ÷ rate ≈ 4.8 真实日）⇒ 收敛到纪元 0");
    }

    /**
 * gameHourAt, the base for staleness: anchoring the conversion on the engine position keeps the meaning of a
     * time difference, since across one base point the difference is real elapsed time times the rate and staleness
     * only compares the two ends.
     */
    @Test
    void gameHourAtKeepsStalenessDifferenceSemantics() {
        ActorWorldClock c = restoredBaselineClock();
        c.setLastGameSecond(10_000_000L);
        when(clockRepo.findByProjectId(1L)).thenReturn(Optional.of(c));
        LocalDateTime now = LocalDateTime.now();

        long nowHour = service().gameHourAt(1L, now);
        long hourAgo = service().gameHourAt(1L, now.minusHours(1));
        assertEquals(24L, nowHour - hourAgo, "1 真实小时 × rate24 = 24 游戏小时（staleness 阈值语义不变）");
    }

    // ==================== 4. World time calibration and echo tolerance ====================

    /**
     * World time calibration, driven by world initialisation or the starting game instant on the settings page, moves
     * the authoritative position and rebases the anchor to that instant at the same time, so right after the rebase the
     * flowing diagnostic equals the authoritative position and any later difference only reflects lag within this run.
     */
    @Test
    void alignWorldTimeMovesAuthorityAndRebasesAnchor() {
        ActorWorldClock c = restoredBaselineClock();
        stubClock(c);

        WorldClockVO vo = service().alignWorldTimeSeconds(1L, 1_060_000L);

        assertEquals(1_060_000L, c.getLastGameSecond(), "权威世界时间=校准值");
        assertEquals(1_060_000L / 3600L, c.getLastGameHour(), "兼容派生列同步");
        assertEquals(1_060_000L / 3600L, c.getWorldStartGameHour(), "锚点游戏时刻=校准值的小时部分");
        assertNotNull(c.getLastEngineRunAt(), "回补基准重置（不补校准前的真实流逝）");
        assertEquals("世界历 0001年01月13日 06时26分40秒", vo.getGameTimeText(), "世界历文本=校准值");
        assertTrue(Math.abs(vo.getClockLagGameSeconds()) <= 60L,
                "重基后流动口径与权威位置相等（小时内余秒按 rate 折算的取整误差 < rate 秒），实际="
                        + vo.getClockLagGameSeconds());
        assertTrue(Duration.between(c.getWorldStartAt(), LocalDateTime.now()).getSeconds() <= 70L,
                "锚点真实时刻重基到当前（仅回退小时内余秒 1600÷24=66 真实秒）");
    }

    /**
     * Changing the starting game instant on the settings page calibrates world time along with it, so the field no
     * longer silently has no effect.
     */
    @Test
    void updateClockStartHourChangeCalibratesWorldTime() {
        ActorWorldClock c = restoredBaselineClock();
        stubClock(c);

        WorldClockVO vo = service().updateClock(1L, 1L, new WorldClockDTO(null, null, null, null, 500L));

        assertEquals(500L * 3600L, c.getLastGameSecond(), "起始游戏时刻变更 ⇒ 引擎位置校准到该时刻");
        assertEquals(500L, vo.getGameHour(), "对外世界时间同步");
        assertEquals(500L, c.getWorldStartGameHour(), "锚点同步");
    }

    /**
     * Echo tolerance for the settings page: saving sends back the original value the page read on load, which has not
     * changed, and that must not calibrate anything, because otherwise every save would wind world time back to the
     * moment the page loaded while the world has advanced since.
     */
    @Test
    void updateClockEchoOfUnchangedStartHourDoesNotRewindWorld() {
        ActorWorldClock c = restoredBaselineClock();
        c.setWorldStartGameHour(3L); // the natural state after a rebase, where the anchor hour equals the engine hour
        stubClock(c);

        service().updateClock(1L, 1L, new WorldClockDTO(24, null, null, null, 3L));

        assertEquals(11_010L, c.getLastGameSecond(), "值未变 ⇒ 世界时间保持引擎当前位置（不回拨）");
    }

    /**
     * Changing only the real anchor instant leaves the authoritative world time untouched, because world time follows
     * the engine position, and only adjusts the diagnostic mapping.
     */
    @Test
    void updateClockAnchorOnlyKeepsWorldTime() {
        ActorWorldClock c = restoredBaselineClock();
        c.setWorldStartGameHour(3L);
        stubClock(c);

        LocalDateTime newAnchor = LocalDateTime.now().minusHours(6);
        service().updateClock(1L, 1L, new WorldClockDTO(null, null, null, newAnchor, null));

        assertEquals(11_010L, c.getLastGameSecond(), "只改锚点不动世界时间");
        assertEquals(newAnchor, c.getWorldStartAt(), "锚点真实时刻已更新");
        assertEquals(3L, c.getWorldStartGameHour(), "锚点游戏时刻保持");
    }

    /**
     * Switching keep running off and on again rebases the anchor onto the authoritative position, so the diagnostic
     * reading starts at zero on the restart while world time itself does not jump and still shows the frozen progress.
     */
    @Test
    void turnOnRunningRebasesAnchorWithoutMovingWorldTime() {
        ActorWorldClock c = restoredBaselineClock();
        c.setWorldRunning(0);
        c.setWorldStartGameHour(0L);
        c.setWorldStartAt(LocalDateTime.now().minusDays(5));
        stubClock(c);

        WorldClockVO vo = service().updateClock(1L, 1L, new WorldClockDTO(null, null, 1, null, null));

        assertEquals(11_010L, vo.getGameSecond(), "世界时间=冻结进度（不补离线时间）");
        assertEquals(3L, c.getWorldStartGameHour(), "锚点重基到权威位置");
        assertTrue(Duration.between(c.getWorldStartAt(), LocalDateTime.now()).getSeconds() <= 60L,
                "锚点真实时刻重基到当前");
    }

    // ==================== 5. Running days: elapsed = position - baseline ====================

    /**
     * First anchoring keeps the world on day one.
     *
     * Initialisation calibrates the engine position from 0 to the inferred calendar instant, which can be hundreds of
     * thousands of days into the world calendar. The baseline moves by the same amount, so the elapsed time stays zero
     * and the gallery shows day one instead of day 377712.
     */
    @Test
    void firstAnchoringKeepsTheWorldOnDayOne() {
        ActorWorldClock c = new ActorWorldClock();
        c.setProjectId(1L);
        c.setRate(24);
        c.setPaused(0);
        c.setWorldRunning(1);
        c.setLastGameSecond(0L);
        c.setLastGameHour(0L);
        c.setOriginGameSecond(0L);
        stubClock(c);
        long inferred = 32_634_521_184L;

        service().alignWorldTimeSeconds(1L, inferred);

        Mockito.verify(clockRepo).shiftOrigin(1L, inferred);
        assertEquals(inferred, c.getOriginGameSecond(), "初始化锚定把基线一并推到锚点");
        assertEquals(0L, WorldClockService.elapsedSeconds(c), "锚定瞬间运行时长必须为 0（= 第 1 天）");
    }

    /**
     * Calibration on the settings page does not change the day count: the position and the baseline move together, so
     * winding the calendar forward ten years still leaves the same elapsed time.
     */
    @Test
    void calibrationKeepsElapsedDays() {
        ActorWorldClock c = restoredBaselineClock();
        c.setOriginGameSecond(1_000L);
        stubClock(c);
        long before = WorldClockService.elapsedSeconds(c);

        service().updateClock(1L, 1L, new WorldClockDTO(null, null, null, null, 500L));

        assertEquals(before, WorldClockService.elapsedSeconds(c), "拨钟改变世界历位置，但不改变已运行时长");
        assertEquals(1_000L + (1_800_000L - 11_010L), c.getOriginGameSecond(),
                "基线同量平移：origin = 旧基线 + (目标 − 原位置)");
    }

    /**
     * Test fast forward and conversation time cost are explicit clock changes as well, so they do not inflate the day
     * count either.
     */
    @Test
    void fastForwardAndConversationCostKeepElapsedDays() {
        ActorWorldClock c = restoredBaselineClock();
        c.setPaused(1);
        stubClock(c);
        long before = WorldClockService.elapsedSeconds(c);

        service().fastForward(1L, null, null, null, 2L);
        assertEquals(before, WorldClockService.elapsedSeconds(c), "快进 2 天不等于世界真的跑了 2 天");

        service().advanceConversationTime(1L, 600L, "对话");
        assertEquals(before, WorldClockService.elapsedSeconds(c), "会话时间成本同理");
    }

    /**
     * Only the engine consuming ticks grows the day count: writing a new position while the baseline stays put is
     * exactly what updateEnginePosition does on every tick.
     */
    @Test
    void engineProgressGrowsElapsedDays() {
        ActorWorldClock c = restoredBaselineClock();
        c.setOriginGameSecond(1_000L);
        long before = WorldClockService.elapsedSeconds(c);

        c.setLastGameSecond(c.getLastGameSecond() + 86_400L);

        assertEquals(before + 86_400L, WorldClockService.elapsedSeconds(c), "引擎推进 1 游戏日 = 运行时长 +1 日");
    }

    /**
     * Legacy rows without a baseline, and positions that ended up before it, both read as zero rather than negative.
     */
    @Test
    void elapsedSecondsIsNeverNegative() {
        ActorWorldClock nullOrigin = new ActorWorldClock();
        nullOrigin.setLastGameSecond(5_000L);
        assertEquals(5_000L, WorldClockService.elapsedSeconds(nullOrigin), "缺基线（NULL）按 0 处理");

        ActorWorldClock behind = new ActorWorldClock();
        behind.setLastGameSecond(100L);
        behind.setOriginGameSecond(9_000L);
        assertEquals(0L, WorldClockService.elapsedSeconds(behind), "位置早于基线时按 0（第 1 天）");
    }
}

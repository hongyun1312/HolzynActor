package com.holzyn.actor.ai.budget;

import com.holzyn.actor.shared.kernel.SimClock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * World token budget: the ladder, the day rollover, and the fail-open edges.
 *
 * <p>No Spring context: the guard is constructed directly and the clock is a mock, so the tests
 * assert the decision itself rather than the wiring (the wiring is covered by
 * {@code ApplicationContextSmokeTest}).</p>
 */
class AiBudgetGuardTest {

    private static final long PROJECT = 7L;

    private AiBudgetGuard guard;
    private SimClock clock;

    @BeforeEach
    void setUp() {
        guard = new AiBudgetGuard();
        guard.setInputTokensPerGameDay(1_000L);
        clock = mock(SimClock.class);
        when(clock.gameSecond(PROJECT)).thenReturn(86_400L * 3);
        ReflectionTestUtils.setField(guard, "simClock", clock);
    }

    @Test
    @DisplayName("预算阶梯：80% 只砍记忆与人群，100% 再砍世界描写，对话与决策永不砍")
    void ladderShedsCheapestCategoriesFirst() {
        guard.record(PROJECT, "memory_tier", "memory", 800);

        assertEquals("soft", guard.levelOf(PROJECT));
        assertFalse(guard.allows(PROJECT, "memory", "memory_tier"), "soft 档砍巩固");
        assertFalse(guard.allows(PROJECT, "crowd", "crowd_ai"), "soft 档砍人群");
        assertTrue(guard.allows(PROJECT, "world", "environment_desc"), "soft 档还留感知");
        assertTrue(guard.allows(PROJECT, "dialog", "dialog"), "对话不砍");
        assertTrue(guard.allows(PROJECT, "decision", "action"), "决策不砍");

        guard.record(PROJECT, "dialog", "dialog", 200);
        assertEquals("hard", guard.levelOf(PROJECT));
        assertFalse(guard.allows(PROJECT, "world", "environment_desc"), "hard 档砍感知");
        assertTrue(guard.allows(PROJECT, "dialog", "dialog"), "hard 档对话仍不砍");
        assertTrue(guard.allows(PROJECT, "decision", "action"), "hard 档决策仍不砍");
    }

    @Test
    @DisplayName("每日保证不砍：世界帧与编年史提炼在任何档位都放行")
    void dailyGuaranteesAreNeverShed() {
        guard.record(PROJECT, "dialog", "dialog", 5_000);
        assertEquals("hard", guard.levelOf(PROJECT));

        for (String scene : AiBudgetGuard.NEVER_SHED_SCENES) {
            assertTrue(guard.allows(PROJECT, "world", scene), scene + " 属每日保证，不得降级");
            assertTrue(guard.allows(PROJECT, "memory", scene), scene + " 属每日保证，不得降级");
        }
    }

    @Test
    @DisplayName("跨游戏日自动重置：新的一天重新给满预算")
    void newGameDayResetsTheCounter() {
        guard.record(PROJECT, "memory_tier", "memory", 1_000);
        assertEquals("hard", guard.levelOf(PROJECT));

        when(clock.gameSecond(PROJECT)).thenReturn(86_400L * 4);
        assertEquals("", guard.levelOf(PROJECT), "新游戏日必须清零");
        assertTrue(guard.allows(PROJECT, "memory", "memory_tier"));
        Map<String, Object> snapshot = guard.snapshot(PROJECT);
        assertEquals(0L, snapshot.get("usedTokens"));
        assertEquals(4L, snapshot.get("gameDay"));
    }

    @Test
    @DisplayName("时钟缺失/开关关闭/无项目：一律放行（成本护栏不得成为世界跑不动的原因）")
    void failOpenEdgesAllowEverything() {
        guard.record(PROJECT, "memory_tier", "memory", 1_000);
        assertFalse(guard.allows(PROJECT, "memory", "memory_tier"));

        ReflectionTestUtils.setField(guard, "simClock", null);
        assertTrue(guard.allows(PROJECT, "memory", "memory_tier"), "读不到时钟 → 不设预算");

        ReflectionTestUtils.setField(guard, "simClock", clock);
        guard.setEnabled(false);
        assertTrue(guard.allows(PROJECT, "memory", "memory_tier"), "开关关闭 → 不设预算");

        guard.setEnabled(true);
        guard.setInputTokensPerGameDay(0L);
        assertTrue(guard.allows(PROJECT, "memory", "memory_tier"), "上限 0 → 视为不设预算");
    }

    @Test
    @DisplayName("未知类别与空项目：不砍（宁可多花，不可因为分类丢了就停掉世界）")
    void unknownCategoryIsNotShed() {
        guard.record(PROJECT, "dialog", "dialog", 5_000);
        assertTrue(guard.allows(PROJECT, null, "some_unmapped_scene"), "无类别 → 不砍");
        assertTrue(guard.allows(null, "memory", "memory_tier"), "无项目 → 不砍");
    }

    @Test
    @DisplayName("计量口径：非正 token 不计、快照给出档位与降级次数")
    void recordIgnoresNonPositiveTokensAndSnapshotIsReadable() {
        guard.record(PROJECT, "dialog", "dialog", 0);
        guard.record(PROJECT, "dialog", "dialog", -5);
        assertEquals(0L, guard.snapshot(PROJECT).get("usedTokens"));

        guard.record(PROJECT, "memory_tier", "memory", 900);
        assertFalse(guard.allows(PROJECT, "memory", "memory_tier"));
        Map<String, Object> snapshot = guard.snapshot(PROJECT);
        assertEquals(900L, snapshot.get("usedTokens"));
        assertEquals(0.9D, snapshot.get("usedRatio"));
        assertEquals("soft", snapshot.get("level"));
        assertEquals(1L, snapshot.get("shedCalls"));
    }
}

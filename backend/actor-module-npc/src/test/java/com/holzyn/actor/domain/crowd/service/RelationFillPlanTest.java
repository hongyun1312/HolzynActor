package com.holzyn.actor.domain.crowd.service;

import com.holzyn.actor.shared.dto.worldgen.RelationSlotView;
import com.holzyn.actor.shared.util.RelationCodes;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Splitting one resident request into fill seats and new-relation seats.
 *
 * The cases follow the acceptance list: the 80/20 share of a first batch, a world that has fewer
 * open slots than seats, a later batch that must finish the slots before inventing anybody, the
 * order of the slots, and the circles of new people.
 */
class RelationFillPlanTest {

    private static RelationSlotView slot(long seedId, String anchor, String code) {
        return new RelationSlotView(seedId, anchor, 43, "female", code, "母亲", "female",
                46, 59, "裁缝", "陈家船行", "北岸老宅巷", "阿桂的娘，独居", false);
    }

    private static List<RelationSlotView> slots(int count) {
        List<RelationSlotView> out = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            out.add(slot(100 + i, "锚点" + i, RelationCodes.PARENT));
        }
        return out;
    }

    private static List<RelationFillPlan.CastCandidate> cast() {
        return List.of(new RelationFillPlan.CastCandidate("芦知潮", "北岸老宅巷"),
                new RelationFillPlan.CastCandidate("阮阿篾", "南码头"));
    }

    @Test
    void firstBatchSpendsFourFifthsOfTheSeatsOnSlots() {
        RelationFillPlan.Plan plan = RelationFillPlan.plan(8, true, slots(17), cast(), List.of("北岸老宅巷"));

        assertEquals(6, plan.fill(), "首批 8 人应有 6 个补位名额");
        assertEquals(2, plan.fresh(), "剩下 2 个名额转新关系");
        assertEquals(8, plan.size());
        assertEquals(1, plan.circles().size(), "2 位新关系合成 1 个小圈");
        assertEquals(2, plan.circles().get(0).size());
    }

    @Test
    void aShortSupplyOfSlotsTurnsTheRestIntoNewPeople() {
        RelationFillPlan.Plan plan = RelationFillPlan.plan(8, true, slots(2), cast(), List.of("北岸老宅巷"));

        assertEquals(2, plan.fill());
        assertEquals(6, plan.fresh());
        assertEquals(8, plan.size());
        assertEquals(2, plan.circles().size());
        assertEquals(3, plan.circles().get(0).size());
        assertEquals(3, plan.circles().get(1).size());
    }

    @Test
    void laterBatchesFinishEverySlotBeforeInventingAnybody() {
        RelationFillPlan.Plan plan = RelationFillPlan.plan(8, false, slots(10), cast(), List.of("北岸老宅巷"));

        assertEquals(8, plan.fill());
        assertEquals(0, plan.fresh());
        assertTrue(plan.circles().isEmpty());
    }

    @Test
    void slotsKeepTheOrderTheProviderReturned() {
        RelationFillPlan.Plan plan = RelationFillPlan.plan(3, false, slots(5), cast(), List.of("北岸老宅巷"));

        List<RelationSlotView> seats = plan.slotsOf(plan.slice(0, 3));
        assertEquals(List.of(100L, 101L, 102L), seats.stream().map(RelationSlotView::seedId).toList(),
                "槽位按端口顺序（required 优先、创建顺序）取前缀");
    }

    @Test
    void seatsAreFillFirstThenCircleMembers() {
        RelationFillPlan.Plan plan = RelationFillPlan.plan(8, true, slots(6), cast(), List.of("北岸老宅巷"));

        for (int i = 0; i < 6; i++) {
            assertTrue(plan.units().get(i).fills(), "第 " + (i + 1) + " 个座位应是补位");
        }
        for (int i = 6; i < 8; i++) {
            assertFalse(plan.units().get(i).fills());
            assertEquals(0, plan.units().get(i).circle());
        }
    }

    @Test
    void circlesLinkToSomebodyInTheSamePlace() {
        RelationFillPlan.Plan plan = RelationFillPlan.plan(8, true, slots(6), cast(), List.of("北岸老宅巷"));

        RelationFillPlan.Circle circle = plan.circles().get(0);
        assertEquals("北岸老宅巷", circle.location());
        assertEquals("芦知潮", circle.linkName(), "同地点优先");
    }

    @Test
    void circlesWithoutACastStillExistButHaveNoLink() {
        RelationFillPlan.Plan plan = RelationFillPlan.plan(8, true, slots(6), List.of(), List.of());

        RelationFillPlan.Circle circle = plan.circles().get(0);
        assertNull(circle.location());
        assertNull(circle.linkName());
        assertFalse(circle.linked());
    }

    @Test
    void circleSizesStayBetweenTwoAndThree() {
        assertEquals(3, RelationFillPlan.plan(11, true, slots(8), cast(), List.of("北岸老宅巷"))
                .circles().get(0).size(), "3 位新关系是一组 3 人");
        assertEquals(2, RelationFillPlan.plan(10, true, slots(8), cast(), List.of("北岸老宅巷"))
                .circles().get(0).size(), "2 位新关系是一组 2 人");
        RelationFillPlan.Plan lonely = RelationFillPlan.plan(6, true, slots(5), cast(), List.of("北岸老宅巷"));
        assertEquals(1, lonely.circles().size());
        assertEquals(1, lonely.circles().get(0).size(), "只剩 1 个名额时仍成组，只是没有圈内边");
    }

    @Test
    void theSameRequestGivesTheSamePlan() {
        RelationFillPlan.Plan first = RelationFillPlan.plan(8, true, slots(17), cast(), List.of("北岸老宅巷"));
        RelationFillPlan.Plan second = RelationFillPlan.plan(8, true, slots(17), cast(), List.of("北岸老宅巷"));

        assertEquals(first.units(), second.units());
        assertEquals(first.circles(), second.circles());
    }

    @Test
    void aSliceNeverRunsPastTheEnd() {
        RelationFillPlan.Plan plan = RelationFillPlan.plan(8, true, slots(6), cast(), List.of("北岸老宅巷"));

        assertEquals(2, plan.slice(6, 5).size());
        assertTrue(plan.slice(8, 3).isEmpty());
        assertTrue(plan.slice(-1, 3).isEmpty());
        assertTrue(plan.slice(0, 0).isEmpty());
    }

    @Test
    void anEmptyRequestPlansNothing() {
        RelationFillPlan.Plan plan = RelationFillPlan.plan(0, true, slots(3), cast(), List.of());

        assertTrue(plan.isEmpty());
        assertTrue(plan.circles().isEmpty());
        assertEquals(0, plan.fill());
    }

    @Test
    void theCirclePromptNamesTheGroupAndTheLink() {
        RelationFillPlan.Plan plan = RelationFillPlan.plan(8, true, slots(6), cast(), List.of("北岸老宅巷"));

        String block = RelationFillPlan.promptBlockForCircles(plan.circles());
        assertTrue(block.contains("[Old circles]"));
        assertTrue(block.contains("2 people at 北岸老宅巷"));
        assertTrue(block.contains("芦知潮"));
    }

    @Test
    void theCirclePromptIsEmptyWithoutCircles() {
        assertEquals("", RelationFillPlan.promptBlockForCircles(List.of()));
        assertEquals("", RelationFillPlan.promptBlockForCircles(null));
    }
}

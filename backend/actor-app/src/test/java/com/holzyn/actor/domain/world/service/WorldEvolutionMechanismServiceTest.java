package com.holzyn.actor.domain.world.service;

import com.holzyn.actor.domain.agent.roleplay.service.RoleplayService;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import com.holzyn.actor.domain.world.service.WorldEvolutionMechanismService;

/**
 * Unit tests for the logic of the world evolution mechanism service (V2.1 world evolution, after the C3 split).
 *
 * Verifies parsing of the AI orchestration output, which since C3 references the roleplay component through
 * RoleplayService.parsePlan because the former WorldEvolutionService.parsePlan moved into the agent domain; parsing of
 * the per beat schedule through RoleplayService.parseSchedule, which C3 took over; and the finish decision, which stays
 * on the world domain mechanism side in WorldEvolutionMechanismService.shouldFinish. Together they keep an evolution
 * from running forever.
 */
class WorldEvolutionMechanismServiceTest {

    /**
     * Normal parsing keeps only the messages of characters present in the scene and passes sceneEvent, joins, leaves,
     * shouldFinish and summary through.
     */
    @Test
    void parsePlanKeepsActiveMessagesOnly() {
        String json = """
                {
                  "messages": [
                    { "characterId": 1, "type": "text", "content": "你好" },
                    { "characterId": 2, "type": "action", "content": "走到窗前" },
                    { "characterId": 99, "type": "text", "content": "不该出现（不在场）" }
                  ],
                  "sceneEvent": "窗外下起了雨",
                  "joins": [ { "characterId": 3, "reason": "路过听闻动静而加入" } ],
                  "leaves": [ { "characterId": 2, "reason": "想起有要事离开" } ],
                  "shouldFinish": false,
                  "summary": "两人简短交谈"
                }
                """;
        Map<String, Object> plan = RoleplayService.parsePlan(json, List.of(1L, 2L));
        List<Map<String, Object>> messages = (List<Map<String, Object>>) plan.get("messages");
        assertEquals(2, messages.size(), "不在场角色 99 的消息应被过滤");
        assertEquals(1L, ((Number) messages.get(0).get("characterId")).longValue());
        assertEquals("走到窗前", messages.get(1).get("content"));
        assertEquals("窗外下起了雨", plan.get("sceneEvent"));
        assertEquals(1, ((List<?>) plan.get("joins")).size());
        assertEquals(1, ((List<?>) plan.get("leaves")).size());
        assertFalse((Boolean) plan.get("shouldFinish"));
        assertEquals("两人简短交谈", plan.get("summary"));
    }

    /**
     * An empty message list falls back to one line from the first character present, so the evolution does not stall.
     */
    @Test
    void parsePlanFallsBackWhenNoMessages() {
        String json = "{ \"messages\": [], \"shouldFinish\": false }";
        Map<String, Object> plan = RoleplayService.parsePlan(json, List.of(7L, 8L));
        List<Map<String, Object>> messages = (List<Map<String, Object>>) plan.get("messages");
        assertEquals(1, messages.size());
        assertEquals(7L, ((Number) messages.get(0).get("characterId")).longValue());
    }

    /**
     * No valid JSON returns null, and the caller then falls back to its own nudge forward.
     */
    @Test
    void parsePlanReturnsNullOnInvalidJson() {
        assertNull(RoleplayService.parsePlan("抱歉，我无法输出。", List.of(1L)));
        assertNull(RoleplayService.parsePlan(null, List.of(1L)));
    }

    /**
     * The finish decision ends the evolution when the AI says it is winding down, when only one character remains, or
     * when the round cap is reached, and keeps it going otherwise.
     */
    @Test
    void shouldFinishRules() {
        assertTrue(WorldEvolutionMechanismService.shouldFinish(true, 3, 5, 20), "AI 判定收束应收尾");
        assertTrue(WorldEvolutionMechanismService.shouldFinish(false, 1, 5, 20), "仅剩 1 名角色应收尾");
        assertTrue(WorldEvolutionMechanismService.shouldFinish(false, 3, 20, 20), "达到轮次上限应收尾");
        assertFalse(WorldEvolutionMechanismService.shouldFinish(false, 3, 5, 20), "多人在场且未到上限不结束");
    }

    // ==================== vP5-7.9 continuous chat style evolution: per beat schedule parsing ====================

    /**
     * Normal schedule parsing: the characterId is present in the scene, desire and beatType are clamped into range, and
     * scene changes plus joins and leaves pass through.
     */
    @Test
    void parseScheduleValid() {
        String json = """
                { "characterId": 59, "desire": 4, "reason": "她听到咖啡配方话题想接话", "beatType": "action",
                  "sceneEvent": "窗外下起了雨", "joins": [], "leaves": [ { "characterId": 60, "reason": "有要事离开" } ] }""";
        Map<String, Object> d = RoleplayService.parseSchedule(json, List.of(59L, 60L));
        assertEquals(59L, ((Number) d.get("characterId")).longValue());
        assertEquals(4, d.get("desire"));
        assertEquals("action", d.get("beatType"));
        assertEquals("窗外下起了雨", d.get("sceneEvent"));
        assertEquals(1, ((List<?>) d.get("leaves")).size());
        assertEquals(0, ((List<?>) d.get("joins")).size());
    }

    /**
     * Schedule parsing clamps values: desire outside the range is pulled back into 1 to 5, an illegal beatType falls
     * back to text, and a character who is not present makes the schedule invalid.
     */
    @Test
    void parseScheduleClampsAndValidates() {
        Map<String, Object> d = RoleplayService.parseSchedule(
                "{ \"characterId\": 59, \"desire\": 99, \"beatType\": \"walk\" }", List.of(59L));
        assertEquals(5, d.get("desire"));
        assertEquals("text", d.get("beatType"));

        // Choosing a character who is not present makes the schedule invalid, so null is returned
        assertNull(RoleplayService.parseSchedule(
                "{ \"characterId\": 99, \"desire\": 5 }", List.of(59L)));
    }

    /**
     * Schedule parsing falls back to null for missing or invalid JSON, and the caller then uses its first character
     * fallback.
     */
    @Test
    void parseScheduleInvalidReturnsNull() {
        assertNull(RoleplayService.parseSchedule("抱歉，无法调度。", List.of(1L)));
        assertNull(RoleplayService.parseSchedule(null, List.of(1L)));
        assertNull(RoleplayService.parseSchedule("{}", List.of(1L)));
    }
}

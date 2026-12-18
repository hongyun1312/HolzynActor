package com.holzyn.actor.domain.agent.event;

import com.holzyn.actor.shared.dto.world.WorldEventCommand;
import com.holzyn.actor.shared.dto.world.WorldEventQuery;
import com.holzyn.actor.shared.dto.world.WorldEventView;
import com.holzyn.actor.shared.port.world.WorldEventPublishPort;
import com.holzyn.actor.shared.port.world.WorldEventQueryPort;
import com.holzyn.actor.shared.port.world.WorldEventListener;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for WorldEventBusImpl, the facade of the world event bus (F1), rewritten after wrapped it up.
 *
 * The test shrank from 543 lines to 200 because it used to test the event bus implementation: persisted columns,
 * idempotency keys, rolling protection, visibility filtering and time-window filtering all lived in the legacy
 * WorldEventBusImpl. moved that implementation into WorldEventService in the world domain as the single write
 * entry point, leaving a 115-line translation facade in legacy. Keeping the 543 assertions would have meant testing
 * someone else's code, while deleting them would have left the transfer of 17 fields completely unguarded.
 *
 * So only the facade's own responsibilities remain, and each of them is something that really can be broken:
 *
 * 1. Field transfer: all 16 fields of EventSpec must reach WorldEventCommand without exception, since a missing one
 *    produces silent defects such as an action event without a location or a lost decision source.
 * 2. Visibility default: an empty visibility must not overwrite the default value of the contract, which belongs to
 *    the world domain, while a non-empty value passes through unchanged.
 * 3. Decision source whitelist: an illegal enum name normalises to null, so dirty values never reach the database.
 * 4. Query translation: the seven fields of EventQuery map onto WorldEventQuery, and a null query means the latest 100
 *    rows instead of an empty condition.
 * 5. Empty argument short circuit: an empty projectId or spec returns null immediately without touching the port.
 *
 * The retired assertions moved with their subject. Visibility filtering, the game time window, the category, source and
 * location filters, rolling protection and idempotency all belong to WorldEventService, and an acceptance round must
 * add WorldEventServiceTest, a leftover registered in batch-plan.md. This test does not claim the behaviour is
 * covered; it records that the object under test moved.
 */
class WorldEventBusTest {

    private WorldEventPublishPort publishPort;

    private WorldEventQueryPort queryPort;

    private WorldEventBusImpl bus;

    @BeforeEach
    void setUp() {
        publishPort = Mockito.mock(WorldEventPublishPort.class);
        queryPort = Mockito.mock(WorldEventQueryPort.class);
        bus = new WorldEventBusImpl(publishPort, queryPort);
    }

    // ==================== publish: field transfer ====================

    @Test
    @DisplayName("publish：EventSpec 的 16 个字段一个不漏进契约命令")
    void publishCarriesEveryField() {
        WorldEventView expected = view(7L);
        when(publishPort.publish(any(), anyLong(), any(WorldEventCommand.class))).thenReturn(expected);

        WorldEventView got = bus.publish(1L, 100L, EventSpec.builder()
                .kind("action")
                .source("agent")
                .visibility("location")
                .title("林大去了集市")
                .content("他在米行门口停下。")
                .importance(3)
                .gameHour(9L)
                .sourceKey("plan:42")
                .characterId(11L)
                .characterRefs(List.of("npc:11"))
                .sceneId(5L)
                .evolutionId(6L)
                .locationId(8L)
                .locationName("集市")
                .payloadJson("{\"a\":1}")
                .causeEventId(9L)
                .decisionSource("AI")
                .build());

        assertSame(expected, got);

        ArgumentCaptor<WorldEventCommand> captor = ArgumentCaptor.forClass(WorldEventCommand.class);
        verify(publishPort).publish(eq(1L), eq(100L), captor.capture());
        WorldEventCommand c = captor.getValue();
        assertEquals("action", c.kind());
        assertEquals("agent", c.source());
        assertEquals("location", c.visibility());
        assertEquals("林大去了集市", c.title());
        assertEquals("他在米行门口停下。", c.content());
        assertEquals(3, c.importance());
        assertEquals(9L, c.gameHour());
        assertEquals("plan:42", c.sourceKey());
        assertEquals(11L, c.characterId());
        assertEquals(List.of("npc:11"), c.characterRefs());
        assertEquals(5L, c.sceneId());
        assertEquals(6L, c.evolutionId());
        assertEquals(8L, c.locationId());
        assertEquals("集市", c.locationName());
        assertEquals("{\"a\":1}", c.payloadJson());
        assertEquals(9L, c.causeEventId());
        assertEquals("AI", c.decisionSource());
    }

    @Test
    @DisplayName("publish：visibility 为空时不覆盖契约默认值（交给世界域决定）")
    void publishLeavesVisibilityToWorldWhenSpecOmitsIt() {
        when(publishPort.publish(any(), anyLong(), any(WorldEventCommand.class))).thenReturn(view(1L));

        bus.publish(1L, 100L, EventSpec.builder()
                .kind("action")
                .title("t")
                .content("c")
                .build());

        ArgumentCaptor<WorldEventCommand> captor = ArgumentCaptor.forClass(WorldEventCommand.class);
        verify(publishPort).publish(any(), eq(100L), captor.capture());
        // The default belongs to the world domain: the facade must not invent a value of its own, and must not write "".
        assertNull(captor.getValue().visibility(), "visibility 缺省应由世界域决定");
    }

    // ==================== publish: decision source whitelist ====================

    @Test
    @DisplayName("publish：合法决策来源原样透传")
    void publishKeepsValidDecisionSource() {
        when(publishPort.publish(any(), anyLong(), any(WorldEventCommand.class))).thenReturn(view(1L));

        bus.publish(1L, 100L, EventSpec.builder()
                .kind("action").title("t").content("c")
                .decisionSource("AI_RETRY")
                .build());

        ArgumentCaptor<WorldEventCommand> captor = ArgumentCaptor.forClass(WorldEventCommand.class);
        verify(publishPort).publish(any(), eq(100L), captor.capture());
        assertEquals("AI_RETRY", captor.getValue().decisionSource());
    }

    @Test
    @DisplayName("publish：非法/空白的决策来源归一为 null（不落脏枚举）")
    void publishDropsInvalidDecisionSource() {
        when(publishPort.publish(any(), anyLong(), any(WorldEventCommand.class))).thenReturn(view(1L));

        bus.publish(1L, 100L, EventSpec.builder()
                .kind("action").title("t").content("c")
                .decisionSource("不是枚举")
                .build());

        ArgumentCaptor<WorldEventCommand> captor = ArgumentCaptor.forClass(WorldEventCommand.class);
        verify(publishPort).publish(any(), eq(100L), captor.capture());
        assertNull(captor.getValue().decisionSource());
    }

    @Test
    @DisplayName("publish：空白决策来源归一为 null")
    void publishBlankDecisionSourceBecomesNull() {
        assertNull(WorldEventBusImpl.normalizeDecisionSource("   "));
        assertNull(WorldEventBusImpl.normalizeDecisionSource(null));
        assertEquals("AI", WorldEventBusImpl.normalizeDecisionSource("  AI  "));
    }

    // ==================== publish: empty argument short circuit ====================

    @Test
    @DisplayName("publish：projectId/spec 为空直接返回 null，不打端口")
    void publishShortCircuitsOnNull() {
        assertNull(bus.publish(1L, null, EventSpec.builder().kind("action").build()));
        assertNull(bus.publish(1L, 100L, null));
        verify(publishPort, never()).publish(any(), anyLong(), any(WorldEventCommand.class));
    }

    // ==================== query ====================

    @Test
    @DisplayName("query：EventQuery 七个字段对齐到 WorldEventQuery")
    void queryTranslatesEveryFilter() {
        when(queryPort.query(anyLong(), any(WorldEventQuery.class))).thenReturn(List.of(view(1L)));

        List<WorldEventView> got = bus.query(100L,
                new EventQuery("action", "agent", 8L, "npc:11", 24L, 48L, 20));

        assertEquals(1, got.size());

        ArgumentCaptor<WorldEventQuery> captor = ArgumentCaptor.forClass(WorldEventQuery.class);
        verify(queryPort).query(eq(100L), captor.capture());
        WorldEventQuery q = captor.getValue();
        assertEquals("action", q.kind());
        assertEquals("agent", q.source());
        assertEquals(8L, q.locationId());
        assertEquals("npc:11", q.characterRef());
        assertEquals(24L, q.fromGameHour());
        assertEquals(48L, q.toGameHour());
        assertEquals(20, q.limit());
    }

    @Test
    @DisplayName("query：query 为 null 时退化为「最近 100 条」而不是空条件")
    void queryNullFallsBackToRecent() {
        when(queryPort.query(anyLong(), any(WorldEventQuery.class))).thenReturn(List.of());

        bus.query(100L, null);

        ArgumentCaptor<WorldEventQuery> captor = ArgumentCaptor.forClass(WorldEventQuery.class);
        verify(queryPort).query(eq(100L), captor.capture());
        assertEquals(100, captor.getValue().limit());
    }

    @Test
    @DisplayName("query：projectId 为空返回空列表，不打端口")
    void queryShortCircuitsOnNullProject() {
        assertTrue(bus.query(null, EventQuery.recent(10)).isEmpty());
        verify(queryPort, never()).query(anyLong(), any(WorldEventQuery.class));
    }

    // ==================== subscribe ====================

    @Test
    @DisplayName("subscribe：订阅直接委托给写端口（门面不自己维护订阅表）")
    void subscribeDelegatesToPublishPort() {
        WorldEventListener listener = event -> {
            // This case only verifies that the subscription is forwarded, and does not care about the callback content.
        };
        bus.subscribe(listener);
        verify(publishPort).subscribe(listener);
    }

    /**
     * Builds an event view carrying only the ID; the other fields do not matter to this test.
     */
    private static WorldEventView view(Long id) {
        return new WorldEventView(id, 100L, "action", "agent", "location", "t", "c", null,
                List.of(), null, null, null, null, null, null, null, null, null, null, null, null);
    }
}

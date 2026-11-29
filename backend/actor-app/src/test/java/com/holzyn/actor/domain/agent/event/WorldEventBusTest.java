package com.holzyn.actor.domain.agent.event;

import com.holzyn.actor.shared.dto.WorldEventCommand;
import com.holzyn.actor.shared.dto.WorldEventQuery;
import com.holzyn.actor.shared.dto.WorldEventView;
import com.holzyn.actor.shared.port.WorldEventPublishPort;
import com.holzyn.actor.shared.port.WorldEventQueryPort;
import com.holzyn.actor.shared.port.WorldEventListener;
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
 * {@link WorldEventBusImpl} 单元测试（B1 F1 世界事件总线门面； 收口后重写）。
 *
 * <p><b>为什么这个测试从 543 行缩到 200 行</b>：它原本测的是「事件总线」这个<b>实现</b>——
 * 落库字段、幂等键、滚动保护、可见性过滤、时间窗过滤全部在 legacy 的
 * {@code WorldEventBusImpl} 里。 把那段实现整体搬进世界域的 {@code WorldEventService}
 * （唯一写入口），legacy 只剩一个 115 行的<b>翻译门面</b>。继续用 543 行断言去测门面会变成
 * 「测别人的代码」；而把它删掉则会让 17 个字段的搬运完全失去拦网。</p>
 *
 * <p>所以这里只保留门面自己的职责，且逐条都是真会被改错的地方：</p>
 * <ol>
 *   <li><b>字段搬运</b>：{@code EventSpec} 的 16 个字段必须一个不漏地进
 *       {@code WorldEventCommand}（漏一个就是「行动事件没有地点」「决策来源丢失」这类静默缺陷）；</li>
 *   <li><b>可见性缺省</b>：{@code visibility} 为空时<b>不覆盖</b>契约里的默认值
 *       （交给世界域决定），非空时原样透传；</li>
 *   <li><b>决策来源白名单</b>：非法枚举名归一为 {@code null}，不把脏值写进库；</li>
 *   <li><b>查询翻译</b>：{@code EventQuery} → {@code WorldEventQuery} 七个字段对齐，
 *       {@code query==null} 时给「最近 100 条」而不是空条件；</li>
 *   <li><b>空参短路</b>：{@code projectId/spec} 为空直接返回 {@code null}，不打端口。</li>
 * </ol>
 *
 * <p><b>已退役的断言去哪了</b>：可见性过滤、游戏时间窗、类别/来源/地点过滤、滚动保护、幂等
 * 全部属于 {@code WorldEventService}，需在验收轮补 {@code WorldEventServiceTest}（B5 遗留项，
 * 已在 {@code batch-plan.md} 登记）。本条<b>不是</b>「测过了」，而是「测的对象搬走了」。</p>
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

    // ==================== publish：字段搬运 ====================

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
        // 缺省归属世界域：门面不得自己发明一个值（也不得写成 ""）
        assertNull(captor.getValue().visibility(), "visibility 缺省应由世界域决定");
    }

    // ==================== publish：决策来源白名单 ====================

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

    // ==================== publish：空参短路 ====================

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
            // 本用例只验证「订阅被转交」，不关心回调内容
        };
        bus.subscribe(listener);
        verify(publishPort).subscribe(listener);
    }

    /**
     * 造一个只带 ID 的事件视图（其余字段本测试不关心）。
     *
     * @param id 事件 ID
     *
     * @return 事件视图
     */
    private static WorldEventView view(Long id) {
        return new WorldEventView(id, 100L, "action", "agent", "location", "t", "c", null,
                List.of(), null, null, null, null, null, null, null, null, null, null, null, null);
    }
}

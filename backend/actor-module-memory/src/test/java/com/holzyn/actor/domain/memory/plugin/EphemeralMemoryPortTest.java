package com.holzyn.actor.domain.memory.plugin;

import com.holzyn.actor.shared.dto.memory.ConsolidateCommand;
import com.holzyn.actor.shared.dto.memory.MemoryHit;
import com.holzyn.actor.shared.dto.memory.MemoryQuery;
import com.holzyn.actor.shared.dto.memory.MemoryWrite;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 进程内记忆实现的单元测试（的第二实现）。
 *
 * <p>重点不是「像不像真记忆」，而是三条<b>契约语义</b>：</p>
 * <ol>
 *   <li>写入是隔离的：不同项目、不同角色、项目级三者互不串味；</li>
 *   <li>检索是确定且可解释的：命中词多者优先，其次重要度，再次新者优先；查询为空 = 按重要度取最近 N 条；</li>
 *   <li>容量有界：单角色超出上限后丢最旧的，不会把堆吃满。</li>
 * </ol>
 */
class EphemeralMemoryPortTest {

    private final EphemeralMemoryPort port = new EphemeralMemoryPort();

    private static MemoryWrite write(long projectId, String ref, String content, int importance) {
        return new MemoryWrite(projectId, ref, content, importance, "test");
    }

    private static MemoryQuery query(long projectId, String ref, String text, int topK) {
        return new MemoryQuery(projectId, ref, text, topK);
    }

    @Test
    void 写入后可按角色检索到() {
        port.recordObservation(write(1L, "npc:7", "在集市上被人推了一把", 3));

        List<MemoryHit> hits = port.retrieve(query(1L, "npc:7", "集市", 10));

        assertEquals(1, hits.size());
        assertEquals("在集市上被人推了一把", hits.get(0).content());
        assertEquals(3, hits.get(0).importance());
        assertTrue(hits.get(0).memoryId() > 0, "记忆 ID 必须为正，供调用方引用");
    }

    @Test
    void 不同角色的记忆互不串味() {
        port.recordObservation(write(1L, "npc:7", "张三看见了马车", 3));
        port.recordObservation(write(1L, "npc:8", "李四听见了钟声", 3));

        assertEquals(List.of("张三看见了马车"),
                port.retrieve(query(1L, "npc:7", null, 10)).stream().map(MemoryHit::content).toList());
        assertEquals(List.of("李四听见了钟声"),
                port.retrieve(query(1L, "npc:8", null, 10)).stream().map(MemoryHit::content).toList());
    }

    @Test
    void 不同项目的记忆互不串味() {
        port.recordObservation(write(1L, "npc:7", "一号世界的事", 3));
        port.recordObservation(write(2L, "npc:7", "二号世界的事", 3));

        assertEquals(1, port.retrieve(query(2L, "npc:7", null, 10)).size());
        assertEquals("二号世界的事", port.retrieve(query(2L, "npc:7", null, 10)).get(0).content());
    }

    @Test
    void 项目级记忆对任何角色可见且权重更低() {
        port.recordObservation(write(1L, null, "王城陷落了", 5));
        port.recordObservation(write(1L, "npc:7", "我看见了王城陷落", 5));

        List<MemoryHit> hits = port.retrieve(query(1L, "npc:7", "王城陷落", 10));

        assertEquals(2, hits.size(), "项目级 + 角色级都该被检索到");
        assertEquals("我看见了王城陷落", hits.get(0).content(), "同分时角色级优先（项目级打折 0.9）");
        assertTrue(hits.get(0).score() > hits.get(1).score());
    }

    @Test
    void 命中词多的排在前_其次重要度_再其次新的() {
        port.recordObservation(write(1L, "npc:7", "集市 争执", 1));
        port.recordObservation(write(1L, "npc:7", "集市", 5));
        port.recordObservation(write(1L, "npc:7", "集市 争执 货物", 1));

        List<String> contents = port.retrieve(query(1L, "npc:7", "集市 争执 货物", 10)).stream()
                .map(MemoryHit::content).toList();

        assertEquals(List.of("集市 争执 货物", "集市 争执", "集市"), contents);
    }

    @Test
    void 查询为空时按重要度取最近若干条() {
        port.recordObservation(write(1L, "npc:7", "低重要度", 1));
        port.recordObservation(write(1L, "npc:7", "高重要度", 5));

        List<MemoryHit> hits = port.retrieve(query(1L, "npc:7", null, 1));

        assertEquals(1, hits.size());
        assertEquals("高重要度", hits.get(0).content());
    }

    @Test
    void topK非正时使用默认条数() {
        for (int i = 0; i < 20; i++) {
            port.recordObservation(write(1L, "npc:7", "第 " + i + " 条", 3));
        }

        assertEquals(EphemeralMemoryPort.DEFAULT_TOP_K, port.retrieve(query(1L, "npc:7", null, 0)).size());
    }

    @Test
    void 单角色容量有界_超出丢最旧的() {
        for (int i = 0; i < EphemeralMemoryPort.MAX_ENTRIES_PER_KEY + 10; i++) {
            port.recordObservation(write(1L, "npc:7", "第 " + i + " 条", 3));
        }

        List<MemoryHit> hits = port.retrieve(query(1L, "npc:7", null, 1000));

        assertEquals(EphemeralMemoryPort.MAX_ENTRIES_PER_KEY, hits.size());
        assertFalse(hits.stream().anyMatch(h -> "第 0 条".equals(h.content())), "最旧的条目应被淘汰");
    }

    @Test
    void 空内容不写入() {
        port.recordObservation(write(1L, "npc:7", "   ", 3));
        port.recordObservation(write(1L, "npc:7", null, 3));
        port.recordObservation(null);

        assertTrue(port.retrieve(query(1L, "npc:7", null, 10)).isEmpty());
    }

    @Test
    void 巩固是空实现且不抛异常() {
        port.consolidate(new ConsolidateCommand(9L, 3L, true));
        port.consolidate(null);

        assertTrue(port.retrieve(query(1L, "npc:7", null, 10)).isEmpty());
    }
}

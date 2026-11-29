/*
 * Copyright (c) 2026 HONGYUN
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package com.holzyn.actor.domain.ops.trace;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link TraceContext} 单元测试（R4b-B3）。
 *
 * <p>覆盖：未注册 sink 直通 / run 的载荷生命周期与恢复 / withTrace 继承与恢复 /
 * begin-end 嵌套配对 / recordStep 归一化 / 数据源累积与消费 / 降级标记 / 快照 / 清理。</p>
 *
 * <p><b>为什么这些用例不碰 ops</b>：本类是 {@code actor-support} 的内部实现，用假 sink 就能验证
 * 「上下文语义」；「载荷怎么落成 {@code actor_ai_call_log} 一行」属于 ops，
 * 由 {@code AiCallContextTest} 与 {@code AiCallTraceServiceTest} 守。</p>
 */
class TraceContextTest {

    private FakeSink sink;

    @BeforeEach
    void setUp() {
        TraceContext.clear();
        sink = new FakeSink();
        TraceContext.setSink(sink);
    }

    @AfterEach
    void tearDown() {
        TraceContext.setSink(null);
        TraceContext.clear();
    }

    @Test
    @DisplayName("未注册 sink：run 直通执行，不造载荷")
    void runWithoutSinkIsPassThrough() {
        TraceContext.setSink(null);
        String out = TraceContext.run("dialog", 7L, () -> {
            assertNull(TraceContext.current(), "无 sink 时不该有在途载荷");
            return "ok";
        });
        assertEquals("ok", out);
        assertTrue(sink.calls.isEmpty(), "未注册 sink 不得创建载荷");
        assertFalse(TraceContext.enabled());
    }

    @Test
    @DisplayName("run：载荷在块内可见、块尾提交一次、块后恢复")
    void runCreatesAndSubmitsPayload() {
        TraceContext.Payload[] seen = new TraceContext.Payload[1];
        String out = TraceContext.run("action", 3L, 2, () -> {
            seen[0] = TraceContext.current();
            assertNotNull(seen[0], "块内必须有在途载荷");
            return "value";
        });
        assertEquals("value", out);
        assertEquals(1, sink.calls.size());
        assertSame(seen[0], sink.calls.get(0), "提交的必须是块内那一个载荷");
        FakePayload p = (FakePayload) seen[0];
        assertEquals("action", p.scene);
        assertEquals(3L, p.characterId);
        assertEquals(2, p.attempt);
        assertTrue(p.contextOwned, "run 创建的载荷由上下文负责提交");
        assertNull(TraceContext.current(), "块后必须恢复（无外层 → null）");
        assertNull(TraceContext.snapshot().scene(), "块后不留帧");
    }

    @Test
    @DisplayName("run 嵌套：内层结束后恢复外层载荷，两层各提交一次")
    void nestedRunRestoresOuter() {
        TraceContext.run("outer", 1L, () -> {
            TraceContext.Payload outer = TraceContext.current();
            TraceContext.run("inner", 2L, () -> {
                assertNotNull(TraceContext.current());
                assertFalse(TraceContext.current() == outer, "内层必须是另一个载荷");
                return null;
            });
            assertSame(outer, TraceContext.current(), "内层结束后恢复外层");
            return null;
        });
        assertEquals(2, sink.calls.size(), "两层各提交一次");
        // 提交发生在各自的 finally：内层先出块，所以先提交
        assertEquals("inner", ((FakePayload) sink.calls.get(0)).scene);
        assertEquals("outer", ((FakePayload) sink.calls.get(1)).scene);
    }

    @Test
    @DisplayName("withTrace：块内载荷继承 trace_id，块后恢复")
    void withTraceInheritedAndRestored() {
        assertNull(TraceContext.currentTraceId());
        String id = TraceContext.withTrace("trace-abc", () -> {
            assertEquals("trace-abc", TraceContext.currentTraceId());
            TraceContext.run("dialog", null, () -> null);
            return TraceContext.currentTraceId();
        });
        assertEquals("trace-abc", id);
        assertEquals("trace-abc", ((FakePayload) sink.calls.get(0)).traceId, "载荷继承链路 id");
        assertNull(TraceContext.currentTraceId(), "块后恢复为无链路");
    }

    @Test
    @DisplayName("withTrace(null)：生成新 UUID 链路 id")
    void withTraceGeneratesId() {
        String id = TraceContext.withTrace(null, TraceContext::currentTraceId);
        assertNotNull(id);
        assertFalse(id.isBlank());
        assertNull(TraceContext.currentTraceId());
    }

    @Test
    @DisplayName("beginTrace/endTrace：按栈配对，内层不误伤外层")
    void beginEndTracePairing() {
        TraceContext.withTrace("outer", () -> {
            String inner = TraceContext.beginTrace();
            assertNotNull(inner);
            assertEquals(inner, TraceContext.currentTraceId());
            TraceContext.endTrace();
            assertEquals("outer", TraceContext.currentTraceId(), "end 恢复外层");
            return null;
        });
        assertNull(TraceContext.currentTraceId());
    }

    @Test
    @DisplayName("endTrace 无配对 begin：兜底移除当前链路 id")
    void endTraceWithoutBeginClears() {
        TraceContext.withTrace("solo", () -> {
            TraceContext.endTrace();
            assertNull(TraceContext.currentTraceId());
            return null;
        });
    }

    @Test
    @DisplayName("recordStep：归一化空白场景/内容、耗时钳制、继承链路 id、标记 invoked+contextOwned 并提交")
    void recordStepNormalizes() {
        TraceContext.withTrace("trace-step", () -> {
            TraceContext.recordStep(9L, 5L, "  ", null, "  ", -3L, "prompt");
            return null;
        });
        assertEquals(1, sink.steps.size());
        FakePayload p = (FakePayload) sink.steps.get(0);
        assertEquals("step", p.scene, "空白场景回退 step");
        assertEquals("trace-step", p.traceId, "step 行继承业务动作级 trace_id");
        assertNull(p.content, "空白内容归一为 null");
        assertEquals(0L, p.durationMs, "负耗时钳到 0");
        assertEquals("prompt", p.userPrompt);
        assertTrue(p.invoked);
        assertTrue(p.contextOwned);
        assertTrue(sink.calls.contains(p), "step 载荷同样走 submit");
    }

    @Test
    @DisplayName("recordStep 未注册 sink：零调用")
    void recordStepWithoutSinkDoesNothing() {
        TraceContext.setSink(null);
        TraceContext.recordStep(9L, "action", "perception", "感知组装", 12L);
        assertTrue(sink.steps.isEmpty());
    }

    @Test
    @DisplayName("数据源累积：下一次 run 复制进载荷并清空")
    void dataSourcesAreCopiedAndCleared() {
        TraceContext.addDataSource("记忆#1");
        TraceContext.addDataSource("帧#day-2");
        TraceContext.addDataSource("  ");
        TraceContext.run("action", 1L, () -> null);
        FakePayload p = (FakePayload) sink.calls.get(0);
        assertEquals(List.of("记忆#1", "帧#day-2"), p.dataSources, "空白被忽略");
        TraceContext.run("action", 1L, () -> null);
        assertTrue(((FakePayload) sink.calls.get(1)).dataSources.isEmpty(), "复制后清空");
    }

    @Test
    @DisplayName("数据源上限 20 条")
    void dataSourcesCapped() {
        for (int i = 0; i < 30; i++) {
            TraceContext.addDataSource("源" + i);
        }
        TraceContext.run("action", 1L, () -> null);
        assertEquals(20, ((FakePayload) sink.calls.get(0)).dataSources.size());
    }

    @Test
    @DisplayName("markDegraded：块内标记载荷；块外静默忽略")
    void markDegraded() {
        TraceContext.run("action", 1L, () -> {
            TraceContext.markDegraded();
            assertTrue(TraceContext.snapshot().degraded());
            return null;
        });
        assertTrue(((FakePayload) sink.calls.get(0)).degraded);
        TraceContext.markDegraded();
        assertFalse(TraceContext.snapshot().degraded(), "块外不产生状态");
    }

    @Test
    @DisplayName("snapshot：链路 id + 调用帧 + 数据源副本")
    void snapshotReflectsState() {
        TraceContext.withTrace("t-1", () -> {
            TraceContext.addDataSource("实体#5");
            TraceContext.run("dialog", 8L, 3, () -> {
                TraceContext.Snapshot snap = TraceContext.snapshot();
                assertEquals("t-1", snap.traceId());
                assertEquals("dialog", snap.scene());
                assertEquals(8L, snap.characterId());
                assertEquals(3, snap.attempt());
                assertTrue(snap.inTrace());
                assertTrue(snap.dataSources().isEmpty(), "数据源已被载荷消费");
                return null;
            });
            return null;
        });
    }

    @Test
    @DisplayName("clear：清空全部线程状态")
    void clearResetsEverything() {
        TraceContext.withTrace("t", () -> {
            TraceContext.addDataSource("x");
            TraceContext.beginTrace();
            return null;
        });
        TraceContext.clear();
        assertNull(TraceContext.currentTraceId());
        assertNull(TraceContext.current());
        assertFalse(TraceContext.snapshot().inTrace());
        assertTrue(TraceContext.snapshot().dataSources().isEmpty());
    }

    /** 记录创建与提交的假落库口。 */
    private static final class FakeSink implements TraceContext.Sink {

        private final List<TraceContext.Payload> calls = new ArrayList<>();

        private final List<TraceContext.Payload> steps = new ArrayList<>();

        @Override
        public TraceContext.Payload newCall(String scene, Long characterId, int attempt) {
            FakePayload p = new FakePayload(scene);
            p.characterId = characterId;
            p.attempt = attempt;
            return p;
        }

        @Override
        public TraceContext.Payload newStep(Long projectId, Long characterId, String scene, String stepType,
                                    String content, long durationMs, String userPrompt) {
            FakePayload p = new FakePayload(scene);
            p.characterId = characterId;
            p.projectId = projectId;
            p.stepType = stepType;
            p.content = content;
            p.durationMs = durationMs;
            p.userPrompt = userPrompt;
            steps.add(p);
            return p;
        }

        @Override
        public void submit(TraceContext.Payload payload) {
            if (!calls.contains(payload)) {
                calls.add(payload);
            }
        }
    }

    /** 记录写入面的假载荷。 */
    private static final class FakePayload implements TraceContext.Payload {

        private final String scene;

        private final List<String> dataSources = new ArrayList<>();

        private Long characterId;

        private Long projectId;

        private Integer attempt;

        private String traceId;

        private String stepType;

        private String content;

        private String userPrompt;

        private long durationMs;

        private boolean contextOwned;

        private boolean invoked;

        private boolean degraded;

        private FakePayload(String scene) {
            this.scene = scene;
        }

        @Override
        public void assignTraceId(String traceId) {
            this.traceId = traceId;
        }

        @Override
        public void assignAttempt(int attempt) {
            this.attempt = attempt;
        }

        @Override
        public void markContextOwned() {
            this.contextOwned = true;
        }

        @Override
        public void markInvoked() {
            this.invoked = true;
        }

        @Override
        public void markDegraded() {
            this.degraded = true;
        }

        @Override
        public void appendDataSource(String source) {
            dataSources.add(source);
        }
    }
}

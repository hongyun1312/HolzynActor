package com.holzyn.actor.domain.agent.roleplay;

import com.holzyn.actor.shared.port.memory.MemoryPort;
import com.holzyn.actor.domain.agent.learning.service.RelationDynamicsService;
import com.holzyn.actor.shared.port.character.NpcStatePort;
import com.holzyn.actor.shared.port.map.SandboxStatePort;
import com.holzyn.actor.shared.port.world.WorldClockReadPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * N3 判定类落地单测：社交拒绝连锁（SocialDenialService）。
 *
 * <p>覆盖：拒绝后记忆 L1 写入 + 对 npc 搭话者好感微降 + 情绪异步评估 + 沙盘想法；
 * 搭话者为玩家（partnerRef null）→ 跳过好感；依赖缺失零副作用。</p>
 *
 * <p>所属模块：domain/agent/roleplay（N 轨道 N3 社交意愿门控）</p>
 */
class SocialDenialServiceTest {

    private SocialDenialService service;
    private MemoryPort agentMemoryService;
    private RelationDynamicsService relationDynamicsService;
    private NpcStatePort npcStateService;
    private SandboxStatePort sandboxSseHub;
    private WorldClockReadPort worldClockService;

    @BeforeEach
    void setUp() {
        service = new SocialDenialService();
        agentMemoryService = mock(MemoryPort.class);
        relationDynamicsService = mock(RelationDynamicsService.class);
        npcStateService = mock(NpcStatePort.class);
        sandboxSseHub = mock(SandboxStatePort.class);
        worldClockService = mock(WorldClockReadPort.class);
        ReflectionTestUtils.setField(service, "agentMemoryService", agentMemoryService);
        ReflectionTestUtils.setField(service, "relationDynamicsService", relationDynamicsService);
        ReflectionTestUtils.setField(service, "npcStateService", npcStateService);
        ReflectionTestUtils.setField(service, "sandboxSseHub", sandboxSseHub);
        ReflectionTestUtils.setField(service, "worldClockService", worldClockService);
    }

    @Test
    @DisplayName("拒绝连锁全链路：记忆 + 好感-2 + 情绪 + 沙盘想法")
    void onDenialFullChain() {
        service.onDenial(1L, "npc:10", "special", "npc:11", "柴大山", "（正忙，无暇应答。）", 1000L);
        // ① 记忆 L1
        verify(agentMemoryService).recordObservation(eq(1L), eq("npc:10"), anyString(), eq(3));
        // ② 好感 -2（npc:npc 方向）
        verify(relationDynamicsService).updateRelation(eq(1L), eq("npc:10"), eq("npc:11"),
                eq(SocialDenialService.AFFINITY_DROP), anyString());
        // ③ 情绪异步评估（第 6 参由 null 改为本次拒绝的游戏秒，供情绪评估按时间窗取样）
        verify(npcStateService).evaluateEmotion(eq(1L), eq("npc:10"), eq("special"), eq("社交拒绝"),
                anyString(), eq(1000L), eq(3));
        // ④ 沙盘想法（想法气泡走 SandboxStatePort.publishThought，来源串不变）
        verify(sandboxSseHub).publishThought(eq(1L), eq("npc:10"), anyString(), eq("social_denial"), eq(1000L));
    }

    @Test
    @DisplayName("搭话者为玩家（partnerRef null）→ 跳过好感调整，其余连锁照常")
    void onDenialPlayerSkippedAffinity() {
        service.onDenial(1L, "npc:10", "special", null, "玩家", "（正忙，无暇应答。）", 1000L);
        verify(relationDynamicsService, never()).updateRelation(anyLong(), anyString(), anyString(), anyInt(), anyString());
        verify(agentMemoryService).recordObservation(eq(1L), eq("npc:10"), anyString(), eq(3));
        verify(npcStateService).evaluateEmotion(eq(1L), eq("npc:10"), eq("special"), eq("社交拒绝"), anyString(), eq(1000L), eq(3));
    }

    @Test
    @DisplayName("依赖缺失（单测未装配）→ 零副作用不抛异常")
    void onDenialNoDeps() {
        SocialDenialService bare = new SocialDenialService();
        // 不注入任何依赖：不抛异常即通过
        bare.onDenial(1L, "npc:10", "special", "npc:11", "柴大山", "（正忙。）", 1000L);
        bare.onDenial(null, null, null, null, null, null, null);
    }

    @Test
    @DisplayName("D7：被拒记忆按角色散列成多种说法，不再全项目共用一句")
    void denialMemoryTextVariesByCharacter() {
        java.util.Set<String> texts = new java.util.HashSet<>();
        for (int i = 1; i <= 24; i++) {
            texts.add(SocialDenialService.denialMemoryText("npc:" + i, "有人", 1000L + i * 7200L));
        }
        org.junit.jupiter.api.Assertions.assertTrue(texts.size() >= 4,
                "24 个角色至少应出现 4 种说法，实际 " + texts.size() + " 种：" + texts);
        // 24 个角色都写同一句才是缺陷：「有人」兜底 + 单一模板的组合必须消失
        org.junit.jupiter.api.Assertions.assertTrue(
                texts.stream().noneMatch(t -> t.equals("刚才有人找我说话，我没理会")
                        && texts.size() == 1),
                "不应退化成唯一模板：" + texts);
    }

    @Test
    @DisplayName("D7：搭话者有名字时记忆里一定带名字，不退化成「有人」")
    void denialMemoryTextKeepsPartnerName() {
        for (int i = 1; i <= 12; i++) {
            String text = SocialDenialService.denialMemoryText("npc:" + i, "柴大山", 1000L + i * 3600L);
            org.junit.jupiter.api.Assertions.assertTrue(text.contains("柴大山"), "缺搭话者名：" + text);
            org.junit.jupiter.api.Assertions.assertFalse(text.contains("有人"), "不该退化成「有人」：" + text);
        }
    }
}

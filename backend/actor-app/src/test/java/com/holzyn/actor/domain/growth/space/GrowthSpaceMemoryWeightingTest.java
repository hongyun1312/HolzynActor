package com.holzyn.actor.domain.growth.space;

import com.holzyn.actor.domain.memory.service.AgentMemoryService;
import com.holzyn.actor.domain.growth.attention.AttentionLevelProvider;
import com.holzyn.actor.domain.growth.config.GrowthProperties;
import com.holzyn.actor.domain.growth.lod.BrainTierService;
import com.holzyn.actor.domain.growth.metrics.GrowthMetricsService;
import com.holzyn.actor.domain.growth.persona.service.PersonaService;
import com.holzyn.actor.domain.growth.stage.GrowthGateService;
import com.holzyn.actor.domain.memory.entity.ActorMemory;
import com.holzyn.actor.testsupport.ViewFixtures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.lang.reflect.Method;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests of the N6 memory quota for space generation, in the same package domain/growth/space.
 *
 * They verify that the retrieval count of renderMemories follows the attention tier quota, which is 3 for focus, 2 for
 * ambient and 1 for dormant as configured by space-memory-top-k-by-tier, and that a missing attention signal or a
 * switched-off flag falls back to the existing default of 3, so the change rolls back without impact.
 *
 * The test discipline is to leave the constructor unchanged and inject the attention provider with
 * ReflectionTestUtils.setField, to call the private synchronous body by reflection, and to mock every attention tier
 * provider.
 */
class GrowthSpaceMemoryWeightingTest {

    private AgentMemoryService agentMemoryService;
    private AttentionLevelProvider attentionProvider;
    private GrowthSpaceService service;
    private GrowthProperties properties;

    @BeforeEach
    void setUp() {
        agentMemoryService = mock(AgentMemoryService.class);
        attentionProvider = mock(AttentionLevelProvider.class);
        properties = new GrowthProperties();
        service = new GrowthSpaceService(
                mock(GrowthSpaceRepository.class), mock(GrowthSpaceLogRepository.class),
                mock(com.holzyn.actor.shared.port.character.NpcDiagnosticsPort.class),
                mock(com.holzyn.actor.shared.port.character.NpcStatePort.class),
                properties, mock(GrowthGateService.class), mock(com.holzyn.actor.domain.growth.lod.BrainTierService.class),
                new GrowthMetricsService(), mock(PersonaService.class),
                ViewFixtures.memoryQueryPort(agentMemoryService), null, null, null, null, null);
        ReflectionTestUtils.setField(service, "attentionLevelProvider", attentionProvider);
        ActorMemory m = new ActorMemory();
        m.setId(1L);
        m.setContent("去年春旱，村里减了三成收成");
        when(agentMemoryService.retrieve(anyLong(), anyString(), anyString(), anyInt()))
                .thenReturn(List.of(m));
    }

    /** Calls the private renderMemories by reflection, which in production is an internal part of the space generation prompt assembly. */
    private String renderMemories(Long projectId, String npcRef) throws Exception {
        Method m = GrowthSpaceService.class.getDeclaredMethod("renderMemories", Long.class, String.class);
        m.setAccessible(true);
        return (String) m.invoke(service, projectId, npcRef);
    }

    @Test
    @DisplayName("N6 空间记忆配额：focus → retrieve top-3、ambient → top-2、dormant → top-1")
    void topKByAttentionTier() throws Exception {
        when(attentionProvider.tierOf(1L, "npc:1")).thenReturn(BrainTierService.TIER_FOCUS);
        assertNotNull(renderMemories(1L, "npc:1"));
        verify(agentMemoryService).retrieve(eq(1L), eq("npc:1"), eq(null), eq(3));

        when(attentionProvider.tierOf(1L, "npc:1")).thenReturn(BrainTierService.TIER_AMBIENT);
        renderMemories(1L, "npc:1");
        verify(agentMemoryService).retrieve(eq(1L), eq("npc:1"), eq(null), eq(2));

        when(attentionProvider.tierOf(1L, "npc:1")).thenReturn(BrainTierService.TIER_DORMANT);
        renderMemories(1L, "npc:1");
        verify(agentMemoryService).retrieve(eq(1L), eq("npc:1"), eq(null), eq(1));
    }

    @Test
    @DisplayName("N6 空间记忆配额回退：无提供器 / 开关关 → 既有默认 top-3（零影响）")
    void topKFallbackWithoutSignals() throws Exception {
        ReflectionTestUtils.setField(service, "attentionLevelProvider", null);
        renderMemories(1L, "npc:1");
        verify(agentMemoryService, atLeastOnce()).retrieve(eq(1L), eq("npc:1"), eq(null), eq(3));

        ReflectionTestUtils.setField(service, "attentionLevelProvider", attentionProvider);
        properties.getAttention().setMemoryWeightEnabled(false);
        when(attentionProvider.tierOf(1L, "npc:1")).thenReturn(BrainTierService.TIER_DORMANT);
        renderMemories(1L, "npc:1");
        verify(agentMemoryService, atLeastOnce()).retrieve(eq(1L), eq("npc:1"), eq(null), eq(3));
    }
}

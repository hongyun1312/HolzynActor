package com.holzyn.actor.domain.conversation.service;

import com.holzyn.actor.domain.agent.conversation.event.service.WorldEventService;
import com.holzyn.actor.shared.dto.ai.AiChatRequest;
import com.holzyn.actor.shared.dto.ai.AiChatResult;
import com.holzyn.actor.ai.spring.AiSpringChatGateway;
import com.holzyn.actor.domain.agent.event.WorldEventBus;
import com.holzyn.actor.domain.agent.runtime.AgentRuntime;
import com.holzyn.actor.shared.port.platform.PromptScenePort;
import com.holzyn.actor.domain.dialogue.repository.ActorConversationRepository;
import com.holzyn.actor.domain.dialogue.repository.ActorMessageRepository;
import com.holzyn.actor.shared.port.PromptCatalog;
import com.holzyn.actor.shared.port.UsageMeter;
import com.holzyn.actor.shared.port.worldgen.WorldSeedPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.ObjectMapper;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests of the world event service and its world_event_polish scene.
 *
 * World event polishing belongs to world-perspective generation, so it is prefixed with section 2D, the current world
 * dynamics covering the world calendar moment, the season and the weather, and the polish stays anchored to the world
 * as it stands.
 */
class WorldEventServiceTest {

    private WorldSeedPort worldSeedPort;
    private AiSpringChatGateway aiChatGateway;
    private PromptScenePort promptService;
    private PromptCatalog promptTemplateService;
    private UsageMeter usageLogService;
    private WorldEventService service;

    @BeforeEach
    void setUp() {
        worldSeedPort = Mockito.mock(WorldSeedPort.class);
        aiChatGateway = Mockito.mock(AiSpringChatGateway.class);
        promptService = Mockito.mock(PromptScenePort.class);
        promptTemplateService = Mockito.mock(PromptCatalog.class);
        usageLogService = Mockito.mock(UsageMeter.class);
        service = new WorldEventService(
                new com.holzyn.actor.domain.dialogue.plugin.ConversationPortAdapter(
                        com.holzyn.actor.testsupport.ViewFixtures.provider(
                                Mockito.mock(com.holzyn.actor.domain.dialogue.repository
                                        .ActorConversationRepository.class)),
                        com.holzyn.actor.testsupport.ViewFixtures.provider(
                                Mockito.mock(com.holzyn.actor.domain.dialogue.repository
                                        .ActorMessageRepository.class)),
                        com.holzyn.actor.testsupport.ViewFixtures.provider(
                                Mockito.mock(com.holzyn.actor.domain.dialogue.repository
                                        .ActorConversationMemberRepository.class)),
                        com.holzyn.actor.testsupport.ViewFixtures.provider(
                                Mockito.mock(com.holzyn.actor.domain.conversation.service
                                        .GroupChatConfigService.class))),
                worldSeedPort,
                aiChatGateway,
                promptService,
                promptTemplateService,
                usageLogService,
                Mockito.mock(AgentRuntime.class),
                Mockito.mock(WorldEventBus.class),
                new ObjectMapper());
        when(promptTemplateService.systemMessage(anyLong(), anyLong(),
                Mockito.eq(PromptCatalog.CODE_WORLD_EVENT_POLISH), any())).thenReturn("sys");
        when(aiChatGateway.chatCompletion(anyLong(), anyLong(), any(), any()))
                .thenReturn(new AiChatResult("{\"title\":\"青禾村入秋\",\"content\":\"粮仓满溢。\"}",
                        "test-model", 10, 5, 15, 1L));
        com.holzyn.actor.testsupport.PortStubs.fill(service);
    }

    // ==================== World-perspective prefix: section 1A the world view and section 2D the world dynamics ====================

    /**
     * World event polishing (world_event_polish) belongs to the world perspective and is prefixed with section 1A, the
     * world view, and section 2D, the current world dynamics covering the world calendar moment, the season and the
     * weather, so the polish fits both the world setting and the world as it stands.
     */
    @Test
    void polishEventByAi_prependsWorldDynamicsPrefix() {
        when(worldSeedPort.latestSetting(1L)).thenReturn(null);
        when(promptService.worldEventPolish(anyLong(), anyLong(), any(), any(), any(), any()))
                .thenReturn("润色 Prompt");
        com.holzyn.actor.domain.agent.context.AiContextInjector inj =
                Mockito.mock(com.holzyn.actor.domain.agent.context.AiContextInjector.class);
        when(inj.worldContextPrefix(1L, null))
                .thenReturn("【World setting】青禾村\n\n【World now】\n青禾村历 0420年09月15日 午时 · 秋季 · 天气晴");
        ReflectionTestUtils.setField(service, "aiContextInjector", inj);

        String result = service.polishEventByAi(1L, 1L, "粮仓入秋", "第 5 天");
        assertEquals("青禾村入秋\n粮仓满溢。", result);
        ArgumentCaptor<AiChatRequest> reqCaptor = ArgumentCaptor.forClass(AiChatRequest.class);
        verify(aiChatGateway).chatCompletion(anyLong(), anyLong(), Mockito.isNull(), reqCaptor.capture());
        String user = String.valueOf(reqCaptor.getValue().messages().get(1).content());
        assertTrue(user.startsWith("【World setting】"), "应前置段1A 世界观: " + user);
        assertTrue(user.contains("【World now】"), "应含段2D 当前世界动态: " + user);
        assertTrue(user.contains("秋季"), "应含季节: " + user);
        assertTrue(user.contains("润色 Prompt"), "模板 prompt 保留: " + user);
    }

    /** With the injector not wired, section 2D is not injected into the polish request, which blocks nothing and matches the behaviour before batch 5. */
    @Test
    void polishEventByAi_skipsPrefixWhenInjectorMissing() {
        when(worldSeedPort.latestSetting(1L)).thenReturn(null);
        when(promptService.worldEventPolish(anyLong(), anyLong(), any(), any(), any(), any()))
                .thenReturn("润色 Prompt");
        ReflectionTestUtils.setField(service, "aiContextInjector", com.holzyn.actor.testsupport.PortStubs.stub(com.holzyn.actor.domain.agent.context.AiContextInjector.class));

        String result = service.polishEventByAi(1L, 1L, "粮仓入秋", "第 5 天");
        assertEquals("青禾村入秋\n粮仓满溢。", result);
        ArgumentCaptor<AiChatRequest> reqCaptor = ArgumentCaptor.forClass(AiChatRequest.class);
        verify(aiChatGateway).chatCompletion(anyLong(), anyLong(), Mockito.isNull(), reqCaptor.capture());
        String user = String.valueOf(reqCaptor.getValue().messages().get(1).content());
        assertTrue(!user.contains("【World now】"), "未装配 → 不注入段2D: " + user);
        assertTrue(user.contains("润色 Prompt"), "模板 prompt 保留: " + user);
    }
}

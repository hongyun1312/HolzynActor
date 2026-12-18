package com.holzyn.actor.domain.growth.romance;

import com.holzyn.actor.shared.dto.ai.AiChatRequest;
import com.holzyn.actor.shared.dto.ai.AiChatResult;
import com.holzyn.actor.ai.spring.AiSpringChatGateway;
import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.shared.port.PromptCatalog;
import com.holzyn.actor.shared.port.UsageMeter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests of AiDecisionSourceSupport, the shared support of the romance AI decisions.
 *
 * They cover the common chain of template rendering, AI call, usage accounting and JSON extraction. The five narrative
 * scenes of romance, procreation and the wedding banquet share a V2.0 memoryChainContext prefix made of section 1A the
 * world view, section 1C the character card, section 2D the current world dynamics and section 2E the current state.
 */
class AiDecisionSourceSupportTest {

    private PromptCatalog promptTemplateService;
    private AiSpringChatGateway aiChatGateway;
    private IdentityPort currentUserProvider;
    private UsageMeter usageLogService;
    private AiDecisionSourceSupport support;

    @BeforeEach
    void setUp() {
        promptTemplateService = Mockito.mock(PromptCatalog.class);
        aiChatGateway = Mockito.mock(AiSpringChatGateway.class);
        currentUserProvider = Mockito.mock(IdentityPort.class);
        usageLogService = Mockito.mock(UsageMeter.class);
        support = new AiDecisionSourceSupport(promptTemplateService, aiChatGateway,
                currentUserProvider, usageLogService);
        when(currentUserProvider.currentUserId()).thenReturn(1L);
        when(promptTemplateService.render(any(), any(), anyString(), any())).thenReturn("判定 Prompt");
        when(promptTemplateService.systemMessage(any(), any(), anyString(), any())).thenReturn("");
        when(aiChatGateway.chatCompletion(any(), any(), any(), any()))
                .thenReturn(new AiChatResult("{\"attracted\":true}", "test-model", 10, 5, 15, 1L));
        com.holzyn.actor.testsupport.PortStubs.fill(support);
    }

    // ==================== Batch 5 of world and narration: the 1A, 1C, 2D and 2E prefix ====================

    /**
     * The romance decision (growth_romance_decision) is prefixed with the V2.0 memoryChainContext, covering section 1A
     * the world view, section 1C the character card, section 2D the current world dynamics and section 2E the current
     * state, so the AI knows the world and its own situation when judging attraction, a proposal or the wish for a child.
     */
    @Test
    void call_prependsMemoryChainContextPrefix() {
        com.holzyn.actor.domain.agent.context.AiContextInjector inj =
                Mockito.mock(com.holzyn.actor.domain.agent.context.AiContextInjector.class);
        when(inj.memoryChainContext(1L, "npc:7", null))
                .thenReturn("【World setting】青禾村志\n【Who you are】沈砚秋\n"
                        + "【World now】青禾村历 0420年 秋 · 天气晴\n【Current state】\n- 需求：安闲");
        ReflectionTestUtils.setField(support, "agentContext",
                com.holzyn.actor.testsupport.ViewFixtures.contextPort(inj));

        String content = support.call(1L, 7L, "growth_romance_decision", Map.of("name", "沈砚秋"));
        assertNotNull(content);
        ArgumentCaptor<AiChatRequest> reqCaptor = ArgumentCaptor.forClass(AiChatRequest.class);
        verify(aiChatGateway).chatCompletion(anyLong(), anyLong(), Mockito.isNull(), reqCaptor.capture());
        String user = String.valueOf(reqCaptor.getValue().messages().get(1).content());
        assertTrue(user.contains("【World setting】"), "应含段1A 世界观: " + user);
        assertTrue(user.contains("【Who you are】"), "应含段1C 角色卡: " + user);
        assertTrue(user.contains("【World now】"), "应含段2D: " + user);
        assertTrue(user.contains("【Current state】"), "应含段2E: " + user);
        assertTrue(user.contains("判定 Prompt"), "模板 prompt 保留: " + user);
    }

    /** An empty context means the decision request carries no prefix, which blocks nothing. */
    @Test
    void call_skipsPrefixWhenContextIsEmpty() {
        com.holzyn.actor.domain.agent.context.AiContextInjector inj =
                Mockito.mock(com.holzyn.actor.domain.agent.context.AiContextInjector.class);
        when(inj.memoryChainContext(any(), any(), any())).thenReturn("");
        ReflectionTestUtils.setField(support, "agentContext",
                com.holzyn.actor.testsupport.ViewFixtures.contextPort(inj));
        String content = support.call(1L, 7L, "growth_romance_decision", Map.of("name", "沈砚秋"));
        assertNotNull(content);
        ArgumentCaptor<AiChatRequest> reqCaptor = ArgumentCaptor.forClass(AiChatRequest.class);
        verify(aiChatGateway).chatCompletion(anyLong(), anyLong(), Mockito.isNull(), reqCaptor.capture());
        String user = String.valueOf(reqCaptor.getValue().messages().get(1).content());
        assertTrue(!user.contains("【World setting】"), "空上下文 → 不注入前缀: " + user);
        assertTrue(user.contains("判定 Prompt"), "模板 prompt 保留: " + user);
    }
}

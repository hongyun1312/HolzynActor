package com.holzyn.actor.domain.growth.persona;

import com.holzyn.actor.shared.dto.ai.AiChatRequest;
import com.holzyn.actor.shared.dto.ai.AiChatResult;
import com.holzyn.actor.ai.spring.AiSpringChatGateway;
import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.domain.agent.prompt.PromptSpecRegistry;
import com.holzyn.actor.domain.growth.config.GrowthPersonaProperties;
import com.holzyn.actor.domain.npc.profile.entity.ActorCharacter;
import com.holzyn.actor.shared.dto.character.NpcDiagnosticView;
import com.holzyn.actor.shared.port.PromptCatalog;
import com.holzyn.actor.shared.port.UsageMeter;
import com.holzyn.actor.domain.world.repository.ActorWorldClockRepository;
import com.holzyn.actor.domain.world.repository.ActorWorldSettingRepository;
import com.holzyn.actor.domain.world.repository.WorldLocationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import com.holzyn.actor.domain.growth.persona.service.PersonaService;

/**
 * Idempotency tests of PersonaBootstrapService G1b under O6, so that restoring a baseline no longer reruns persona
 * bootstrapping 43 times.
 *
 * Three behaviours are verified. Idempotent skipping: without force, with the switch on and with every dimension of the
 * segment already covered, there is no AI call and the existing profile is reused. Force rerun: force=true ignores
 * idempotency and both segments call the AI. AI completion of missing dimensions: no missing dimension means no AI
 * call, while a missing one runs only the segment that owns it and the covered dimensions survive, since the AI may fill
 * gaps but never overwrite what exists.
 *
 * The AI path stubs the gateway with Mockito to return legal JSON for segment A and segment B, and the assertions cover
 * the arguments being persisted and the rule about preserving existing content.
 *
 * Owning module: domain/growth/persona, on the test side.
 */
@ExtendWith(MockitoExtension.class)
class PersonaBootstrapIdempotentTest {

    @Mock
    private com.holzyn.actor.shared.port.character.NpcDiagnosticsPort npcDiagnosticsPort;
    @Mock
    private com.holzyn.actor.shared.port.worldgen.WorldSeedPort worldSettingRepository;
    @Mock
    private com.holzyn.actor.shared.port.world.LocationQueryPort worldLocationRepository;
    @Mock
    private com.holzyn.actor.shared.port.CharacterQueryPort characterQueryPort;
    @Mock
    private com.holzyn.actor.shared.port.world.WorldRuntimePort worldClockRepository;
    @Mock
    private PersonaService personaService;
    @Mock
    private PromptCatalog promptTemplateService;
    @Mock
    private AiSpringChatGateway aiChatGateway;
    @Mock
    private IdentityPort currentUserProvider;
    @Mock
    private UsageMeter usageLogService;

    private GrowthPersonaProperties properties;
    private PersonaBootstrapService bootstrap;

    private static final long PROFILE_ID = 42L;

    /** Segment A output, with five dimensions filled in. */
    private static final String SEG_A_JSON = "{"
            + "\"dims\":{\"identity\":{\"aliases\":[\"阿青\"]},"
            + "\"appearance\":{\"build\":\"中等偏瘦\"},"
            + "\"personality\":{\"ocean\":{\"openness\":0.6,\"conscientiousness\":0.6,\"extraversion\":0.4,\"agreeableness\":0.7,\"neuroticism\":0.3}},"
            + "\"values\":{\"life_goals\":[\"守住村子\"]},"
            + "\"experience\":{\"origin\":\"青禾村生人\"}}}";

    /** Segment B output, with six dimensions filled in, the voice and mask supplied by the AI. */
    private static final String SEG_B_JSON = "{"
            + "\"dims\":{\"physio\":{\"chronotype\":\"night_owl\"},"
            + "\"ability\":{\"knowledge_domains\":[\"武艺\"]},"
            + "\"voice\":{\"dialect\":\"青山腔\"},"
            + "\"habits\":{\"sleep_habits\":[\"子时后入睡\"]},"
            + "\"development\":{\"stage\":\"YOUTH\"},"
            + "\"mask\":{\"context_suppression\":{\"before_authority\":0.3}}}}";

    @BeforeEach
    void setUp() {
        properties = new GrowthPersonaProperties();
        properties.setBootstrapIdempotent(true);
        bootstrap = new PersonaBootstrapService(npcDiagnosticsPort, worldSettingRepository, worldLocationRepository,
                characterQueryPort, worldClockRepository, personaService, new PersonaSchemaValidator(),
                promptTemplateService, aiChatGateway, currentUserProvider, usageLogService, properties);
        com.holzyn.actor.testsupport.PortStubs.fill(bootstrap);
    }

    // ==================================================================================
    // Idempotent skipping
    // ==================================================================================

    @Test
    @DisplayName("非 force + 11 维全有内容 + 开关开 → 两段都跳过，零 AI 调用，复用既有档案")
    void bootstrapSkipsWhenFullyCovered() {
        NpcDiagnosticView ch = character("沈砚秋", 3);
        when(npcDiagnosticsPort.characterOf(PROFILE_ID)).thenReturn(ch);
        when(personaService.profileOrEmpty(PROFILE_ID)).thenReturn(fullProfile());
        when(personaService.profileOf(PROFILE_ID)).thenReturn(chProfile(3));
        when(personaService.validate(PROFILE_ID)).thenReturn(okValidation());

        PersonaProfile result = bootstrap.bootstrap(1L, PROFILE_ID, null);

        assertNotNull(result);
        assertEquals(3, result.getPersonaVersion());
        verify(aiChatGateway, never()).chatCompletion(anyLong(), anyLong(), any(), any(AiChatRequest.class));
    }

    @Test
    @DisplayName("非 force + 段 A 缺一维（experience 空）→ 段 A 跑 AI、段 B 跳过（只补缺失段）")
    void bootstrapSkipsOnlyCoveredSegment() {
        NpcDiagnosticView ch = character("沈砚秋", 2);
        when(npcDiagnosticsPort.characterOf(PROFILE_ID)).thenReturn(ch);
        // The experience of segment A is empty, so segment A does not count as fully covered and runs, while the other
        // dimensions have content
        PersonaProfile partial = fullProfile();
        partial.getDims().getExperience().setOrigin(null);
        when(personaService.profileOrEmpty(PROFILE_ID)).thenReturn(partial);
        when(promptTemplateService.render(anyLong(), anyLong(), anyString(), any())).thenReturn("prompt");
        when(promptTemplateService.systemMessage(anyLong(), anyLong(), anyString(), any())).thenReturn("sys");
        when(currentUserProvider.currentUserId()).thenReturn(1L);
        when(aiChatGateway.chatCompletion(anyLong(), anyLong(), any(), any(AiChatRequest.class)))
                .thenReturn(new AiChatResult(SEG_A_JSON, "qwen", 10, 10, 20, 67L));
        when(personaService.savePersona(eq(PROFILE_ID), any(), anyString())).thenReturn(3);
        when(personaService.profileOf(PROFILE_ID)).thenReturn(chProfile(3));
        when(personaService.validate(PROFILE_ID)).thenReturn(okValidation());

        bootstrap.bootstrap(1L, PROFILE_ID, null);

        // Segment A calls the AI once, while segment B is skipped by idempotency and makes no call
        verify(aiChatGateway, times(1)).chatCompletion(anyLong(), anyLong(), any(), any(AiChatRequest.class));
    }

    @Test
    @DisplayName("force=true → 无视幂等，两段都调 AI（编辑器「重新生成」语义）")
    void bootstrapForcesRerun() {
        NpcDiagnosticView ch = character("沈砚秋", 2);
        when(npcDiagnosticsPort.characterOf(PROFILE_ID)).thenReturn(ch);
        when(personaService.profileOrEmpty(PROFILE_ID)).thenReturn(fullProfile());
        when(promptTemplateService.render(anyLong(), anyLong(), anyString(), any())).thenReturn("prompt");
        when(promptTemplateService.systemMessage(anyLong(), anyLong(), anyString(), any())).thenReturn("sys");
        when(currentUserProvider.currentUserId()).thenReturn(1L);
        // Segments A and B each return one legal output
        when(aiChatGateway.chatCompletion(anyLong(), anyLong(), any(), any(AiChatRequest.class)))
                .thenReturn(new AiChatResult(SEG_A_JSON, "qwen", 10, 10, 20, 67L))
                .thenReturn(new AiChatResult(SEG_B_JSON, "qwen", 10, 10, 20, 67L));
        when(personaService.savePersona(eq(PROFILE_ID), any(), anyString())).thenReturn(3, 4);
        when(personaService.profileOf(PROFILE_ID)).thenReturn(chProfile(4));
        when(personaService.validate(PROFILE_ID)).thenReturn(okValidation());

        PersonaProfile result = bootstrap.bootstrap(1L, PROFILE_ID, null, true);

        assertNotNull(result);
        verify(aiChatGateway, times(2)).chatCompletion(anyLong(), anyLong(), any(), any(AiChatRequest.class));
    }

    @Test
    @DisplayName("建档提示词带人生基线段（家境 / 健康 / 创伤规则）")
    void bootstrapPromptCarriesLifeCondition() {
        NpcDiagnosticView ch = character("沈砚秋", 2);
        when(npcDiagnosticsPort.characterOf(PROFILE_ID)).thenReturn(ch);
        when(personaService.profileOrEmpty(PROFILE_ID)).thenReturn(fullProfile());
        when(promptTemplateService.render(anyLong(), anyLong(), anyString(), any())).thenReturn("prompt");
        when(promptTemplateService.systemMessage(anyLong(), anyLong(), anyString(), any())).thenReturn("sys");
        when(currentUserProvider.currentUserId()).thenReturn(1L);
        when(aiChatGateway.chatCompletion(anyLong(), anyLong(), any(), any(AiChatRequest.class)))
                .thenReturn(new AiChatResult(SEG_A_JSON, "qwen", 10, 10, 20, 67L))
                .thenReturn(new AiChatResult(SEG_B_JSON, "qwen", 10, 10, 20, 67L));
        when(personaService.savePersona(eq(PROFILE_ID), any(), anyString())).thenReturn(3, 4);
        when(personaService.profileOf(PROFILE_ID)).thenReturn(chProfile(4));
        when(personaService.validate(PROFILE_ID)).thenReturn(okValidation());

        bootstrap.bootstrap(1L, PROFILE_ID, null, true);

        ArgumentCaptor<AiChatRequest> captor = ArgumentCaptor.forClass(AiChatRequest.class);
        verify(aiChatGateway, times(2)).chatCompletion(anyLong(), anyLong(), any(), captor.capture());
        StringBuilder sent = new StringBuilder();
        for (AiChatRequest request : captor.getAllValues()) {
            for (AiChatRequest.ChatMessage message : request.messages()) {
                sent.append(message.content() == null ? "" : message.content()).append('\n');
            }
        }
        assertTrue(sent.toString().contains("[Life condition]"), "建档提示词应带人生基线段");
        assertTrue(sent.toString().contains("Household:"), "应写家境档");
        assertTrue(sent.toString().contains("Health:"), "应写健康档");
    }

    @Test
    @DisplayName("开关关闭（bootstrapIdempotent=false）→ 非 force 也重跑")
    void idempotentDisabledReruns() {
        properties.setBootstrapIdempotent(false);
        NpcDiagnosticView ch = character("沈砚秋", 3);
        when(npcDiagnosticsPort.characterOf(PROFILE_ID)).thenReturn(ch);
        when(personaService.profileOrEmpty(PROFILE_ID)).thenReturn(fullProfile());
        when(promptTemplateService.render(anyLong(), anyLong(), anyString(), any())).thenReturn("prompt");
        when(promptTemplateService.systemMessage(anyLong(), anyLong(), anyString(), any())).thenReturn("sys");
        when(currentUserProvider.currentUserId()).thenReturn(1L);
        when(aiChatGateway.chatCompletion(anyLong(), anyLong(), any(), any(AiChatRequest.class)))
                .thenReturn(new AiChatResult(SEG_A_JSON, "qwen", 10, 10, 20, 67L))
                .thenReturn(new AiChatResult(SEG_B_JSON, "qwen", 10, 10, 20, 67L));
        when(personaService.savePersona(eq(PROFILE_ID), any(), anyString())).thenReturn(4, 5);
        when(personaService.profileOf(PROFILE_ID)).thenReturn(chProfile(5));
        when(personaService.validate(PROFILE_ID)).thenReturn(okValidation());

        bootstrap.bootstrap(1L, PROFILE_ID, null);
        verify(aiChatGateway, times(2)).chatCompletion(anyLong(), anyLong(), any(), any(AiChatRequest.class));
    }

    // ==================================================================================
    // AI completion of missing dimensions
    // ==================================================================================

    @Test
    @DisplayName("补全：11 维全有内容 → 零 AI 调用，直接返回当前档案")
    void completeMissingDimsNoopWhenCovered() {
        when(personaService.profileOrEmpty(PROFILE_ID)).thenReturn(fullProfile());

        PersonaProfile result = bootstrap.completeMissingDims(1L, PROFILE_ID);

        assertNotNull(result);
        verify(aiChatGateway, never()).chatCompletion(anyLong(), anyLong(), any(), any(AiChatRequest.class));
    }

    @Test
    @DisplayName("补全：空壳维（{} 有对象无内容）也算缺失——B 段缺 voice/mask → 只跑段 B，已覆盖维原样保留")
    void completeMissingDimsFillsOnlyMissingAndPreservesExisting() {
        NpcDiagnosticView ch = character("沈砚秋", 2);
        when(npcDiagnosticsPort.characterOf(PROFILE_ID)).thenReturn(ch);
        // Current profile: segment A has five dimensions and segment B has physio and ability stored, while voice is an
        // empty shell object with no fields and mask is missing
        PersonaProfile current = fullProfile();
        current.getDims().setVoice(new PersonaDims.Voice()); // an empty shell with no fields set
        current.getDims().setMask(null);                     // missing
        when(personaService.profileOrEmpty(PROFILE_ID)).thenReturn(current);
        when(promptTemplateService.render(anyLong(), anyLong(), anyString(), any())).thenReturn("prompt");
        when(promptTemplateService.systemMessage(anyLong(), anyLong(), anyString(), any())).thenReturn("sys");
        when(currentUserProvider.currentUserId()).thenReturn(1L);
        // The segment B output supplies new values for physio and ability while filling voice and mask
        when(aiChatGateway.chatCompletion(anyLong(), anyLong(), any(), any(AiChatRequest.class)))
                .thenReturn(new AiChatResult(SEG_B_JSON, "qwen", 10, 10, 20, 67L));
        when(personaService.savePersona(eq(PROFILE_ID), any(), anyString())).thenReturn(3);
        when(personaService.profileOf(PROFILE_ID)).thenReturn(current);
        when(personaService.validate(PROFILE_ID)).thenReturn(okValidation());

        bootstrap.completeMissingDims(1L, PROFILE_ID);

        // Assert the persisted arguments: voice and mask come from the AI as the missing dimensions, while physio and
        // ability keep their old values and the new AI values are swapped back out
        ArgumentCaptor<PersonaProfile> captor = ArgumentCaptor.forClass(PersonaProfile.class);
        verify(personaService).savePersona(eq(PROFILE_ID), captor.capture(), anyString());
        PersonaProfile saved = captor.getValue();
        // The covered dimensions survive: physio is still early_bird where the AI emitted night_owl, and ability is
        // still the martial skill
        assertEquals("early_bird", saved.getDims().getPhysio().getChronotype());
        assertEquals(List.of("武艺"), saved.getDims().getAbility().getKnowledgeDomains());
        // The AI supplies the missing dimensions: voice and mask
        assertEquals("青山腔", saved.getDims().getVoice().getDialect());
        assertEquals(0.3d, saved.getDims().getMask().getContextSuppression().get("before_authority"), 1e-9);
    }

    // ==================================================================================
    // Helpers
    // ==================================================================================

    /** Builds a character profile projection at a given persona_version; since the code under test reads only the projection and never the entity. */
    private NpcDiagnosticView character(String name, int version) {
        return new NpcDiagnosticView(PROFILE_ID, 1L, name, "special", null, null, null, null,
                null, null, null, null, null, null, null, null, null, null, null, version,
                null, null, null, null, null, null, null);
    }

    /** Builds a profile object at the given version, which is what profileOf returns. */
    private PersonaProfile chProfile(int version) {
        PersonaProfile p = PersonaProfile.empty(1L, PROFILE_ID);
        p.setPersonaVersion(version);
        return p;
    }

    /** An empty passing validation result, used only by the coverage counting of the completion log so that the mock never returns null. */
    private PersonaValidationResult okValidation() {
        return new PersonaValidationResult(List.of(), List.of(), Map.of());
    }

    /** Builds a profile with all 11 dimensions filled in, the baseline for the idempotent skip and the no-missing-dimension check, where every dimension carries real content. */
    private PersonaProfile fullProfile() {
        PersonaProfile p = PersonaProfile.empty(1L, PROFILE_ID);
        PersonaProfile.Dims d = new PersonaProfile.Dims();
        d.setIdentity(new PersonaDims.Identity());
        d.getIdentity().setAliases(List.of("阿青"));
        d.setAppearance(new PersonaDims.Appearance());
        d.getAppearance().setBuild("中等偏瘦");
        d.setPhysio(new PersonaDims.Physio());
        d.getPhysio().setChronotype("early_bird");
        PersonaDims.Personality personality = new PersonaDims.Personality();
        PersonaDims.Ocean ocean = new PersonaDims.Ocean();
        ocean.setOpenness(0.5);
        ocean.setConscientiousness(0.5);
        ocean.setExtraversion(0.5);
        ocean.setAgreeableness(0.5);
        ocean.setNeuroticism(0.5);
        personality.setOcean(ocean);
        d.setPersonality(personality);
        d.setValues(new PersonaDims.Values());
        d.getValues().setLifeGoals(List.of("守住村子"));
        d.setAbility(new PersonaDims.Ability());
        d.getAbility().setKnowledgeDomains(List.of("武艺"));
        d.setVoice(new PersonaDims.Voice());
        d.getVoice().setDialect("青山腔");
        d.setHabits(new PersonaDims.Habits());
        d.getHabits().setSleepHabits(List.of("早睡"));
        d.setExperience(new PersonaDims.Experience());
        d.getExperience().setOrigin("青禾村生人");
        d.setDevelopment(new PersonaDims.Development());
        d.getDevelopment().setStage("YOUTH");
        d.setMask(new PersonaDims.Mask());
        d.getMask().setContextSuppression(Map.of("before_authority", 0.3d));
        p.setDims(d);
        return p;
    }
}

package com.holzyn.actor.domain.growth.persona;

import com.holzyn.actor.shared.port.memory.CharacterKnowledgePort;
import com.holzyn.actor.shared.dto.character.NpcDiagnosticView;
import com.holzyn.actor.shared.port.character.CharacterCommandPort;
import com.holzyn.actor.shared.port.character.CharacterGoalPort;
import com.holzyn.actor.shared.port.character.NpcDiagnosticsPort;
import com.holzyn.actor.shared.port.character.NpcStatePort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import com.holzyn.actor.domain.growth.persona.service.PersonaProjectionService;
import com.holzyn.actor.domain.growth.persona.service.PersonaRevisionService;
import com.holzyn.actor.domain.growth.persona.service.PersonaService;

/**
 * Unit tests of the profile save pipeline, covering governance batch 0 card 14 and card 9, in the same package
 * domain/growth/persona.
 *
 * The growth round of change 148 stopped the save pipeline from writing entities directly and made it issue three
 * write commands instead: CharacterCommandPort.applyPersona for the personality, CharacterGoalPort.syncSeedGoals for the
 * goal table and NpcStatePort.applyPhysioBaseline for the physiological baseline. This class asserts only what was issued
 * and in which order. The seed-row decision and the soft-delete logic of the goal table have moved into
 * CharacterGoalPortAdapter, whose cases live in transition.npc.CharacterGoalPortAdapterTest, where G-GOAL-01 and
 * G-GOAL-02 keep guarding them.
 */
class PersonaServiceTest {

    private NpcDiagnosticsPort npcDiagnosticsPort;
    private CharacterCommandPort characterCommandPort;
    private CharacterGoalPort characterGoalPort;
    private NpcStatePort npcStatePort;
    private PersonaProjectionService projectionService;
    private PersonaRenderer renderer;
    private PersonaSchemaValidator validator;
    private CharacterKnowledgePort characterKnowledgePort;
    private com.holzyn.actor.shared.port.IdentityPort currentUserProvider;
    private PersonaRevisionService revisionService;
    private PersonaService service;

    private NpcDiagnosticView ch;

    @BeforeEach
    void setUp() {
        npcDiagnosticsPort = Mockito.mock(NpcDiagnosticsPort.class);
        characterCommandPort = Mockito.mock(CharacterCommandPort.class);
        characterGoalPort = Mockito.mock(CharacterGoalPort.class);
        npcStatePort = Mockito.mock(NpcStatePort.class);
        projectionService = Mockito.mock(PersonaProjectionService.class);
        renderer = Mockito.mock(PersonaRenderer.class);
        validator = Mockito.mock(PersonaSchemaValidator.class);
        characterKnowledgePort = Mockito.mock(CharacterKnowledgePort.class);
        currentUserProvider = Mockito.mock(com.holzyn.actor.shared.port.IdentityPort.class);
        revisionService = Mockito.mock(PersonaRevisionService.class);
        service = new PersonaService(npcDiagnosticsPort, characterCommandPort, projectionService, renderer, validator,
                npcStatePort, characterGoalPort, characterKnowledgePort,
                currentUserProvider, revisionService);
        ch = new NpcDiagnosticView(7L, 1L, "孙二娘", "special", null, null, null, "女",
                null, null, null, null, 30, null, "PRIME", null, null, null, null, 3,
                null, null, null, null, null, null, null);
        when(npcDiagnosticsPort.characterOf(7L)).thenReturn(ch);
        when(validator.validate(any(), any()))
                .thenReturn(new PersonaValidationResult(List.of(), List.of(), Map.of()));
    }

    /** Builds a profile that includes dimension 5, life_goals. */
    private PersonaProfile profileWithLifeGoals(List<String> lifeGoals) {
        PersonaProfile profile = PersonaProfile.empty(1L, 7L);
        profile.setDims(new PersonaProfile.Dims());
        PersonaDims.Values v = new PersonaDims.Values();
        v.setLifeGoals(lifeGoals);
        profile.getDims().setValues(v);
        return profile;
    }

    @Test
    @DisplayName("G-GOAL-01: 档案 ⑤ 维整组交给目标端口同步（增删判定归提供方）")
    void savePersona_syncsGoalSeedsThroughPort() {
        service.savePersona(7L, profileWithLifeGoals(List.of("成为村长")), "manual");

        verify(characterGoalPort).syncSeedGoals(eq(1L), eq("npc:7"), eq(List.of("成为村长")), any());
    }

    @Test
    @DisplayName("档案版本号单调 +1，persona_json 与版本号经 applyPersona 一次写入")
    void savePersona_writesPersonaAndVersionOnce() {
        int version = service.savePersona(7L, profileWithLifeGoals(List.of("成为村长")), "manual");

        // The view reports the old version as 3, so the new version is 4
        assertEquals(4, version);
        ArgumentCaptor<String> json = ArgumentCaptor.forClass(String.class);
        verify(characterCommandPort).applyPersona(eq(7L), json.capture(), eq(4));
        verify(revisionService).snapshot(eq(1L), eq(7L), eq(4), eq(json.getValue()), eq("manual"),
                any(), any(), any());
        assertNotNull(json.getValue(), "档案 JSON 不应为空");
    }

    @Test
    @DisplayName("G-GENOME-01: 建档 AI 输出 genome 不落 persona_json（detach 剥离）")
    void detachModuleOwnedDims_stripsGenomeAndEpigeneticMarks() {
        PersonaProfile profile = PersonaProfile.empty(1L, 7L);
        profile.setDims(new PersonaProfile.Dims());
        PersonaDims.Development dev = new PersonaDims.Development();
        Map<String, String> genome = new LinkedHashMap<>();
        genome.put("source_parent_a", "npc:1");
        genome.put("source_parent_b", "npc:2");
        dev.setGenome(genome);
        List<String> marks = new ArrayList<>();
        marks.add("韧性增强");
        dev.setEpigeneticMarks(marks);
        profile.getDims().setDevelopment(dev);

        service.savePersona(7L, profile, "manual");

        ArgumentCaptor<String> json = ArgumentCaptor.forClass(String.class);
        verify(characterCommandPort).applyPersona(eq(7L), json.capture(), anyInt());
        JsonNode node = PersonaJson.mapper().readTree(json.getValue());
        JsonNode development = node.path("dims").path("development");
        assertTrue(development.isMissingNode() || development.isNull()
                        || development.path("genome").isMissingNode() || development.path("genome").isNull(),
                "development 数据段不得携带 genome（建档 AI 输出剥离）");
        assertTrue(development.isMissingNode() || development.isNull()
                        || development.path("epigenetic_marks").isMissingNode() || development.path("epigenetic_marks").isNull(),
                "development 数据段不得携带 epigenetic_marks");
    }
}

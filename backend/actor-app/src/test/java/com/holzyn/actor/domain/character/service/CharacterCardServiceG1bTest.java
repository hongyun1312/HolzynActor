package com.holzyn.actor.domain.character.service;

import com.holzyn.actor.domain.character.vo.CharacterCardVO;
import com.holzyn.actor.domain.growth.persona.PersonaJson;
import com.holzyn.actor.domain.growth.persona.PersonaProfile;
import com.holzyn.actor.domain.growth.persona.PersonaSchemaValidator;
import com.holzyn.actor.domain.npc.profile.entity.ActorCharacter;
import com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository;
import com.holzyn.actor.shared.dto.growth.PersonaBootstrapView;
import com.holzyn.actor.shared.dto.growth.PersonaMetaView;
import com.holzyn.actor.shared.dto.growth.PersonaRevisionView;
import com.holzyn.actor.shared.dto.growth.PersonaValidationView;
import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.port.growth.PersonaPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import com.holzyn.actor.domain.character.service.CharacterCardService;
import com.holzyn.actor.domain.character.service.CharacterService;

/**
 * Behaviour tests of CharacterCardService G1b under O6: profile edit validation, real version history, rollback and the
 * delegation of AI completion.
 *
 * They verify the following. Edit validation rejects illegal JSON with 400, rejects a profile failing the 11-dimension
 * structural validation such as a missing OCEAN dimension with 400 and per-item error reporting, and accepts a legal
 * profile through savePersona with source=edited and generatedBy=manual. Version history falls back to the latest
 * version when no snapshot row exists and otherwise builds a VO per row in ascending order. Rollback answers 404 for a
 * version that does not exist and otherwise calls savePersona with source=restored. AI completion delegates to
 * PersonaPort.completeMissingDims and returns null when nothing is produced.
 *
 * Since the dependency under test is the PersonaPort contract rather than the four growth services, so the
 * assertions moved from which service was called to which arguments a given call on the contract received, which is
 * exactly what the contract round was meant to prove.
 *
 * Owning module: domain/character/service, on the test side.
 */
@ExtendWith(MockitoExtension.class)
class CharacterCardServiceG1bTest {

    @Mock
    private ActorCharacterRepository characterRepository;
    @Mock
    private PersonaPort personaPort;
    @Mock
    private CharacterService characterService;

    private CharacterCardService service;

    private static final long CHAR_ID = 42L;

    /** Baseline fixture, a legal 11-dimension profile that passes validation. */
    private static final String FIXTURE = "growth/persona_sample_shenyanqiu.json";

    @BeforeEach
    void setUp() {
        service = new CharacterCardService(characterRepository, personaPort, characterService);
    }

    /** Reads the baseline fixture. */
    private String fixtureJson() throws IOException {
        try (InputStream in = getClass().getClassLoader().getResourceAsStream(FIXTURE)) {
            assertNotNull(in, "基准夹具缺失：" + FIXTURE);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /** Builds a character row that already has a profile at persona_version=N. */
    private ActorCharacter character(int version, String personaJson) {
        ActorCharacter ch = new ActorCharacter();
        ch.setId(CHAR_ID);
        ch.setProjectId(1L);
        ch.setName("沈砚秋");
        ch.setType("special");
        ch.setPersonaVersion(version);
        ch.setPersonaJson(personaJson);
        return ch;
    }

    /** A validation result that passes, since the real validator has already accepted the same fixture and only the passing outcome is needed here. */
    private static PersonaValidationView validView() {
        return new PersonaValidationView(true, true, List.of(), List.of(), 11, 1.0, "11/11 维");
    }

    /** Stubs the ownership check and VO rendering, which toVO relies on; findById is not stubbed because toVO never queries the database. */
    private void stubVoBasics(ActorCharacter ch, String personaJson) {
        when(characterService.requireOwned(CHAR_ID)).thenReturn(ch);
        when(personaPort.personaJsonOf(CHAR_ID)).thenReturn(personaJson);
        when(personaPort.renderFull(CHAR_ID)).thenReturn("【身份与社会】\n姓名：沈砚秋");
        when(personaPort.metaOf(personaJson)).thenReturn(new PersonaMetaView(2, "manual"));
    }

    // ==================================================================================
    // Edit validation
    // ==================================================================================

    @Test
    @DisplayName("编辑：非法 JSON → 400（BizException），不落库")
    void editCardRejectsInvalidJson() {
        ActorCharacter ch = character(1, null);
        when(characterService.requireOwned(CHAR_ID)).thenReturn(ch);
        when(personaPort.validate("{not json")).thenReturn(PersonaValidationView.unparseable());
        BizException ex = assertThrows(BizException.class,
                () -> service.editCard(CHAR_ID, Map.of("personaJson", "{not json")));
        assertEquals(400, ex.getCode());
        verify(personaPort, never()).savePersona(eq(CHAR_ID), anyString(), anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("编辑：结构化校验不过（缺 OCEAN）→ 400 并逐条报错")
    void editCardRejectsSchemaViolation() {
        ActorCharacter ch = character(1, null);
        when(characterService.requireOwned(CHAR_ID)).thenReturn(ch);
        // Legal JSON whose personality dimension exists but lacks ocean, which the validator reports as an error
        String bad = "{\"schema_version\":2,\"dims\":{\"personality\":{\"traits_summary\":\"沉稳\"}}}";
        when(personaPort.validate(bad)).thenReturn(new PersonaValidationView(true, false,
                List.of("personality.ocean 缺失"), List.of(), 1, 0.09, "1/11 维"));
        BizException ex = assertThrows(BizException.class,
                () -> service.editCard(CHAR_ID, Map.of("personaJson", bad)));
        assertEquals(400, ex.getCode());
        assertTrue(ex.getMessage().contains("personality.ocean 缺失"));
        verify(personaPort, never()).savePersona(eq(CHAR_ID), anyString(), anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("编辑：合法档案 → savePersona(source=edited, generatedBy=manual)，返回新 VO")
    void editCardSavesValidPersona() throws IOException {
        String json = fixtureJson();
        ActorCharacter ch = character(2, json);
        stubVoBasics(ch, json);
        when(personaPort.validate(json)).thenReturn(validView());
        when(personaPort.savePersona(CHAR_ID, json, "edited", "manual", "manual")).thenReturn(2);

        CharacterCardVO vo = service.editCard(CHAR_ID, Map.of("personaJson", json));

        assertNotNull(vo);
        assertEquals(2, vo.version());
        // The two source slots received on the contract are the same two places that called
        // profile.setGeneratedBy and setScene(manual) in the legacy code
        verify(personaPort).savePersona(CHAR_ID, json, "edited", "manual", "manual");
    }

    // ==================================================================================
    // Version history
    // ==================================================================================

    @Test
    @DisplayName("版本历史：无快照行（存量角色）→ 回退返回最新一版")
    void versionHistoryFallsBackToLatest() {
        ActorCharacter ch = character(3, "{\"schema_version\":2}");
        when(characterService.requireOwned(CHAR_ID)).thenReturn(ch);
        when(characterRepository.findById(CHAR_ID)).thenReturn(Optional.of(ch));
        when(personaPort.revisionsOf(CHAR_ID)).thenReturn(List.of());
        when(personaPort.personaJsonOf(CHAR_ID)).thenReturn("{\"schema_version\":2}");
        when(personaPort.renderFull(CHAR_ID)).thenReturn("渲染文本");
        when(personaPort.metaOf("{\"schema_version\":2}")).thenReturn(new PersonaMetaView(3, "ai_bootstrap"));

        List<CharacterCardVO> out = service.versionHistory(CHAR_ID);
        assertEquals(1, out.size());
        assertEquals(3, out.get(0).version());
    }

    @Test
    @DisplayName("版本历史：有快照行 → 逐行构造 VO（升序），旧版按旧内容+当前投影渲染")
    void versionHistoryFromRevisions() {
        ActorCharacter ch = character(2, "{\"schema_version\":2}");
        when(characterService.requireOwned(CHAR_ID)).thenReturn(ch);
        when(characterRepository.findById(CHAR_ID)).thenReturn(Optional.of(ch));
        LocalDateTime t1 = LocalDateTime.of(2026, 1, 2, 3, 4, 5);
        LocalDateTime t2 = LocalDateTime.of(2026, 1, 3, 3, 4, 5);
        PersonaRevisionView r1 = new PersonaRevisionView(1, "{\"schema_version\":2,\"persona_version\":1}",
                "generated", "ai_bootstrap", t1);
        PersonaRevisionView r2 = new PersonaRevisionView(2, "{\"schema_version\":2,\"persona_version\":2}",
                "edited", "manual", t2);
        when(personaPort.revisionsOf(CHAR_ID)).thenReturn(List.of(r1, r2));
        when(personaPort.renderFullOf(anyString(), eq(CHAR_ID))).thenReturn("旧版渲染");

        List<CharacterCardVO> out = service.versionHistory(CHAR_ID);
        assertEquals(2, out.size());
        assertEquals(1, out.get(0).version());
        assertEquals("ai_bootstrap", out.get(0).source());
        assertEquals(2, out.get(1).version());
        assertEquals("manual", out.get(1).source());
        assertEquals("旧版渲染", out.get(1).personaRenderText());
    }

    // ==================================================================================
    // Rollback
    // ==================================================================================

    @Test
    @DisplayName("回滚：目标版本不存在 → 404")
    void restoreVersionNotFound() {
        ActorCharacter ch = character(2, null);
        when(characterService.requireOwned(CHAR_ID)).thenReturn(ch);
        when(personaPort.revisionOf(CHAR_ID, 99)).thenReturn(null);
        BizException ex = assertThrows(BizException.class, () -> service.restoreVersion(CHAR_ID, 99));
        assertEquals(404, ex.getCode());
        verify(personaPort, never()).savePersona(eq(CHAR_ID), anyString(), anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("回滚：目标版本存在 → savePersona(source=restored, generatedBy=restored) 保存为新版本")
    void restoreVersionSaves() {
        String revJson = "{\"schema_version\":2,\"persona_version\":1}";
        ActorCharacter ch = character(2, revJson);
        stubVoBasics(ch, revJson);
        when(personaPort.revisionOf(CHAR_ID, 1))
                .thenReturn(new PersonaRevisionView(1, revJson, "generated", "ai_bootstrap",
                        LocalDateTime.of(2026, 1, 2, 3, 4, 5)));
        when(personaPort.validate(revJson)).thenReturn(validView());
        when(personaPort.savePersona(CHAR_ID, revJson, "restored", "restored", "manual")).thenReturn(3);

        CharacterCardVO vo = service.restoreVersion(CHAR_ID, 1);
        assertNotNull(vo);
        verify(personaPort).savePersona(CHAR_ID, revJson, "restored", "restored", "manual");
    }

    // ==================================================================================
    // AI completion of missing dimensions
    // ==================================================================================

    @Test
    @DisplayName("AI 补全：委托 completeMissingDims；未产出返回 null（不抛异常）")
    void completeMissingDimsDelegates() {
        ActorCharacter ch = character(1, null);
        when(characterService.requireOwned(CHAR_ID)).thenReturn(ch);
        when(personaPort.completeMissingDims(1L, CHAR_ID)).thenReturn(PersonaBootstrapView.skipped());
        assertNull(service.completeMissingDims(CHAR_ID));

        when(personaPort.completeMissingDims(1L, CHAR_ID)).thenReturn(new PersonaBootstrapView(true, 2));
        when(personaPort.personaJsonOf(CHAR_ID)).thenReturn("{\"schema_version\":2}");
        when(personaPort.renderFull(CHAR_ID)).thenReturn("渲染文本");
        when(personaPort.metaOf("{\"schema_version\":2}")).thenReturn(new PersonaMetaView(2, "ai_bootstrap"));
        assertNotNull(service.completeMissingDims(CHAR_ID));
    }

    // ==================================================================================
    // Private helpers of the dependency: whether PersonaJson can be parsed
    // ==================================================================================

    @Test
    @DisplayName("基准夹具可被 PersonaJson 解析（测试自身依赖检查）")
    void fixtureParses() throws IOException {
        PersonaProfile p = PersonaJson.read(fixtureJson());
        assertNotNull(p);
        assertEquals(11, new PersonaSchemaValidator().validate(p, null).getStoredDims().size());
    }
}

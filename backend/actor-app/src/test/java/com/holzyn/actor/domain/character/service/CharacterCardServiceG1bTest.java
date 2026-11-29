package com.holzyn.actor.domain.character.service;

import com.holzyn.actor.domain.character.vo.CharacterCardVO;
import com.holzyn.actor.domain.growth.persona.PersonaJson;
import com.holzyn.actor.domain.growth.persona.PersonaProfile;
import com.holzyn.actor.domain.growth.persona.PersonaSchemaValidator;
import com.holzyn.actor.domain.npc.profile.entity.ActorCharacter;
import com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository;
import com.holzyn.actor.shared.dto.PersonaBootstrapView;
import com.holzyn.actor.shared.dto.PersonaMetaView;
import com.holzyn.actor.shared.dto.PersonaRevisionView;
import com.holzyn.actor.shared.dto.PersonaValidationView;
import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.port.PersonaPort;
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
 * CharacterCardService G1b 行为测试（O6 轨道 G1b：档案编辑校验 / 真实版本历史 / 回滚 / AI 补全委托）。
 * <p>职责：验证——</p>
 * <ol>
 *   <li><b>编辑校验</b>：非法 JSON → 400；11 维结构化校验不过（OCEAN 缺失等）→ 400 逐条报错；
 *       合法档案 → savePersona(source=edited, generatedBy=manual)；</li>
 *   <li><b>版本历史</b>：无快照行 → 回退最新一版；有快照行 → 逐行构造 VO（升序）；</li>
 *   <li><b>回滚</b>：目标版本不存在 → 404；存在 → savePersona(source=restored)；</li>
 *   <li><b>AI 补全</b>：委托 PersonaPort.completeMissingDims，未产出返回 null。</li>
 * </ol>
 * <p><b> 起被测依赖是契约（{@link PersonaPort}）而不是四个 growth 服务</b>——
 * 断言从「调了哪个服务」变成「契约上收到了什么参数的哪一次调用」，正是这轮契约化的验收点。</p>
 * <p>所属模块：domain/character/service（测试）。</p>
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

    /** 基准夹具（合法 11 维档案，可通过校验） */
    private static final String FIXTURE = "growth/persona_sample_shenyanqiu.json";

    @BeforeEach
    void setUp() {
        service = new CharacterCardService(characterRepository, personaPort, characterService);
    }

    /** 读取基准夹具。 */
    private String fixtureJson() throws IOException {
        try (InputStream in = getClass().getClassLoader().getResourceAsStream(FIXTURE)) {
            assertNotNull(in, "基准夹具缺失：" + FIXTURE);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /** 构造角色行（已建档，persona_version=N）。 */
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

    /** 校验通过的投影（真实校验器已经验过同一份夹具，这里只造"通过"这个结果）。 */
    private static PersonaValidationView validView() {
        return new PersonaValidationView(true, true, List.of(), List.of(), 11, 1.0, "11/11 维");
    }

    /** 桩好归属校验与 VO 渲染（toVO 依赖；不桩 findById——toVO 不查库）。 */
    private void stubVoBasics(ActorCharacter ch, String personaJson) {
        when(characterService.requireOwned(CHAR_ID)).thenReturn(ch);
        when(personaPort.personaJsonOf(CHAR_ID)).thenReturn(personaJson);
        when(personaPort.renderFull(CHAR_ID)).thenReturn("【身份与社会】\n姓名：沈砚秋");
        when(personaPort.metaOf(personaJson)).thenReturn(new PersonaMetaView(2, "manual"));
    }

    // ==================================================================================
    // 编辑校验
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
        // 合法 JSON 但 personality 维存在且缺 ocean（校验器报 error）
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
        // 契约面收到的两个来源位就是 legacy 里 profile.setGeneratedBy/Scene(manual) 的那两处
        verify(personaPort).savePersona(CHAR_ID, json, "edited", "manual", "manual");
    }

    // ==================================================================================
    // 版本历史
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
    // 回滚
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
    // AI 补全缺失维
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
    // 依赖的私有工具（PersonaJson 可解析性）
    // ==================================================================================

    @Test
    @DisplayName("基准夹具可被 PersonaJson 解析（测试自身依赖检查）")
    void fixtureParses() throws IOException {
        PersonaProfile p = PersonaJson.read(fixtureJson());
        assertNotNull(p);
        assertEquals(11, new PersonaSchemaValidator().validate(p, null).getStoredDims().size());
    }
}

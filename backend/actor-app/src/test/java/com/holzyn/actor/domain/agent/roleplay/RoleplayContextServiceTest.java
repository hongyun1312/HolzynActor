package com.holzyn.actor.domain.agent.roleplay;

import com.holzyn.actor.domain.growth.persona.service.PersonaService;
import com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository;
import com.holzyn.actor.domain.npc.profile.entity.ActorCharacter;
import com.holzyn.actor.domain.project.entity.ActorProject;
import com.holzyn.actor.shared.port.project.ProjectPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

/**
 * Unit tests for RoleplayContextService, the F4 profile rendering for ordinary NPCs, in domain/agent/roleplay.
 *
 * It verifies the system_prompt rendering of an ordinary NPC member, covering the name, gender, race including the
 * subrace, age, affiliation, occupation, location and details plus the worldview fragment, which fixes L-09, the persona
 * shard rendering of a special member, where O6 G1a deprecated the character-card system prompt so that
 * PersonaService.renderShardsForScene(id, "dialog_system") produces the shards per scene, and the excerpt of the
 * worldview fragment.
 */
class RoleplayContextServiceTest {

    private com.holzyn.actor.shared.port.growth.PersonaPort personaService;
    private ActorCharacterRepository characterRepository;
    private com.holzyn.actor.shared.port.project.ProjectPort projectPort;
    private RoleplayContextService service;

    @BeforeEach
    void setUp() {
        personaService = Mockito.mock(com.holzyn.actor.shared.port.growth.PersonaPort.class);
        characterRepository = Mockito.mock(ActorCharacterRepository.class);
        projectPort = Mockito.mock(com.holzyn.actor.shared.port.project.ProjectPort.class);
        // characters are read only through CharacterQueryPort, with the real adapter wrapping the mock
        // repository, so the test stubs at the repository.
        service = new RoleplayContextService(
                com.holzyn.actor.testsupport.ViewFixtures.queryPort(characterRepository, null),
                projectPort);
        ReflectionTestUtils.setField(service, "personaService", personaService);
    }

    /** Builds an ordinary NPC profile view; since the rendering entry point takes a contract view instead of an entity. */
    private com.holzyn.actor.shared.dto.character.CharacterProfileView npc(String name, String gender, String race,
                                                                 String subRace, Integer age, String affiliation,
                                                                 String occupation, String location, String detail) {
        return com.holzyn.actor.testsupport.ViewFixtures.profile()
                .id(12L).projectId(100L).name(name)
                .gender(gender).race(race).subRace(subRace).age(age)
                .affiliation(affiliation).occupation(occupation).location(location).detail(detail)
                .build();
    }

    /** A repository row; the port adapter maps the repository entity to a view, so the stub still needs an entity. */
    private ActorCharacter npcRow(String name, String gender, String race, String subRace, Integer age,
                                  String affiliation, String occupation, String location, String detail) {
        ActorCharacter n = new ActorCharacter();
        n.setId(12L);
        n.setProjectId(100L);
        n.setName(name);
        n.setGender(gender);
        n.setRace(race);
        n.setSubRace(subRace);
        n.setAge(age);
        n.setAffiliation(affiliation);
        n.setOccupation(occupation);
        n.setLocation(location);
        n.setDetail(detail);
        return n;
    }

    /**
     * Ordinary NPC profile rendering: the name, gender, race including the subrace, age, affiliation, occupation,
     * location and details, together with the worldview fragment.
     */
    @Test
    void renderCrowdPromptIncludesIdentityAndWorld() {
        com.holzyn.actor.shared.dto.character.CharacterProfileView n = npc("林小满", "女", "人族", "汉族", 18, "城南布庄",
                "账房学徒", "城南街巷", "性子安静，记账时爱走神，常被掌柜唠叨。");
        String prompt = RoleplayContextService.renderCrowdPrompt(n, "一座依山傍水的古城，商贸繁华。");

        assertTrue(prompt.contains("林小满"), "含姓名");
        assertTrue(prompt.contains("女"), "含性别");
        assertTrue(prompt.contains("汉族"), "含次级种族（代替一级种族人族）");
        assertTrue(prompt.contains("18 years old"), "含年龄");
        assertTrue(prompt.contains("城南布庄"), "含归属");
        assertTrue(prompt.contains("账房学徒"), "含职业");
        assertTrue(prompt.contains("城南街巷"), "含所在地");
        assertTrue(prompt.contains("性子安静"), "含角色详情");
        assertTrue(prompt.contains("一座依山傍水的古城"), "含世界观片段");
        assertTrue(prompt.contains("never invent setting"), "含防 OOC 约束");
    }

    /**
     * Rendering tolerance: without a subrace the primary race is used, empty fields are skipped rather than padded, and
     * a null profile falls back to a hint.
     */
    @Test
    void renderCrowdPromptToleratesMissingFields() {
        com.holzyn.actor.shared.dto.character.CharacterProfileView n = npc("阿花", null, "妖精", null, null, null, null, null,
                null);
        String prompt = RoleplayContextService.renderCrowdPrompt(n, null);
        assertTrue(prompt.contains("阿花"));
        assertTrue(prompt.contains("妖精"), "无次级种族用一级种族");
        assertFalse(prompt.contains("works as"), "空职业不渲染职业标签");
        assertTrue(RoleplayContextService.renderCrowdPrompt(null, null).contains("ordinary resident"),
                "null 档案回退");
    }

    /**
     * resolveCharacterPrompt routes a crowd member through profile rendering, with the npc repository mocked.
     */
    @Test
    void resolveCrowdMemberRendersProfile() {
        ActorCharacter n = npcRow("阿花", "女", "人族", "汉族", 30, "码头", "搬运工", "东港", "力气大话不多。");
        when(characterRepository.findById(12L)).thenReturn(Optional.of(n));
        ActorProject p = new ActorProject();
        p.setId(100L);
        p.setSummary("临海小城，渔业与商路交汇。");
        when(projectPort.summaryOf(100L)).thenReturn(p.getSummary());

        String prompt = service.resolveCharacterPrompt(100L, "crowd", 12L);

        assertTrue(prompt.contains("阿花"), "crowd 成员应档案渲染");
        assertTrue(prompt.contains("搬运工"));
        assertTrue(prompt.contains("临海小城"), "应含世界观片段");
    }

    /**
     * Residents carry the eleven-dimension persona too: a crowd member's system prompt must include the shards, voice
     * fingerprint included. Residents and special characters differ only in profile completeness, so leaving the shards
     * out flattened seven resident speakers of one scene into the same tone.
     */
    @Test
    void resolveCrowdMemberInjectsPersonaShards() {
        ActorCharacter n = npcRow("阿花", "女", "人族", "汉族", 30, "码头", "搬运工", "东港", "力气大话不多。");
        when(characterRepository.findById(12L)).thenReturn(Optional.of(n));
        when(personaService.renderShardsForScene(12L, RoleplayContextService.SCENE_CROWD_DIALOG))
                .thenReturn("【Voice print】\n句长：5-12 字，一句是一句｜用词：码头白话\n口头禅：「扛得动」、「不碍事」");
        when(personaService.textsOf(12L, "dims", "voice", "catchphrases"))
                .thenReturn(java.util.List.of("扛得动", "不碍事"));

        String prompt = service.resolveCharacterPrompt(100L, "crowd", 12L);

        assertTrue(prompt.contains("阿花"), "结构列仍在（姓名/职业）");
        assertTrue(prompt.contains("搬运工"));
        assertTrue(prompt.contains("【Voice print】"), "居民档案分片必须进 system prompt");
        assertFalse(prompt.contains("口头禅"), "原始口头禅列表不得进入 system prompt");
        assertEquals(1, prompt.split("\\[Catchphrase\\]", -1).length - 1,
                "配额标记只能出现一次");
        assertTrue(prompt.contains("扛得动") || prompt.contains("不碍事"),
                "配额应保留一个候选口头禅");
    }

    /**
     * A resident with no archive (blank shard text) degrades to the structure columns, with no orphan shard header.
     */
    @Test
    void resolveCrowdMemberWithoutPersonaFallsBackToStructureColumns() {
        ActorCharacter n = npcRow("阿花", "女", "人族", "汉族", 30, "码头", "搬运工", "东港", "力气大话不多。");
        when(characterRepository.findById(12L)).thenReturn(Optional.of(n));
        when(personaService.renderShardsForScene(12L, RoleplayContextService.SCENE_CROWD_DIALOG))
                .thenReturn("");

        String prompt = service.resolveCharacterPrompt(100L, "crowd", 12L);

        assertTrue(prompt.contains("阿花"));
        assertTrue(prompt.contains("力气大话不多"), "详情照常渲染");
        assertFalse(prompt.contains("语言指纹"), "空分片不得留下孤立段头");
    }

    /**
     * resolveCharacterPrompt routes a special member through the eleven-dimension persona shard rendering, since G1a
     * deprecated the character-card system prompt, and prepends the role anchoring sentence required by section 1 of the
     * prompt engineering standard V1.0, stating that the model is the named character and must never break character, at
     * the SYSTEM layer.
     */
    @Test
    void resolveSpecialMemberUsesPersonaShards() {
        ActorCharacter ch = new ActorCharacter();
        ch.setId(3L);
        ch.setName("玄铁");
        when(characterRepository.findById(3L)).thenReturn(Optional.of(ch));
        when(personaService.renderShardsForScene(3L, "dialog_system"))
                .thenReturn("你是玄铁，隐居云雾山的铸剑师。");

        String prompt = service.resolveCharacterPrompt(100L, "special", 3L);

        assertTrue(prompt.contains("玄铁"), "special 成员应档案分片渲染");
        assertTrue(prompt.startsWith("You are 玄铁. Never break character."),
                "system 应以角色锚定开场（规范 §1 SYSTEM 层）");
    }

    /**
     * An empty persona, whose shards are empty strings, degrades to the generic worldview hint, which is a fallback for
     * missing data rather than a compatibility layer.
     */
    @Test
    void resolveSpecialMemberFallsBackWhenNoPersona() {
        when(personaService.renderShardsForScene(3L, "dialog_system")).thenReturn("");

        String prompt = service.resolveCharacterPrompt(100L, "special", 3L);

        assertEquals("You are a character in this world. Stay in character and consistent with the world"
                + " setting.", prompt);
    }

    /**
     * The worldview fragment excerpt takes the first N characters of the project summary followed by an ellipsis, and
     * returns null without a summary or without a project.
     */
    @Test
    void worldSnippetTruncatesAndToleratesMissing() {
        ActorProject p = new ActorProject();
        p.setId(100L);
        StringBuilder longSummary = new StringBuilder();
        for (int i = 0; i < 50; i++) {
            longSummary.append("这是一段世界观设定。");
        }
        p.setSummary(longSummary.toString());
        when(projectPort.summaryOf(100L)).thenReturn(p.getSummary());

        String snippet = service.worldSnippet(100L);
        assertTrue(snippet.length() <= RoleplayContextService.WORLD_SNIPPET + 1, "节选不超上限（+省略号）");
        assertTrue(snippet.endsWith("…"), "超长以省略号结尾");

        when(projectPort.summaryOf(101L)).thenReturn(null);
        assertEquals(null, service.worldSnippet(101L), "无概要返回 null");
        assertEquals(null, service.worldSnippet(999L), "项目不存在返回 null");
        assertEquals(null, service.worldSnippet(null), "空项目 ID 返回 null");
    }
}

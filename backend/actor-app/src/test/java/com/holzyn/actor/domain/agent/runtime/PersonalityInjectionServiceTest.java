package com.holzyn.actor.domain.agent.runtime;

import com.holzyn.actor.shared.port.memory.MemoryQueryPort;
import com.holzyn.actor.domain.npc.profile.entity.ActorAgentProfile;
import com.holzyn.actor.domain.npc.profile.entity.ActorCharacter;
import com.holzyn.actor.domain.npc.profile.repository.ActorAgentProfileRepository;
import com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository;
import com.holzyn.actor.domain.npc.relation.entity.ActorCharacterRelation;
import com.holzyn.actor.domain.npc.relation.repository.ActorCharacterRelationRepository;
import com.holzyn.actor.shared.util.PhysioProfile;
import com.holzyn.actor.shared.dto.map.SandboxStateView;
import com.holzyn.actor.domain.world.config.EnvironmentProperties;
import com.holzyn.actor.shared.dto.world.EnvironmentThresholds;
import com.holzyn.actor.domain.world.service.EnvironmentContextService;
import com.holzyn.actor.domain.world.service.WorldClockService;
import com.holzyn.actor.shared.view.EnvironmentContextVO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the personality injection service, of the real-time behavioural decision system covering personality
 * injection and social differentiation, in the same package domain/agent/runtime.
 *
 * It verifies the assembly of the character personality section: every section being present, covering the persona shards
 * of the decision scene action_gen, the L3 core block, the brainProfile disposition, the relationship summary and the
 * sense of time; social differentiation, where related characters come first and a full fallback follows with at most
 * five; section-by-section degradation, where an unwired service, missing data or an exception skips only that section,
 * an all-empty result is an empty string and empty shards fall back to the identity anchor section; truncation at the
 * overall length cap; the situational assembly of composeStimulusSituation, combining the personality section, the
 * stimulus and the decision request, where an empty personality section falls back to the stimulus alone; and the static
 * pure logic of relationLine, stateLabel, otherName, normalizeNames, personaEnvironmentHints and environmentConstraints.
 *
 * The O6 G1a criterion no longer reads the character card, since that table is deprecated: the facet text of a character
 * comes from PersonaService.renderShardsForScene(id, "action_gen"), which renders the eleven-dimension persona shards per
 * scene. The environmental preference keywords are read from actor_profile.persona_json, the main-table entity, following
 * the v2 key paths dims.personality.traits_summary, dims.habits.quirks and dims.appearance.constitution_weaknesses, and they
 * merge the terms derived from the physiological baseline, whose authority is actor_state.physio_json in the state module.
 * The unified identity reference is npc:{id}.
 *
 * The design reference is section 4.4 of the development path V1.0 for the real-time behavioural decision system, which
 * keeps personality injection table-free, plus the per-question user decisions of inject on both tracks, the
 * immediate and the recovery decision, splice the result into the situation, and prefer related characters with a full
 * fallback.
 */
class PersonalityInjectionServiceTest {

    private ActorCharacterRepository characterRepository;
    private ActorCharacterRelationRepository relationRepository;
    private RealtimeDecisionProperties props;
    private PersonalityInjectionService service;
    private com.holzyn.actor.shared.port.growth.PersonaPort personaService;
    private MemoryQueryPort coreMemoryService;
    private ActorAgentProfileRepository agentProfileRepository;
    private WorldClockService worldClockService;
    private com.holzyn.actor.shared.port.map.MapQueryPort sandboxStateRepository;

    /** actor_profile.persona_json, the v2 eleven-dimension persona used for the environmental preference keyword matching. */
    private static final String PERSONA_JSON = """
            {
              "schema_version": 2,
              "dims": {
                "identity": {"identity_title":"青禾村村长","livelihood":"一村之长，掌村印与宗祠"},
                "personality": {"traits":["稳重隐忍","面冷心热","思虑周全"],
                  "quirks":["说话前先捋胡须"],"openness":4,"conscientiousness":5,
                  "extraversion":3,"agreeableness":4,"neuroticism":2},
                "voice": {"tone":"稳重内敛，慢条斯理",
                  "vocabulary":"村务、印信、叨扰","catchphrases":["村土平安，比什么都紧要。"],
                  "taboos":"不轻议巫祝神契"},
                "habits": {"daily_routine":["晨起巡村","傍晚在茶馆听半盏茶"]}
              }
            }
            """;

    /** The rendered persona shards of the decision scene action_gen, produced per scene by PersonaService and represented by a mock here. */
    private static final String PERSONA_SHARDS = """
            我是沈砚秋（青禾村村长 · 沈氏宗族族长）。身份锚定：青禾村村长，掌村印与宗祠。
            人格与价值观：稳重隐忍、面冷心热、思虑周全；开放性=4、尽责性=5、外向性=3、宜人性=4、神经质=2。
            言语风格：稳重内敛，慢条斯理；「村土平安，比什么都紧要。」""";

    @BeforeEach
    void setUp() {
        characterRepository = Mockito.mock(ActorCharacterRepository.class);
        relationRepository = Mockito.mock(ActorCharacterRelationRepository.class);
        agentProfileRepository = Mockito.mock(ActorAgentProfileRepository.class);
        props = new RealtimeDecisionProperties();
        // characters and relationships are read only through contracts, with the real adapter wrapping the mock
        // repository.
        // the brain section now reads CharacterQueryPort.brainOf from the agent_profile table, so the persona
        // repository is injected alongside.
        service = new PersonalityInjectionService(
                com.holzyn.actor.testsupport.ViewFixtures.queryPort(
                        characterRepository, relationRepository, agentProfileRepository),
                props, new ObjectMapper());
        personaService = Mockito.mock(com.holzyn.actor.shared.port.growth.PersonaPort.class);
        coreMemoryService = Mockito.mock(MemoryQueryPort.class);
        worldClockService = Mockito.mock(WorldClockService.class);
        sandboxStateRepository = Mockito.mock(com.holzyn.actor.shared.port.map.MapQueryPort.class);
        Reflection.set(service, "personaService", personaService);
        Reflection.set(service, "coreMemoryService", coreMemoryService);
        Reflection.set(service, "worldClockService", worldClockService);
        Reflection.set(service, "sandboxStateRepository", sandboxStateRepository);

        ActorCharacter ch = newChar(1L, "沈砚秋", "在祠堂核对账册", "祠堂");
        // The v2 persona hangs on the main-table entity, so the environmental preference keywords are read from
        // actor_profile.persona_json.
        ch.setPersonaJson(PERSONA_JSON);
        when(characterRepository.findById(1L)).thenReturn(Optional.of(ch));
        when(personaService.renderShardsForScene(1L, "action_gen")).thenReturn(PERSONA_SHARDS);
        when(coreMemoryService.coreSegmentOf(anyLong(), anyString()))
                .thenReturn("【Core memory】我是一村之长，把村土平安看得比性命还重。");
        ActorAgentProfile brain = new ActorAgentProfile();
        brain.setBrainLevel("full");
        brain.setDecisionFrequency("realtime");
        brain.setThinkingEnabled(1);
        brain.setPlanningEnabled(0);
        when(agentProfileRepository.findByAgentTypeAndAgentRefId(anyString(), any()))
                .thenReturn(Optional.of(brain));
        when(relationRepository.findByProjectId(1L)).thenReturn(List.of());
        when(worldClockService.currentGameHour(any())).thenReturn(10L);
        when(worldClockService.gameTimeTextOf(any(), any())).thenReturn("灵溪历 0103年02月03日 巳时");
        SandboxStateView st =
                new SandboxStateView("npc:1", 1L, null, null, 30000L, "idle");
        when(sandboxStateRepository.sandboxStateOf(eq(1L), eq("npc:1"))).thenReturn(Optional.of(st));
        com.holzyn.actor.testsupport.PortStubs.fill(service);
    }

    private ActorCharacter newChar(Long id, String name, String activity, String location) {
        ActorCharacter ch = new ActorCharacter();
        ch.setId(id);
        ch.setProjectId(1L);
        ch.setName(name);
        ch.setTitle("青禾村村长 · 沈氏宗族族长");
        ch.setCurrentActivity(activity);
        ch.setLocation(location);
        return ch;
    }

    /** Relationship entity to contract view; the static formatting and naming logic takes views. */
    private static com.holzyn.actor.shared.dto.character.CharacterRelationView viewOf(ActorCharacterRelation r) {
        return new com.holzyn.actor.shared.dto.character.CharacterRelationView(r.getFromCharacterId(), r.getToCharacterId(),
                r.getFromRef(), r.getToRef(), r.getFromName(), r.getToName(), r.getRelationType(),
                r.getRelationState(), r.getAffinity(), r.getId(), r.getTrust(), r.getDescription());
    }

    private ActorCharacterRelation newRelation(Long fromId, Long toId, String fromName, String toName,
                                               String type, Integer affinity, Integer trust, String state,
                                               String description) {
        ActorCharacterRelation r = new ActorCharacterRelation();
        r.setProjectId(1L);
        r.setFromCharacterId(fromId);
        r.setToCharacterId(toId);
        r.setFromName(fromName);
        r.setToName(toName);
        r.setRelationType(type);
        r.setAffinity(affinity);
        r.setTrust(trust);
        r.setRelationState(state);
        r.setDescription(description);
        return r;
    }

    // ==================== Assembly with every section present ====================

    @Test
    void buildPersonalitySegment_assemblesAllSections() {
        String seg = service.buildPersonalitySegment(1L, "npc:1", 36000L, null);
        assertNotNull(seg);
        // G1a: the character facet sections, covering the identity anchor, the personality and values and the speech style,
        // are injected as a whole through the persona shards of the action_gen scene.
        Mockito.verify(personaService).renderShardsForScene(1L, "action_gen");
        assertTrue(seg.contains("沈砚秋"), "档案分片：身份锚定（姓名）");
        assertTrue(seg.contains("青禾村村长"), "档案分片：身份锚定（头衔）");
        assertTrue(seg.contains("稳重隐忍"), "档案分片：人格 traits");
        assertTrue(seg.contains("开放性=4"), "档案分片：OCEAN 五维");
        assertTrue(seg.contains("稳重内敛"), "档案分片：言语风格");
        assertTrue(seg.contains("我是一村之长"), "L3 核心段");
        assertTrue(seg.contains("Working style"), "brainProfile 段");
        assertTrue(seg.contains("灵溪历"), "时间感段：当前游戏时刻");
        assertTrue(seg.contains("has been going on"), "时间感段：已持续时长");
    }

    /**
     * Empty persona shards fall back to the identity anchor section, which blocks nothing and guarantees that the character
     * still has a minimal identity anchor.
     */
    @Test
    void buildPersonalitySegment_identityFallbackWhenNoShards() {
        when(personaService.renderShardsForScene(1L, "action_gen")).thenReturn("");
        String seg = service.buildPersonalitySegment(1L, "npc:1", 36000L, null);
        assertTrue(seg.contains("I am 沈砚秋"), "无分片 → 回退身份基线");
        assertTrue(seg.contains("青禾村村长 · 沈氏宗族族长"), "回退段含头衔");
        assertTrue(seg.contains("right now: 在祠堂核对账册"), "回退段含当前行动");
    }

    @Test
    void buildPersonalitySegment_disabledReturnsEmpty() {
        props.setPersonalityInjectEnabled(false);
        assertEquals("", service.buildPersonalitySegment(1L, "npc:1", 36000L, null));
    }

    @Test
    void buildPersonalitySegment_identityOnlyWhenNoPersonaData() {
        when(personaService.renderShardsForScene(1L, "action_gen")).thenReturn("");
        when(coreMemoryService.coreSegmentOf(anyLong(), anyString())).thenReturn("");
        when(agentProfileRepository.findByAgentTypeAndAgentRefId(anyString(), any()))
                .thenReturn(Optional.empty());
        when(relationRepository.findByProjectId(1L)).thenReturn(List.of());
        ActorCharacter ch = newChar(1L, "沈砚秋", "在祠堂核对账册", "祠堂");
        ch.setTitle(null);
        when(characterRepository.findById(1L)).thenReturn(Optional.of(ch));
        // The sense of time is empty without a game instant, with gameSecond null and the clock returning no value, and
        // without a sandbox row.
        when(worldClockService.currentGameHour(any())).thenReturn(null);
        when(sandboxStateRepository.sandboxStateOf(org.mockito.ArgumentMatchers.anyLong(), any()))
                .thenReturn(Optional.empty());
        String seg = service.buildPersonalitySegment(1L, "npc:1", null, null);
        assertTrue(seg.contains("I am 沈砚秋"), "身份基线恒在（角色有名字即非空）");
        assertFalse(seg.contains("人格与价值观"), "无档案分片 → 跳过人格段");
        assertFalse(seg.contains("核心信念"), "无 L3 → 跳过核心段");
        assertFalse(seg.contains("Working style"), "无 brainProfile → 跳过脑力段");
        assertFalse(seg.contains("【Relations】"), "无关系 → 跳过关系段");
        assertFalse(seg.contains("【Time sense】"), "无时刻/时长 → 跳过时间感段");
    }

    @Test
    void buildPersonalitySegment_sectionFailureDegrades() {
        // A failure in the L3 core section skips only that section while the others are assembled normally.
        when(coreMemoryService.coreSegmentOf(anyLong(), anyString()))
                .thenThrow(new RuntimeException("L3 失败"));
        String seg = service.buildPersonalitySegment(1L, "npc:1", 36000L, null);
        assertTrue(seg.contains("沈砚秋"), "其余段不受影响");
        assertFalse(seg.contains("核心信念"), "L3 段跳过");
    }

    // ==================== The capability self-assessment section (P1 item 1-2) ====================

    @Test
    void buildPersonalitySegment_selfEfficacyInjectedWhenPresent() {
        // the capability self-assessment now comes from PersonaPort.abilityOf as the read side, so this class no
        // longer parses persona_json itself.
        when(personaService.abilityOf(1L)).thenReturn(new com.holzyn.actor.shared.dto.growth.AbilityView(
                List.of(new com.holzyn.actor.shared.dto.growth.SkillEntryView("农事耕作", 8.0),
                        new com.holzyn.actor.shared.dto.growth.SkillEntryView("记账算筹", 5.0)),
                List.of(new com.holzyn.actor.shared.dto.growth.SelfEfficacyEntryView("农事耕作", 4),
                        new com.holzyn.actor.shared.dto.growth.SelfEfficacyEntryView("记账算筹", 2)),
                "农活是把好手，就是算账总犯迷糊"));
        String seg = service.buildPersonalitySegment(1L, "npc:1", 36000L, null);
        assertTrue(seg.contains("【Self-appraisal】"), "有自评 → 注入能力自评段");
        assertTrue(seg.contains("农事耕作=4/5"), "自评领域 + 分数");
        assertTrue(seg.contains("记账算筹=2/5"), "自评领域 + 分数（低分领域）");
        assertTrue(seg.contains("overall: 农活是把好手，就是算账总犯迷糊"), "整体自评一句");
    }

    @Test
    void buildPersonalitySegment_selfEfficacySkippedWhenAbsent() {
        when(personaService.abilityOf(1L)).thenReturn(new com.holzyn.actor.shared.dto.growth.AbilityView(
                List.of(new com.holzyn.actor.shared.dto.growth.SkillEntryView("农事耕作", 8.0)),
                List.of(), null));
        String seg = service.buildPersonalitySegment(1L, "npc:1", 36000L, null);
        assertFalse(seg.contains("【Self-appraisal】"), "无自评 → 跳过能力自评段");
    }

    @Test
    void buildPersonalitySegment_selfEfficacySkippedWhenNoPersona() {
        when(personaService.abilityOf(1L)).thenReturn(null);
        String seg = service.buildPersonalitySegment(1L, "npc:1", 36000L, null);
        assertFalse(seg.contains("【Self-appraisal】"), "无档案 → 跳过能力自评段");
    }

    @Test
    void buildPersonalitySegment_truncatesToMaxLength() {
        props.setPersonalityMaxLength(200);
        String seg = service.buildPersonalitySegment(1L, "npc:1", 36000L, null);
        assertTrue(seg.length() <= 200, "全段总长上限截断");
    }

    @Test
    void buildPersonalitySegment_characterNotFoundEmpty() {
        when(characterRepository.findById(1L)).thenReturn(Optional.empty());
        assertEquals("", service.buildPersonalitySegment(1L, "npc:1", 36000L, null));
    }

    // ==================== Social differentiation, with related characters first and a full fallback ====================

    @Test
    void relationSegment_relatedNamesFirstThenFallback() {
        ActorCharacterRelation toWen = newRelation(1L, 4L, "沈砚秋", "温叙", "相敬相惜", 80, 75, "trust", "医者仁心");
        ActorCharacterRelation toLu = newRelation(1L, 2L, "沈砚秋", "陆沉舟", "恩义旧识", 70, 60, "friendly", "曾助村清匪");
        ActorCharacterRelation toBai = newRelation(1L, 3L, "沈砚秋", "白灵犀", "合作存疑", 50, 40, "distrust", "神契之事");
        when(relationRepository.findByProjectId(1L)).thenReturn(List.of(toWen, toLu, toBai));
        // The related character is Wen Xu, so the relationship with Wen Xu appears first.
        String seg = service.buildPersonalitySegment(1L, "npc:1", 36000L, List.of("温叙"));
        int idxWen = seg.indexOf("With 温叙");
        int idxLu = seg.indexOf("With 陆沉舟");
        int idxBai = seg.indexOf("With 白灵犀");
        assertTrue(idxWen >= 0 && idxLu >= 0 && idxBai >= 0, "三条关系都在");
        assertTrue(idxWen < idxLu && idxWen < idxBai, "相关人物（温叙）优先于其余关系");
        assertTrue(seg.contains("liking 80"), "关系含好感数值");
        assertTrue(seg.contains("trust 75"), "关系含信任数值");
        assertTrue(seg.contains("trusting"), "关系状态英文标签");
    }

    @Test
    void relationSegment_totalCappedAtFive() {
        List<ActorCharacterRelation> rels = new java.util.ArrayList<>();
        for (int i = 0; i < 8; i++) {
            rels.add(newRelation(1L, (long) (10 + i), "沈砚秋", "人物" + i, "相识", 50, 50, "neutral", null));
        }
        when(relationRepository.findByProjectId(1L)).thenReturn(rels);
        String seg = service.buildPersonalitySegment(1L, "npc:1", 36000L, null);
        assertTrue(seg.contains("【Relations】"));
        assertTrue(countOccurrences(seg, "With 人物") <= 5, "全量兜底 ≤5 条");
    }

    @Test
    void relationSegment_noRelationsSkip() {
        when(relationRepository.findByProjectId(1L)).thenReturn(List.of());
        String seg = service.buildPersonalitySegment(1L, "npc:1", 36000L, null);
        assertFalse(seg.contains("【Relations】"), "无关系跳过关系段");
    }

    // ==================== Situational assembly (composeStimulusSituation) ====================

    @Test
    void composeStimulusSituation_withSegment() {
        String s = PersonalityInjectionService.composeStimulusSituation("我是沈砚秋，稳重隐忍",
                "粮仓失火：浓烟从村东粮仓升起");
        assertTrue(s.contains("【Character profile】"));
        assertTrue(s.contains("我是沈砚秋"));
        assertTrue(s.contains("【Stimulus】"));
        assertTrue(s.contains("粮仓失火"));
        assertTrue(s.contains("【Decision request】"), "决策要求指令（是否反应/关系/是否回去继续）");
        assertTrue(s.contains("carry on with what you were doing"), "允许「不理会」合理反应（真人感）");
        assertTrue(s.contains("Never act out of character"), "禁止 OOC");
    }

    @Test
    void composeStimulusSituation_withoutSegmentFallsBackToStimulus() {
        String s = PersonalityInjectionService.composeStimulusSituation("", "集市异动");
        assertFalse(s.contains("【Character profile】"), "空个性段不注入个性标题");
        assertTrue(s.contains("集市异动"));
        // With an empty personality section the caller uses the stimulus alone, so this method still returns the stimulus
        // and the decision request while the caller handles the fallback.
        assertTrue(s.contains("【Stimulus】"));
    }

    // ==================== Static pure logic ====================

    @Test
    void relationLine_formatsAffinityTrustState() {
        var r = viewOf(newRelation(1L, 4L, "沈砚秋", "温叙", "相敬相惜", 80, 75, "trust", "医者仁心"));
        String line = PersonalityInjectionService.relationLine(r, "温叙");
        assertTrue(line.startsWith("With 温叙"));
        assertTrue(line.contains("相敬相惜"));
        assertTrue(line.contains("liking 80"));
        assertTrue(line.contains("trust 75"));
        assertTrue(line.contains("trusting"));
        assertTrue(line.contains("医者仁心"));
    }

    @Test
    void stateLabel_mapsKnownStates() {
        assertEquals("trusting", PersonalityInjectionService.stateLabel("trust"));
        assertEquals("suspicious", PersonalityInjectionService.stateLabel("distrust"));
        assertEquals("hostile", PersonalityInjectionService.stateLabel("hostile"));
        assertEquals("unknown", PersonalityInjectionService.stateLabel(null));
        assertEquals("自定义", PersonalityInjectionService.stateLabel("自定义"));
    }

    @Test
    void otherName_byIdAndByName() {
        var r = viewOf(newRelation(1L, 4L, "沈砚秋", "温叙", "相识", null, null, null, null));
        assertEquals("温叙", PersonalityInjectionService.otherName(r, 1L, null), "按 from id 匹配 → toName");
        assertEquals("沈砚秋", PersonalityInjectionService.otherName(r, 4L, null), "按 to id 匹配 → fromName");
        assertEquals("温叙", PersonalityInjectionService.otherName(r, null, "沈砚秋"), "按名称匹配");
        assertEquals(null, PersonalityInjectionService.otherName(r, 99L, null), "无关联 → null");
    }

    @Test
    void normalizeNames_dedupsKeepsOrder() {
        assertEquals(List.of("温叙", "陆沉舟"),
                PersonalityInjectionService.normalizeNames(java.util.Arrays.asList(" 温叙 ", "陆沉舟", "温叙", "", null)));
        assertTrue(PersonalityInjectionService.normalizeNames(null).isEmpty());
    }

    // ==================== Time and season system, six-category personality weighting plus extreme values ====================

    @Test
    void personaEnvironmentHints_sixCategoryMatching() {
        // the persona terms now come from PersonaPort following the v2 paths, and this pure function only takes a
        // list of terms, so the fixture shrank from a JSON tree to plain terms while the assertions stayed the same:
        // sensitive to cold, frail, night owl, likes rain and restless.
        List<String> persona = List.of("怕冷、喜雨、夜猫子", "身子弱", "不耐寒");
        EnvironmentContextVO winter = ctx("winter", "小雪", "night", -9.0);
        List<String> hints = PersonalityInjectionService.personaEnvironmentHints(persona, winter);
        assertTrue(hints.stream().anyMatch(h -> h.contains("felt the cold")), "怕冷+冬 → 提示: " + hints);
        assertTrue(hints.stream().anyMatch(h -> h.contains("constitution is weak")), "体弱+雪 → 提示: " + hints);
        assertTrue(hints.stream().anyMatch(h -> h.contains("night owl")), "夜猫子+夜 → 提示: " + hints);

        // Likes rain during rainy weather.
        EnvironmentContextVO rainy = ctx("spring", "小雨", "day", 14.0);
        List<String> rain = PersonalityInjectionService.personaEnvironmentHints(persona, rainy);
        assertTrue(rain.stream().anyMatch(h -> h.contains("liked the rain")), "喜雨+雨 → 提示: " + rain);

        // Restless on a clear daytime.
        List<String> active = PersonalityInjectionService.personaEnvironmentHints(List.of("闲不住"),
                ctx("autumn", "晴", "day", 18.0));
        assertTrue(active.stream().anyMatch(h -> h.contains("go out and move about")), "好动+晴昼 → 提示: " + active);

        // No hit yields nothing.
        assertTrue(PersonalityInjectionService.personaEnvironmentHints(List.of("稳重"), winter).isEmpty(), "无命中空");
        assertTrue(PersonalityInjectionService.personaEnvironmentHints(null, winter).isEmpty(), "无词条空");
        assertTrue(PersonalityInjectionService.personaEnvironmentHints(persona, null).isEmpty(), "无环境空");
    }

    /**
     * The terms derived from the physiological baseline, whose O6 G1a authority is actor_state.physio_json in the state
     * module rather than the persona: night owl, sensitive to cold and sensitive to heat are derived from the effective
     * coefficients and then take part in the same six-category keyword table.
     */
    @Test
    void personaEnvironmentHints_physioTagsFromStateModule() {
        // The effective coefficients mark the character as a night owl and clearly sensitive to cold, with coldSens 1.3
        // meaning a cold tolerance of at most 3 out of 10, and not sensitive to heat.
        PhysioProfile p = PhysioProfile.fromCoefJson(
                "{\"chronotype\":\"night_owl\",\"coldSens\":1.3,\"heatSens\":0.8}");
        List<String> tags = PersonalityInjectionService.physioEnvTags(p);
        assertTrue(tags.contains("夜猫子"), "night_owl → 夜猫子词条: " + tags);
        assertTrue(tags.contains("怕冷"), "coldSens 1.3 → 怕冷词条: " + tags);
        assertFalse(tags.contains("怕热"), "heatSens 0.8 不产生怕热词条: " + tags);

        // The default coefficients, intermediate and 1.0 and 1.0, produce no terms at all.
        assertTrue(PersonalityInjectionService.physioEnvTags(PhysioProfile.defaults()).isEmpty(), "默认系数无词条");
        assertTrue(PersonalityInjectionService.physioEnvTags(null).isEmpty(), "无系数无词条");

        // End to end: even with nothing written in the persona, the physiological terms alone produce the night owl hint
        // for the night.
        List<String> hints = PersonalityInjectionService.personaEnvironmentHints(
                List.of(), ctx("winter", "晴", "night", -3.0), tags);
        assertTrue(hints.stream().anyMatch(h -> h.contains("night owl")), "生理词条+夜 → 提示: " + hints);
        assertTrue(hints.stream().anyMatch(h -> h.contains("felt the cold")), "生理词条+低温 → 提示: " + hints);
    }

    @Test
    void environmentConstraints_extremeWeights() {
        EnvironmentThresholds p = new EnvironmentThresholds(5, 22, 30, -15);
        // A blizzard or heavy rain with a felt temperature at most 5 lowers the weight of going out.
        List<String> storm = PersonalityInjectionService.environmentConstraints(
                ctx("winter", "小雪", "day", 3.0), null, p);
        assertTrue(storm.stream().anyMatch(h -> h.contains("weather is foul")), "暴雪出行降权: " + storm);
        // Late at night at 23 o'clock with energy 20 below 30 produces a tendency to go home.
        EnvironmentContextVO nightCtx = ctx("spring", "阴", "night", 8.0);
        nightCtx.setHourOfDay(23);
        List<String> night = PersonalityInjectionService.environmentConstraints(nightCtx, 20, p);
        assertTrue(night.stream().anyMatch(h -> h.contains("head home")), "深夜+疲劳回家倾向: " + night);
        // Late at night with enough energy triggers no fatigue constraint.
        List<String> nightOk = PersonalityInjectionService.environmentConstraints(nightCtx, 60, p);
        assertTrue(nightOk.stream().noneMatch(h -> h.contains("head home")), "有精神不强制回家: " + nightOk);
        // An extreme felt temperature of -16, at or below -15, lowers the weight of staying outdoors.
        List<String> cold = PersonalityInjectionService.environmentConstraints(
                ctx("winter", "晴", "day", -16.0), 80, p);
        assertTrue(cold.stream().anyMatch(h -> h.contains("cold is biting")), "极寒户外降权: " + cold);
        // Without an extreme the result is empty.
        assertTrue(PersonalityInjectionService.environmentConstraints(
                ctx("spring", "晴", "day", 18.0), 80, p).isEmpty(), "常态无极值约束");
        assertTrue(PersonalityInjectionService.environmentConstraints(null, 80, p).isEmpty(), "无环境空");
    }

    @Test
    void buildPersonalitySegment_includesEnvironmentSegments() {
        // Injects the environment service and the configuration, with the six-category mapping adding sensitive to cold
        // from the physical weakness and the winter night driving the environmental preference section.
        // G1a: the keyword matching reads the main-table entity actor_profile.persona_json instead of a character card row,
        // and the fixture uses the v2 path dims.appearance.constitution_weaknesses, because the flat v1 key
        // personality.traits is always empty under a v2 persona, which would make the assertion meaningless.
        ActorCharacter ch = newChar(1L, "沈砚秋", "在祠堂核对账册", "祠堂");
        ch.setPersonaJson("{\"dims\":{\"appearance\":{\"constitution_weaknesses\":[\"怕冷\",\"畏寒\"]},"
                + "\"personality\":{\"traits_summary\":\"稳重隐忍\"},\"habits\":{\"quirks\":[]}}}");
        when(characterRepository.findById(1L)).thenReturn(Optional.of(ch));
        // the personality weighting terms now come from PersonaPort.textsOf following the v2 paths, so this class no
        // longer parses persona_json itself.
        when(personaService.textsOf(1L, "dims", "appearance", "constitution_weaknesses"))
                .thenReturn(List.of("怕冷", "畏寒"));

        com.holzyn.actor.shared.port.world.WorldPerceptionPort env =
                Mockito.mock(com.holzyn.actor.shared.port.world.WorldPerceptionPort.class);
        EnvironmentContextVO ctx = ctx("winter", "小雪", "night", -9.0);
        ctx.setSeasonName("冬");
        ctx.setPhaseName("夜晚");
        ctx.setDesc("冬日的夜晚，寒风呼啸，飘着雪");
        ctx.setWeather("小雪");
        ctx.setFeelsLikeC(-9.0);
        ctx.setSunset("17:30");
        when(env.environmentContext(anyLong(), any())).thenReturn(ctx);
        when(env.environmentInjectionEnabled()).thenReturn(true);
        when(env.environmentThresholds()).thenReturn(new EnvironmentThresholds(5, 22, 30, -15));
        when(env.environmentInjectionSegment(anyLong(), any(), org.mockito.ArgumentMatchers.anyInt())).thenReturn(
                "【Environment】冬日夜晚，飘着雪（体感 −9℃，日落 17:30）");
        Reflection.set(service, "worldPerceptionPort", env);

        String seg = service.buildPersonalitySegment(1L, "npc:1", 36000L, null);

        assertTrue(seg.contains("【Environment】"), "时间+环境段: " + seg);
        assertTrue(seg.contains("【Place preference】"), "性格加权段: " + seg);
        assertTrue(seg.contains("felt the cold"), "怕冷映射命中: " + seg);
        // The extreme constraint applies: light snow on a winter night with a felt temperature of -9, at most 5, produces
        // the bad weather section that lowers the weight of going out.
        assertTrue(seg.contains("【Env constraints】"), "雪天体感低 → 极值约束段: " + seg);
        assertTrue(seg.contains("weather is foul"), "暴雪出行降权文案: " + seg);
    }

    /** Builds the environment context, a static helper. */
    private static EnvironmentContextVO ctx(String season, String weather, String phase, Double feelsLike) {
        EnvironmentContextVO vo = new EnvironmentContextVO();
        vo.setSeason(season);
        vo.setWeather(weather);
        vo.setPhase(phase);
        vo.setFeelsLikeC(feelsLike);
        return vo;
    }

    /**
     * A location reference (loc:N) carries no character: the segment must be empty and the profile lookup must never
 * run, otherwise the null id is unboxed downstream and the whole immediate decision is dropped (run,
     * 443 losses in two game days).
     */
    @Test
    @DisplayName("位置形态引用（loc:N）没有角色档案：个性段返回空串且不查库")
    void locationRefSkipsProfileLookup() {
        Mockito.clearInvocations(characterRepository);
        String seg = service.buildPersonalitySegment(1L, "loc:7", 1000L, List.of());
        assertEquals("", seg, "位置引用不应产出个性段");
        Mockito.verify(characterRepository, Mockito.never()).findById(anyLong());
    }

    /** Counts occurrences, a test helper. */
    private static int countOccurrences(String text, String sub) {
        int count = 0;
        int idx = 0;
        while ((idx = text.indexOf(sub, idx)) >= 0) {
            count++;
            idx += sub.length();
        }
        return count;
    }

    /** Sets a private field through reflection, a same-package test helper consistent with RealTimeDecisionServiceTest. */
    private static final class Reflection {
        static void set(Object target, String field, Object value) {
            try {
                java.lang.reflect.Field f = target.getClass().getDeclaredField(field);
                f.setAccessible(true);
                f.set(target, value);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }
    }
}

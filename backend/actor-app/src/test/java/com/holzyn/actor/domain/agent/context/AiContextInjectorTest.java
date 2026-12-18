package com.holzyn.actor.domain.agent.context;

import com.holzyn.actor.domain.growth.persona.service.PersonaService;
import com.holzyn.actor.domain.memory.service.CoreMemoryService;
import com.holzyn.actor.domain.dialogue.entity.ActorConversation;
import com.holzyn.actor.domain.dialogue.entity.ActorConversationMember;
import com.holzyn.actor.domain.dialogue.entity.ActorMessage;
import com.holzyn.actor.domain.dialogue.repository.ActorConversationMemberRepository;
import com.holzyn.actor.domain.dialogue.repository.ActorConversationRepository;
import com.holzyn.actor.domain.dialogue.repository.ActorMessageRepository;
import com.holzyn.actor.domain.npc.profile.entity.ActorCharacter;
import com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository;
import com.holzyn.actor.domain.npc.relation.entity.ActorCharacterRelation;
import com.holzyn.actor.domain.npc.relation.repository.ActorCharacterRelationRepository;
import com.holzyn.actor.domain.npc.state.entity.ActorNpcState;
import com.holzyn.actor.domain.npc.state.service.NpcStateService;
import com.holzyn.actor.domain.world.entity.ActorWorldEntity;
import com.holzyn.actor.domain.world.entity.ActorWorldMacroEvent;
import com.holzyn.actor.shared.dto.world.WorldSettingView;
import com.holzyn.actor.domain.world.repository.ActorWorldEntityRepository;
import com.holzyn.actor.domain.world.repository.ActorWorldMacroEventRepository;
import com.holzyn.actor.shared.port.worldgen.WorldSeedPort;
import com.holzyn.actor.domain.world.service.WorldClockService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the unified AI context injector, in the same package domain/agent/context.
 *
 * It covers the assembly of the worldview brief (structured fields, free text fallback, budget truncation and an empty
 * string when there is no data), the assembly of the character core card (identity, persona slices, core memories, key
 * relationships and current state, with section-boundary budget assembly that omits a whole section and logs a WARN
 * when it does not fit), the combined injection of compose with both the worldview header and the identity and
 * situation header, enrichState (the injected section plus the original state), and section-by-section degradation
 * with zero blocking, where an unwired service, missing data or an exception simply skips that section and an
 * all-empty result is an empty string.
 *
 * Background: the unified context injection fix of after which every AI call from the character viewpoint,
 * whether dialogue, action, decision, memory or decision-model judgement, injects the worldview brief as a constant and
 * the character core card whenever a character is involved, ruling out the case of relationship changes with no
 * character identity and no worldview.
 */
class AiContextInjectorTest {

    private ActorCharacterRepository characterRepository;
    private WorldSeedPort worldSettingRepository;
    /** the persona read side goes through the P02 contract instead of the former PersonaService concrete class. */
    private com.holzyn.actor.shared.port.growth.PersonaPort personaService;
    private CoreMemoryService coreMemoryService;
    private ActorCharacterRelationRepository relationRepository;
    /** the state read side goes through the P03 contract instead of the former NpcStateService concrete class. */
    private com.holzyn.actor.shared.port.character.NpcStatePort npcStateService;
    /** The read-only world time contract; WorldClockService already implements this interface. */
    private com.holzyn.actor.shared.port.world.WorldClockReadPort worldClockService;
    private com.holzyn.actor.shared.port.dialogue.ConversationPort conversationPort;
    private ActorWorldEntityRepository worldEntityRepository;
    private ActorWorldMacroEventRepository macroEventRepository;
    private AiContextInjector injector;

    private static final String PERSONA_SHARDS = """
            我是沈砚秋（青禾村村长 · 沈氏宗族族长）。人格与价值观：稳重隐忍、面冷心热、思虑周全；
            言语风格：稳重内敛，慢条斯理；「村土平安，比什么都紧要。」""";

    @BeforeEach
    void setUp() {
        characterRepository = Mockito.mock(ActorCharacterRepository.class);
        worldSettingRepository = Mockito.mock(WorldSeedPort.class);
        personaService = Mockito.mock(com.holzyn.actor.shared.port.growth.PersonaPort.class);
        coreMemoryService = Mockito.mock(CoreMemoryService.class);
        relationRepository = Mockito.mock(ActorCharacterRelationRepository.class);
        npcStateService = Mockito.mock(com.holzyn.actor.shared.port.character.NpcStatePort.class);
        worldClockService = Mockito.mock(com.holzyn.actor.shared.port.world.WorldClockReadPort.class);
        conversationPort = Mockito.mock(com.holzyn.actor.shared.port.dialogue.ConversationPort.class);
        worldEntityRepository = Mockito.mock(ActorWorldEntityRepository.class);
        macroEventRepository = Mockito.mock(ActorWorldMacroEventRepository.class);
        injector = new AiContextInjector(400, 300, 3);
        // and field level: characters and relationships go through the P01 adapter, keeping the
        // findByProjectId and findById stubs, while persona, state and clock are stubbed directly at the interface with
        // the same method names as before the migration.
        com.holzyn.actor.shared.port.CharacterQueryPort queryPort =
                com.holzyn.actor.testsupport.ViewFixtures.queryPort(characterRepository, relationRepository);
        Reflection.set(injector, "characterQueryPort", queryPort);
        Reflection.set(injector, "relationQueryPortHolder", queryPort);
        Reflection.set(injector, "worldSeedPort", worldSettingRepository);
        // A @Value boolean defaults to false when the object is built by hand, which would send the world
        // content back into the volatile tail; the production default is on.
        Reflection.set(injector, "stablePrefixEnabled", true);
        Reflection.set(injector, "personaService", personaService);
        Reflection.set(injector, "coreMemoryService", coreMemoryPort());
        Reflection.set(injector, "npcStateService", npcStateService);
        Reflection.set(injector, "worldClockService", worldClockService);
        Reflection.set(injector, "conversationPort", conversationPort);
        Reflection.set(injector, "worldLocalityPort",
                new com.holzyn.actor.domain.world.service.WorldLocalityService(
                        worldEntityRepository, macroEventRepository));
        com.holzyn.actor.testsupport.PortStubs.fill(injector);
    }

    /**
 * the core memory field of the injector changed from CoreMemoryService to MemoryQueryPort, with a
     * transitional adapter wrapping the mock. The coreSegmentOf method of the adapter simply delegates to
     * renderCoreSegment, so the existing stubs still apply and the tests still cover production semantics.
     *
     * Returns the memory read port, wired only for the core memory section.
     */
    private com.holzyn.actor.shared.port.memory.MemoryQueryPort coreMemoryPort() {
        return new com.holzyn.actor.domain.memory.plugin.MemoryQueryPortAdapter(null, null, null, coreMemoryService);
    }

    private WorldSettingView world() {
        return world(null, null);
    }

    /** A worldview settings view with all 19 columns filled; the common sense text and the generation instant come from the case. */
    private WorldSettingView world(String commonKnowledge, java.time.LocalDateTime commonKnowledgeAt) {
        return new WorldSettingView(null, 1L, 1, "青禾村志", "乡土奇幻", null, "架空古代",
                "青禾村四面环山，村西有溪，村东为梯田。",
                "沈氏宗族掌村；巫祝神契世代守护。",
                "灵脉沉寂，神契尚存微弱感应。",
                "逢节气祭谷神；村老议事。",
                "三百年前避兵灾建村，靠山吃山。",
                "补充：村口老槐树下埋着百年前的契约碑。",
                commonKnowledge, commonKnowledgeAt, null, null, null, null);
    }

    private ActorCharacter character() {
        ActorCharacter ch = new ActorCharacter();
        ch.setProjectId(1L);
        ch.setName("沈砚秋");
        ch.setTitle("青禾村村长");
        ch.setGender("男");
        ch.setRace("人族");
        ch.setOccupation("村长");
        ch.setAffiliation("沈氏宗族");
        ch.setAge(42);
        ch.setCurrentActivity("在祠堂核对账册");
        return ch;
    }

    private void wireCharacter(long id) {
        when(characterRepository.findById(id)).thenReturn(Optional.of(character()));
        when(personaService.renderShardsForScene(id, "action_gen")).thenReturn(PERSONA_SHARDS);
        // Identity deduplication of renderCoreSegment carries the core memory header itself, matching the
        // real format, and characterCard no longer repeats it, so the header must appear exactly once.
        when(coreMemoryService.renderCoreSegment(eq(1L), anyString()))
                .thenReturn("【Core memory】我是青禾村村长，把村土平安看得比性命还重。");
        ActorCharacterRelation r = new ActorCharacterRelation();
        r.setProjectId(1L);
        r.setFromRef("npc:" + id);
        r.setFromName("沈砚秋");
        r.setToRef("npc:2");
        r.setToName("钱串子");
        r.setAffinity(65);
        r.setTrust(80);
        r.setRelationState("friend");
        when(relationRepository.findByProjectId(1L)).thenReturn(List.of(r));
        // the state read side is now the P03 projection, with fields matching the former ActorNpcState: mood,
        // hunger, thirst, energy and social.
        when(npcStateService.innerStateOf(1L, "npc:" + id)).thenReturn(
                new com.holzyn.actor.shared.dto.character.NpcInnerStateView(30, 85, 75, null, null, null,
                        "worried", null, null, null, null, null, null, null, null, 50));
    }

    // ==================== Worldview brief ====================

    @Test
    void worldBrief_assemblesStructuredFields() {
        when(worldSettingRepository.latestSetting(1L))
                .thenReturn(world());
        String brief = injector.worldBrief(1L);
        assertTrue(brief.contains("青禾村志"));
        assertTrue(brief.contains("乡土奇幻"));
        assertTrue(brief.contains("era: 架空古代"));
        assertTrue(brief.contains("【Geography】"));
        assertTrue(brief.contains("【Factions】"));
        assertTrue(brief.contains("【Rules】"));
        assertTrue(brief.contains("【Culture】"));
        assertTrue(brief.contains("【History】"));
        assertTrue(brief.contains("【Full world】"));
        assertTrue(brief.contains("村口老槐树下埋着百年前的契约碑。"));
        assertTrue(brief.length() <= 400);
    }

    @Test
    void worldBrief_emptyWhenNoSetting() {
        when(worldSettingRepository.latestSetting(1L))
                .thenReturn(null);
        assertEquals("", injector.worldBrief(1L));
    }

    @Test
    void worldBrief_emptyWhenRepoMissing() {
        Reflection.set(injector, "worldSeedPort", null);
        assertEquals("", injector.worldBrief(1L));
    }

    @Test
    void worldBrief_fallbackToFreeTextWhenStructuredEmpty() {
        WorldSettingView w = new WorldSettingView(null, 1L, 1, null, null, null, null, null, null,
                null, null, null, "只有自由文本的世界观设定。", null, null, null, null, null, null);
        when(worldSettingRepository.latestSetting(1L))
                .thenReturn(w);
        String brief = injector.worldBrief(1L);
        assertTrue(brief.contains("只有自由文本的世界观设定"));
    }

    // ==================== World common sense summary (V2.0 segment 1A, added by the external smoke run) ====================

    /** Long common sense text, beyond the 400-character budget, to prove it is returned in full without truncation. */
    private static final String COMMON_KNOWLEDGE_400PLUS =
            "青禾村位于青岳山东麓的灵水走廊上，是大雍朝治下的一座灵秀村落。村中灵脉由青岳主峰"
                    + "发源，沿山势向村脚递减，灵气滋养着梯田与河谷；守脉堂的守脉人世代以自身精血供养灵脉，"
                    + "维持全村风调雨顺。临溪镇是山脚平原与外界交通的枢纽，商队与散修在此往来。凡人与"
                    + "灵植亲和的灵修者共处，低阶散修与宗门隐修并存：竹林隐修会守着幽竹秘境的古法聚灵阵，"
                    + "临溪镇商会垄断着灵石与凡俗物资的交换。村中按灵农历行事，月相影响灵力潮汐，逢节气"
                    + "祭谷神、朔望日铁匠不开炉。青禾村史由长老议事与茶摊闲谈口耳相传，巫祝神契世代守护着"
                    + "这份与灵脉共生的秩序。山外的人若要进村，须经灵溪渡口的船夫引路；村中每逢集日，"
                    + "梯田上的农人、铁匠铺的学徒与茶摊的常客都会聚到村口，交换收成与消息，日子就这样"
                    + "顺着灵脉的呼吸一天天过去。这份秩序维系着青禾村百年的安宁，也让外来的商旅愿意"
                    + "在此歇脚、互通有无；而守脉堂与隐修会的默契，让凡人与灵修者得以在同一片屋檐下"
                    + "安生度日，彼此敬畏着灵脉赐予的一切。";

    @Test
    void worldBrief_prefersCommonKnowledge_completeNoTruncation() {
        WorldSettingView w = world(COMMON_KNOWLEDGE_400PLUS, java.time.LocalDateTime.now());
        when(worldSettingRepository.latestSetting(1L))
                .thenReturn(w);
        String brief = injector.worldBrief(1L);
        // The common sense text is returned in full, not truncated by the 400-character budget, and the
        // declarative head (identity plus era) still precedes it so the distilled paragraph cannot lose the
        // world's age.
        assertTrue(brief.endsWith(COMMON_KNOWLEDGE_400PLUS.trim()), "常识正文必须完整保留");
        assertTrue(brief.startsWith("name: 青禾村志"), "身份行必须随常识简报送达");
        assertTrue(brief.contains("era: 架空古代"), "时代必须随常识简报送达");
        assertTrue(brief.length() > 400);
        assertFalse(brief.contains("【地理】"));
        assertFalse(brief.contains("【势力】"));
        assertTrue(brief.contains("守脉堂"));
        assertTrue(brief.contains("灵农历"));
    }

    @Test
    void worldBrief_fallsBackToStructuredWhenCommonKnowledgeBlank() {
        WorldSettingView w = world("   ", null);
        when(worldSettingRepository.latestSetting(1L))
                .thenReturn(w);
        String brief = injector.worldBrief(1L);
        // Blank common sense falls back to assembling the structured fields, leaving the old path unchanged.
        assertTrue(brief.contains("青禾村志"));
        assertTrue(brief.contains("【Geography】"));
    }

    // ==================== Character core card ====================

    @Test
    void characterCard_assemblesAllSegments() {
        wireCharacter(1L);
        String card = injector.characterCard(1L, "npc:1");
        assertTrue(card.contains("沈砚秋"));
        assertTrue(card.contains("青禾村村长"));
        assertTrue(card.contains("人族"));
        assertTrue(card.contains("村长"));
        assertTrue(card.contains("沈氏宗族"));
        assertTrue(card.contains("42 years old"));
        assertTrue(card.contains("right now you are: 在祠堂核对账册"));
        // D32 guard: an action summary must state whose action it is right there, otherwise the model reads it back as
        // something the other party said.
        assertTrue(card.contains("your own action, not something the other party said"), "行动行必须带归属说明：" + card);
        assertTrue(card.contains("沈砚秋")); // Persona slices.
        assertTrue(card.contains("【Core memory】"));
        assertTrue(card.contains("【Key relations】"));
        assertTrue(card.contains("钱串子"));
        assertTrue(card.contains("affinity 65"));
        assertTrue(card.contains("【Current state】"));
        assertTrue(card.contains("worried"));
        assertTrue(card.contains("hungry"));
        // The card is a size guard, not an exact contract: English labels and the D32 ownership clause run
        // longer than their Chinese counterparts at the same information density, so the ceiling moved from
        // 300 to 360 characters (still the same order of magnitude, and cheaper in tokens than 300 CJK chars).
        assertTrue(card.length() <= 360, "核心卡超出预算：" + card.length());
    }

    @Test
    void characterCard_emptyWhenCharacterMissing() {
        when(characterRepository.findById(1L)).thenReturn(Optional.empty());
        assertEquals("", injector.characterCard(1L, "npc:1"));
    }

    @Test
    void characterCard_emptyWhenRefBlank() {
        assertEquals("", injector.characterCard(1L, "  "));
        assertEquals("", injector.characterCard(1L, null));
    }

    @Test
    void characterCard_injectsAllSegmentsWithoutBudget() {
        // Decision of there is no hard character budget boundary, so even with a tiny configured budget
        // every section is assembled in full and no section is omitted.
        injector = new AiContextInjector(400, 60, 3);
        com.holzyn.actor.shared.port.CharacterQueryPort queryPort =
                com.holzyn.actor.testsupport.ViewFixtures.queryPort(characterRepository, relationRepository);
        Reflection.set(injector, "characterQueryPort", queryPort);
        Reflection.set(injector, "relationQueryPortHolder", queryPort);
        Reflection.set(injector, "personaService", personaService);
        Reflection.set(injector, "coreMemoryService", coreMemoryPort());
        Reflection.set(injector, "npcStateService", npcStateService);
        wireCharacter(1L);
        String card = injector.characterCard(1L, "npc:1");
        assertTrue(card.contains("沈砚秋"));
        assertTrue(card.contains("【Core memory】"));
        // No budget: the key relationships section is no longer omitted.
        assertTrue(card.contains("【Key relations】"));
        assertTrue(card.contains("钱串子"));
    }

    /** Identity deduplication of renderCoreSegment carries the core memory header itself, and characterCard must not repeat it, which removes the double header for good. */
    @Test
    void characterCard_coreSegmentHeaderNotDoubled() {
        wireCharacter(1L);
        String card = injector.characterCard(1L, "npc:1");
        // The core header appears exactly once, because renderCoreSegment supplies it, and the doubled core memory
        // header must not occur.
        assertEquals(1, countOccurrences(card, "【Core memory】"),
                "【Core memory】段头不得重复（原「【核心记忆】」+ core 双头已根治）: " + card);
        assertFalse(card.contains("【Core memory】【Core memory】"), "不得出现双段头: " + card);
    }

    /**
     * Every collaborator answers with its neutral value: no persona shards, no core memory, no relations and no state
     * row. The identity section is then the only one left, because it comes from the character query port alone.
     */
    @Test
    void characterCard_keepsIdentityWhenOtherSegmentsAreEmpty() {
        wireCharacter(1L);
        when(relationRepository.findByProjectId(1L)).thenReturn(List.of());
        Reflection.set(injector, "personaService",
                com.holzyn.actor.testsupport.PortStubs.stub(com.holzyn.actor.shared.port.growth.PersonaPort.class));
        Reflection.set(injector, "coreMemoryService",
                com.holzyn.actor.testsupport.PortStubs.stub(com.holzyn.actor.shared.port.memory.MemoryQueryPort.class));
        Reflection.set(injector, "npcStateService",
                com.holzyn.actor.testsupport.PortStubs.stub(com.holzyn.actor.shared.port.character.NpcStatePort.class));
        String card = injector.characterCard(1L, "npc:1");
        // The identity section is still present, since it only depends on the character query port.
        assertTrue(card.contains("沈砚秋"));
        assertFalse(card.contains("【Key relations】"));
        assertFalse(card.contains("【Current state】"));
    }

    // ==================== Combined injection through compose ====================

    @Test
    void compose_combinesCardWithoutRepeatingTheWorld() {
        when(worldSettingRepository.latestSetting(1L))
                .thenReturn(world());
        wireCharacter(1L);
        String composed = injector.compose(1L, "npc:1");
        // The world setting is delivered once, by the stable prefix; composing it here as well
        // would pay for the same text twice in every request.
        assertFalse(composed.contains("【World setting】"));
        assertTrue(composed.contains("【Who you are】"));
        assertTrue(composed.contains("沈砚秋"));
    }

    @Test
    void compose_isEmptyWithoutCharacterWhenWorldIsInThePrefix() {
        when(worldSettingRepository.latestSetting(1L))
                .thenReturn(world());
        assertEquals("", injector.compose(1L, null));
    }

    @Test
    void compose_keepsWorldInlineWhenThePrefixHasNothing() {
        when(worldSettingRepository.latestSetting(1L))
                .thenReturn(null);
        assertEquals("", injector.compose(1L, null));
    }

    @Test
    void compose_emptyWhenBothEmpty() {
        when(worldSettingRepository.latestSetting(1L))
                .thenReturn(null);
        when(characterRepository.findById(1L)).thenReturn(Optional.empty());
        assertEquals("", injector.compose(1L, "npc:1"));
    }

    // ==================== enrichState (used by the decision model judgement) ====================

    @Test
    void enrichState_prependsContextToState() {
        when(worldSettingRepository.latestSetting(1L))
                .thenReturn(world());
        wireCharacter(1L);
        String enriched = injector.enrichState(1L, "npc:1", "npc:1 与 npc:2 的关系从「stranger」变为「acquaintance」");
        assertTrue(enriched.startsWith("【Who you are】"));
        assertTrue(enriched.contains("沈砚秋"));
        assertTrue(enriched.contains("关系从「stranger」变为「acquaintance」"));
        assertTrue(enriched.indexOf("【Who you are】") < enriched.indexOf("关系从"));
    }

    @Test
    void enrichState_returnsOriginalWhenNoContext() {
        when(worldSettingRepository.latestSetting(1L))
                .thenReturn(null);
        when(characterRepository.findById(1L)).thenReturn(Optional.empty());
        String state = "原判定文本";
        assertEquals(state, injector.enrichState(1L, "npc:1", state));
    }

    @Test
    void enrichState_handlesBlankState() {
        when(worldSettingRepository.latestSetting(1L))
                .thenReturn(world());
        // No character ref and no inline world: the world lives in the stable prefix, so there is
        // nothing left to prepend here.
        String enriched = injector.enrichState(1L, null, "");
        assertEquals("", enriched);
    }

    // ==================== V2.0 judgement input assembly through decisionInput (normalisation batch 1) ====================

    @Test
    void decisionInput_assemblesSegments123() {
        when(worldSettingRepository.latestSetting(1L))
                .thenReturn(world());
        wireCharacter(1L);
        when(worldClockService.currentEngineGameSecond(1L)).thenReturn(0L);
        when(worldClockService.gameTimeTextOf(1L, 0L)).thenReturn("世界历 0001年01月01日 00时00分");
        String input = injector.decisionInput(1L, "npc:1", "npc:1 与 npc:2 的关系从「stranger」变为「acquaintance」");
        // Segment 1 prefix: worldview, system instructions and character identity.
        assertTrue(input.contains("【World setting】"));
        assertTrue(input.contains("【Instructions】"));
        assertTrue(input.contains(AiContextInjector.SEG_1B_DECISION_INSTRUCTION));
        assertTrue(input.contains("【Character card】"));
        assertTrue(input.contains("沈砚秋"));
        // Segment 2 dynamic slice: world dynamics plus this round's input.
        assertTrue(input.contains("【World now】"));
        assertTrue(input.contains("【This situation】"));
        assertTrue(input.contains("关系从「stranger」变为「acquaintance」"));
        // Segment 3 post-history: the guardrails and the output contract come after the history.
        assertTrue(input.contains("【Guardrails】"));
        assertTrue(input.contains("【Output contract】"));
        assertTrue(input.indexOf("【Guardrails】") > input.indexOf("关系从"));
        assertTrue(input.indexOf("【Output contract】") > input.indexOf("【Guardrails】"));
    }

    @Test
    void decisionInput_omitsWorldAndCardWhenMissing_keepsDisciplineSegments() {
        when(worldSettingRepository.latestSetting(1L))
                .thenReturn(null);
        when(characterRepository.findById(1L)).thenReturn(Optional.empty());
        String input = injector.decisionInput(1L, "npc:1", "原判定文本");
        // Missing data omits the worldview and character identity sections, but the system instructions, behaviour
        // guardrails and output contract discipline sections remain.
        assertFalse(input.contains("【World setting】"));
        assertFalse(input.contains("【Character card】"));
        assertTrue(input.contains("【Instructions】"));
        assertTrue(input.contains("【This situation】"));
        assertTrue(input.contains("原判定文本"));
        assertTrue(input.contains("【Guardrails】"));
        assertTrue(input.contains("【Output contract】"));
    }

    @Test
    void decisionInput_handlesBlankStateAndRef() {
        when(worldSettingRepository.latestSetting(1L))
                .thenReturn(world());
        // An empty characterRef leaves only the worldview and the discipline sections, with no character identity.
        String input = injector.decisionInput(1L, null, "情境");
        assertTrue(input.contains("【World setting】"));
        assertFalse(input.contains("【Character card】"));
        assertTrue(input.contains("情境"));
    }

    // ==================== V2.0 segment 2D, current world dynamics through worldDynamicsLine ====================

    @Test
    void worldDynamicsLine_assemblesTimeSeasonWeather() {
        when(worldClockService.currentEngineGameSecond(1L)).thenReturn(0L);
        when(worldClockService.gameTimeTextOf(1L, 0L)).thenReturn("世界历 0001年01月01日 00时00分");
        com.holzyn.actor.shared.port.world.WorldPerceptionPort env =
                Mockito.mock(com.holzyn.actor.shared.port.world.WorldPerceptionPort.class);
        when(env.weatherOf(eq(1L), any())).thenReturn("晴");
        Reflection.set(injector, "worldPerceptionPort", env);
        String line = injector.worldDynamicsLine(1L);
        assertTrue(line.contains("世界历 0001年01月01日"));
        assertTrue(line.contains("季"));
        assertTrue(line.contains("晴"));
        assertTrue(line.length() <= 80);
    }

    @Test
    void worldDynamicsLine_emptyWhenNoClock() {
        Reflection.set(injector, "worldClockService", null);
        assertEquals("", injector.worldDynamicsLine(1L));
    }

    @Test
    void worldDynamicsLine_emptyWhenClockReturnsNull() {
        when(worldClockService.currentEngineGameSecond(1L)).thenReturn(null);
        assertEquals("", injector.worldDynamicsLine(1L));
    }

    @Test
    void worldDynamicsLine_degradesWeatherWhenEnvMissing() {
        when(worldClockService.currentEngineGameSecond(1L)).thenReturn(0L);
        when(worldClockService.gameTimeTextOf(1L, 0L)).thenReturn("世界历 0001年01月01日 00时00分");
        String line = injector.worldDynamicsLine(1L);
        assertTrue(line.contains("世界历 0001年01月01日"));
        assertFalse(line.contains("天气"));
    }

    // ==================== V2.0 world viewpoint prefix through worldDynamicsPrefix (wrapped up in batch 6) ====================

    @Test
    void worldDynamicsPrefix_labelsSegment2D() {
        when(worldClockService.currentEngineGameSecond(1L)).thenReturn(0L);
        when(worldClockService.gameTimeTextOf(1L, 0L)).thenReturn("世界历 0001年01月01日 00时00分");
        String prefix = injector.worldDynamicsPrefix(1L);
        assertTrue(prefix.startsWith("【World now】"));
        assertTrue(prefix.contains("世界历 0001年01月01日"));
    }

    @Test
    void worldDynamicsPrefix_emptyWhenNoDynamics() {
        Reflection.set(injector, "worldClockService", null);
        assertEquals("", injector.worldDynamicsPrefix(1L));
    }

    // ==================== V2.0 world viewpoint prefix through worldContextPrefix (wrapped up in batch 6) ====================
    // Per the user instruction, a world-viewpoint prompt injects at least the worldview and, when there is an actor, the
    // character identity: worldContextPrefix is segment 1A worldview plus segment 1C identity and situation when a
    // reference exists plus segment 2D current world dynamics.

    @Test
    void worldContextPrefix_assemblesWorldCardAndDynamics() {
        Reflection.set(injector, "stablePrefixEnabled", false);
        when(worldSettingRepository.latestSetting(1L))
                .thenReturn(world());
        wireCharacter(1L);
        when(worldClockService.currentEngineGameSecond(1L)).thenReturn(0L);
        when(worldClockService.gameTimeTextOf(1L, 0L)).thenReturn("世界历 0001年01月01日 00时00分");
        String prefix = injector.worldContextPrefix(1L, "npc:1");
        assertTrue(prefix.startsWith("【World setting】"), "应前置段1A 世界观: " + prefix);
        assertTrue(prefix.contains("【Who you are】"), "应含段1C 角色身份: " + prefix);
        assertTrue(prefix.contains("沈砚秋"), "应含角色名: " + prefix);
        assertTrue(prefix.contains("【World now】"), "应含段2D: " + prefix);
        assertTrue(prefix.indexOf("【World setting】") < prefix.indexOf("【Who you are】")
                && prefix.indexOf("【Who you are】") < prefix.indexOf("【World now】"),
                "段序应为 1A → 1C → 2D: " + prefix);
    }

    @Test
    void worldContextPrefix_worldAndDynamicsOnlyWhenRefBlank() {
        Reflection.set(injector, "stablePrefixEnabled", false);
        when(worldSettingRepository.latestSetting(1L))
                .thenReturn(world());
        when(worldClockService.currentEngineGameSecond(1L)).thenReturn(0L);
        when(worldClockService.gameTimeTextOf(1L, 0L)).thenReturn("世界历 0001年01月01日 00时00分");
        String prefix = injector.worldContextPrefix(1L, null);
        assertTrue(prefix.startsWith("【World setting】"), "应前置段1A 世界观: " + prefix);
        assertFalse(prefix.contains("【Who you are】"), "无角色引用 → 不注入段1C: " + prefix);
        assertTrue(prefix.contains("【World now】"), "应含段2D: " + prefix);
    }

    @Test
    void worldContextPrefix_emptyWhenNoWorldAndNoDynamics() {
        when(worldSettingRepository.latestSetting(1L))
                .thenReturn(null);
        when(characterRepository.findById(1L)).thenReturn(Optional.empty());
        Reflection.set(injector, "worldClockService", null);
        assertEquals("", injector.worldContextPrefix(1L, "npc:1"));
    }

    // ==================== V2.0 decision and perception: segment 2E currentStateSegment and the 2D plus 2E decisionStatePrefix (batch 3) ====================

    @Test
    void currentStateSegment_delegatesStateService() {
        when(npcStateService.stateSegment(1L, "npc:1", 123L))
                .thenReturn("【Current state】\n- 需求：饥饿 68/100（略饿）");
        String seg = injector.currentStateSegment(1L, "npc:1", 123L);
        assertTrue(seg.contains("【Current state】"));
        assertTrue(seg.contains("饥饿 68/100"));
    }

    @Test
    void currentStateSegment_emptyWhenServiceMissing() {
        Reflection.set(injector, "npcStateService", null);
        assertEquals("", injector.currentStateSegment(1L, "npc:1", 0L));
    }

    @Test
    void currentStateSegment_emptyOnInvalidRef() {
        assertEquals("", injector.currentStateSegment(1L, null, 0L));
        assertEquals("", injector.currentStateSegment(1L, "  ", 0L));
    }

    @Test
    void decisionStatePrefix_assemblesSegment2DAnd2E() {
        when(worldClockService.currentEngineGameSecond(1L)).thenReturn(0L);
        when(worldClockService.gameTimeTextOf(1L, 0L)).thenReturn("世界历 0001年01月01日 00时00分");
        when(npcStateService.stateSegment(1L, "npc:1", 0L))
                .thenReturn("【Current state】\n- 需求：饥饿 68/100（略饿）\n- 情绪：担忧（强度 42）");
        String prefix = injector.decisionStatePrefix(1L, "npc:1", 0L);
        // Segment 2D current world dynamics, including its header.
        assertTrue(prefix.contains("【World now】"), "应含段2D段头: " + prefix);
        assertTrue(prefix.contains("世界历 0001年01月01日"));
        // Segment 2E current state; stateSegment supplies its own header.
        assertTrue(prefix.contains("【Current state】"), "应含段2E段头: " + prefix);
        assertTrue(prefix.contains("饥饿 68/100"));
        // Order: segment 2D first and segment 2E after it.
        assertTrue(prefix.indexOf("【World now】") < prefix.indexOf("【Current state】"),
                "段2D 应在段2E 前");
    }

    @Test
    void decisionStatePrefix_emptyWhenAllMissing() {
        Reflection.set(injector, "worldClockService", null);
        Reflection.set(injector, "npcStateService", null);
        assertEquals("", injector.decisionStatePrefix(1L, "npc:1", 0L));
    }

    @Test
    void decisionStatePrefix_degradesStateWhenStateServiceEmpty() {
        when(worldClockService.currentEngineGameSecond(1L)).thenReturn(0L);
        when(worldClockService.gameTimeTextOf(1L, 0L)).thenReturn("世界历 0001年01月01日 00时00分");
        when(npcStateService.stateSegment(1L, "npc:1", 0L)).thenReturn("");
        String prefix = injector.decisionStatePrefix(1L, "npc:1", 0L);
        assertTrue(prefix.contains("【World now】"), "状态空 → 仅保留段2D");
        assertFalse(prefix.contains("【Current state】"));
    }

    // ==================== P0-1 segment 2F, the place the character is in, bringing world state into action decisions ====================

    /** Segment 2F assembly in four lines: the current state of the place, its recent change, recent changes of other entities excluding the character itself, and macro-scale disturbances. */
    @Test
    void localitySegment_assemblesLocationChangesAndMacroEvent() {
        long gs = 10L * 86400L; // Game day 10.
        ActorCharacter self = new ActorCharacter();
        self.setId(3L);
        self.setName("老吴");
        self.setLocation("河埠头");
        when(characterRepository.findById(3L)).thenReturn(Optional.of(self));

        ActorWorldEntity here = entity("location:河埠头", "location", "河埠头",
                "石阶比往年早半个月露出水线", "有人把一只竹篮落在碾盘边，一直没人来取");
        when(worldEntityRepository.findTopByProjectIdAndEntityKeyAndValidToGameDayIsNullOrderByIdDesc(
                1L, "location:河埠头")).thenReturn(Optional.of(here));

        ActorWorldEntity selfRow = entity("person:npc:3", "person", "老吴", "在铺子里", "炉子凉了三天");
        ActorWorldEntity other = entity("person:阿福", "person", "阿福", "在渡口", "船队又没到，铁料还没影");
        when(worldEntityRepository
                .findTop20ByProjectIdAndValidToGameDayIsNullAndRecentChangeIsNotNullOrderByUpdatedAtDescIdDesc(1L))
                .thenReturn(List.of(here, selfRow, other));

        ActorWorldMacroEvent drought = new ActorWorldMacroEvent();
        drought.setTitle("连月无雨田土裂");
        drought.setNarrative("河埠头的石阶比往年早半个月露出水线，淘米的人要往下多走两级。");
        drought.setSeverity(4);
        when(macroEventRepository
                .findByProjectIdAndGameDayBetweenAndSeverityGreaterThanEqualOrderByGameDayAsc(1L, 9L, 10L, 3))
                .thenReturn(List.of(drought));

        String seg = injector.localitySegment(1L, "npc:3", gs);

        assertTrue(seg.startsWith("【Where you are】河埠头"), "段头应带地点名: " + seg);
        assertTrue(seg.contains("这里眼下"), "应含地点现状: " + seg);
        assertTrue(seg.contains("石阶比往年早半个月露出水线"));
        assertTrue(seg.contains("刚刚的变化"), "应含地点近期变化: " + seg);
        assertTrue(seg.contains("竹篮"));
        assertTrue(seg.contains("四下里的动静"), "应含其它实体近变: " + seg);
        assertTrue(seg.contains("阿福"), "旁证应带实体名: " + seg);
        assertFalse(seg.contains("老吴："), "不应把角色自己当旁证: " + seg);
        assertTrue(seg.contains("镇上的大动静"), "应含宏观事件行: " + seg);
        assertTrue(seg.contains("连月无雨田土裂"), "宏观事件标题应进决策: " + seg);
        assertTrue(seg.contains("你自己掂量"), "有当场的动静时应给行动提示: " + seg);
    }

    /** Without the entity repository wired up the result is empty; this unit test constructs the service directly and nothing is blocked. */
    @Test
    void localitySegment_emptyWhenRepositoryMissing() {
        assertEquals("", injector.localitySegment(1L, "npc:3", 0L));
    }

    /**
     * P0 re-verification defect, new-1: one event refreshed both the location and the character, so the surrounding
     * noise line must not repeat the recent change; provenance and provenanceRef decide whether the source is the same.
     */
    @Test
    void localitySegment_dedupesSideChangeFromSameEventSource() {
        long gs = 10L * 86400L;
        ActorCharacter self = new ActorCharacter();
        self.setId(3L);
        self.setName("老吴");
        self.setLocation("河神庙");
        when(characterRepository.findById(3L)).thenReturn(Optional.of(self));

        ActorWorldEntity here = entity("location:河神庙", "location", "河神庙",
                "庙前老樟树下成了镇上人情纽带", "河神庙夜聚，众人信任加深");
        here.setProvenance("event");
        here.setProvenanceRef(88L);
        when(worldEntityRepository.findTopByProjectIdAndEntityKeyAndValidToGameDayIsNullOrderByIdDesc(
                1L, "location:河神庙")).thenReturn(Optional.of(here));

        ActorWorldEntity sameEventPerson = entity("person:阿珍", "person", "阿珍",
                "在庙前", "河神庙夜聚，众人信任加深");
        sameEventPerson.setProvenance("event");
        sameEventPerson.setProvenanceRef(88L);
        when(worldEntityRepository
                .findTop20ByProjectIdAndValidToGameDayIsNullAndRecentChangeIsNotNullOrderByUpdatedAtDescIdDesc(1L))
                .thenReturn(List.of(here, sameEventPerson));

        String seg = injector.localitySegment(1L, "npc:3", gs);

        assertTrue(seg.contains("刚刚的变化"), "地点行保留: " + seg);
        assertFalse(seg.contains("四下里的动静"), "同源事件不应再进旁证: " + seg);
        assertEquals(1, countOccurrences(seg, "河神庙夜聚，众人信任加深"), "同一件事只说一遍: " + seg);
    }

    /**
     * P0 re-verification defect, the new-1 fallback: the sources differ but the change text is the same sentence,
     * because different entities were refreshed by one description, and it must still be said only once.
     */
    @Test
    void localitySegment_dedupesSideChangeWithSameText() {
        long gs = 10L * 86400L;
        ActorCharacter self = new ActorCharacter();
        self.setId(3L);
        self.setName("老吴");
        self.setLocation("河神庙");
        when(characterRepository.findById(3L)).thenReturn(Optional.of(self));

        ActorWorldEntity here = entity("location:河神庙", "location", "河神庙",
                "庙前有人夜谈", "河神庙夜聚，众人信任加深");
        when(worldEntityRepository.findTopByProjectIdAndEntityKeyAndValidToGameDayIsNullOrderByIdDesc(
                1L, "location:河神庙")).thenReturn(Optional.of(here));

        ActorWorldEntity other = entity("person:周桂芬", "person", "周桂芬",
                "在庙前", "河神庙夜聚，众人信任加深。");
        when(worldEntityRepository
                .findTop20ByProjectIdAndValidToGameDayIsNullAndRecentChangeIsNotNullOrderByUpdatedAtDescIdDesc(1L))
                .thenReturn(List.of(here, other));

        String seg = injector.localitySegment(1L, "npc:3", gs);

        assertEquals(1, countOccurrences(seg, "河神庙夜聚"), "标点差异也应按同一句处理: " + seg);
    }

    /**
     * Counting helper used to assert that one thing is said only once.
     */
    /** With no location, no entity and no macro event the result is empty, so no hollow section with only a header is produced. */
    @Test
    void localitySegment_emptyWhenNoData() {
        when(characterRepository.findById(3L)).thenReturn(Optional.of(new ActorCharacter()));
        when(worldEntityRepository
                .findTop20ByProjectIdAndValidToGameDayIsNullAndRecentChangeIsNotNullOrderByUpdatedAtDescIdDesc(1L))
                .thenReturn(List.of());
        when(macroEventRepository
                .findByProjectIdAndGameDayBetweenAndSeverityGreaterThanEqualOrderByGameDayAsc(1L, 9L, 10L, 3))
                .thenReturn(List.of());
        assertEquals("", injector.localitySegment(1L, "npc:3", 10L * 86400L));
    }

    /** When the exact key misses, the location domain falls back to matching by display name, so inconsistent key naming does not lose the whole section. */
    @Test
    void localitySegment_fallsBackToNameMatchWhenKeyMisses() {
        ActorCharacter self = new ActorCharacter();
        self.setId(3L);
        self.setLocation("蚕桑地");
        when(characterRepository.findById(3L)).thenReturn(Optional.of(self));
        when(worldEntityRepository.findTopByProjectIdAndEntityKeyAndValidToGameDayIsNullOrderByIdDesc(
                1L, "location:蚕桑地")).thenReturn(Optional.empty());
        ActorWorldEntity byName = entity("loc:蚕桑地", "location", "蚕桑地", "桑叶打卷发黄", null);
        when(worldEntityRepository.findByProjectIdAndEntityTypeAndValidToGameDayIsNullOrderByIdDesc(1L, "location"))
                .thenReturn(List.of(byName));

        String seg = injector.localitySegment(1L, "npc:3", 10L * 86400L);

        assertTrue(seg.startsWith("【Where you are】蚕桑地"), "兜底匹配应带上地点名: " + seg);
        assertTrue(seg.contains("桑叶打卷发黄"), "兜底匹配应带出地点现状: " + seg);
        // With background only and no on-the-spot commotion, no action hint is added, which avoids nudging the
        // character to find something to do every round.
        assertFalse(seg.contains("你自己掂量"), "纯背景不应加行动提示: " + seg);
    }

    /** The single-line quick form: when the location changed recently only this line is given, at most 80 characters and without a section header. */
    @Test
    void localityHint_prefersLocationRecentChange() {
        ActorCharacter self = new ActorCharacter();
        self.setId(3L);
        self.setLocation("晒谷场");
        when(characterRepository.findById(3L)).thenReturn(Optional.of(self));
        when(worldEntityRepository.findTopByProjectIdAndEntityKeyAndValidToGameDayIsNullOrderByIdDesc(
                1L, "location:晒谷场"))
                .thenReturn(Optional.of(entity("location:晒谷场", "location", "晒谷场",
                        "谷堆用席子盖着", "老支书把竹篮落在碾盘边")));

        String hint = injector.localityHint(1L, "npc:3", 10L * 86400L);

        assertTrue(hint.startsWith("此地刚有变化："), "单行版应有前缀: " + hint);
        assertTrue(hint.contains("竹篮"));
        assertFalse(hint.contains("【Where you are】"), "单行版不带段头: " + hint);
        assertTrue(hint.length() <= 80, "单行版须控制在 80 字内: " + hint.length());
    }

    /** decisionStatePrefix appends segment 2F last, in the order 2D then 2E then 2F. */
    @Test
    void decisionStatePrefix_appendsSegment2F() {
        when(worldClockService.currentEngineGameSecond(1L)).thenReturn(10L * 86400L);
        when(worldClockService.gameTimeTextOf(1L, 240L)).thenReturn("世界历 0001年01月10日 00时00分");
        when(npcStateService.stateSegment(1L, "npc:3", 10L * 86400L))
                .thenReturn("【Current state】\n- 需求：饥饿 68/100（略饿）");
        ActorCharacter self = new ActorCharacter();
        self.setId(3L);
        self.setLocation("米行");
        when(characterRepository.findById(3L)).thenReturn(Optional.of(self));
        when(worldEntityRepository.findTopByProjectIdAndEntityKeyAndValidToGameDayIsNullOrderByIdDesc(
                1L, "location:米行"))
                .thenReturn(Optional.of(entity("location:米行", "location", "米行", "门口有人问新米几时收", null)));

        String prefix = injector.decisionStatePrefix(1L, "npc:3", 10L * 86400L);

        assertTrue(prefix.contains("【Where you are】米行"), "应含段2F: " + prefix);
        assertTrue(prefix.indexOf("【Current state】") < prefix.indexOf("【Where you are】"), "段2F 应在段2E 之后");
    }

    private static ActorWorldEntity entity(String key, String type, String name, String state, String change) {
        ActorWorldEntity e = new ActorWorldEntity();
        e.setProjectId(1L);
        e.setEntityKey(key);
        e.setEntityType(type);
        e.setName(name);
        e.setCurrentState(state);
        e.setRecentChange(change);
        e.setValidFromGameDay(10L);
        return e;
    }

    // ==================== V2.0 memory and reflection chain: segments 1A, 1C, 2D and 2E through memoryChainContext (batch 4) ====================

    @Test
    void memoryChainContext_assemblesComposeAndStatePrefix() {
        Reflection.set(injector, "stablePrefixEnabled", false);
        // compose, that is segment 1A worldview plus segment 1C character card.
        when(worldSettingRepository.latestSetting(1L))
                .thenReturn(world());
        wireCharacter(1L);
        // decisionStatePrefix, that is segment 2D plus segment 2E.
        when(worldClockService.currentEngineGameSecond(1L)).thenReturn(0L);
        when(worldClockService.gameTimeTextOf(1L, 0L)).thenReturn("世界历 0001年01月01日 00时00分");
        when(npcStateService.stateSegment(1L, "npc:1", 123L))
                .thenReturn("【Current state】\n- 需求：饥饿 68/100（略饿）\n- 情绪：担忧（强度 42）");
        String ctx = injector.memoryChainContext(1L, "npc:1", 123L);
        // Segment 1A worldview.
        assertTrue(ctx.contains("【World setting】"), "应含段1A世界观: " + ctx);
        assertTrue(ctx.contains("青禾村志"));
        // Segment 1C character core card, under the identity and situation header produced by compose.
        assertTrue(ctx.contains("【Who you are】"), "应含段1C角色卡: " + ctx);
        assertTrue(ctx.contains("沈砚秋"));
        // Segment 2D current world dynamics.
        assertTrue(ctx.contains("【World now】"), "应含段2D段头: " + ctx);
        // Segment 2E current state.
        assertTrue(ctx.contains("【Current state】"), "应含段2E段头: " + ctx);
        assertTrue(ctx.contains("饥饿 68/100"));
        // Order: segment 1, the worldview and the identity situation, comes first, and segment 2D comes before 2E.
        // Segment 2E is recognised by its unique content marker, which keeps it from being confused with the condensed
        // state line inside the segment 1C character card.
        assertTrue(ctx.indexOf("【World setting】") < ctx.indexOf("【Who you are】")
                && ctx.indexOf("【Who you are】") < ctx.indexOf("【World now】")
                && ctx.indexOf("【World now】") < ctx.indexOf("饥饿 68/100"),
                "段位顺序应 1A→1C→2D→2E: " + ctx);
    }

    @Test
    void memoryChainContext_emptyWhenAllMissing() {
        Reflection.set(injector, "worldSeedPort", null);
        Reflection.set(injector, "characterQueryPort", null);
        Reflection.set(injector, "worldClockService", null);
        Reflection.set(injector, "npcStateService", null);
        assertEquals("", injector.memoryChainContext(1L, "npc:1", 0L));
    }

    @Test
    void memoryChainContext_keepsComposeWhenDynamicsAndStateMissing() {
        Reflection.set(injector, "stablePrefixEnabled", false);
        when(worldSettingRepository.latestSetting(1L))
                .thenReturn(world());
        wireCharacter(1L);
        Reflection.set(injector, "worldClockService", null);
        Reflection.set(injector, "npcStateService", null);
        String ctx = injector.memoryChainContext(1L, "npc:1", 0L);
        assertTrue(ctx.contains("【World setting】"), "段2D/2E 缺失 → 仍保留段1A+1C: " + ctx);
        assertTrue(ctx.contains("【Who you are】"));
        assertFalse(ctx.contains("【World now】"));
        assertFalse(ctx.contains("【Current state】"));
    }

    // ==================== V2.0 dialogue chain: segment 3I guardrails plus segment 2F few-shot (batch 2) ====================

    @Test
    void dialogueGuardRail_containsFirstPersonAndNoProxyRules() {
        String rail = AiContextInjector.dialogueGuardRail("沈砚秋");
        assertTrue(rail.contains("沈砚秋"));
        assertTrue(rail.contains("first person"));
        assertTrue(rail.contains("Do not speak for other characters"));
        assertTrue(rail.contains("this one turn only"));
        assertTrue(rail.contains("never break character"));
        // Cognitive boundary, a V1.1 P0-1 fix for hard fact drift, such as treating a mobile phone as an old object
        // the character has seen.
        assertTrue(rail.contains("this world and this age"));
        assertTrue(rail.contains("never seen or heard of"));
        // speech hygiene: the hang-up of every dialogue surface is a numbered turn or a
        // recycled sentence, so the guard carries the counters on top of the first-person rules.
        assertTrue(rail.contains("Never number your turns"), "护栏应禁止轮次编号");
        assertTrue(rail.contains("At most one dialect word"), "护栏应给方言设配额");
        assertTrue(rail.contains("Do not reuse a sentence"), "护栏应禁止复用旧句");
    }

    /** A character speech message, including the group chat contract rawStream with action and mood. */
    private com.holzyn.actor.shared.dto.dialogue.ConversationTurnView assistantMsg(Long id, Long characterId,
                                                                          String content, String raw) {
        return new com.holzyn.actor.shared.dto.dialogue.ConversationTurnView(id, 7L, characterId, "assistant", "text",
                content, raw, "done", java.time.LocalDateTime.now());
    }

    private com.holzyn.actor.shared.dto.dialogue.ConversationTurnView userMsg(Long id, String content) {
        return new com.holzyn.actor.shared.dto.dialogue.ConversationTurnView(id, 7L, null, "user", "text",
                content, null, "done", java.time.LocalDateTime.now());
    }

    /** General few-shot stub: character 1 has one conversation, conv=7, whose history holds the other party's lines and its own lines with action and mood. */
    private void stubFewShotHistory() {
        com.holzyn.actor.shared.dto.dialogue.ConversationMemberView mem =
                new com.holzyn.actor.shared.dto.dialogue.ConversationMemberView(11L, 7L, 1L, "special", null, null);
        when(conversationPort.membersOfCharacter(1L)).thenReturn(List.of(mem));
        when(conversationPort.conversationOf(7L)).thenReturn(new com.holzyn.actor.shared.dto.dialogue.ConversationView(
                7L, 1L, 1L, "group", null, null, null, null, 0, null, "active", null, null, null,
                java.time.LocalDateTime.of(2026, 10, 8, 10, 0)));
        when(characterRepository.findById(1L)).thenReturn(Optional.of(character()));
        when(characterRepository.findById(2L)).thenReturn(Optional.of(partner()));
        when(conversationPort.turnsOf(7L)).thenReturn(List.of(
                assistantMsg(1L, 2L, "今天这雨下得没完没了，地里的活怕是要耽搁两天。", null),
                assistantMsg(2L, 1L, "无妨，天要下雨娘要嫁人，正好趁空当把祠堂账目理一理。",
                        "{\"dialogue\":\"无妨…\",\"action\":\"端起茶碗抿了一口\","
                                + "\"emotion_update\":{\"emotion\":\"平淡\",\"intensity\":2},\"internal_thought\":\"\"}")));
    }

    /** The other party character, to whom the earlier few-shot lines belong. */
    private ActorCharacter partner() {
        ActorCharacter ch = new ActorCharacter();
        ch.setId(2L);
        ch.setProjectId(1L);
        ch.setName("钱串子");
        return ch;
    }

    @Test
    void dialogueFewShot_extractsRecentRealDialoguesWithActionEmotion() {
        stubFewShotHistory();
        String shot = injector.dialogueFewShot(1L, "npc:1");
        assertTrue(shot.contains("【Sample exchange】"), "应含示例段头");
        assertTrue(shot.contains("钱串子"), "应含对方名（前文归属者）");
        assertTrue(shot.contains("今天这雨下得没完没了"), "应含对方前文");
        assertTrue(shot.contains("沈砚秋"), "应含本人名");
        assertTrue(shot.contains("把祠堂账目理一理"), "应含本人真实发言");
        assertTrue(shot.contains("action: 端起茶碗抿了一口"), "应从 rawStream 提取动作");
        assertTrue(shot.contains("feeling: 平淡"), "应从 rawStream 提取情绪");
    }

    @Test
    void dialogueFewShot_skipsNumberedSample() {
        // A numbered turn in the sample teaches the next conversation to number itself, so it never
        // enters the few-shot set; with nothing left the preset template takes over.
        com.holzyn.actor.shared.dto.dialogue.ConversationMemberView mem =
                new com.holzyn.actor.shared.dto.dialogue.ConversationMemberView(11L, 7L, 1L, "special", null, null);
        when(conversationPort.membersOfCharacter(1L)).thenReturn(List.of(mem));
        when(conversationPort.conversationOf(7L)).thenReturn(new com.holzyn.actor.shared.dto.dialogue.ConversationView(
                7L, 1L, 1L, "group", null, null, null, null, 0, null, "active", null, null, null,
                java.time.LocalDateTime.of(2026, 10, 8, 10, 0)));
        when(characterRepository.findById(1L)).thenReturn(Optional.of(character()));
        when(characterRepository.findById(2L)).thenReturn(Optional.of(partner()));
        when(conversationPort.turnsOf(7L)).thenReturn(List.of(
                assistantMsg(1L, 2L, "你今天怎么又来了？", null),
                assistantMsg(2L, 1L, "第三回了，你这摊子再空一上午，家里要断炊。", null)));
        String shot = injector.dialogueFewShot(1L, "npc:1");
        assertFalse(shot.contains("第三回了"), "带轮次编号的旧台词不得当范例");
        assertTrue(shot.contains("voice samples"), "过滤后应回退模板示例");
    }

    @Test
    void dialogueFewShot_skipsMessageWithoutPreceding_fallsBackToTemplate() {
        // The history holds only the character's own opening line, with no earlier line from the other party, so no
        // real example can be extracted and the preset template example serves as the fallback.
        com.holzyn.actor.shared.dto.dialogue.ConversationMemberView mem =
                new com.holzyn.actor.shared.dto.dialogue.ConversationMemberView(11L, 7L, 1L, "special", null, null);
        when(conversationPort.membersOfCharacter(1L)).thenReturn(List.of(mem));
        when(conversationPort.conversationOf(7L)).thenReturn(new com.holzyn.actor.shared.dto.dialogue.ConversationView(
                7L, 1L, 1L, "group", null, null, null, null, 0, null, "active", null, null, null, null));
        when(characterRepository.findById(1L)).thenReturn(Optional.of(character()));
        when(conversationPort.turnsOf(7L)).thenReturn(List.of(
                assistantMsg(1L, 1L, "（开场自说自话，没有前文）", null)));
        String shot = injector.dialogueFewShot(1L, "npc:1");
        assertTrue(shot.contains("【Sample exchange】"));
        assertFalse(shot.contains("开场自说自话"), "无前文的发言不应作为真实示例（只有有来有往才算示例）");
        assertTrue(shot.contains("voice samples"), "应回退模板预置示例");
    }

    @Test
    void dialogueFewShot_fallsBackToTemplateWhenNoHistory() {
        when(conversationPort.membersOfCharacter(1L)).thenReturn(List.of());
        when(characterRepository.findById(1L)).thenReturn(Optional.of(character()));
        String shot = injector.dialogueFewShot(1L, "npc:1");
        assertTrue(shot.contains("【Sample exchange】"));
        assertTrue(shot.contains("沈砚秋"), "模板兜底应含角色名");
    }

    @Test
    void dialogueFewShot_blankRefReturnsEmpty() {
        assertEquals("", injector.dialogueFewShot(1L, null));
        assertEquals("", injector.dialogueFewShot(1L, " "));
        assertEquals("", injector.dialogueFewShot(null, "npc:1"));
    }

    /** Sets a private field through reflection, a same-package test helper consistent with the existing test style. */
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

    /** Counts substring occurrences, a helper for the identity deduplication assertions of. */
    private static int countOccurrences(String text, String token) {
        int count = 0;
        int idx = 0;
        while ((idx = text.indexOf(token, idx)) >= 0) {
            count++;
            idx += token.length();
        }
        return count;
    }
}

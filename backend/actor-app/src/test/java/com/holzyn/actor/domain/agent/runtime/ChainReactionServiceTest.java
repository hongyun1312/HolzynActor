package com.holzyn.actor.domain.agent.runtime;

import com.holzyn.actor.domain.npc.goal.entity.ActorActionPlan;
import com.holzyn.actor.domain.npc.profile.entity.ActorCharacter;
import com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository;
import com.holzyn.actor.domain.npc.profile.service.NpcTypeResolver;
import com.holzyn.actor.domain.npc.relation.entity.ActorCharacterRelation;
import com.holzyn.actor.domain.npc.relation.repository.ActorCharacterRelationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import tools.jackson.databind.ObjectMapper;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 链式反应服务单元测试（实时行为决策系统 M4，domain/agent/runtime，同包）。
 * <p>职责：验证——① 触发对象解析静态逻辑（同地点特殊 NPC / 关系密切异地相关人物[阈值+上限+降序] /
 * 链式刺激文本）；② onActionExecuted 全流程（开关关跳过 / 一跳防环[标记] / 同地点+关系网触发
 * CHAIN_REACTION / 重大行动人群围观零 AI）。</p>
 */
class ChainReactionServiceTest {

    private RealtimeDecisionProperties props;
    private ActorCharacterRepository characterRepository;
    private ActorCharacterRelationRepository relationRepository;
    private RealTimeDecisionService realtimeDecisionService;
    private com.holzyn.actor.shared.port.SandboxStatePort sandboxStateService;
    private com.holzyn.actor.shared.port.NpcActivityPort npcActivityStateService;
    private ChainReactionService service;

    private final ObjectMapper mapper = new ObjectMapper();

    @BeforeEach
    void setUp() throws Exception {
        props = new RealtimeDecisionProperties();
        characterRepository = Mockito.mock(ActorCharacterRepository.class);
        relationRepository = Mockito.mock(ActorCharacterRelationRepository.class);
        realtimeDecisionService = Mockito.mock(RealTimeDecisionService.class);
        sandboxStateService = Mockito.mock(com.holzyn.actor.shared.port.SandboxStatePort.class);
        //：角色/关系只经契约读——真适配器包住 mock 仓储
        service = new ChainReactionService(props,
                com.holzyn.actor.testsupport.ViewFixtures.queryPort(characterRepository, relationRepository),
                null);
        java.lang.reflect.Field f = ChainReactionService.class.getDeclaredField("realtimeDecisionService");
        f.setAccessible(true);
        f.set(service, realtimeDecisionService);
        java.lang.reflect.Field f2 = ChainReactionService.class.getDeclaredField("sandboxStateService");
        f2.setAccessible(true);
        f2.set(service, sandboxStateService);
        // G1a：围观只刷新 last_action —— 运行态写回 actor_state（原 ordinaryNpcRepository.saveAll 已失效）
        npcActivityStateService = Mockito.mock(com.holzyn.actor.shared.port.NpcActivityPort.class);
        java.lang.reflect.Field f3 = ChainReactionService.class.getDeclaredField("npcActivityStateService");
        f3.setAccessible(true);
        f3.set(service, npcActivityStateService);
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(any(), any())).thenReturn(List.of());
        // G1a：单表后「普通型 NPC」按 type=common 过滤查询
        when(characterRepository.findByProjectIdAndTypeAndDeletedOrderByIdAsc(any(), any(), any()))
                .thenReturn(List.of());
        when(relationRepository.findByProjectId(any())).thenReturn(List.of());
    }

    /** 仓储行（端口适配器从实体映射视图，所以打桩仍要实体）。 */
    private ActorCharacter charOf(Long id, String name, String location) {
        ActorCharacter ch = new ActorCharacter();
        ch.setId(id);
        ch.setProjectId(1L);
        ch.setName(name);
        ch.setLocation(location);
        ch.setDeleted(0);
        return ch;
    }

    /** 契约视图（服务入口收视图）。 */
    private com.holzyn.actor.shared.dto.CharacterProfileView charView(Long id, String name, String location) {
        return com.holzyn.actor.testsupport.ViewFixtures.profile()
                .id(id).projectId(1L).name(name).location(location).build();
    }

    /** 关系行（仓储端要实体）。 */
    private ActorCharacterRelation relationRow(Long projectId, Long fromId, String fromRef, String fromName,
                                                Long toId, String toRef, String toName, int affinity, int trust) {
        ActorCharacterRelation r = new ActorCharacterRelation();
        r.setProjectId(projectId);
        r.setFromCharacterId(fromId);
        r.setFromRef(fromRef);
        r.setFromName(fromName);
        r.setToCharacterId(toId);
        r.setToRef(toRef);
        r.setToName(toName);
        r.setAffinity(affinity);
        r.setTrust(trust);
        return r;
    }

    private com.holzyn.actor.shared.dto.CharacterRelationView relation(Long projectId, Long fromId, String fromRef,
                                                                       String fromName, Long toId, String toRef,
                                                                       String toName, int affinity, int trust) {
        return com.holzyn.actor.testsupport.ViewFixtures.relation()
                .fromId(fromId).fromRef(fromRef).fromName(fromName)
                .toId(toId).toRef(toRef).toName(toName)
                .affinity(affinity).trust(trust)
                .build();
    }

    // ==================== 静态解析 ====================

    /**
     * 触发对象解析静态逻辑（G1a：统一引用 {@code npc:{id}}）。
     */
    @Test
    void resolveLocationRefs_sameLocationOnlyExcludesSelf() {
        List<com.holzyn.actor.shared.dto.CharacterProfileView> chars = List.of(
                charView(1L, "甲", "村口"), charView(2L, "乙", "村口"), charView(3L, "丙", "茶馆"));
        List<String> refs = ChainReactionService.resolveLocationRefs(chars, "村口", 1L);
        assertEquals(List.of("npc:2"), refs, "同地点其他特殊 NPC，排除自身与异地点");
    }

    @Test
    void resolveRelatedRefs_thresholdMaxAndOrdering() {
        // G1a：类型不再由引用前缀编码——12 号 NPC 显式 type=common（查 actor_profile.type 判定排除）
        ActorCharacter crowdRow = new ActorCharacter();
        crowdRow.setId(12L);
        crowdRow.setProjectId(1L);
        crowdRow.setType("common");
        when(characterRepository.findById(12L)).thenReturn(java.util.Optional.of(crowdRow));
        List<com.holzyn.actor.shared.dto.CharacterRelationView> relations = List.of(
                relation(1L, 1L, "npc:1", "甲", 2L, "npc:2", "乙", 80, 70),   // 亲密度 80
                relation(1L, 1L, "npc:1", "甲", 3L, "npc:3", "丙", 50, 55),   // 亲密度 55 < 60 排除
                relation(1L, 4L, "npc:4", "丁", 1L, "npc:1", "甲", 90, 20),   // 亲密度 90（反方向）
                relation(1L, 1L, "npc:1", "甲", 12L, "npc:12", "伙计", 90, 90), // 普通型（common）排除
                relation(1L, 1L, "npc:1", "甲", 5L, "npc:5", "戊", 70, 60));  // 亲密度 70
        List<String> refs = service.resolveRelatedRefs(relations, 1L, 1L, 60, 3);
        assertEquals(List.of("npc:4", "npc:2", "npc:5"), refs,
                "按亲密度降序（90>80>70）取前 3，阈值 60 过滤，普通型/自身排除");
    }

    @Test
    void resolveRelatedRefs_maxLimitCaps() {
        List<com.holzyn.actor.shared.dto.CharacterRelationView> relations = List.of(
                relation(1L, 1L, "npc:1", "甲", 2L, "npc:2", "乙", 90, 90),
                relation(1L, 1L, "npc:1", "甲", 3L, "npc:3", "丙", 80, 80),
                relation(1L, 1L, "npc:1", "甲", 4L, "npc:4", "丁", 70, 70),
                relation(1L, 1L, "npc:1", "甲", 5L, "npc:5", "戊", 60, 60));
        List<String> refs = service.resolveRelatedRefs(relations, 1L, 1L, 60, 2);
        assertEquals(List.of("npc:2", "npc:3"), refs, "上限 2：取亲密度前 2");
    }

    @Test
    void chainStimulusText_format() {
        assertEquals("你看到沈砚秋在村口：召集村民清点粮仓",
                ChainReactionService.chainStimulusText("沈砚秋", "村口", "召集村民清点粮仓"));
        assertEquals("你看到有人：做着一件要紧事",
                ChainReactionService.chainStimulusText(null, null, null), "缺失字段回退");
    }

    // ==================== onActionExecuted 全流程 ====================

    @Test
    void onActionExecuted_disabledSkips() {
        props.setChainReactionEnabled(false);
        service.onActionExecuted(charView(1L, "甲", "村口"), plan(),
                decisionJson("{\"type\":\"custom\",\"action\":\"清点粮仓\",\"urgency\":4}"));
        verify(realtimeDecisionService, never()).onChainReaction(any(), any(), any(), any(), any());
    }

    @Test
    void onActionExecuted_chainMarkerSkipsOneHop() {
        // 一跳防环：链式产出的响应行动（_chainReaction 标记）不再传播
        service.onActionExecuted(charView(1L, "甲", "村口"), plan(),
                decisionJson("{\"type\":\"custom\",\"action\":\"去查看\",\"urgency\":2,\"_chainReaction\":true}"));
        verify(realtimeDecisionService, never()).onChainReaction(any(), any(), any(), any(), any());
    }

    @Test
    void onActionExecuted_triggersSameLocationAndRelatedNetwork() {
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(eq(1L), eq(0)))
                .thenReturn(List.of(charOf(1L, "甲", "村口"), charOf(2L, "乙", "村口"), charOf(3L, "丙", "茶馆")));
        when(relationRepository.findByProjectId(eq(1L)))
                .thenReturn(List.of(relationRow(1L, 1L, "npc:1", "甲", 3L, "npc:3", "丙", 80, 80)));
        service.onActionExecuted(charView(1L, "甲", "村口"), plan(),
                decisionJson("{\"type\":\"custom\",\"action\":\"召集村民清点粮仓\",\"urgency\":3}"));
        // 同地点乙 + 关系密切异地丙（好感 80 ≥ 60）
        verify(realtimeDecisionService).onChainReaction(eq(1L), eq("npc:2"),
                org.mockito.ArgumentMatchers.contains("你看到甲在村口"), any(), eq(List.of("甲")));
        verify(realtimeDecisionService).onChainReaction(eq(1L), eq("npc:3"),
                org.mockito.ArgumentMatchers.contains("你看到甲在村口"), any(), eq(List.of("甲")));
    }

    @Test
    void onActionExecuted_noTargetsNoTrigger() {
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(eq(1L), eq(0)))
                .thenReturn(List.of(charOf(1L, "甲", "村口")));
        service.onActionExecuted(charView(1L, "甲", "村口"), plan(),
                decisionJson("{\"type\":\"custom\",\"action\":\"独自做事\",\"urgency\":2}"));
        verify(realtimeDecisionService, never()).onChainReaction(any(), any(), any(), any(), any());
    }

    @Test
    void onActionExecuted_majorActionCrowdOnlook() {
        // 重大行动（urgency=5 ≥ 阈值 4）→ 同地点人群围观（零 AI，thought_text + SSE）
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(eq(1L), eq(0)))
                .thenReturn(List.of(charOf(1L, "甲", "村口")));
        ActorCharacter crowdRow = new ActorCharacter();
        crowdRow.setId(12L);
        crowdRow.setProjectId(1L);
        crowdRow.setType("common");
        crowdRow.setLocation("村口");
        when(characterRepository.findByProjectIdAndTypeAndDeletedOrderByIdAsc(eq(1L), eq("common"), eq(0)))
                .thenReturn(List.of(crowdRow));
        service.onActionExecuted(charView(1L, "甲", "村口"), plan(),
                decisionJson("{\"type\":\"custom\",\"action\":\"救火\",\"urgency\":5}"));
        verify(sandboxStateService).publishThought(eq(1L), eq("npc:12"),
                org.mockito.ArgumentMatchers.contains("救火"), eq("m4_crowd"), any());
        // G1a：围观文本落到 actor_state.last_action（批量一次写回，state 传 null 表示不改作息状态）
        verify(npcActivityStateService).setActivities(eq(1L), any());
    }

    /** 观察者作息过滤：按日程在睡觉的角色不接收「你看到…」链式刺激，醒着的照常触发。 */
    @Test
    void onActionExecuted_skipsSleepingObservers() throws Exception {
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(eq(1L), eq(0)))
                .thenReturn(List.of(charOf(1L, "甲", "村口"), charOf(2L, "乙", "村口"), charOf(3L, "丙", "村口")));
        when(relationRepository.findByProjectId(eq(1L))).thenReturn(List.of());
        com.holzyn.actor.shared.port.WorldClockReadPort clock =
                Mockito.mock(com.holzyn.actor.shared.port.WorldClockReadPort.class);
        when(clock.currentEngineGameSecond(1L)).thenReturn(82800L);
        setField("worldClockService", clock);
        com.holzyn.actor.shared.port.NpcMovementPort movement =
                Mockito.mock(com.holzyn.actor.shared.port.NpcMovementPort.class);
        when(movement.scheduledActivityAt(1L, "npc:2", 82800L)).thenReturn(java.util.Optional.of("sleep"));
        when(movement.scheduledActivityAt(1L, "npc:3", 82800L)).thenReturn(java.util.Optional.of("work"));
        setField("npcMovementPort", new org.springframework.beans.factory.ObjectProvider<com.holzyn.actor.shared.port.NpcMovementPort>() {
            @Override
            public com.holzyn.actor.shared.port.NpcMovementPort getObject() {
                return movement;
            }

            @Override
            public com.holzyn.actor.shared.port.NpcMovementPort getIfAvailable() {
                return movement;
            }
        });
        service.onActionExecuted(charView(1L, "甲", "村口"), plan(),
                decisionJson("{\"type\":\"custom\",\"action\":\"召集村民清点粮仓\",\"urgency\":2}"));
        verify(realtimeDecisionService, never()).onChainReaction(eq(1L), eq("npc:2"), any(), any(), any());
        verify(realtimeDecisionService).onChainReaction(eq(1L), eq("npc:3"), any(), any(), any());
    }

    @Test
    void onActionExecuted_lowImportanceNoCrowdOnlook() {
        // 低重要度行动（urgency=2 < 阈值 4）→ 人群不围观
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(eq(1L), eq(0)))
                .thenReturn(List.of(charOf(1L, "甲", "村口")));
        ActorCharacter crowdRow = new ActorCharacter();
        crowdRow.setId(12L);
        crowdRow.setProjectId(1L);
        crowdRow.setType("common");
        crowdRow.setLocation("村口");
        when(characterRepository.findByProjectIdAndTypeAndDeletedOrderByIdAsc(eq(1L), eq("common"), eq(0)))
                .thenReturn(List.of(crowdRow));
        service.onActionExecuted(charView(1L, "甲", "村口"), plan(),
                decisionJson("{\"type\":\"custom\",\"action\":\"日常散步\",\"urgency\":2}"));
        verify(sandboxStateService, never()).publishThought(anyLong(), any(), any(), any(), any());
    }

    // ==================== 围观文案主语归一（D9） ====================

    /** 行动文本自带行动者名 → 剥掉，避免「沈砚秋沈砚秋在…」。 */
    @Test
    void onlookBodyStripsLeadingActorName() {
        assertEquals("在米行门口等着掌柜",
                ChainReactionService.onlookBody("沈砚秋", "沈砚秋在米行门口等着掌柜",
                        java.util.Set.of("沈砚秋")));
    }

    /** 旧数据里的二次拼接（「小满小满在…」）→ 一次剥净。 */
    @Test
    void onlookBodyStripsRepeatedActorName() {
        String body = ChainReactionService.onlookBody("小满", "小满小满在阿蘅附近稍候片刻",
                java.util.Set.of("小满"));
        assertFalse(body.startsWith("小满"), body);
        assertTrue(body.startsWith("在阿蘅附近"), body);
    }

    /** 第一人称开头（「我在…」）→ 剥掉「我」，避免「沈砚秋我在…」。 */
    @Test
    void onlookBodyStripsFirstPersonPronoun() {
        assertEquals("在米行附近稍候片刻，稍后再去",
                ChainReactionService.onlookBody("沈砚秋", "我在米行附近稍候片刻，稍后再去",
                        java.util.Set.of("沈砚秋")));
        // 只剥人称代词，不猜副词：「我们都把…」→「都把…」（旧实现会写成「沈砚秋我们都把…」）
        assertEquals("都把袖口紧了紧",
                ChainReactionService.onlookBody("沈砚秋", "我们都把袖口紧了紧",
                        java.util.Set.of("沈砚秋")));
    }

    /** 以别人的名字开头 → 补「看见」，避免「沈砚秋阿蘅拦在门口」。 */
    @Test
    void onlookBodyInsertsVerbBeforeOtherName() {
        assertEquals("看见阿蘅拦在门口",
                ChainReactionService.onlookBody("沈砚秋", "阿蘅拦在门口",
                        java.util.Set.of("沈砚秋", "阿蘅")));
    }

    /** 开头标点与空文本兜底。 */
    @Test
    void onlookBodyHandlesPunctuationAndBlank() {
        assertEquals("把袖口紧了紧",
                ChainReactionService.onlookBody("沈砚秋", "，把袖口紧了紧", java.util.Set.of()));
        assertEquals("做着一件要紧事",
                ChainReactionService.onlookBody("沈砚秋", "  ", java.util.Set.of()));
    }

    // ==================== 私有辅助 ====================

    /** 反射注入可选依赖（构造器只收必需依赖，可选端口按需补位）。 */
    private void setField(String name, Object value) throws Exception {
        java.lang.reflect.Field f = ChainReactionService.class.getDeclaredField(name);
        f.setAccessible(true);
        f.set(service, value);
    }

    private com.holzyn.actor.shared.dto.ActionPlanView plan() {
        return com.holzyn.actor.testsupport.ViewFixtures.plan().planId(1L).characterId(1L).build();
    }

    private tools.jackson.databind.JsonNode decisionJson(String json) {
        try {
            return mapper.readTree(json);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}

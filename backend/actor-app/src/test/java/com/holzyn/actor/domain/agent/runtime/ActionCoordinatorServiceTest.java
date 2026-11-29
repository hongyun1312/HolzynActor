package com.holzyn.actor.domain.agent.runtime;

import com.holzyn.actor.shared.dto.AiChatResult;
import com.holzyn.actor.ai.spring.AiSpringChatGateway;
import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.domain.agent.runtime.entity.ActorResourceOccupancy;
import com.holzyn.actor.domain.agent.runtime.repository.ActorConflictRecordRepository;
import com.holzyn.actor.domain.agent.runtime.repository.ActorResourceOccupancyRepository;
import com.holzyn.actor.domain.npc.goal.entity.ActorActionPlan;
import com.holzyn.actor.domain.npc.goal.repository.ActorActionPlanRepository;
import com.holzyn.actor.domain.npc.profile.entity.ActorCharacter;
import com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository;
import com.holzyn.actor.shared.port.PromptCatalog;
import com.holzyn.actor.shared.port.UsageMeter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 意图冲突检测与协商服务单元测试（O2 决策与协调 P1-3，domain/agent/runtime 同包）。
 * <p>职责：验证——资源占用冲突/进行中计划占用/目标角色正忙三路检测、优先级排序
 * （高者强占）、协商（预算内 AI，失败回退确定性等待）、确定性兜底（等待+waitMinutes+防重入标记）、
 * 无冲突登记占用、配置关闭跳过。</p>
 * <p>设计依据：现状优化轨道 §7.2 P1-3（用户决策：混合=既有判定+资源登记）。</p>
 */
class ActionCoordinatorServiceTest {

    private ActorResourceOccupancyRepository occupancyRepository;
    private ActorConflictRecordRepository conflictRepository;
    private ActorActionPlanRepository planRepository;
    private ActorCharacterRepository characterRepository;
    private AiSpringChatGateway aiChatGateway;
    private PromptCatalog promptTemplateService;
    private BudgetGuard budgetGuard;
    private RealtimeDecisionProperties props;
    private ActionCoordinatorService service;
    private UsageMeter usageLogService;
    private IdentityPort currentUserProvider;
    private final ObjectMapper mapper = new ObjectMapper();

    @BeforeEach
    void setUp() {
        occupancyRepository = Mockito.mock(ActorResourceOccupancyRepository.class);
        conflictRepository = Mockito.mock(ActorConflictRecordRepository.class);
        planRepository = Mockito.mock(ActorActionPlanRepository.class);
        characterRepository = Mockito.mock(ActorCharacterRepository.class);
        aiChatGateway = Mockito.mock(AiSpringChatGateway.class);
        promptTemplateService = Mockito.mock(PromptCatalog.class);
        usageLogService = Mockito.mock(UsageMeter.class);
        budgetGuard = Mockito.mock(BudgetGuard.class);
        currentUserProvider = Mockito.mock(IdentityPort.class);
        props = new RealtimeDecisionProperties();
        service = newService(null);
        when(currentUserProvider.currentUserId()).thenReturn(1L);
    }

    /** 重建服务（D1② 的改道需要地点端口；构造器注入，所以按需重建而不是反射改字段）。 */
    private ActionCoordinatorService newService(com.holzyn.actor.shared.port.LocationQueryPort locationPort) {
        return new ActionCoordinatorService(occupancyRepository, conflictRepository,
                com.holzyn.actor.testsupport.ViewFixtures.planPort(planRepository),
                com.holzyn.actor.testsupport.ViewFixtures.queryPort(characterRepository, null),
                props, aiChatGateway, promptTemplateService, usageLogService,
                budgetGuard, currentUserProvider, mapper, locationPort);
    }

    // ==================== 构造辅助 ====================

    private ObjectNode decision(String action, String target, int urgency) {
        ObjectNode node = mapper.createObjectNode();
        node.put("type", "trade");
        node.put("action", action);
        node.put("target", target);
        node.put("reason", "理由");
        node.put("urgency", urgency);
        node.put("duration", 30);
        return node;
    }

    private ActorCharacter character(long id, String name, int importance, String activity) {
        ActorCharacter ch = new ActorCharacter();
        ch.setId(id);
        ch.setName(name);
        ch.setImportance(importance);
        ch.setCurrentActivity(activity);
        ch.setProjectId(100L);
        return ch;
    }

    private ActorResourceOccupancy occupancy(String ref, String name, String key, long until) {
        ActorResourceOccupancy occ = new ActorResourceOccupancy();
        occ.setId(1L);
        occ.setProjectId(100L);
        occ.setResourceKey(key);
        occ.setResourceName(key);
        occ.setNpcRef(ref);
        occ.setNpcName(name);
        occ.setUntilGameSecond(until);
        occ.setStatus("active");
        return occ;
    }

    private void noOccupancy() {
        when(occupancyRepository.findByProjectIdAndResourceKeyAndStatusOrderByIdDesc(anyLong(), anyString(), anyString()))
                .thenReturn(List.of());
        when(occupancyRepository.findByProjectIdAndNpcRefAndStatusOrderByIdDesc(anyLong(), anyString(), anyString()))
                .thenReturn(List.of());
    }

    // ==================== 无冲突：登记占用 + 原样放行 ====================

    /** 无冲突且目标为地点性资源 → 登记占用 + 不调整。 */
    @Test
    void noConflictRegistersOccupancy() {
        noOccupancy();
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(100L, 0)).thenReturn(List.of());
        when(characterRepository.findById(3L)).thenReturn(java.util.Optional.of(character(3L, "沈砚秋", 4, null)));

        var adj = service.resolveConflict(100L, "special:3", "沈砚秋",
                decision("去集市摊位买药", "集市摊位", 4), 1000L, false);

        assertFalse(adj.changed());
        verify(occupancyRepository).save(any());
    }

    /** 无明确目标 → 不检测不登记。 */
    @Test
    void blankTargetUnchanged() {
        noOccupancy();
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(100L, 0)).thenReturn(List.of());
        var adj = service.resolveConflict(100L, "special:3", "沈砚秋",
                decision("原地休息", "", 2), 1000L, false);
        assertFalse(adj.changed());
        verify(occupancyRepository, never()).save(any());
    }

    /** 协调标记（_coordinated=true）→ 不再二次检测（防递归）。 */
    @Test
    void coordinatedMarkerSkipsDetection() {
        ObjectNode node = decision("见摊位有人用，稍候再去", "集市摊位", 2);
        node.put(ActionCoordinatorService.COORDINATED_MARKER, true);
        var adj = service.resolveConflict(100L, "special:3", "沈砚秋", node, 1000L, false);
        assertFalse(adj.changed());
        verify(occupancyRepository, never()).save(any());
    }

    // ==================== 冲突检测三路 ====================

    /** 资源占用冲突 + 我方优先级低 → 确定性兜底等待（含 waitMinutes + 防重入标记）。 */
    @Test
    void resourceConflictFallsBackToWait() {
        // 容量配 1 = 回到「目标独享」旧语义：只要有一人占用即冲突（本用例验的是冲突后的让位分支）
        props.getCoordination().setSharedLocationCapacity(1);
        when(occupancyRepository.findByProjectIdAndResourceKeyAndStatusOrderByIdDesc(100L, "集市摊位", "active"))
                .thenReturn(List.of(occupancy("special:5", "陆沉舟", "集市摊位", 9000L)));
        when(occupancyRepository.findByProjectIdAndNpcRefAndStatusOrderByIdDesc(anyLong(), anyString(), anyString()))
                .thenReturn(List.of());
        // 对手陆沉舟重要度 5 × 3 = 15；我方沈砚秋 4 × 1(urgency=1) = 4 → 我方低 → 等待
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(100L, 0)).thenReturn(List.of());
        when(characterRepository.findById(3L)).thenReturn(java.util.Optional.of(character(3L, "沈砚秋", 4, null)));
        when(characterRepository.findById(5L)).thenReturn(java.util.Optional.of(character(5L, "陆沉舟", 5, null)));

        var adj = service.resolveConflict(100L, "special:3", "沈砚秋",
                decision("去集市摊位买药", "集市摊位", 1), 1000L, false);

        assertTrue(adj.changed());
        assertNotNull(adj.decision());
        assertEquals("rest", adj.decision().get("type"));
        assertTrue(String.valueOf(adj.decision().get("action")).contains("稍候"));
        assertTrue(adj.decision().containsKey("waitMinutes"));
        assertTrue(Boolean.TRUE.equals(adj.decision().get(ActionCoordinatorService.COORDINATED_MARKER)));
        // 冲突记录落库
        verify(conflictRepository).save(any());
    }

    /** 资源占用冲突 + 我方优先级高 → 强占（释放对方占用 + 登记自己）+ 不调整。 */
    @Test
    void resourceConflictTakeoverWhenHigherPriority() {
        props.getCoordination().setSharedLocationCapacity(1);
        ActorResourceOccupancy occ = occupancy("special:5", "陆沉舟", "集市摊位", 9000L);
        occ.setId(7L);
        when(occupancyRepository.findByProjectIdAndResourceKeyAndStatusOrderByIdDesc(100L, "集市摊位", "active"))
                .thenReturn(List.of(occ));
        when(occupancyRepository.findByProjectIdAndNpcRefAndStatusOrderByIdDesc(anyLong(), anyString(), anyString()))
                .thenReturn(List.of());
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(100L, 0)).thenReturn(List.of());
        when(characterRepository.findById(3L)).thenReturn(java.util.Optional.of(character(3L, "沈砚秋", 4, null)));
        when(characterRepository.findById(5L)).thenReturn(java.util.Optional.of(character(5L, "陆沉舟", 5, null)));

        var adj = service.resolveConflict(100L, "special:3", "沈砚秋",
                decision("去集市摊位买药", "集市摊位", 5), 1000L, false);

        assertFalse(adj.changed());
        // 对方占用释放 + 自己占用登记
        assertEquals("released", occ.getStatus());
        verify(occupancyRepository, Mockito.atLeastOnce()).save(any());
        verify(conflictRepository).save(any());
    }

    /** 既有判定：其他 NPC 进行中计划目标同地点 → 冲突。 */
    @Test
    void planOccupancyDetected() {
        props.getCoordination().setSharedLocationCapacity(1);
        noOccupancy();
        ActorCharacter other = character(5L, "陆沉舟", 5, null);
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(100L, 0)).thenReturn(List.of(other));
        ActorActionPlan plan = new ActorActionPlan();
        plan.setId(11L);
        plan.setCharacterId(5L);
        plan.setStatus("executing");
        plan.setActionJson("{\"type\":\"trade\",\"action\":\"摆摊卖货\",\"target\":\"集市摊位\",\"urgency\":3}");
        when(planRepository.findByCharacterIdAndStatusInOrderByIdDesc(5L, List.of("planned", "executing")))
                .thenReturn(List.of(plan));
        when(characterRepository.findById(3L)).thenReturn(java.util.Optional.of(character(3L, "沈砚秋", 4, null)));
        when(characterRepository.findById(5L)).thenReturn(java.util.Optional.of(character(5L, "陆沉舟", 5, null)));

        var adj = service.resolveConflict(100L, "special:3", "沈砚秋",
                decision("去集市摊位买药", "集市摊位", 1), 1000L, false);

        assertTrue(adj.changed()); // 我方 4×1=4 < 对方 5×3=15 → 等待
    }

    /** 既有判定：目标角色正忙（target 命中角色名且其有当前活动）→ 冲突。 */
    @Test
    void targetCharacterBusyDetected() {
        noOccupancy();
        ActorCharacter busy = character(7L, "温叙", 4, "正在给病人诊脉");
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(100L, 0)).thenReturn(List.of(busy));
        when(characterRepository.findById(3L)).thenReturn(java.util.Optional.of(character(3L, "沈砚秋", 4, null)));
        when(characterRepository.findById(7L)).thenReturn(java.util.Optional.of(busy));

        var adj = service.resolveConflict(100L, "special:3", "沈砚秋",
                decision("去医馆找温叙请教药方", "温叙", 2), 1000L, false);

        assertTrue(adj.changed());
    }

    // ==================== 共享地点容量（coordination.shared-location-capacity） ====================

    /** 默认容量 3：同一地点已有 2 人在场 → 视为共处，不判冲突、不写冲突记录。 */
    @Test
    void sharedCapacityAllowsCoexistingOccupants() {
        when(occupancyRepository.findByProjectIdAndResourceKeyAndStatusOrderByIdDesc(100L, "集市摊位", "active"))
                .thenReturn(List.of(
                        occupancy("special:5", "陆沉舟", "集市摊位", 9000L),
                        occupancy("special:9", "阿苔", "集市摊位", 9000L)));
        when(occupancyRepository.findByProjectIdAndNpcRefAndStatusOrderByIdDesc(anyLong(), anyString(), anyString()))
                .thenReturn(List.of());
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(100L, 0)).thenReturn(List.of());
        when(characterRepository.findById(3L)).thenReturn(java.util.Optional.of(character(3L, "沈砚秋", 4, null)));

        var adj = service.resolveConflict(100L, "special:3", "沈砚秋",
                decision("去集市摊位买药", "集市摊位", 1), 1000L, false);

        assertFalse(adj.changed(), "两人在场未超容量 3，不该让位");
        verify(conflictRepository, never()).save(any());
        verify(occupancyRepository, Mockito.atLeastOnce()).save(any());
    }

    /** 容量被占满（3 人）→ 才判冲突；配 1 时退化为旧「独享」语义。 */
    @Test
    void sharedCapacityConflictsOnlyWhenFull() {
        when(occupancyRepository.findByProjectIdAndResourceKeyAndStatusOrderByIdDesc(100L, "集市摊位", "active"))
                .thenReturn(List.of(
                        occupancy("special:5", "陆沉舟", "集市摊位", 9000L),
                        occupancy("special:9", "阿苔", "集市摊位", 9000L),
                        occupancy("special:11", "白砚", "集市摊位", 9000L)));
        when(occupancyRepository.findByProjectIdAndNpcRefAndStatusOrderByIdDesc(anyLong(), anyString(), anyString()))
                .thenReturn(List.of());
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(100L, 0)).thenReturn(List.of());
        when(characterRepository.findById(3L)).thenReturn(java.util.Optional.of(character(3L, "沈砚秋", 4, null)));
        when(characterRepository.findById(5L)).thenReturn(java.util.Optional.of(character(5L, "陆沉舟", 5, null)));

        var adj = service.resolveConflict(100L, "special:3", "沈砚秋",
                decision("去集市摊位买药", "集市摊位", 1), 1000L, false);

        assertTrue(adj.changed(), "第三人已占满容量 3，第四人应让位");
        verify(conflictRepository, Mockito.atLeastOnce()).save(any());
    }

    // ==================== AI 协商（预算内） ====================

    /** 协商启用+预算通过+AI 输出 wait → 调整后决策带 waitMinutes；失败回退确定性等待。 */
    @Test
    void negotiateAiWait() {
        props.getCoordination().setSharedLocationCapacity(1);
        when(occupancyRepository.findByProjectIdAndResourceKeyAndStatusOrderByIdDesc(100L, "集市摊位", "active"))
                .thenReturn(List.of(occupancy("special:5", "陆沉舟", "集市摊位", 9000L)));
        when(occupancyRepository.findByProjectIdAndNpcRefAndStatusOrderByIdDesc(anyLong(), anyString(), anyString()))
                .thenReturn(List.of());
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(100L, 0)).thenReturn(List.of());
        when(characterRepository.findById(3L)).thenReturn(java.util.Optional.of(character(3L, "沈砚秋", 4, null)));
        when(characterRepository.findById(5L)).thenReturn(java.util.Optional.of(character(5L, "陆沉舟", 5, null)));
        when(budgetGuard.tryConsume(100L)).thenReturn(true);
        when(promptTemplateService.render(anyLong(), anyLong(), anyString(), any())).thenReturn("协商提示");
        when(aiChatGateway.chatCompletion(anyLong(), anyLong(), any(), any())).thenReturn(
                new AiChatResult("{\"decision\":\"wait\",\"action\":\"在摊位附近稍候片刻\",\"target\":\"集市摊位\",\"reason\":\"对方先用\"}",
                        "qwen", 100, 50, 150, 0, 0, 0L));

        var adj = service.resolveConflict(100L, "special:3", "沈砚秋",
                decision("去集市摊位买药", "集市摊位", 1), 1000L, true);

        assertTrue(adj.changed());
        assertEquals("rest", adj.decision().get("type"));
        assertTrue(adj.decision().containsKey("waitMinutes"));
        verify(aiChatGateway).chatCompletion(anyLong(), anyLong(), any(), any());
    }

    /** 协商 AI 失败/非法输出 → 回退确定性等待（不抛错）。 */
    @Test
    void negotiateFailureFallsBackToDeterministic() {
        props.getCoordination().setSharedLocationCapacity(1);
        when(occupancyRepository.findByProjectIdAndResourceKeyAndStatusOrderByIdDesc(100L, "集市摊位", "active"))
                .thenReturn(List.of(occupancy("special:5", "陆沉舟", "集市摊位", 9000L)));
        when(occupancyRepository.findByProjectIdAndNpcRefAndStatusOrderByIdDesc(anyLong(), anyString(), anyString()))
                .thenReturn(List.of());
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(100L, 0)).thenReturn(List.of());
        when(characterRepository.findById(3L)).thenReturn(java.util.Optional.of(character(3L, "沈砚秋", 4, null)));
        when(characterRepository.findById(5L)).thenReturn(java.util.Optional.of(character(5L, "陆沉舟", 5, null)));
        when(budgetGuard.tryConsume(100L)).thenReturn(true);
        when(promptTemplateService.render(anyLong(), anyLong(), anyString(), any())).thenReturn("提示");
        when(aiChatGateway.chatCompletion(anyLong(), anyLong(), any(), any())).thenThrow(new RuntimeException("AI 挂了"));

        var adj = service.resolveConflict(100L, "special:3", "沈砚秋",
                decision("去集市摊位买药", "集市摊位", 1), 1000L, true);

        assertTrue(adj.changed());
        assertTrue(String.valueOf(adj.decision().get("reason")).contains("确定性兜底"));
    }

    // ==================== 配置门控 ====================

    /** 冲突检测总开关关闭 → 不检测不登记不落冲突记录。 */
    @Test
    void disabledSkipsAll() {
        props.getCoordination().setConflictDetectEnabled(false);
        noOccupancy();
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(100L, 0)).thenReturn(List.of());
        var adj = service.resolveConflict(100L, "special:3", "沈砚秋",
                decision("去集市摊位买药", "集市摊位", 4), 1000L, false);
        assertFalse(adj.changed());
        verify(occupancyRepository, never()).save(any());
        verify(conflictRepository, never()).save(any());
    }

    /** 资源登记开关关闭 → 无冲突也不登记（仅检测）。 */
    @Test
    void occupancyDisabledStillDetects() {
        props.getCoordination().setOccupancyEnabled(false);
        noOccupancy();
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(100L, 0)).thenReturn(List.of());
        var adj = service.resolveConflict(100L, "special:3", "沈砚秋",
                decision("去集市摊位买药", "集市摊位", 4), 1000L, false);
        assertFalse(adj.changed());
        verify(occupancyRepository, never()).save(any());
    }

    // ==================== 资源键归一化（静态） ====================

    @Test
    void resourceKeyNormalizes() {
        assertEquals("集市摊位", ActionCoordinatorService.resourceKey(" 集市摊位 "));
        assertEquals("market", ActionCoordinatorService.resourceKey("MARKET"));
    }

    /** 同一处判定的包含关系（「米行」与「米行门口」视为同一处，「米」不算）。 */
    @Test
    void samePlaceMatchesContainmentOnlyForRealNames() {
        assertTrue(ActionCoordinatorService.samePlace("米行", "米行门口"));
        assertTrue(ActionCoordinatorService.samePlace("半月港", "半月港"));
        assertFalse(ActionCoordinatorService.samePlace("米", "米行门口"), "单字不参与包含判定");
        assertFalse(ActionCoordinatorService.samePlace(null, "米行门口"));
    }

    // ==================== A1：让位兜底「改道」优先于「原地等待」 ====================

    /**
     * 有备选地点 → 兜底改成「改道」：type=move、目标换成备选、措辞不含「稍候片刻」，
     * 冲突处置记为 fallback_redirect。这条是 D1②「全聚落同屏做同一件事」的行为解。
     */
    @Test
    void fallbackRedirectsToAlternativeLocation() {
        props.getCoordination().setSharedLocationCapacity(1);
        when(occupancyRepository.findByProjectIdAndResourceKeyAndStatusOrderByIdDesc(100L, "集市摊位", "active"))
                .thenReturn(List.of(occupancy("special:5", "陆沉舟", "集市摊位", 9000L)));
        when(occupancyRepository.findByProjectIdAndNpcRefAndStatusOrderByIdDesc(anyLong(), anyString(), anyString()))
                .thenReturn(List.of());
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(100L, 0)).thenReturn(List.of());
        when(characterRepository.findById(3L)).thenReturn(java.util.Optional.of(character(3L, "沈砚秋", 4, null)));
        when(characterRepository.findById(5L)).thenReturn(java.util.Optional.of(character(5L, "陆沉舟", 5, null)));
        service = newService(locationPort(List.of(
                location("集市摊位", "集市"), location("河埠头", "码头"))));

        var adj = service.resolveConflict(100L, "special:3", "沈砚秋",
                decision("去集市摊位买药", "集市摊位", 1), 1000L, false);

        assertTrue(adj.changed());
        assertEquals("move", adj.decision().get("type"), "改道是移动，不是休息");
        assertEquals("河埠头", adj.decision().get("target"));
        String action = String.valueOf(adj.decision().get("action"));
        assertTrue(action.contains("那边正忙"), "改道要说明为什么换地方：" + action);
        assertFalse(action.contains("稍候片刻"), "改道不是等待，不能落等待模板句：" + action);
        org.mockito.ArgumentCaptor<com.holzyn.actor.domain.agent.runtime.entity.ActorConflictRecord> cap =
                org.mockito.ArgumentCaptor.forClass(
                        com.holzyn.actor.domain.agent.runtime.entity.ActorConflictRecord.class);
        verify(conflictRepository).save(cap.capture());
        assertEquals("fallback_redirect", cap.getValue().getResolution());
    }

    /** 无备选（地点表为空/只有目标本身）→ 仍退回原地等待（改道是「能用就用」，不是新的失败点）。 */
    @Test
    void fallbackWaitsWhenNoAlternativeLocation() {
        props.getCoordination().setSharedLocationCapacity(1);
        when(occupancyRepository.findByProjectIdAndResourceKeyAndStatusOrderByIdDesc(100L, "集市摊位", "active"))
                .thenReturn(List.of(occupancy("special:5", "陆沉舟", "集市摊位", 9000L)));
        when(occupancyRepository.findByProjectIdAndNpcRefAndStatusOrderByIdDesc(anyLong(), anyString(), anyString()))
                .thenReturn(List.of());
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(100L, 0)).thenReturn(List.of());
        when(characterRepository.findById(3L)).thenReturn(java.util.Optional.of(character(3L, "沈砚秋", 4, null)));
        when(characterRepository.findById(5L)).thenReturn(java.util.Optional.of(character(5L, "陆沉舟", 5, null)));
        service = newService(locationPort(List.of(location("集市摊位", "集市"))));

        var adj = service.resolveConflict(100L, "special:3", "沈砚秋",
                decision("去集市摊位买药", "集市摊位", 1), 1000L, false);

        assertTrue(adj.changed());
        assertEquals("rest", adj.decision().get("type"));
        assertTrue(String.valueOf(adj.decision().get("action")).contains("沈砚秋"),
                "有名字时要带人称，避免全项目共用「我在…」");
        assertTrue(adj.decision().containsKey("waitMinutes"));
    }

    /** 角色名缺失时等待句不拼「我」（历史实现拼「我」，导致十几个角色逐字同句）。 */
    @Test
    void waitActionOmitsPronounWhenNameMissing() {
        props.getCoordination().setSharedLocationCapacity(1);
        when(occupancyRepository.findByProjectIdAndResourceKeyAndStatusOrderByIdDesc(100L, "集市摊位", "active"))
                .thenReturn(List.of(occupancy("special:5", "陆沉舟", "集市摊位", 9000L)));
        when(occupancyRepository.findByProjectIdAndNpcRefAndStatusOrderByIdDesc(anyLong(), anyString(), anyString()))
                .thenReturn(List.of());
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(100L, 0)).thenReturn(List.of());
        when(characterRepository.findById(3L)).thenReturn(java.util.Optional.of(character(3L, "沈砚秋", 4, null)));
        when(characterRepository.findById(5L)).thenReturn(java.util.Optional.of(character(5L, "陆沉舟", 5, null)));

        var adj = service.resolveConflict(100L, "special:3", null,
                decision("去集市摊位买药", "集市摊位", 1), 1000L, false);

        String action = String.valueOf(adj.decision().get("action"));
        assertFalse(action.startsWith("我"), "无名字时不写第一人称：" + action);
        assertTrue(action.contains("稍候片刻"), action);
    }

    /** 关掉改道开关 → 回到纯等待旧语义（可回滚）。 */
    @Test
    void fallbackRedirectCanBeDisabled() {
        props.getCoordination().setSharedLocationCapacity(1);
        props.getCoordination().setFallbackRedirectEnabled(false);
        when(occupancyRepository.findByProjectIdAndResourceKeyAndStatusOrderByIdDesc(100L, "集市摊位", "active"))
                .thenReturn(List.of(occupancy("special:5", "陆沉舟", "集市摊位", 9000L)));
        when(occupancyRepository.findByProjectIdAndNpcRefAndStatusOrderByIdDesc(anyLong(), anyString(), anyString()))
                .thenReturn(List.of());
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(100L, 0)).thenReturn(List.of());
        when(characterRepository.findById(3L)).thenReturn(java.util.Optional.of(character(3L, "沈砚秋", 4, null)));
        when(characterRepository.findById(5L)).thenReturn(java.util.Optional.of(character(5L, "陆沉舟", 5, null)));
        service = newService(locationPort(List.of(location("河埠头", "码头"))));

        var adj = service.resolveConflict(100L, "special:3", "沈砚秋",
                decision("去集市摊位买药", "集市摊位", 1), 1000L, false);

        assertEquals("rest", adj.decision().get("type"), "开关关闭时不再改道");
    }

    // ==================== D1② 改道措辞（小时桶打散） ====================

    /**
     * 同一角色 + 同一被占目标 + 同一备选，跨游戏小时必须换说法。
     * <p>复验缺陷：12 游戏小时实跑中同一角色 6 次改道逐字重复同一句（改道率 31%，但一句话
     * 占了 6 条记忆）。备选目的地本身已按小时桶分散，措辞不跟着换 = 「地点变了、句子没变」。</p>
     */
    @Test
    void redirectWordingChangesAcrossGameHours() {
        java.util.Set<String> texts = new java.util.LinkedHashSet<>();
        for (long h = 0; h < 48; h++) {
            texts.add(ActionCoordinatorService.redirectAction("沈砚秋", "集市摊位", "河埠头", h));
        }
        assertTrue(texts.size() >= 3, "跨 48 个游戏小时至少 3 种说法，实际 " + texts.size() + " 种: " + texts);
        for (String t : texts) {
            assertFalse(t.contains("稍候片刻"), "改道措辞不得含占位句: " + t);
            assertTrue(t.startsWith("沈砚秋见集市摊位那边正忙，") && t.contains("河埠头"),
                    "措辞结构必须是「谁见哪儿忙 + 去备选」: " + t);
        }
        assertEquals(ActionCoordinatorService.redirectAction("沈砚秋", "集市摊位", "河埠头", 12L),
                ActionCoordinatorService.redirectAction("沈砚秋", "集市摊位", "河埠头", 12L),
                "同一小时桶内必须稳定（不会在一次行动里反复换说法）");
    }

    /** 角色名为空时不留悬空主语（「见集市摊位那边正忙」而不是「null见…」）。 */
    @Test
    void redirectWordingOmitsSubjectWhenNameMissing() {
        String t = ActionCoordinatorService.redirectAction("", "集市摊位", "河埠头", 7L);
        assertTrue(t.startsWith("见集市摊位那边正忙，"), "无名字时不能留悬空主语: " + t);
        assertFalse(t.contains("null"), t);
    }

    // ==================== 测试辅助：地点端口 ====================

    private com.holzyn.actor.shared.port.LocationQueryPort locationPort(
            List<com.holzyn.actor.shared.dto.WorldLocationView> locations) {
        return new com.holzyn.actor.shared.port.LocationQueryPort() {
            @Override
            public List<com.holzyn.actor.shared.dto.WorldLocationView> locationsOf(long projectId) {
                return locations;
            }

            @Override
            public com.holzyn.actor.shared.dto.WorldLocationView findById(long locationId) {
                return null;
            }

            @Override
            public long countOfProject(long projectId) {
                return locations.size();
            }

            @Override
            public List<com.holzyn.actor.shared.dto.WorldLocationView> search(long projectId,
                                                                              String keyword, int limit) {
                return List.of();
            }

            @Override
            public Long locationIdOf(long projectId, String freeText) {
                return null;
            }

            @Override
            public String canonicalLocationName(long projectId, String freeText) {
                return null;
            }
        };
    }

    private com.holzyn.actor.shared.dto.WorldLocationView location(String name, String type) {
        return new com.holzyn.actor.shared.dto.WorldLocationView(1L, name, type, null, 3, 0,
                null, null, null, null);
    }
}

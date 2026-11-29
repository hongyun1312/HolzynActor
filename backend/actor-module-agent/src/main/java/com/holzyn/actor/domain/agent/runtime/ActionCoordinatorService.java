/*
 * Copyright (c) 2026 HONGYUN
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package com.holzyn.actor.domain.agent.runtime;

import com.holzyn.actor.domain.agent.context.AgentCallContext;
import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.util.JsonUtil;
import com.holzyn.actor.shared.util.NpcRefs;
import com.holzyn.actor.domain.agent.runtime.entity.ActorConflictRecord;
import com.holzyn.actor.domain.agent.runtime.entity.ActorResourceOccupancy;
import com.holzyn.actor.domain.agent.runtime.repository.ActorConflictRecordRepository;
import com.holzyn.actor.domain.agent.runtime.repository.ActorResourceOccupancyRepository;
import com.holzyn.actor.shared.dto.CharacterProfileView;
import com.holzyn.actor.shared.dto.WorldLocationView;
import com.holzyn.actor.shared.port.ActionPlanPort;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.dto.AiUsageRecord;
import com.holzyn.actor.shared.dto.PromptVars;
import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.shared.port.LocationQueryPort;
import com.holzyn.actor.shared.port.PromptCatalog;
import com.holzyn.actor.shared.port.UsageMeter;
import com.holzyn.actor.shared.port.WorldClockReadPort;
import com.holzyn.actor.shared.dto.AiChatRequest;
import com.holzyn.actor.shared.dto.AiChatResult;
import com.holzyn.actor.shared.port.AiGateway;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 决策与协调 意图冲突检测与协商服务（，domain/agent/runtime）。
 * <p>职责：行动执行前检查
 * 目标对象/地点/资源是否被其他 NPC 占用——<ul>
 * <li><b>既有判定（零新表复用）</b>：① 同地点占用——其他特殊 NPC 的进行中计划
 * （actor_plan status=planned/executing）目标同地点；② 目标角色正忙——决策 target
 * 命中项目内特殊 NPC 名且其 current_activity 非空；</li>
 * <li><b>资源登记</b>：③ actor_resource_occupancy——行动目标命中地点性
 * 资源时登记占用（起止游戏秒），到期自动失效、换目标自动释放自身旧占用；</li>
 * </ul>
 * 冲突 → 按 <b>importance×urgency 优先级排序</b>，高者先执行（takeover 强占）；本方可让时
 * 预算内 LLM 二次协商（scene=negotiate，{@link #CODE_NEGOTIATE} 模板），失败回退确定性
 * 等待/改道兜底（fallback_wait/fallback_redirect）——全部落 {@code actor_conflict_record}。</p>
 * <p>AI 协商位置：AgentRuntime 决策循环（事务外，allowAi=true）——同步 AI 不进事务
 * （S4 教训：事务内同步 AI 拖死）；AgentActionService.execute 兜底路径（事务内，
 * allowAi=false，仅确定性处置）。后的决策带 {@link #COORDINATED_MARKER} 防重入。</p>
 */
@Slf4j
@Service
public class ActionCoordinatorService {

    /** 协商 AI 调用场景（trace/用量记账 scene=negotiate，对齐内置模板编码） */
    public static final String SCENE_NEGOTIATE = "negotiate";

    /** 协调标记（调整后的决策携带此键 → 不再二次检测，防递归调整） */
    public static final String COORDINATED_MARKER = "_coordinated";

    /** 冲突类型：同地点占用 */
    public static final String TYPE_LOCATION_OCCUPIED = "location_occupied";
    /** 冲突类型：目标角色正忙 */
    public static final String TYPE_OBJECT_BUSY = "object_busy";
    /** 冲突类型：资源占用 */
    public static final String TYPE_RESOURCE_OCCUPIED = "resource_occupied";

    /** 处置结果：强占 */
    public static final String RES_TAKEOVER = "takeover";
    /** 处置结果：协商（让步/等待/改道） */
    public static final String RES_NEGOTIATED = "negotiated";
    /** 处置结果：确定性等待兜底 */
    public static final String RES_FALLBACK_WAIT = "fallback_wait";
    /** 处置结果：确定性改道兜底 */
    public static final String RES_FALLBACK_REDIRECT = "fallback_redirect";

    /** 单个角色扫描进行中计划的上限（冲突判定只需最近几条；防长跑后全表搬进内存） */
    private static final int PLANS_SCAN_LIMIT = 20;

    private final ActorResourceOccupancyRepository occupancyRepository;
    private final ActorConflictRecordRepository conflictRepository;
    private final ActionPlanPort actionPlanPort;
    private final CharacterQueryPort characterQueryPort;
    private final RealtimeDecisionProperties realtimeProperties;
    private final AiGateway aiChatGateway;
    private final PromptCatalog promptTemplateService;
    private final UsageMeter usageLogService;
    private final BudgetGuard budgetGuard;
    private final IdentityPort currentUserProvider;
    private final ObjectMapper objectMapper;

    /** AI 强度闸门（协商 AI 预算外放行判定；null=未装配按全量放行） */
    @Autowired(required = false)
    private AiIntensityGate aiIntensityGate;

    /**
     * 决策模型 冲突仲裁判定（默认关场景；开启且采纳时优先，失败/升级回退 Qwen 协商；
     * 字段注入保持构造器不变，null=未装配[单测]直接走 Qwen）。
     *
     * <p>：原 {@code NegotiateJudge} 字段改走 {@code DecisionGatePort.judgeNegotiation}——
     * 判定实现类属于 decision 构件，智体域只认端口；{@code null}=未装配时行为不变。</p>
     */
    @Autowired(required = false)
    private com.holzyn.actor.shared.port.DecisionGatePort decisionJudge;

    /** 世界时钟（游戏秒回退；null=纯数据单测/未装配） */
    @Autowired(required = false)
    private WorldClockReadPort worldClockService;

    /**
     * 统一 AI 上下文注入器（协商属「角色视角」判定——AI 以我方角色视角决定让路/等待/改道，
     * 前置世界观简报 + 我方角色核心卡；null=未装配跳过注入，不影响原调用）
     */
    @Autowired(required = false)
    private com.holzyn.actor.domain.agent.context.AiContextInjector aiContextInjector;

    /**
     * 世界地点只读契约（让位兜底的「改道」需要备选目的地；null=未装配[单测] → 退回原地等待旧语义）。
     *
     * <p>构造器注入而非 {@code @Autowired} 字段：字段注入会被 ArchUnit R03 记成<b>新增违规</b>
     * （冻结库只减不增）；本类构造点只有 Spring 装配与一个测试，按约定改构造器。</p>
     */
    private final LocationQueryPort locationQueryPort;

    /**
     * 构造（Spring @Autowired 全量注入；测试可 mock）。
     */
    @Autowired
    public ActionCoordinatorService(ActorResourceOccupancyRepository occupancyRepository,
                                    ActorConflictRecordRepository conflictRepository,
                                    ActionPlanPort actionPlanPort,
                                    CharacterQueryPort characterQueryPort,
                                    RealtimeDecisionProperties realtimeProperties,
                                    AiGateway aiChatGateway,
                                    PromptCatalog promptTemplateService,
                                    UsageMeter usageLogService,
                                    BudgetGuard budgetGuard,
                                    IdentityPort currentUserProvider,
                                    ObjectMapper objectMapper,
                                    LocationQueryPort locationQueryPort) {
        this.occupancyRepository = occupancyRepository;
        this.conflictRepository = conflictRepository;
        this.actionPlanPort = actionPlanPort;
        this.characterQueryPort = characterQueryPort;
        this.realtimeProperties = realtimeProperties;
        this.aiChatGateway = aiChatGateway;
        this.promptTemplateService = promptTemplateService;
        this.usageLogService = usageLogService;
        this.budgetGuard = budgetGuard;
        this.currentUserProvider = currentUserProvider;
        this.objectMapper = objectMapper;
        this.locationQueryPort = locationQueryPort;
    }

    /**
     * 冲突检测与处置统一入口（行动执行前调用）。
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 行动角色引用（npc:{id}）
     *
     * @param npcName 行动角色名（可空）
     *
     * @param decision 决策 JSON 节点（type/action/target/urgency/duration/params）
     *
     * @param gameSecond 当前游戏秒（可空=世界时钟当前值）
     *
     * @param aiAllowed 是否允许 AI 协商（AgentRuntime 事务外=true；execute 事务内=false 仅确定性）
     *
     * @return 调整结果（changed=false 表示无需调整；decision()=调整后决策 Map，null=未调整）
     */
    public DecisionAdjust resolveConflict(Long projectId, String npcRef, String npcName,
                                          JsonNode decision, Long gameSecond, boolean aiAllowed) {
        if (!enabled() || projectId == null || npcRef == null || npcRef.isBlank()
                || decision == null || !decision.isObject()) {
            return DecisionAdjust.unchanged();
        }
        // 协调标记防重入：已协调过的决策不再二次检测（防协商调整后的行动再被拦）
        if (decision.has(COORDINATED_MARKER)) {
            return DecisionAdjust.unchanged();
        }
        try {
            String target = targetOf(decision);
            if (target == null || target.isBlank()) {
                return DecisionAdjust.unchanged(); // 无明确目标（驻地附近/无落点）不检测
            }
            Long nowSecond = gameSecond != null ? gameSecond : currentGameSecond(projectId);
            int myPriority = priority(projectId, npcRef, decision);

            // ① 既有判定：同地点被其他 NPC 进行中计划占用
            PlanOccupant planOccupant = planOccupant(projectId, npcRef, target);
            // ② 既有判定：目标角色正忙
            CharacterBusy busy = targetCharacterBusy(projectId, npcRef, target);
            // ③ 资源登记：该资源当前被其他 NPC 占用
            Occupant resourceOccupant = resourceOccupant(projectId, npcRef, target, nowSecond);

            // 冲突归并：优先资源占用 → 计划占用 → 目标角色忙（记录一种即可）
            String conflictType = null;
            String opponentRef = null;
            String opponentName = null;
            int opponentPriority = 0;
            if (resourceOccupant != null) {
                conflictType = TYPE_RESOURCE_OCCUPIED;
                opponentRef = resourceOccupant.ref();
                opponentName = resourceOccupant.name();
                opponentPriority = resourceOccupant.priority();
            } else if (planOccupant != null) {
                conflictType = TYPE_LOCATION_OCCUPIED;
                opponentRef = planOccupant.ref();
                opponentName = planOccupant.name();
                opponentPriority = planOccupant.priority();
            } else if (busy != null) {
                conflictType = TYPE_OBJECT_BUSY;
                opponentRef = busy.ref();
                opponentName = busy.name();
                opponentPriority = busy.priority();
            }

            if (conflictType == null) {
                // 无冲突 → 登记资源占用（地点性目标）并原样放行
                registerOccupancy(projectId, npcRef, npcName, target, nowSecond, decision);
                return DecisionAdjust.unchanged();
            }

            // 冲突 → 优先级排序：我方更高 → 强占（释放对方占用/登记自己）原样执行
            if (myPriority > opponentPriority) {
                releaseOpponent(resourceOccupant);
                registerOccupancy(projectId, npcRef, npcName, target, nowSecond, decision);
                record(projectId, npcRef, npcName, target, conflictType, opponentRef, opponentName,
                        myPriority, opponentPriority, RES_TAKEOVER, null,
                        decision.path("action").asText(""), decision.path("action").asText(""));
                log.info("[冲突协调] 我方优先级更高，强占资源: project={} ref={} 目标={} 优先级 {}>{}",
                        projectId, npcRef, target, myPriority, opponentPriority);
                return DecisionAdjust.unchanged();
            }

            // 本方可让 → AI 协商（预算内，AgentRuntime 事务外）或确定性兜底（等待/改道）
            Map<String, Object> negotiated = aiAllowed ? negotiate(projectId, npcRef, npcName,
                    opponentRef, opponentName, target, myPriority, opponentPriority, conflictType, decision) : null;
            Map<String, Object> adjusted;
            String resolution;
            if (negotiated != null) {
                adjusted = negotiated;
                resolution = RES_NEGOTIATED;
            } else {
                // 确定性兜底优先「改道」：有可用备选地点就走别的，实在无处可去才原地等待。
                // A1（实测驱动）：纯等待让一个聚落十几个人同屏做同一件事，是「世界不真实」的主因。
                Map<String, Object> redirect = redirectFallback(projectId, npcRef, npcName, target,
                        myPriority, decision, nowSecond);
                if (redirect != null) {
                    adjusted = redirect;
                    resolution = RES_FALLBACK_REDIRECT;
                } else {
                    adjusted = fallbackAdjust(target, npcName, myPriority, decision);
                    resolution = RES_FALLBACK_WAIT;
                }
            }
            record(projectId, npcRef, npcName, target, conflictType, opponentRef, opponentName,
                    myPriority, opponentPriority, resolution,
                    negotiated == null ? null : toJson(negotiated),
                    decision.path("action").asText(""),
                    String.valueOf(adjusted.getOrDefault("action", "")));
            log.info("[冲突协调] 冲突处置={}: project={} ref={} 目标={} 对手={}",
                    resolution, projectId, npcRef, target, opponentName);
            return new DecisionAdjust(true, adjusted);
        } catch (Exception e) {
            log.warn("[冲突协调] 冲突检测失败（原样放行）: ref={} : {}", npcRef, e.getMessage());
            return DecisionAdjust.unchanged();
        }
    }

    // ==================== 冲突检测（确定性） ====================

    /**
     * 资源占用判定（actor_resource_occupancy active 且未到期且占用者非本人）。
     *
     * <p><b>容纳人数</b>：地点不是独享资源。过去只要有人登记了同一地点，后来者一律判定「被占用」，
     * 于是一个聚落里十几个人的日常被压成同一句「…附近稍候片刻」。现在同一资源键在
     * {@code coordination.shared-location-capacity}（默认 3）人以内视为共处，超过才开始判冲突；
     * 容量配 1 即回到「独享」旧语义。</p>
     *
     * <p><b>为什么容量对「人」也生效</b>：资源键是自由文本（地点名/人名都可能），在这里区分
     * 「地点 vs 人」需要额外反查角色表，既多一次查库又容易与 {@link #targetCharacterBusy}
     * 的口径打架。真正需要「独占某人」的语义由 {@code targetCharacterBusy}（对方正忙即冲突）
     * 单独保证，本方法只负责「同一目标已有几个人在排队」的粗粒度让位。</p>
     */
    private Occupant resourceOccupant(Long projectId, String npcRef, String target, Long nowSecond) {
        if (!occupancyEnabled()) {
            return null;
        }
        String key = resourceKey(target);
        List<ActorResourceOccupancy> rows =
                occupancyRepository.findByProjectIdAndResourceKeyAndStatusOrderByIdDesc(projectId, key, "active");
        List<ActorResourceOccupancy> live = new ArrayList<>();
        for (ActorResourceOccupancy o : rows) {
            if (o.getNpcRef() != null && o.getNpcRef().equals(npcRef)) {
                continue; // 本人占用不算冲突
            }
            if (o.getUntilGameSecond() != null && nowSecond != null && o.getUntilGameSecond() < nowSecond) {
                continue; // 已到期自动失效
            }
            live.add(o);
        }
        if (live.size() < sharedCapacity()) {
            return null; // 地点尚有余量：共处不算冲突
        }
        ActorResourceOccupancy first = live.get(0);
        int priority = priorityOf(first.getNpcRef(), 3);
        return new Occupant(first.getNpcRef(), first.getNpcName(), priority, first);
    }

    /** 既有判定：同地点被其他 NPC 进行中计划占用（actor_plan status=planned/executing 目标同地点）。 */
    private PlanOccupant planOccupant(Long projectId, String npcRef, String target) {
        String key = resourceKey(target);
        // 长跑抓修：排除已故角色（死人无计划、不占用资源）；V1.2 M0 排除玩家（玩家无 NPC 计划）
        List<CharacterProfileView> chars = characterQueryPort.profilesOfProject(projectId)
                .stream().filter(ch -> ch != null && !ch.deceased() && !ch.player()).toList();
        List<PlanOccupant> matches = new ArrayList<>();
        for (CharacterProfileView ch : chars) {
            // ：npc:{id} 单前缀拼装统一走 NpcRefs.of（与调用方 npcRef 同口径比较，不再手写前缀字面量）
            String ref = NpcRefs.of(ch.characterId());
            if (ref == null || ref.equals(npcRef)) {
                continue;
            }
            List<String> plans = actionPlanPort.actionJsonOf(ch.characterId(),
                    List.of("planned", "executing"), PLANS_SCAN_LIMIT);
            for (String p : plans) {
                String pt = planTarget(p);
                if (pt != null && key.equals(resourceKey(pt))) {
                    matches.add(new PlanOccupant(ref, ch.name(), priorityOf(ref, 3)));
                    break;
                }
            }
        }
        // 同地点计划人数未超过容纳上限 → 视为同行/共处，不判冲突
        return matches.size() < sharedCapacity() ? null : matches.get(0);
    }

    /**
     * 同一地点允许的并行人数（{@code coordination.shared-location-capacity}，默认 3）。
     *
     * <p>取值口径：1 = 回到「地点独享」的旧语义；≥ 聚落人数 = 关闭地点冲突判定。默认 3 是按
     * 「广场/码头/铺面这类地点同时容纳三五个熟人」的常识取下限，避免把冲突机制整个关掉。</p>
     *
     * @return 容量（恒 ≥ 1）
     */
    private int sharedCapacity() {
        if (realtimeProperties == null || realtimeProperties.getCoordination() == null) {
            return 3;
        }
        int capacity = realtimeProperties.getCoordination().getSharedLocationCapacity();
        return capacity > 0 ? capacity : 3;
    }

    /** 既有判定：决策 target 命中项目内特殊 NPC 名且其 current_activity 非空（正忙）。 */
    private CharacterBusy targetCharacterBusy(Long projectId, String npcRef, String target) {
        // 长跑抓修：排除已故角色（死人不算「正忙」）；V1.2 M0 排除玩家（玩家忙闲不由 NPC 计划表达）
        List<CharacterProfileView> chars = characterQueryPort.profilesOfProject(projectId)
                .stream().filter(ch -> ch != null && !ch.deceased() && !ch.player()).toList();
        for (CharacterProfileView ch : chars) {
            if (ch.name() == null || ch.name().isBlank()) {
                continue;
            }
            // ：npc:{id} 单前缀拼装统一走 NpcRefs.of（与调用方 npcRef 同口径比较，不再手写前缀字面量）
            String ref = NpcRefs.of(ch.characterId());
            if (ref == null || ref.equals(npcRef)) {
                continue;
            }
            if (ch.name().trim().equals(target.trim())
                    || target.contains(ch.name().trim())) {
                boolean busy = ch.currentActivity() != null && !ch.currentActivity().isBlank();
                if (busy) {
                    return new CharacterBusy(ref, ch.name(), priorityOf(ref, 3));
                }
            }
        }
        return null;
    }

    // ==================== 资源登记 ====================

    /** 登记资源占用：先释放自身旧占用（换目标自动释放），再登记新占用（到期=开始+行动耗时，封顶）。 */
    private void registerOccupancy(Long projectId, String npcRef, String npcName, String target,
                                   Long nowSecond, JsonNode decision) {
        if (!occupancyEnabled()) {
            return;
        }
        String key = resourceKey(target);
        // 释放自身全部旧占用（换地点/改目标即释放）
        List<ActorResourceOccupancy> mine =
                occupancyRepository.findByProjectIdAndNpcRefAndStatusOrderByIdDesc(projectId, npcRef, "active");
        for (ActorResourceOccupancy old : mine) {
            old.setStatus("released");
            occupancyRepository.save(old);
        }
        long durationSec = Math.max(1, decision.path("duration").asInt(30)) * 60L;
        long maxSec = Math.max(1, occupancyMaxMinutes()) * 60L;
        long until = nowSecond == null ? Long.MAX_VALUE : nowSecond + Math.min(durationSec, maxSec);
        ActorResourceOccupancy occ = new ActorResourceOccupancy();
        occ.setProjectId(projectId);
        occ.setResourceKey(key);
        occ.setResourceName(abbreviate(target, 200));
        occ.setResourceType("location");
        occ.setNpcRef(npcRef);
        occ.setNpcName(npcName);
        occ.setSinceGameSecond(nowSecond);
        occ.setUntilGameSecond(nowSecond == null ? null : until);
        occ.setStatus("active");
        occupancyRepository.save(occ);
        log.debug("[冲突协调] 登记资源占用: project={} ref={} 资源={} 到={}", projectId, npcRef, key, until);
    }

    /** 强占路径释放对方占用（无则跳过）。 */
    private void releaseOpponent(Occupant opponent) {
        if (opponent == null || opponent.occupancy() == null) {
            return;
        }
        ActorResourceOccupancy occ = opponent.occupancy();
        occ.setStatus("released");
        occupancyRepository.save(occ);
        log.debug("[冲突协调] 强占释放对方占用: ref={} 资源={}", occ.getNpcRef(), occ.getResourceKey());
    }

    // ==================== AI 协商（scene=negotiate，预算门控） ====================

    /**
     * 冲突二次协商（预算内；AgentRuntime 事务外路径调用）：渲染 negotiate 模板 → AI 输出
     * {decision: proceed|wait|yield|redirect, action, target, reason} → 解析为调整后决策；
     * 预算不足/AI 失败/解析失败 → null（确定性兜底）。proceed=仍去（登记占用）；
     * wait=稍候再去；yield=放弃去该处；redirect=改道其他目标。
     */
    private Map<String, Object> negotiate(Long projectId, String npcRef, String npcName,
                                          String opponentRef, String opponentName, String target,
                                          int myPriority, int opponentPriority, String conflictType,
                                          JsonNode decision) {
        if (realtimeProperties == null || realtimeProperties.getCoordination() == null
                || !realtimeProperties.getCoordination().isNegotiateAiEnabled()) {
            return null;
        }
        // 预算门控（与决策循环同窗口；AI 强度 programmatic 档不放行 AI）
        boolean aiAllowed = aiIntensityGate == null || aiIntensityGate.allowsAi(projectId);
        if (!aiAllowed || !budgetGuard.tryConsume(projectId)) {
            return null;
        }
        try {
            Long userId = currentUserProvider == null ? 1L : currentUserProvider.currentUserId();
            String opponentNameText = (opponentName == null || opponentName.isBlank()) ? "对方" : opponentName;
            String myIntent = decision.path("action").asText("");
            // ：决策模型 冲突仲裁优先（默认关场景；采纳即用，否则回退 Qwen 协商）
            if (decisionJudge != null) {
                try {
                    String stateText = "我（" + (npcName == null || npcName.isBlank() ? "该角色" : npcName)
                            + "）想去" + target + "（意图：" + abbreviate(myIntent, 120)
                            + "，紧要程度 " + myPriority + "），但" + opponentNameText + "也在使用/要去那里"
                            + "（紧要程度 " + opponentPriority + "，意图："
                            + abbreviate(opponentIntent(projectId, opponentRef, conflictType, target), 120) + "）。";
                    String chosen = decisionJudge.judgeNegotiation(projectId,
                            com.holzyn.actor.shared.util.NpcRefs.idOf(npcRef), stateText);
                    if (chosen != null) {
                        Map<String, Object> adjusted = decisionAdjusted(chosen, npcName, target, decision);
                        if (adjusted != null) {
                            log.info("[冲突协调] 决策模型 仲裁：ref={} → {}（目标 {}）", npcRef, chosen, target);
                        }
                        return adjusted; // proceed → null（原样执行放行）
                    }
                } catch (Exception e) {
                    log.warn("[冲突协调] 决策模型 仲裁异常（回退 Qwen 协商）: ref={} : {}", npcRef, e.getMessage());
                }
            }
            Map<String, Object> ph = new LinkedHashMap<>();
            ph.put("my_name", npcName == null || npcName.isBlank() ? "我" : npcName);
            ph.put("my_intent", abbreviate(myIntent, 120));
            ph.put("opponent_name", opponentNameText);
            ph.put("opponent_intent", opponentIntent(projectId, opponentRef, conflictType, target));
            ph.put("resource_name", target);
            ph.put("my_priority", myPriority);
            ph.put("opponent_priority", opponentPriority);
            String prompt = promptTemplateService.render(userId, projectId, CODE_NEGOTIATE(),
                PromptVars.fromMap(ph));
            // 上下文注入（2026-10-07）：协商属「角色视角」判定——AI 以我方角色视角决定
            // 让路/等待/改道，前置世界观简报 + 我方角色核心卡（未装配/失败零阻断；
            // 决策模型 仲裁路径已由 DecisionGate 统一富化）
            String injected = aiContextInjector == null ? ""
                    : aiContextInjector.compose(projectId, npcRef);
            String finalPrompt = injected.isBlank() ? prompt : injected + "\n\n" + prompt;
            AiChatRequest req = new AiChatRequest(null, List.of(
                    new AiChatRequest.ChatMessage("system", "你只输出严格的 JSON，不输出任何其他文字。"),
                    new AiChatRequest.ChatMessage("user", finalPrompt)),
                    0.7, realtimeProperties.getCoordination().getNegotiateMaxTokens(), true);
            // trace 包裹（scene=negotiate；与既有 AI 调用埋点一致）
            long startMs = System.currentTimeMillis();
            AiChatResult result = AgentCallContext.run(
                    SCENE_NEGOTIATE, null, () -> aiChatGateway.chatCompletion(userId, projectId, null, req));
            usageLogService.record(new AiUsageRecord(userId, projectId, null, result.providerId(),
                    result.model(), SCENE_NEGOTIATE, result.promptTokens(), result.completionTokens(),
                    result.cacheHitTokens(), result.cacheMissTokens(),
                    (int) (System.currentTimeMillis() - startMs)));
            String json = JsonUtil.extractJson(result.content());
            if (json == null) {
                throw new BizException("AI 未返回有效 JSON");
            }
            return applyNegotiation(objectMapper.readTree(json), npcName, target, decision);
        } catch (Exception e) {
            log.warn("[冲突协调] 协商 AI 失败（确定性兜底）: ref={} : {}", npcRef, e.getMessage());
            return null;
        }
    }

    /**
     * 决策模型 仲裁选择 → 调整后决策（proceed=null 放行 / wait / yield / redirect；
     * 语义与 {@link #applyNegotiation} 各分支对齐，动作文本用 决策模型 版默认措辞）。
     */
    private Map<String, Object> decisionAdjusted(String chosen, String npcName, String target,
                                                JsonNode decision) {
        String who = npcName == null || npcName.isBlank() ? "我" : npcName;
        switch (chosen) {
            case "proceed" -> {
                return null; // 仍去：原样执行（调用方放行并登记占用）
            }
            case "wait" -> {
                Map<String, Object> adjusted = new LinkedHashMap<>();
                adjusted.put("type", "rest");
                adjusted.put("action", waitAction(who, target));
                adjusted.put("target", decision.path("target").asText(""));
                adjusted.put("reason", "对方正在使用" + target + "（决策模型 仲裁：稍候再去）");
                adjusted.put("urgency", decision.path("urgency").asInt(3));
                adjusted.put("duration", decision.path("duration").asInt(30));
                adjusted.put("params", Map.of("move", Map.of("to", target)));
                adjusted.put("waitMinutes", fallbackWaitGameMinutes());
                adjusted.put(COORDINATED_MARKER, true);
                return adjusted;
            }
            case "yield" -> {
                Map<String, Object> adjusted = new LinkedHashMap<>();
                adjusted.put("type", "custom");
                adjusted.put("action", who + "改做别的事，暂不前往" + target);
                adjusted.put("target", "驻地附近");
                adjusted.put("reason", "把" + target + "让给对方（决策模型 仲裁）");
                adjusted.put("urgency", decision.path("urgency").asInt(3));
                adjusted.put("duration", decision.path("duration").asInt(30));
                adjusted.put("params", Map.of());
                adjusted.put(COORDINATED_MARKER, true);
                return adjusted;
            }
            case "redirect" -> {
                Map<String, Object> adjusted = new LinkedHashMap<>();
                adjusted.put("type", "move");
                adjusted.put("action", who + "改去别处");
                adjusted.put("target", "驻地附近");
                adjusted.put("reason", target + "被占用，改去他处（决策模型 仲裁）");
                adjusted.put("urgency", decision.path("urgency").asInt(3));
                adjusted.put("duration", decision.path("duration").asInt(30));
                adjusted.put("params", Map.of());
                adjusted.put(COORDINATED_MARKER, true);
                return adjusted;
            }
            default -> {
                return null; // 非法选择：确定性兜底
            }
        }
    }

    /** 协商输出 → 调整后决策（decision=proceed/wait/yield/redirect；非法/缺失回退 null）。 */
    private Map<String, Object> applyNegotiation(JsonNode node, String npcName, String target,
                                                 JsonNode decision) {        if (node == null || !node.isObject()) {
            return null;
        }
        String choice = node.path("decision").asText("").trim().toLowerCase();
        String action = node.path("action").asText("");
        String newTarget = node.path("target").asText("");
        String reason = node.path("reason").asText("");
        Map<String, Object> adjusted = new LinkedHashMap<>();
        String who = npcName == null || npcName.isBlank() ? "我" : npcName;
        switch (choice) {
            case "proceed" -> {
                return null; // 仍去：原样执行（调用方放行并登记占用）
            }
            case "wait" -> {
                adjusted.put("type", "rest");
                adjusted.put("action", action.isBlank() ? waitAction(who, target) : action);
                adjusted.put("target", decision.path("target").asText(""));
                adjusted.put("reason", reason.isBlank() ? "对方正在使用" + target + "，我稍候再去" : reason);
                adjusted.put("urgency", decision.path("urgency").asInt(3));
                adjusted.put("duration", decision.path("duration").asInt(30));
                adjusted.put("params", Map.of("move", Map.of("to", target)));
                // 等待语义 → 等待类计划（到点重新决策；AgentRuntime 据此排期，非立即执行）
                adjusted.put("waitMinutes", fallbackWaitGameMinutes());
            }
            case "yield" -> {
                adjusted.put("type", "custom");
                adjusted.put("action", action.isBlank() ? who + "改做别的事，暂不前往" + target : action);
                adjusted.put("target", newTarget.isBlank() ? "驻地附近" : newTarget);
                adjusted.put("reason", reason.isBlank() ? "把" + target + "让给对方" : reason);
                adjusted.put("urgency", decision.path("urgency").asInt(3));
                adjusted.put("duration", decision.path("duration").asInt(30));
                adjusted.put("params", Map.of());
            }
            case "redirect" -> {
                adjusted.put("type", "move");
                adjusted.put("action", action.isBlank() ? who + "改去别处" : action);
                adjusted.put("target", newTarget.isBlank() ? "驻地附近" : newTarget);
                adjusted.put("reason", reason.isBlank() ? target + "被占用，改去他处" : reason);
                adjusted.put("urgency", decision.path("urgency").asInt(3));
                adjusted.put("duration", decision.path("duration").asInt(30));
                adjusted.put("params", newTarget.isBlank() ? Map.of() : Map.of("move", Map.of("to", newTarget)));
            }
            default -> {
                return null; // 非法选择：确定性兜底
            }
        }
        adjusted.put(COORDINATED_MARKER, true);
        return adjusted;
    }

    /**
     * 确定性兜底之「等待」：实在无处可改道时才走（带 waitMinutes → 等待类计划排期，到点重新决策）。
     *
     * <p><b>为什么沿用原决策的 duration/urgency</b>：原实现把 {@code duration} 写死 30，
     * 于是「去米行买粮被挡下」在日志里变成「休息 30 分钟」，与角色当刻的意图脱节。</p>
     *
     * <p><b>为什么 {@code npcName} 为空时不拼「我」</b>：{@code AgentActionService.execute}
     * 的直达执行路径拿不到角色名，历史实现退化成「我」，结果是同一句
     * 「我在〈地名〉附近稍候片刻，稍后再去」被全项目十几个角色共用（实测占世界 B 全部行动的
     * 25.9%，且不同角色逐字相同）。缺名时改为无主语写法，宁可少一个人称，也不要制造复读。</p>
     */
    private Map<String, Object> fallbackAdjust(String target, String npcName, int priority,
                                               JsonNode decision) {
        String who = npcName == null ? "" : npcName.trim();
        Map<String, Object> adjusted = new LinkedHashMap<>();
        adjusted.put("type", "rest");
        adjusted.put("action", waitAction(who, target));
        adjusted.put("target", target);
        adjusted.put("reason", "目标地点被其他 NPC 占用（优先级低于对方），确定性兜底：等待");
        adjusted.put("urgency", Math.max(1, Math.min(5, priority)));
        adjusted.put("duration", decision == null ? 30 : Math.max(1, decision.path("duration").asInt(30)));
        adjusted.put("params", Map.of("move", Map.of("to", target)));
        adjusted.put("waitMinutes", fallbackWaitGameMinutes());
        adjusted.put(COORDINATED_MARKER, true);
        return adjusted;
    }

    /**
     * 确定性兜底之「改道」（A1）：目标被占满时，从项目地点里挑一个还有余量的备选，改做别的事。
     *
     * <p><b>为什么这是主路径而不是锦上添花</b>：实测（世界 A/B/B+ 三轮）让位兜底占全部行动的
     * 38–43%，而兜底的产物只有一句「…附近稍候片刻」——一个聚落十几个人同屏做同一件事，
     * 是「世界不真实」的主因；把兜底从「原地等」改成「换个地方做事」，是从行为层面而不是
     * 措辞层面消解同质化。</p>
     *
     * <p><b>为什么可能返回 {@code null}</b>：项目没有地点、备选全部占满、未装配地点端口、
     * 开关关闭、读取失败——任一成立就退回原地等待。改道是「能用就用」，不是新的失败点。</p>
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 角色引用（决策稳定选中用；可空）
     *
     * @param npcName 角色名（措辞用；可空）
     *
     * @param target 被占用的原目标
     *
     * @param priority 优先级（取 importance×urgency，落库前夹到 1~5）
     *
     * @param decision 原决策（沿用 duration）
     *
     * @param nowSecond 当前游戏秒（占用到期判定 + 小时桶散列；可空）
     *
     * @return 改道后的决策；无处可去时 {@code null}
     */
    private Map<String, Object> redirectFallback(Long projectId, String npcRef, String npcName,
                                                 String target, int priority, JsonNode decision,
                                                 Long nowSecond) {
        if (!fallbackRedirectEnabled()) {
            return null;
        }
        String alt = alternativeTarget(projectId, npcRef, npcName, target, nowSecond);
        if (alt == null || alt.isBlank()) {
            return null;
        }
        String who = npcName == null ? "" : npcName.trim();
        Map<String, Object> adjusted = new LinkedHashMap<>();
        adjusted.put("type", "move");
        adjusted.put("action", redirectAction(who, target, alt, nowSecond == null ? 0L : nowSecond / 3600L));
        adjusted.put("target", alt);
        adjusted.put("reason", target + "被占用，确定性兜底：改道去" + alt);
        adjusted.put("urgency", Math.max(1, Math.min(5, priority)));
        adjusted.put("duration", decision == null ? 30 : Math.max(1, decision.path("duration").asInt(30)));
        adjusted.put("params", Map.of("move", Map.of("to", alt)));
        adjusted.put(COORDINATED_MARKER, true);
        return adjusted;
    }

    /**
     * 挑一个可用备选目的地：优先同类型地点（「米行被占 → 去另一处买卖的地方」），
     * 排除原目标本身、别名（含包含关系）、以及已经占满的地点。
     *
     * <p>选择是<b>确定性散列</b>（角色名 + 原目标 + 游戏小时桶）：同一角色同一小时不会在两个
     * 备选之间来回跳，不同角色自然分散到不同去处。</p>
     */
    private String alternativeTarget(Long projectId, String npcRef, String npcName, String target,
                                     Long nowSecond) {
        if (locationQueryPort == null || projectId == null) {
            return null;
        }
        List<WorldLocationView> all;
        try {
            all = locationQueryPort.locationsOf(projectId);
        } catch (Exception e) {
            log.debug("[冲突协调] 读取项目地点失败（不启用改道）: project={} : {}", projectId, e.getMessage());
            return null;
        }
        if (all == null || all.isEmpty()) {
            return null;
        }
        String key = resourceKey(target);
        if (key.isEmpty()) {
            return null;
        }
        String wantedType = null;
        for (WorldLocationView loc : all) {
            if (loc != null && loc.name() != null && samePlace(resourceKey(loc.name()), key)) {
                wantedType = loc.type();
                break;
            }
        }
        List<WorldLocationView> sameType = new ArrayList<>();
        List<WorldLocationView> anyType = new ArrayList<>();
        for (WorldLocationView loc : all) {
            if (loc == null || loc.name() == null || loc.name().isBlank()) {
                continue;
            }
            String k = resourceKey(loc.name());
            if (k.isEmpty() || samePlace(k, key) || occupiedBy(projectId, k, nowSecond)) {
                continue;
            }
            if (wantedType != null && !wantedType.isBlank() && wantedType.equalsIgnoreCase(loc.type())) {
                sameType.add(loc);
            } else {
                anyType.add(loc);
            }
        }
        List<WorldLocationView> pool = sameType.isEmpty() ? anyType : sameType;
        if (pool.isEmpty()) {
            return null;
        }
        String salt = (npcRef == null ? "" : npcRef) + "|" + (npcName == null ? "" : npcName)
                + "|" + key + "|" + (nowSecond == null ? 0L : nowSecond / 3600L);
        int idx = Math.floorMod(salt.hashCode(), pool.size());
        return pool.get(idx).name();
    }

    /** 两个资源键是否指同一处（完全相等，或一方含另一方且短名 ≥2 字——「米行」与「米行门口」）。 */
    static boolean samePlace(String a, String b) {
        if (a == null || b == null) {
            return false;
        }
        if (a.equals(b)) {
            return true;
        }
        return a.length() >= 2 && b.length() >= 2 && (a.contains(b) || b.contains(a));
    }

    /** 该资源键当前是否已被占满（活跃占用数达到共享容量）。 */
    private boolean occupiedBy(Long projectId, String key, Long nowSecond) {
        if (!occupancyEnabled()) {
            return false;
        }
        List<ActorResourceOccupancy> rows = occupancyRepository
                .findByProjectIdAndResourceKeyAndStatusOrderByIdDesc(projectId, key, "active");
        int live = 0;
        for (ActorResourceOccupancy o : rows) {
            if (o.getUntilGameSecond() != null && nowSecond != null && o.getUntilGameSecond() < nowSecond) {
                continue;
            }
            live++;
        }
        return live >= sharedCapacity();
    }

    /**
     * 改道措辞（确定性 5 变体，<b>必不含「稍候片刻」</b>）。
     *
     * <p>为什么必须不含：{@code ActionTexts.isRoutineTemplate} 靠「稍候片刻」识别系统占位句，
     * 改道是真实行动，若沿用等待措辞会被记忆层当成兜底句丢弃，等于白改。</p>
     *
     * <p><b>为什么散列里要带游戏小时桶</b>（D1② 复验缺陷）：只按「谁 + 原目标 + 备选」散列时，
     * 同一个角色去同一个被占目标的措辞<b>恒定不变</b>——12 游戏小时实测中，同一角色 6 次改道
     * 逐字重复同一句（改道率 31%，但一句话占了 6 条记忆）。备选目的地本身已按小时桶分散，
     * 措辞不跟上的结果是「地点变了、句子没变」。加小时桶后同一角色同一小时内仍然稳定
     * （不会在一次行动里反复换说法），跨小时自然换句。</p>
     *
     * @param who 角色名（可空，空则省略主语）
     *
     * @param target 被占用的原目标
     *
     * @param alt 备选目的地
     *
     * @param hourBucket 游戏小时桶（{@code gameSecond / 3600}）
     *
     * @return 改道行动文本
     */
    static String redirectAction(String who, String target, String alt, long hourBucket) {
        String move = switch (Math.floorMod((who + "|" + target + "|" + alt).hashCode()
                + (int) Math.floorMod(hourBucket, 1_000_003L), 5)) {
            case 1 -> "绕到" + alt + "去";
            case 2 -> "干脆往" + alt + "走一趟";
            case 3 -> "掉头往" + alt + "去";
            case 4 -> "索性先去" + alt;
            default -> "先往" + alt + "去";
        };
        return (who == null || who.isBlank() ? "" : who) + "见" + target + "那边正忙，" + move;
    }

    /**
     * 「让位等待」的行动措辞（确定性多变体）。
     *
     * <p><b>为什么要变体</b>：全部角色共用一句「…附近稍候片刻，稍后再去」时，日志与记忆里
     * 十几个人的等待是同一句话，读起来像系统广播。按「谁 + 哪儿」散列选一种说法，
     * 同一个人同一地点保持稳定（不会每次决策换一句话），不同人/不同地点自然不同。</p>
     *
     * <p><b>为什么每个变体都保留「稍候片刻」</b>：{@code ActionTexts.isRoutineTemplate}
     * 靠这个词识别系统占位句，变体丢掉它就会让等待句被当成角色经历沉淀进长期记忆。</p>
     *
     * <p><b>为什么不说「有人占着」</b>：被占用的资源既可能是地点（「半月港」）也可能是
     * 某个人（「白砚」），拼成「见白砚有人占着」就是病句。变体一律用「那边正忙」这类
     * 对人对地都读得通的写法。</p>
     *
     * @param who 角色名（<b>可空</b>：为空时不拼人称，避免「我在…」被全项目共用）
     *
     * @param target 目标（地点或人，非空）
     *
     * @return 行动文本
     */
    private static String waitAction(String who, String target) {
        String t = target == null || target.isBlank() ? "那儿" : target.trim();
        String base = t.endsWith("附近") || t.endsWith("边上") || t.endsWith("旁边")
                || t.endsWith("那边") || t.endsWith("这儿") ? t : t + "附近";
        // 变体数从 5 提到 10：地点被占用的概率高时，5 个桶在十几个人里必然撞车（实测同一句
        // 「把袖口紧了紧」占到全部行动的 18.8%）。桶变多只是让撞车变稀，不改判定语义。
        String tail = switch (Math.floorMod((who + "|" + t).hashCode(), 10)) {
            case 1 -> "，等人腾出手来";
            case 2 -> "，先理一理手边的杂事";
            case 3 -> "，顺便看看动静";
            case 4 -> "，把袖口紧了紧";
            case 5 -> "，在檐下站一站";
            case 6 -> "，跟熟人搭两句话";
            case 7 -> "，把手里的东西归置归置";
            case 8 -> "，看一眼前头的动静";
            case 9 -> "，等前头的人散了";
            default -> "，稍后再去";
        };
        return (who == null || who.isBlank() ? "" : who) + "在" + base + "稍候片刻" + tail;
    }

    /** 确定性兜底等待时长（游戏分钟；配置缺失回退 20）。 */
    private int fallbackWaitGameMinutes() {
        if (realtimeProperties == null || realtimeProperties.getCoordination() == null) {
            return 20;
        }
        return realtimeProperties.getCoordination().getFallbackWaitGameMinutes();
    }

    /** 让位兜底是否优先改道（配置缺失回退 true——「等」是最后手段，不是默认手段）。 */
    private boolean fallbackRedirectEnabled() {
        if (realtimeProperties == null || realtimeProperties.getCoordination() == null) {
            return true;
        }
        return realtimeProperties.getCoordination().isFallbackRedirectEnabled();
    }

    // ==================== 记录（actor_conflict_record） ====================

    private void record(Long projectId, String npcRef, String npcName, String target, String conflictType,
                        String opponentRef, String opponentName, int myPriority, int opponentPriority,
                        String resolution, String negotiateJson, String actionBefore, String actionAfter) {
        try {
            ActorConflictRecord rec = new ActorConflictRecord();
            rec.setProjectId(projectId);
            rec.setGameSecond(currentGameSecond(projectId));
            rec.setNpcRef(npcRef);
            rec.setNpcName(npcName);
            rec.setResourceKey(abbreviate(resourceKey(target), 200));
            rec.setResourceName(abbreviate(target, 200));
            rec.setConflictType(conflictType);
            rec.setOpponentRef(opponentRef);
            rec.setOpponentName(opponentName);
            rec.setMyPriority(myPriority);
            rec.setOpponentPriority(opponentPriority);
            rec.setResolution(resolution);
            rec.setNegotiateJson(negotiateJson);
            rec.setActionBefore(abbreviate(actionBefore, 400));
            rec.setActionAfter(abbreviate(actionAfter, 400));
            conflictRepository.save(rec);
        } catch (Exception e) {
            log.warn("[冲突协调] 冲突记录失败（不影响行动主流程）: ref={} : {}", npcRef, e.getMessage());
        }
    }

    // ==================== 查询（调试/冒烟） ====================

    /** 冲突记录列表（按角色过滤；角色空=全项目；limit 截断）。 */
    public List<ActorConflictRecord> listConflicts(Long projectId, String npcRef, Integer limit) {
        List<ActorConflictRecord> all = npcRef == null || npcRef.isBlank()
                ? conflictRepository.findByProjectIdOrderByIdDesc(projectId)
                : conflictRepository.findByProjectIdAndNpcRefOrderByIdDesc(projectId, npcRef);
        if (limit != null && limit > 0 && all.size() > limit) {
            return all.subList(0, limit);
        }
        return all;
    }

    /** 资源占用列表（全项目；active 优先）。 */
    public List<ActorResourceOccupancy> listOccupancy(Long projectId, Integer limit) {
        List<ActorResourceOccupancy> all = occupancyRepository.findByProjectIdOrderByIdDesc(projectId);
        if (limit != null && limit > 0 && all.size() > limit) {
            return all.subList(0, limit);
        }
        return all;
    }

    // ==================== 私有辅助 ====================

    /** 优先级（我方=角色重要度 × 决策 urgency）。 */
    private int priority(Long projectId, String npcRef, JsonNode decision) {
        int importance = importanceOf(npcRef);
        int urgency = decision == null ? 3 : Math.max(1, Math.min(5, decision.path("urgency").asInt(3)));
        return importance * urgency;
    }

    /** 角色重要度（查询失败回退 3）。 */
    private int importanceOf(String npcRef) {
        try {
            // ：npc:{id} 不再编码类型，此处按意图 A 处理——引用能解析成 actor_profile 行即可读
            // 重要度（special/common 都成立），解析主键统一走 NpcRefs.idOf；null 保持既有「回退 3」语义
            Long id = NpcRefs.idOf(npcRef);
            if (id != null) {
                CharacterProfileView ch = characterQueryPort.profileOf(id);
                return ch == null || ch.importance() == null ? 3 : Math.max(1, ch.importance());
            }
        } catch (Exception ignored) {
            // 查询失败回退默认
        }
        return 3;
    }

    /** 对手优先级（重要度 × 3 缺省；资源占用者可读其行动 urgency——当前用缺省 3）。 */
    private int priorityOf(String npcRef, int urgency) {
        return importanceOf(npcRef) * Math.max(1, Math.min(5, urgency));
    }

    /** 决策目标地点（params.move.to 优先，其次 target）。 */
    private static String targetOf(JsonNode decision) {
        String move = decision.path("params").path("move").path("to").asText("");
        return move.isBlank() ? decision.path("target").asText("") : move;
    }

    /** 计划行动 JSON 的目标（解析失败返回空）。 */
    private String planTarget(String actionJson) {
        if (actionJson == null || actionJson.isBlank()) {
            return "";
        }
        try {
            JsonNode n = objectMapper.readTree(actionJson);
            return targetOf(n);
        } catch (Exception e) {
            return "";
        }
    }

    /** 协商提示中的对手意图（按冲突类型生成描述）。 */
    private String opponentIntent(Long projectId, String opponentRef, String conflictType, String target) {
        if (TYPE_RESOURCE_OCCUPIED.equals(conflictType) || TYPE_LOCATION_OCCUPIED.equals(conflictType)) {
            List<ActorResourceOccupancy> rows = opponentRef == null ? List.of()
                    : occupancyRepository.findByProjectIdAndNpcRefAndStatusOrderByIdDesc(projectId, opponentRef, "active");
            if (!rows.isEmpty()) {
                return "正在" + rows.get(0).getResourceName() + "（占用中）";
            }
            return "正在使用" + target;
        }
        return "正在忙（当前有活动）";
    }

    /** 资源键归一化（trim + 小写；null/空白回退原样）。 */
    static String resourceKey(String target) {
        return target == null ? "" : target.trim().toLowerCase();
    }

    /** 当前游戏秒（世界时钟引擎推进位置；失败/未装配返回 null）。 */
    private Long currentGameSecond(Long projectId) {
        try {
            return worldClockService == null ? null : worldClockService.currentEngineGameSecond(projectId);
        } catch (Exception e) {
            return null;
        }
    }

    /** 冲突检测总开关。 */
    private boolean enabled() {
        return realtimeProperties == null || realtimeProperties.getCoordination() == null
                || realtimeProperties.getCoordination().isConflictDetectEnabled();
    }

    /** 资源登记开关。 */
    private boolean occupancyEnabled() {
        return realtimeProperties == null || realtimeProperties.getCoordination() == null
                || realtimeProperties.getCoordination().isOccupancyEnabled();
    }

    /** 占用时长上限（游戏分钟）。 */
    private int occupancyMaxMinutes() {
        if (realtimeProperties == null || realtimeProperties.getCoordination() == null) {
            return 120;
        }
        return realtimeProperties.getCoordination().getOccupancyMaxGameMinutes();
    }

    /** negotiate 模板编码（PromptTemplateService 常量）。 */
    private String CODE_NEGOTIATE() {
        return "negotiate";
    }

    /** Map → JSON（失败回退 "{}"）。 */
    private String toJson(Map<String, Object> map) {
        try {
            return objectMapper.writeValueAsString(map);
        } catch (Exception e) {
            return "{}";
        }
    }

    /** 文本摘要（超长截断；null 回退空串）。 */
    static String abbreviate(String s, int max) {
        if (s == null) {
            return "";
        }
        String t = s.trim();
        if (t.length() <= max) {
            return t;
        }
        return t.substring(0, max) + "…";
    }

    /** 冲突处置结果（不可变）。 */
    public record DecisionAdjust(boolean changed, Map<String, Object> decision) {
        static DecisionAdjust unchanged() {
            return new DecisionAdjust(false, null);
        }
    }

    /** 资源占用对手信息。 */
    record Occupant(String ref, String name, int priority, ActorResourceOccupancy occupancy) {
    }

    /** 计划占用对手信息。 */
    record PlanOccupant(String ref, String name, int priority) {
    }

    /** 目标角色正忙信息。 */
    record CharacterBusy(String ref, String name, int priority) {
    }
}

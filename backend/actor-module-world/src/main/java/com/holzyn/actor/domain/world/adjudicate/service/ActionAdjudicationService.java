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

package com.holzyn.actor.domain.world.adjudicate.service;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import com.holzyn.actor.shared.util.NpcRefs;
import com.holzyn.actor.shared.port.agent.ActionExecutionPort;
import com.holzyn.actor.shared.dto.item.CraftFacilityView;
import com.holzyn.actor.shared.dto.item.CraftRecipeView;
import com.holzyn.actor.shared.util.EquipmentSlot;
import com.holzyn.actor.shared.dto.item.EquipmentView;
import com.holzyn.actor.shared.dto.item.ItemView;
import com.holzyn.actor.shared.dto.item.MarketQuote;
import com.holzyn.actor.shared.port.item.CraftPort;
import com.holzyn.actor.shared.port.item.EquipmentPort;
import com.holzyn.actor.shared.port.item.InventoryPort;
import com.holzyn.actor.shared.port.item.ItemPolicyPort;
import com.holzyn.actor.shared.port.item.MarketPort;
import com.holzyn.actor.shared.util.ItemAvailability;
import com.holzyn.actor.shared.dto.agent.ActionPlanView;
import com.holzyn.actor.shared.dto.agent.ActionResolved;
import com.holzyn.actor.shared.dto.character.CharacterProfileView;
import com.holzyn.actor.shared.dto.character.CharacterRelationView;
import com.holzyn.actor.shared.dto.character.NpcStateView;
import com.holzyn.actor.shared.port.agent.ActionPlanPort;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.port.character.NpcStatePort;
import com.holzyn.actor.domain.world.adjudicate.model.ActionIntent;
import com.holzyn.actor.domain.world.adjudicate.model.ActionVerdict;
import com.holzyn.actor.domain.world.adjudicate.model.AdjudicationContext;
import com.holzyn.actor.domain.world.adjudicate.model.IntentKind;
import com.holzyn.actor.domain.world.adjudicate.model.Verdict;
import com.holzyn.actor.domain.world.config.WorldLoopProperties;
import com.holzyn.actor.domain.world.effect.model.EffectApplyException;
import com.holzyn.actor.domain.world.entity.ActorWorldLocation;
import com.holzyn.actor.domain.world.fact.entity.ActorWorldFact;
import com.holzyn.actor.domain.world.fact.service.WorldFactQuery;
import com.holzyn.actor.domain.world.repository.WorldLocationRepository;
import com.holzyn.actor.domain.world.service.WorldClockService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * 行动裁决入口（V1.2 §4.7 A14/A15）。
 *
 * <p><b>事务边界</b>：本类<b>不加 {@code @Transactional}</b>——先做确定性规则，必要时在事务外调一次
 * AI，最后才进入 {@link ActionExecutionPort#executeWithVerdictById} 的事务。这样 H2 行锁不会跨 AI 时长。</p>
 *
 * <p><b>开关等价</b>：{@code holzyn.actor.world-loop.enabled=false} 或
 * {@code adjudicate.enabled=false} 时直接走旧 {@link ActionExecutionPort#executeById} 透传：
 * 不读裁决上下文、不写 verdict/reason/effects/event_id，行为与 之前逐字节一致。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ActionAdjudicationService {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** 低重要度 UNSURE 的放行原因码（不调 AI）。 */
    static final String LOW_IMPORTANCE_PASS = "LOW_IMPORTANCE_PASS";

    /** 角色档案只读面（行动者/目标解析；起不再直接持有 npc 仓储） */
    private final CharacterQueryPort characterQueryPort;

    /** 角色状态端口（目标健康/行动者精力） */
    private final NpcStatePort npcStatePort;

    /** 行动计划只读面（裁决只拿视图，不拿实体） */
    private final ActionPlanPort actionPlanPort;

    @Autowired(required = false)
    private WorldLoopProperties properties;

    @Autowired(required = false)
    private IntentClassifier intentClassifier;

    @Autowired(required = false)
    private ActionAdjudicator adjudicator;

    @Autowired(required = false)
    private AdjudicationAiService aiService;

    @Autowired
    private ActionExecutionPort actionExecutionPort;

    /**
     * 行动结论的唯一出口（P4）：裁决只产出结论，落地（执行/效果/失败事件/结论三列）全在它里面。
     *
     * <p><b>为什么是 setter 而不是字段注入</b>：R03（禁 {@code @Autowired} 字段）的冻结台账只减不增。
     * 旧字段 {@code actionEffectService} 已随 P4 删除（效果落地与结论写入合并进
     * {@link ActionResolutionService}），这一处用 setter 接上，台账净 −1（删除旧字段那条），
     * 不新增违规。</p>
     *
     * <p><b>为什么可空</b>：装配被裁剪的上下文（纯数据单测）里没有落地服务，此时退回
     * 「只执行行动本体」的旧透传语义，而不是让裁决入口整体不可用。</p>
     */
    private ActionResolutionService actionResolutionService;

    /**
     * 结论出口注入（可空；见字段注释）。
     *
     * @param actionResolutionService 行动结论出口（可空）
     */
    @Autowired(required = false)
    public void setActionResolutionService(ActionResolutionService actionResolutionService) {
        this.actionResolutionService = actionResolutionService;
    }

    @Autowired(required = false)
    private WorldFactQuery worldFactQuery;

    @Autowired(required = false)
    private WorldLocationRepository locationRepository;

    @Autowired(required = false)
    private WorldClockService worldClockService;

    /** I1：物品清单（null=物品域未启用/未装配 → 裁决按「未知」处理，行为回） */
    @Autowired(required = false)
    private InventoryPort inventoryPort;

    /** I2：市场（报价/货架/资金；null 或未启用 → TRADE 保持「未知」） */
    @Autowired
    private MarketPort marketPort;

    /** I3：制作（配方/设施/在制作业；null 或未启用 → CRAFT 保持「配方未知」） */
    @Autowired
    private CraftPort craftPort;

    /** I4：装备（手上那件/身上戴着什么；null 或未启用 → ATTACK 走 I1 旧口径） */
    @Autowired
    private EquipmentPort equipmentPort;

    /** I4：物品/损耗域开关（判定「损耗数据可不可信」；原 ItemProperties + WearProperties） */
    @Autowired
    private ItemPolicyPort itemPolicyPort;

    /**
     * 裁决开关是否开启（总开关 + 裁决段）。
     *
     * @return true=走裁决
     */
    public boolean enabled() {
        return properties != null && properties.isEnabled()
                && properties.getAdjudicate() != null && properties.getAdjudicate().isEnabled();
    }

    /**
     * 带裁决执行计划（替代直接执行原行动）。
     *
     * <p>规则/AI 在事务外完成；FAIL 只落可见失败事件并取消计划，不产生原行动效果。</p>
     *
     * <p><b>P4：本方法只负责「判」，不负责「落」</b>。结论三列、效果落地、「未成」事件与结论回送
     * 全部交给 {@link ActionResolutionService}（单一事务、单一写者）。这里做三件事：
     * 读计划 → 解读意图（{@link ActionIntentReader}，全仓唯一解读点）→ 裁决（规则优先、必要时一次 AI）→
     * 把结论交出去。</p>
     *
     * <p><b>为什么入参是 ID 而不是计划实体</b>：计划表属于 npc，世界侧只需要
     * 「这条计划打算做什么」。传实体让裁决层能改状态机字段，也把 npc 的类型钉在世界的签名上；
     * 传 ID 之后，取行与执行都在计划表的属主侧完成。</p>
     *
     * @param planId 行动计划 ID（可空=无事可做）
     */
    public void executeGated(Long planId) {
        if (planId == null || !actionExecutionPort.available()) {
            return;
        }
        if (!enabled()) {
            actionExecutionPort.executeById(planId);
            return;
        }
        ActionPlanView plan = actionPlanPort.actionPlanOf(planId);
        if (plan == null) {
            log.warn("[裁决] 找不到行动计划，跳过: plan={}", planId);
            return;
        }
        if (actionResolutionService == null) {
            // 装配裁剪（无落地服务）：退回「只执行本体」的旧透传，绝不半个结论
            log.debug("[裁决] 结论出口未装配，直接执行: plan={}", planId);
            actionExecutionPort.executeById(planId);
            return;
        }
        ActionIntent intent = intentOf(plan);
        ActionVerdict verdict;
        try {
            // V1.2：主动性计划只走规则裁决，禁止 AI（scan 零 AI + 成本可控）。
            verdict = "initiative".equalsIgnoreCase(plan.triggerType())
                    ? adjudicateInitiative(plan, intent)
                    : adjudicateBeforeExecute(plan, intent);
        } catch (Exception e) {
            // 裁决层自身异常不得阻断世界：降级 PARTIAL 原样执行（用户口径：绝不 FAIL）。
            log.warn("[裁决] 组装/裁决异常，降级 PARTIAL 放行: plan={} : {}", planId, e.getMessage());
            verdict = ActionVerdict.of(Verdict.PARTIAL, "ADJUDICATION_ERROR",
                    "他试了，但结果一时说不清。", 0, List.of(), "fallback");
        }
        ActionResolved resolved;
        try {
            resolved = actionResolutionService.conclude(plan, intent, verdict);
        } catch (EffectApplyException e) {
            // 效果事务已整批回滚；用新事务把计划置 cancelled + EFFECT_FAILED:{i}，不落可见事件。
            resolved = actionResolutionService.concludeEffectFailure(plan, intent, verdict, e.index());
            log.warn("[裁决] 效果落地失败，已回滚整批: plan={} op[{}]={} : {}",
                    planId, e.index(), e.op(), e.getMessage());
        }
        actionResolutionService.notifyResolved(resolved);
    }

    /**
     * 计划 → 意图（一次解读；判定顺序见 {@link ActionIntentReader}）。
     *
     * @param plan 计划视图
     *
     * @return 意图（永不 {@code null}）
     */
    private ActionIntent intentOf(ActionPlanView plan) {
        CharacterProfileView actor = plan == null || plan.characterId() == null ? null
                : profileOf(plan.characterId());
        return ActionIntentReader.of(plan, intentClassifier, actor == null ? null : actor.importance());
    }

    /**
 * 主动性规则裁决：只跑规则，UNSURE 统一降为 PARTIAL，绝不调用 AI。
     *
     * @param plan 主动性计划
     *
     * @param intent 意图
     *
     * @return 三态裁决（非 UNSURE）
     */
    private ActionVerdict adjudicateInitiative(ActionPlanView plan, ActionIntent intent) {
        try {
            AdjudicationContext ctx = buildContext(plan, intent);
            if (ctx == null || adjudicator == null) {
                return ActionVerdict.success("R-INITIATIVE");
            }
            ActionVerdict rule = adjudicator.adjudicate(ctx);
            if (rule == null) {
                return ActionVerdict.success("R-INITIATIVE");
            }
            if (rule.verdict() == Verdict.UNSURE) {
                return ActionVerdict.of(Verdict.PARTIAL, "INITIATIVE_UNSURE",
                        rule.observedText(), 0, List.of(), "rule");
            }
            return rule;
        } catch (Exception e) {
            log.warn("[裁决] 主动性规则裁决异常，降级放行: plan={} : {}", plan.planId(), e.getMessage());
            return ActionVerdict.success("R-INITIATIVE-FALLBACK");
        }
    }

    /**
     * 事务外裁决（按 ID 的兼容入口：自取计划与意图，供既有调用方/测试使用）。
     *
     * @param planId 行动计划 ID
     *
     * @return 三态裁决（绝不返回 UNSURE）
     */
    public ActionVerdict adjudicateBeforeExecute(Long planId) {
        ActionPlanView plan = planId == null ? null : actionPlanPort.actionPlanOf(planId);
        CharacterProfileView actor = plan == null || plan.characterId() == null ? null
                : profileOf(plan.characterId());
        ActionIntent intent = ActionIntentReader.of(plan, intentClassifier,
                actor == null ? null : actor.importance());
        return adjudicateBeforeExecute(plan, intent);
    }

    /**
     * 事务外裁决：规则优先，UNSURE 时按重要度决定 AI 或 PARTIAL。
     *
     * @param plan 行动计划
     *
     * @param intent 意图（已解读）
     *
     * @return 三态裁决（绝不返回 UNSURE）
     */
    private ActionVerdict adjudicateBeforeExecute(ActionPlanView plan, ActionIntent intent) {
        AdjudicationContext ctx = buildContext(plan, intent);
        if (ctx == null) {
            return ActionVerdict.success("R-DEFAULT");
        }
        ActionVerdict rule = adjudicator == null ? ActionVerdict.success("R-DEFAULT") : adjudicator.adjudicate(ctx);
        if (rule == null) {
            rule = ActionVerdict.success("R-DEFAULT");
        }
        if (rule.verdict() != Verdict.UNSURE) {
            return rule;
        }
        int aiMin = properties.getAdjudicate().getAiMinImportance();
        if (ctx.getImportance() < aiMin) {
            return ActionVerdict.of(Verdict.PARTIAL, LOW_IMPORTANCE_PASS,
                    rule.observedText(), 0, List.of(), "rule");
        }
        ActionVerdict ai = aiService == null ? null : aiService.adjudicate(ctx);
        if (ai == null || ai.verdict() == Verdict.UNSURE) {
            return ActionVerdict.of(Verdict.PARTIAL, "AI_UNAVAILABLE",
                    rule.observedText(), 0, List.of(), "fallback");
        }
        return ai;
    }

    /**
     * 组装只读上下文（事务外；所有查询失败按“无记录”降级，不阻断行动）。
     *
     * @param planId 行动计划 ID
     *
     * @return 上下文；计划/角色不存在返回 null
     */
    public AdjudicationContext buildContext(Long planId) {
        ActionPlanView plan = planId == null ? null : actionPlanPort.actionPlanOf(planId);
        CharacterProfileView actor = plan == null || plan.characterId() == null ? null
                : profileOf(plan.characterId());
        if (actor == null || actor.projectId() == null) {
            return null;
        }
        return contextOf(plan, ActionIntentReader.of(plan, intentClassifier, actor.importance()), actor);
    }

    /**
     * 组装上下文（已取到计划与意图，不重复读库/重复解读）。
     *
     * @param plan 计划视图
     *
     * @param intent 意图
     *
     * @return 上下文；角色不存在/无项目归属返回 null
     */
    private AdjudicationContext buildContext(ActionPlanView plan, ActionIntent intent) {
        CharacterProfileView actor = plan == null || plan.characterId() == null ? null
                : profileOf(plan.characterId());
        if (actor == null || actor.projectId() == null) {
            return null;
        }
        return contextOf(plan, intent, actor);
    }

    /**
     * 组装只读上下文（主体）。
     *
     * <p><b>意图与目标不再在这里解析</b>（P4）：动作类型/人话动作/目标/紧急度由
     * {@link ActionIntentReader} 一处解出。这里只做「查数据」：在场关系、路线/设施事实、
     * 交易/制作/损耗三类参数上下文。</p>
     *
     * @param plan 计划视图
     *
     * @param intent 意图（已解读）
     *
     * @param actor 行动者档案
     *
     * @return 上下文
     */
    private AdjudicationContext contextOf(ActionPlanView plan, ActionIntent intent,
                                          CharacterProfileView actor) {
        if (actor == null || actor.projectId() == null) {
            return null;
        }
        Long projectId = actor.projectId();
        JsonNode decision = intent.decision();
        String target = intent.targetText();
        long gameSecond = currentGameSecond(projectId);

        CharacterProfileView targetChar = findCharacter(projectId, target);
        String targetRef = targetChar == null ? null : "npc:" + targetChar.characterId();
        // 位置只作「明确不在场」的证据：任一方没有 location 记录时返回 null（未知放行），
        // 不能因为 special 角色的 actor_profile.location 为空就误判 TALK NOT_PRESENT。
        Boolean targetPresent = targetChar == null ? null
                : (actor.location() == null || targetChar.location() == null)
                ? null : sameLocation(actor.location(), targetChar.location());

        ActorWorldLocation location = findLocation(projectId, target);
        // 「附近/周围/一带」这类相对方位不是地名：调度器在决策没给目标时会补「驻地附近」，
        // 若照字面去地点表里找，必然「不存在」→ 角色连「在驻地歇一会儿」都被判 TARGET_NOT_FOUND。
        // 相对方位与空目标同口径（未知 = 放行），不冒充「明确不在场」的证据。
        //
        // 同理，活人和职业也不是地点：模型把「孙茂林」「伙计」填进 target 时，
        // 旧口径会判「镇上并没有这个去处」并把行动标成「（未成）」——实测两模式共 9 条。
        // 人是人，不是地名：这类目标按「未知」放行，由意图规则（TALK 等）自己判。
        Boolean targetLocationExists;
        if (isRelativePlace(target) || location != null) {
            targetLocationExists = isRelativePlace(target) ? null : Boolean.TRUE;
        } else if (targetChar != null || isPersonOrRoleTarget(projectId, target)) {
            targetLocationExists = null;
        } else {
            targetLocationExists = Boolean.FALSE;
        }

        ActorWorldFact route = routeFact(projectId, actor.location(), target, gameSecond);
        ActorWorldFact facility = facilityFact(projectId, location, gameSecond);

        int importance = intent.urgency();
        Integer energy = energyOf(projectId, actor);
        int affinity = affinity(projectId, actor.characterId(), targetChar, targetRef);
        Integer reputation = reputation(projectId, targetRef);
        List<ActorWorldFact> known = knownFacts(projectId, actor, gameSecond);
        List<ItemView> inventory = List.of();
        boolean inventoryKnown = false;
        String actorRef = NpcRefs.of(actor.characterId());
        if (ItemAvailability.inventoryPresent(inventoryPort)) {
            try {
                inventory = inventoryPort.list(projectId, actorRef);
                inventoryKnown = true;
            } catch (RuntimeException e) {
                // 物品域异常不能阻断行动：按「未知」处理，规则会走 UNSURE → 低重要度放行
                log.warn("[裁决] 读取物品清单失败，按未知处理：plan={} : {}", plan.planId(), e.getMessage());
            }
        }

        // I2：交易双方——买入时柜台=目标（店铺优先，其次摊贩），卖出时柜台=行动者自己
        String targetRefOrLoc = location != null ? "loc:" + location.getId()
                : (targetChar == null ? null : NpcRefs.of(targetChar.characterId()));
        // 决策只写了「在卖吃食的摊上买两个烧饼」、没把地点填进 target 时，柜台就是他现在站的地方。
        // 不补这一步，AI 明明说了要买，裁决器却因为「找不到卖家」判 STOCK_UNKNOWN，一分钱不动。
        if (targetRefOrLoc == null && actor.location() != null && !actor.location().isBlank()) {
            ActorWorldLocation here = findLocation(projectId, actor.location());
            if (here != null) {
                targetRefOrLoc = "loc:" + here.getId();
            }
        }
        TradeContext trade = tradeContext(projectId, actorRef, targetRefOrLoc, intent.intent(), decision, gameSecond);
        // I3：制作上下文——配方/设施/在制作业/份数（都在事务外解析，规则层只读）
        CraftContext craft = craftContext(projectId, actor, actorRef, location, intent.intent(), decision, gameSecond);
        // I4：损耗/装备上下文——手上那件/目标健康/待修待穿的东西（同样事务外解析）
        WearContext wear = wearContext(projectId, actorRef, targetRef, intent.intent(), decision, inventory,
                inventoryKnown, gameSecond);

        return AdjudicationContext.builder()
                .projectId(projectId)
                .actor(actor)
                .intent(intent.intent())
                .decision(decision)
                .args(decision.path("params"))
                .gameSecond(gameSecond)
                .locationName(actor.location())
                .targetName(target)
                .targetRef(targetRef)
                .targetLocationExists(targetLocationExists)
                .targetPresent(targetPresent)
                .routeFact(route)
                .facilityFact(facility)
                .relationToTarget(affinity)
                .reputation(reputation)
                .importance(importance)
                .energy(energy)
                .knownFacts(known)
                .inventory(inventory)
                .inventoryKnown(inventoryKnown)
                .counterpartyStock(trade.stock())
                .counterpartyStockKnown(trade.stockKnown())
                // I3：配方/设施/在制作业（制作域未启用时全部保持「未知」→ CRAFT 仍 UNSURE）
                .craftDataKnown(craft.dataKnown())
                .recipe(craft.recipe())
                .recipeKnown(craft.recipe() != null)
                .craftFacilityRef(craft.facilityRef())
                .craftFacilityType(craft.facilityType())
                .craftFacilityName(craft.facilityName())
                .craftLocationId(craft.locationId())
                .craftBatches(craft.batches())
                .craftBusyRecipeKey(craft.busyRecipeKey())
                .craftOccupant(craft.occupant())
                .craftFacilityOk(craft.facilityOk())
                // I4：损耗/装备（损耗域未启用时 dataKnown=false → ATTACK 回 I1 旧口径）
                .wearDataKnown(wear.dataKnown())
                .equipment(wear.equipment())
                .equipmentKnown(wear.equipmentKnown())
                .handEquipment(wear.hand())
                .targetHealth(wear.targetHealth())
                .repairItemKey(wear.repairItemKey())
                .repairTarget(wear.repairTarget())
                .equipItemKey(wear.equipItemKey())
                .equipSlot(wear.equipSlot())
                .equipUnequip(wear.equipUnequip())
                .sellerRef(trade.sellerRef())
                .buyerRef(trade.buyerRef())
                .tradeItemKey(trade.itemKey())
                .tradeQty(trade.qty())
                .unitPrice(trade.unitPrice())
                .currencyKey(trade.currencyKey())
                .funds(trade.funds())
                .credit(trade.credit())
                .buyerReputation(trade.buyerReputation())
                .build();
    }

    /** 「卖出」类措辞：行动者在卖，目标才是买家。 */
    private static final List<String> SELL_MARKERS = List.of("卖", "出售", "售出", "摆摊", "甩卖");

    /**
     * TRADE 的交易上下文（柜台库存/价格/资金/赊账/买方声望）。
     *
     * <p><b>方向</b>：{@code start_action} 的自由文本决定谁是卖方——「卖/出售/摆摊」时
     * 行动者出货、目标是买家；其余按「行动者买」处理。方向搞反会让 NPC 的「摆摊卖货」
     * 变成「从摊位买货」，交易效果直接把货搬反。</p>
     *
     * <p>只在 {@code intent=TRADE} 且市场生效时查；任何一步异常都按「未知」降级（null），
     * 让规则走 UNSURE，而不是把世界判死。</p>
     */
    private TradeContext tradeContext(Long projectId, String actorRef, String targetRef, IntentKind intent,
                                      JsonNode decision, long gameSecond) {
        if (intent != IntentKind.TRADE || !marketPort.enabled()) {
            return TradeContext.EMPTY;
        }
        // P1-4：买卖方向按动作文本里的词判定，同样先解包（JSON 字面量里不会出现「卖/赊」）
        String action = com.holzyn.actor.shared.util.ActionTexts.unwrap(decision.path("action").asText(""));
        if (action == null) {
            action = "";
        }
        boolean actorSells = SELL_MARKERS.stream().anyMatch(action::contains);
        String seller = actorSells ? actorRef : targetRef;
        String buyer = actorSells ? targetRef : actorRef;
        if (seller == null || buyer == null || seller.equals(buyer)) {
            return TradeContext.EMPTY;
        }
        String currencyKey = marketPort.currencyKey();
        JsonNode params = decision.path("params");
        String itemKey = textOf(params, "itemKey");
        int qty = Math.max(1, intOf(params, "qty", 1));
        boolean credit = boolOf(params, "credit") || action.contains("赊");
        List<ItemView> stock = List.of();
        boolean stockKnown = false;
        if (ItemAvailability.inventoryPresent(inventoryPort)) {
            try {
                stock = inventoryPort.list(projectId, seller);
                stockKnown = true;
            } catch (RuntimeException e) {
                log.warn("[裁决] 读取柜台库存失败，按未知处理：seller={} : {}", seller, e.getMessage());
            }
        }
        // 决策没写结构化 itemKey 时，从行动文本里认货（「买两件面包」）。
        // 模型输出的是自然语言，params.itemKey 几乎从不出现；只认 params 的话 TRADE 规则
        // 永远停在「能谈但不动账」——整世界长跑实测：3 游戏小时 0 笔成交，柜台货一件没动。
        if ((itemKey == null || itemKey.isBlank()) && stockKnown) {
            ItemView named = namedInText(stock, action);
            if (named != null) {
                itemKey = named.itemKey();
                qty = qtyInText(action, named.name(), qty);
                // 名字没出现在文本里（「买两个素包子」→ 柜台上的面包）时，件数按整句里的数量词取
                if (named.name() == null || !action.contains(named.name())) {
                    qty = qtyInTextAny(action, qty);
                }
            }
        }
        Integer unitPrice = null;
        if (itemKey != null && stockKnown) {
            try {
                MarketQuote quote = marketPort.quote(projectId, seller, itemKey, gameSecond);
                unitPrice = quote == null ? null : quote.unitPrice();
            } catch (RuntimeException e) {
                log.warn("[裁决] 读取报价失败，按未知处理：seller={} item={} : {}",
                        seller, itemKey, e.getMessage());
            }
        }
        Integer funds = null;
        if (ItemAvailability.inventoryPresent(inventoryPort)) {
            try {
                funds = inventoryPort.quantityOf(projectId, buyer, currencyKey);
            } catch (RuntimeException e) {
                log.warn("[裁决] 读取资金失败，按未知处理：{} : {}", buyer, e.getMessage());
            }
        }
        return new TradeContext(seller, buyer, itemKey, qty, unitPrice, currencyKey, funds, credit,
                reputation(projectId, buyer), stock, stockKnown);
    }

    /** TRADE 上下文快照（避免给 buildContext 再塞一堆局部变量）。 */
    private record TradeContext(String sellerRef, String buyerRef, String itemKey, int qty,
                                Integer unitPrice, String currencyKey, Integer funds, boolean credit,
                                Integer buyerReputation, List<ItemView> stock, boolean stockKnown) {

        /** 非交易意图 / 市场未生效的空上下文（等价于 I1 行为：货架未知）。 */
        static final TradeContext EMPTY = new TradeContext(null, null, null, 1, null, null, null,
                false, null, List.of(), false);
    }

    /**
     * CRAFT 上下文快照（I3）。
     *
     * <p>设施解析顺序：<b>目标地点 → 行动者当前地点</b>。理由：NPC 常说「去铁匠铺打把刀」
     * （目标是铺子），也常说「打把柴刀」（目标是东西，人在铺子里）——两种说法都得找到同一座炉子，
     * 否则同一件事会时而成时而不成。</p>
     */
    private record CraftContext(boolean dataKnown, CraftRecipeView recipe, String facilityRef,
                                String facilityType, String facilityName, Long locationId,
                                int batches, String busyRecipeKey, String occupant,
                                boolean facilityOk) {

        /** 制作域未启用 / 非制作意图：等价于 I2 之前（配方未知、设施未知）。 */
        static final CraftContext UNKNOWN = new CraftContext(false, null, null, null, null,
                null, 1, null, null, false);
    }

    /**
     * CRAFT 的配方/设施/在制作业上下文。
     *
     * <p>只在 {@code intent=CRAFT} 且制作域生效时查；任何一步异常都按「未知」降级（null），
     * 让规则走 UNSURE，而不是把世界判死。</p>
     */
    private CraftContext craftContext(Long projectId, CharacterProfileView actor, String actorRef,
                                      ActorWorldLocation targetLocation, IntentKind intent,
                                      JsonNode decision, long gameSecond) {
        if (intent != IntentKind.CRAFT || !craftPort.enabled()) {
            return CraftContext.UNKNOWN;
        }
        try {
            JsonNode params = decision.path("params");
            // P1-4：配方匹配读动作文本，先解包（JSON 字面量里没有「做/炒/熬」这类词）
            String action = com.holzyn.actor.shared.util.ActionTexts.unwrap(decision.path("action").asText(""));
            CraftRecipeView recipe = craftPort.findRecipe(projectId, textOf(params, "recipeKey"),
                    textOf(params, "itemKey"), action);

            String facilityRef = null;
            String facilityType = null;
            String facilityName = null;
            Long locationId = null;
            boolean facilityOk = false;
            // ① 目标地点上的设施
            if (targetLocation != null) {
                CraftFacilityView fact = craftPort.resolveFacility(projectId,
                        "loc:" + targetLocation.getId(), targetLocation.getName());
                if (fact != null) {
                    facilityRef = fact.factKey();
                    facilityType = fact.facilityType();
                    facilityName = firstNonBlank(fact.name(), targetLocation.getName());
                    locationId = targetLocation.getId();
                }
            }
            // ② 行动者当前地点的设施（「打把柴刀」这类以东西为目标的说法）
            if (facilityRef == null && actor.location() != null && !actor.location().isBlank()) {
                CraftFacilityView fact = craftPort.resolveFacility(projectId, null, actor.location());
                if (fact != null) {
                    facilityRef = fact.factKey();
                    facilityType = fact.facilityType();
                    facilityName = firstNonBlank(fact.name(), actor.location());
                    locationId = fact.locationId();
                    if (locationId == null) {
                        ActorWorldLocation here = findLocation(projectId, actor.location());
                        locationId = here == null ? null : here.getId();
                    }
                }
            }
            // 设施类型匹配是物品域的别名规则（铁匠炉/铁匠铺/forge…）：规则层只读判定结果，
            // 别名表只留一份（AGENTS §8.1.6：同一判定入口不得复制）
            if (recipe != null && recipe.needsFacility() && facilityRef != null) {
                facilityOk = craftPort.facilityMatches(recipe.facilityType(), facilityType, facilityName);
            }

            int batches = craftPort.clampBatches(intOf(params, "qty", 1));
            String busy = craftPort.activeRecipeKeyOf(projectId, actorRef);
            String occupant = facilityRef == null ? null
                    : craftPort.occupantOf(projectId, facilityRef, actorRef);
            return new CraftContext(true, recipe, facilityRef, facilityType, facilityName,
                    locationId, batches, busy, occupant, facilityOk);
        } catch (RuntimeException e) {
            log.warn("[裁决] 组装制作上下文失败，按未知处理：actor={} : {}", actorRef, e.getMessage());
            return CraftContext.UNKNOWN;
        }
    }

    /** 取第一个非空白（本地小工具，避免为一处判断引入依赖）。 */
    private static String firstNonBlank(String a, String b) {
        if (a != null && !a.isBlank()) {
            return a;
        }
        return b == null || b.isBlank() ? null : b;
    }

    // ==================== I4：损耗 / 装备上下文 ====================

    /** 「脱下」类措辞：行动者在脱，不是在穿。 */
    private static final List<String> UNEQUIP_MARKERS = List.of("脱下", "摘下", "解下", "放下", "收起", "褪下");

    /** I4 上下文快照（避免给 buildContext 再塞一堆局部变量）。 */
    private record WearContext(boolean dataKnown, List<EquipmentView> equipment, boolean equipmentKnown,
                               EquipmentView hand, Integer targetHealth, String repairItemKey,
                               ItemView repairTarget, String equipItemKey, String equipSlot,
                               boolean equipUnequip) {

        /** 损耗域未启用 / 物品数据不可信：等价于 I3 之前（规则层走旧口径）。 */
        static final WearContext UNKNOWN = new WearContext(false, List.of(), false, null, null,
                null, null, null, null, false);
    }

    /**
     * 损耗/装备上下文（I4）。
     *
     * <p>只在 {@code intent ∈ {ATTACK, REPAIR, EQUIP}} 且损耗域生效时查装备；
     * 任何一步异常都按「未知」降级，让规则走 UNSURE / 旧口径，而不是把世界判死。</p>
     *
     * <p><b>待修/待穿的东西怎么定</b>：优先取决策 {@code params.itemKey}/{@code params.item}；
     * 没写就取手上那件（「磨刀」不用说磨哪把）。都没写就留空——规则层据此直接放行，
     * 不凭空挑一件去修/去穿。</p>
     */
    private WearContext wearContext(Long projectId, String actorRef, String targetRef, IntentKind intent,
                                    JsonNode decision, List<ItemView> inventory, boolean inventoryKnown,
                                    long gameSecond) {
        boolean dataKnown = itemPolicyPort.wearEnabled()
                && itemPolicyPort.itemEnabled()
                && inventoryKnown;
        if (!dataKnown) {
            return WearContext.UNKNOWN;
        }
        boolean needsEquipment = intent == IntentKind.ATTACK || intent == IntentKind.REPAIR
                || intent == IntentKind.EQUIP;
        if (!needsEquipment) {
            return new WearContext(true, List.of(), false, null, null, null, null, null, null, false);
        }
        try {
            List<EquipmentView> equipment = List.of();
            boolean equipmentKnown = false;
            if (equipmentPort.enabled()) {
                try {
                    equipment = equipmentPort.equipmentOf(projectId, actorRef);
                    equipmentKnown = true;
                } catch (RuntimeException e) {
                    log.warn("[裁决] 读取装备失败，按未知处理：actor={} : {}", actorRef, e.getMessage());
                }
            }
            EquipmentView hand = null;
            for (EquipmentView view : equipment) {
                if (view != null && EquipmentSlot.HAND.equals(view.slot())) {
                    hand = view;
                    break;
                }
            }
            JsonNode params = decision.path("params");
            // P1-4：动作文本先解包（后续修复/装备/攻击词判定全按人话匹配）
            String action = com.holzyn.actor.shared.util.ActionTexts.unwrap(decision.path("action").asText(""));
            if (action == null) {
                action = "";
            }
            Integer targetHealth = intent == IntentKind.ATTACK ? targetHealthOf(projectId, targetRef) : null;

            String repairItemKey = null;
            ItemView repairTarget = null;
            if (intent == IntentKind.REPAIR) {
                repairItemKey = firstNonBlank(textOf(params, "itemKey"), textOf(params, "item"));
                if (repairItemKey == null && hand != null) {
                    repairItemKey = hand.itemKey();
                }
                repairTarget = wornestOf(inventory, repairItemKey);
            }

            String equipItemKey = null;
            String equipSlot = null;
            boolean unequip = false;
            if (intent == IntentKind.EQUIP) {
                equipItemKey = firstNonBlank(textOf(params, "itemKey"), textOf(params, "item"));
                equipSlot = textOf(params, "slot");
                for (String marker : UNEQUIP_MARKERS) {
                    if (action.contains(marker)) {
                        unequip = true;
                        break;
                    }
                }
                if (equipItemKey == null && unequip && hand != null) {
                    equipItemKey = hand.itemKey();
                    equipSlot = EquipmentSlot.HAND;
                }
            }
            return new WearContext(true, equipment, equipmentKnown, hand, targetHealth,
                    repairItemKey, repairTarget, equipItemKey, equipSlot, unequip);
        } catch (RuntimeException e) {
            log.warn("[裁决] 组装损耗/装备上下文失败，按未知处理：actor={} : {}", actorRef, e.getMessage());
            return WearContext.UNKNOWN;
        }
    }

    /** 目标健康（没有状态记录返回 null，不假设满血）。 */
    private Integer targetHealthOf(Long projectId, String targetRef) {
        if (projectId == null || targetRef == null || targetRef.isBlank()) {
            return null;
        }
        try {
            NpcStateView state = npcStatePort.stateOf(projectId, targetRef);
            return state == null || state.health() == null ? null : state.health();
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** 背包里某物品「最破的那一层」（修东西先修快断的）。 */
    private static ItemView wornestOf(List<ItemView> items, String itemKey) {
        if (items == null || itemKey == null || itemKey.isBlank()) {
            return null;
        }
        String wanted = itemKey.trim();
        ItemView worst = null;
        for (ItemView item : items) {
            if (item == null || item.itemKey() == null
                    || !wanted.equalsIgnoreCase(item.itemKey().trim()) || item.quantity() <= 0) {
                continue;
            }
            if (worst == null || item.durability() < worst.durability()) {
                worst = item;
            }
        }
        return worst;
    }

    // ==================== 查询辅助（全部只读，异常降级） ====================

    /**
     * 取角色档案（异常/缺失一律 null：裁决按「没有这个人」处理，绝不阻断行动）。
     *
     * @param characterId 角色 ID
     *
     * @return 档案；不存在或读取失败返回 {@code null}
     */
    private CharacterProfileView profileOf(Long characterId) {
        if (characterId == null) {
            return null;
        }
        try {
            return characterQueryPort.profileOf(characterId);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private CharacterProfileView findCharacter(Long projectId, String name) {
        if (name == null || name.isBlank() || projectId == null) {
            return null;
        }
        try {
            // 口径对齐原 findByProjectIdAndName + 「跳过软删」：未删行按 ID 升序，取第一条同名。
            // 为什么不用 profileByName：那个投影按 ID 取最小，但含软删行；这里要的是「还活着的人」。
            return characterQueryPort.profilesOfProject(projectId).stream()
                    .filter(c -> name.equals(c.name()))
                    .findFirst().orElse(null);
        } catch (Exception e) {
            return null;
        }
    }

    /** 相对方位后缀（「驻地附近」「城西一带」）：是方位描述，不是可解析成地点表的专名） */
    static final String[] RELATIVE_PLACE_SUFFIXES = {
            "附近", "周围", "周边", "一带", "那边", "这边", "那里", "这里", "本地", "外地"
    };

    /**
     * 目标是否是一个「人」而不是地点（姓名命中，或命中某个角色的职业/头衔）。
     *
     * <p>为什么不用职业词表：职业是<b>这个世界自己的词</b>（掌柜/货郎/船工…），写死一份清单
     * 迟早与档案脱节；从项目角色档案里取职业与头衔，命中了就是「某人的身份」，
     * 而身份不可能是地名。代价是一次项目级投影读（与 {@link #findCharacter} 同源，已在同一路径里读过）。</p>
     *
     * @param projectId 项目 ID
     *
     * @param target    目标文本（可空）
     *
     * @return true=目标是某个人的姓名/职业/头衔
     */
    private boolean isPersonOrRoleTarget(Long projectId, String target) {
        if (projectId == null || target == null || target.isBlank()) {
            return false;
        }
        String text = target.trim();
        try {
            for (CharacterProfileView c : characterQueryPort.profilesOfProject(projectId)) {
                if (text.equals(c.name())) {
                    return true;
                }
                if (c.occupation() != null && !c.occupation().isBlank()
                        && (text.contains(c.occupation()) || c.occupation().contains(text))) {
                    return true;
                }
                if (c.title() != null && !c.title().isBlank() && text.contains(c.title())) {
                    return true;
                }
            }
        } catch (RuntimeException e) {
            return false;
        }
        return false;
    }

    /**
     * 目标是否只是相对方位/泛指（空、或「…附近」这类后缀）。
     *
     * <p><b>为什么要判这一条</b>：{@code ActionCoordinatorService} 在决策没给目标时会补
     * 「驻地附近」，而地点表里不会有这种词。裁决器若把它当成「明确的地点名」，就会判定
     * 「镇上并没有『驻地附近』这个地方」——与「角色回不了自家铺子」是同一个用户可见失败：
     * 角色想去的地方被判成不存在。相对方位与空目标同口径（未知放行）。</p>
     *
     * @param target 目标文本（可空）
     *
     * @return true=相对方位/泛指，不能作为「地点不存在」的证据
     */
    static boolean isRelativePlace(String target) {
        if (target == null) {
            return true;
        }
        String text = target.trim();
        if (text.isEmpty()) {
            return true;
        }
        for (String suffix : RELATIVE_PLACE_SUFFIXES) {
            if (text.endsWith(suffix)) {
                return true;
            }
        }
        return false;
    }

    private ActorWorldLocation findLocation(Long projectId, String name) {
        if (name == null || name.isBlank() || locationRepository == null) {
            return null;
        }
        try {
            // 名称匹配走位置归一服务的唯一判据（精确 → 包含，取最长名）：模型写「陈家药铺后宅」
            // 而表里是「陈家药铺」时，旧实现在这里判「镇上并没有这个去处」，同一件事连失败五次。
            return com.holzyn.actor.domain.world.service.LocationNormalizationService.matchLocation(
                    name, locationRepository.findByProjectId(projectId));
        } catch (Exception e) {
            return null;
        }
    }

    private ActorWorldFact routeFact(Long projectId, String from, String to, long gameSecond) {
        if (to == null || to.isBlank() || worldFactQuery == null) {
            return null;
        }
        Optional<ActorWorldFact> exact = worldFactQuery.byKey(projectId, "route:" + nullSafe(from) + "-" + to);
        Optional<ActorWorldFact> fallback = exact.isPresent() ? exact
                : worldFactQuery.byKey(projectId, "route:" + to);
        return activeOrNull(fallback, gameSecond);
    }

    private ActorWorldFact facilityFact(Long projectId, ActorWorldLocation location, long gameSecond) {
        if (location == null || worldFactQuery == null) {
            return null;
        }
        Optional<ActorWorldFact> byId = worldFactQuery.byKey(projectId, "facility:loc:" + location.getId());
        Optional<ActorWorldFact> found = byId.isPresent() ? byId
                : worldFactQuery.byKey(projectId, "facility:" + location.getName());
        return activeOrNull(found, gameSecond);
    }

    /** byKey 含已失效事实（幂等/排障用）；规则只能看见当前有效的事实。 */
    private static ActorWorldFact activeOrNull(Optional<ActorWorldFact> fact, long gameSecond) {
        if (fact == null || fact.isEmpty()) {
            return null;
        }
        ActorWorldFact f = fact.get();
        if (f.getStatus() != null && !"active".equalsIgnoreCase(f.getStatus())) {
            return null;
        }
        return f.getValidToGameSecond() != null && f.getValidToGameSecond() <= gameSecond ? null : f;
    }

    private Integer energyOf(Long projectId, CharacterProfileView actor) {
        if (projectId == null || actor == null || actor.characterId() == null) {
            return null;
        }
        try {
            NpcStateView state = npcStatePort.stateOf(projectId, "npc:" + actor.characterId());
            return state == null ? null : state.energy();
        } catch (Exception e) {
            return null;
        }
    }

    private int affinity(Long projectId, Long actorId, CharacterProfileView target, String targetRef) {
        if (target == null && targetRef == null) {
            return 0;
        }
        try {
            String fromRef = "npc:" + actorId;
            for (CharacterRelationView r : characterQueryPort.relationsOfProject(projectId)) {
                boolean fromMatch = fromRef.equals(r.fromRef())
                        || (r.fromCharacterId() != null && r.fromCharacterId().equals(actorId));
                boolean toMatch = target != null && r.toCharacterId() != null
                        && r.toCharacterId().equals(target.characterId());
                if (!toMatch && targetRef != null) {
                    toMatch = targetRef.equals(r.toRef());
                }
                if (fromMatch && toMatch) {
                    return r.affinity() == null ? 0 : r.affinity();
                }
            }
        } catch (Exception e) {
            return 0;
        }
        return 0;
    }

    private Integer reputation(Long projectId, String targetRef) {
        if (targetRef == null || worldFactQuery == null) {
            return null;
        }
        try {
            Optional<ActorWorldFact> f = worldFactQuery.byKey(projectId, "reputation:" + targetRef);
            if (f.isEmpty()) {
                return null;
            }
            String text = f.get().getStateText();
            if (text != null && text.matches("-?\\d+")) {
                return Integer.parseInt(text);
            }
            JsonNode attrs = f.get().getAttributesJson() == null ? null : MAPPER.readTree(f.get().getAttributesJson());
            if (attrs != null) {
                JsonNode score = attrs.has("score") ? attrs.get("score") : attrs.get("value");
                if (score != null && score.isNumber()) {
                    return score.asInt();
                }
            }
        } catch (Exception e) {
            return null;
        }
        return null;
    }

    private List<ActorWorldFact> knownFacts(Long projectId, CharacterProfileView actor, long gameSecond) {
        if (worldFactQuery == null) {
            return List.of();
        }
        try {
            List<ActorWorldFact> list = worldFactQuery.knownBy(
                    projectId, "npc:" + actor.characterId(), gameSecond, 8);
            return list == null ? List.of() : new ArrayList<>(list);
        } catch (Exception e) {
            return List.of();
        }
    }

    private long currentGameSecond(Long projectId) {
        if (worldClockService == null) {
            return 0L;
        }
        try {
            Long gs = worldClockService.currentEngineGameSecond(projectId);
            return gs == null ? 0L : gs;
        } catch (Exception e) {
            return 0L;
        }
    }

    private static boolean sameLocation(String a, String b) {
        return a != null && b != null && a.trim().toLowerCase(Locale.ROOT).equals(b.trim().toLowerCase(Locale.ROOT));
    }

    /**
     * 从行动文本里认出货架上的哪件东西（最长名字优先，货币不算货）。
     *
     * <p>只在决策没写 {@code params.itemKey} 时兜底用。为什么要按「最长」：
     * 「面粉」和「面」同时存在时，不能把「买面粉」认成买「面」。</p>
     *
     * @param stock  柜台库存
     *
     * @param action 行动文本
     *
     * @return 命中的物品层；没命中返回 null（不猜）
     */
    private static ItemView namedInText(List<ItemView> stock, String action) {
        if (stock == null || stock.isEmpty() || action == null || action.isBlank()) {
            return null;
        }
        ItemView best = null;
        int bestLen = 0;
        for (ItemView it : stock) {
            if (it == null || it.quantity() <= 0) {
                continue;
            }
            if ("currency".equalsIgnoreCase(it.category())) {
                continue;
            }
            String name = it.name();
            if (name == null || name.isBlank()) {
                continue;
            }
            if (action.contains(name) && name.length() > bestLen) {
                best = it;
                bestLen = name.length();
            }
        }
        if (best != null) {
            return best;
        }
        // 文本只说了类别（「买些吃食」「买水喝」）时按类别取一件：
        // 生理需求的兜底文本不会点名具体货物，只认名字的话这类「去买点吃的」永远不成交。
        // 复测：模型说的是「馒头 / 热饼 / 馄饨 / 素包子 / 烧饼」——柜台上一件都不叫这些名字，
        // 只认「吃食/口粮」的话 29 条含「买」的决策一条都成交不了。这里把常见吃食词也算成「想吃」，
        // 按类别取柜台上的第一件（买到的是柜台真有的那件，不是凭空造一个「馒头」）。
        boolean wantFood = action.contains("吃食") || action.contains("吃的")
                || action.contains("食物") || action.contains("口粮") || action.contains("干粮")
                || action.contains("馒头") || action.contains("包子") || action.contains("烧饼")
                || action.contains("馍") || action.contains("饼") || action.contains("馄饨")
                || action.contains("面") || action.contains("饭") || action.contains("粥")
                || action.contains("点心") || action.contains("菜") || action.contains("汤");
        boolean wantDrink = action.contains("水") || action.contains("喝的")
                || action.contains("茶") || action.contains("酒") || action.contains("汤");
        if (!wantFood && !wantDrink) {
            return null;
        }
        for (ItemView it : stock) {
            if (it == null || it.quantity() <= 0) {
                continue;
            }
            if ("currency".equalsIgnoreCase(it.category())) {
                continue;
            }
            if (wantFood && "food".equalsIgnoreCase(it.category())) {
                return it;
            }
            if (wantDrink && "drink".equalsIgnoreCase(it.category())) {
                return it;
            }
        }
        return null;
    }

    /**
     * 从行动文本里取件数（「买两件面包」「买 3 斤米」）；取不到就用默认值。
     *
     * @param action   行动文本
     *
     * @param name     物品名
     *
     * @param fallback 默认件数
     *
     * @return 件数（1–20）
     */
    private static int qtyInText(String action, String name, int fallback) {
        if (action == null || name == null || name.isBlank()) {
            return Math.max(1, fallback);
        }
        int idx = action.indexOf(name);
        if (idx <= 0) {
            return Math.max(1, fallback);
        }
        String before = action.substring(Math.max(0, idx - 6), idx);
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("([0-9]+|[一二两三四五六七八九十]+)\\s*[件个斤张块碗袋瓶只]?\\s*$")
                .matcher(before);
        if (!m.find()) {
            return Math.max(1, fallback);
        }
        String raw = m.group(1);
        int value;
        if (raw.matches("\\d+")) {
            value = Integer.parseInt(raw);
        } else {
            value = chineseNumber(raw);
        }
        return Math.max(1, Math.min(20, value));
    }

    /**
     * 从整句里取第一个数量词（「买两个素包子」「来一碗热汤」）；取不到用默认值。
     *
     * <p>只在「柜台上的那件东西不叫文本里那个名字」时用：模型说「买两个馒头」，
     * 柜台卖的是面包——件数仍然该是 2，不能因为名字对不上就只买 1 件。</p>
     *
     * @param action   行动文本
     *
     * @param fallback 默认件数
     *
     * @return 件数（1–20）
     */
    private static int qtyInTextAny(String action, int fallback) {
        if (action == null || action.isBlank()) {
            return Math.max(1, fallback);
        }
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("([0-9]+|[一二两三四五六七八九十]+)\\s*[件个斤张块碗袋瓶只]")
                .matcher(action);
        if (!m.find()) {
            return Math.max(1, fallback);
        }
        String raw = m.group(1);
        int value = raw.matches("\\d+") ? Integer.parseInt(raw) : chineseNumber(raw);
        return Math.max(1, Math.min(20, value));
    }

    /** 中文数字（一~二十，够买货用）。 */    private static int chineseNumber(String text) {
        if (text == null || text.isBlank()) {
            return 1;
        }
        String digits = "一二三四五六七八九";
        if (text.length() == 1) {
            char c = text.charAt(0);
            if (c == '十') {
                return 10;
            }
            // 「两」是最常用的口语数量词（买两件、来两碗），不在「一二三…」里，必须单独认
            if (c == '两') {
                return 2;
            }
            int i = digits.indexOf(c);
            return i >= 0 ? i + 1 : 1;
        }
        int ten = text.indexOf('十');
        if (ten < 0) {
            char c = text.charAt(0);
            if (c == '两') {
                return 2;
            }
            int i = digits.indexOf(c);
            return i >= 0 ? i + 1 : 1;
        }
        int high = ten == 0 ? 1 : Math.max(1, (text.charAt(0) == '两' ? 2 : digits.indexOf(text.charAt(0)) + 1));
        int low = ten == text.length() - 1 ? 0
                : Math.max(0, (text.charAt(ten + 1) == '两' ? 2 : digits.indexOf(text.charAt(ten + 1)) + 1));
        return high * 10 + low;
    }

    /** 取 params 里的文本字段（缺失/空白返回 null，不猜）。 */
    private static String textOf(JsonNode params, String field) {
        if (params == null) {
            return null;
        }
        JsonNode node = params.get(field);
        if (node == null || node.isNull()) {
            return null;
        }
        String value = node.asText("");
        return value == null || value.isBlank() ? null : value.trim();
    }

    /** 取 params 里的整数字段（缺失/非法返回 fallback）。 */
    private static int intOf(JsonNode params, String field, int fallback) {
        if (params == null) {
            return fallback;
        }
        JsonNode node = params.get(field);
        if (node == null || node.isNull()) {
            return fallback;
        }
        if (node.isNumber()) {
            return node.asInt();
        }
        try {
            return Integer.parseInt(node.asText("").trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    /** 取 params 里的布尔字段（缺失返回 false）。 */
    private static boolean boolOf(JsonNode params, String field) {
        if (params == null) {
            return false;
        }
        JsonNode node = params.get(field);
        if (node == null || node.isNull()) {
            return false;
        }
        if (node.isBoolean()) {
            return node.asBoolean();
        }
        String text = node.asText("");
        return "true".equalsIgnoreCase(text.trim()) || "1".equals(text.trim());
    }

    private static String nullSafe(String s) {
        return s == null ? "" : s;
    }
}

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

import com.holzyn.actor.shared.dto.ai.AiChatRequest;
import com.holzyn.actor.shared.dto.ai.AiChatResult;
import com.holzyn.actor.shared.port.AiGateway;
import com.holzyn.actor.shared.port.TraceContextPort;
import com.holzyn.actor.shared.util.PromptPhrases;
import com.holzyn.actor.shared.util.PromptResources;
import com.holzyn.actor.shared.dto.item.CraftRecipeView;
import com.holzyn.actor.domain.world.adjudicate.model.ActionVerdict;
import com.holzyn.actor.domain.world.adjudicate.model.AdjudicationContext;
import com.holzyn.actor.domain.world.adjudicate.model.Verdict;
import com.holzyn.actor.domain.world.fact.entity.ActorWorldFact;
import com.holzyn.actor.domain.world.config.WorldLoopProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * 罕见 AI 裁决（V1.2 §4.7 A14/A15）。
 *
 * <p>只在规则返回 {@code UNSURE} 且行动重要度 ≥ {@code adjudicate.ai-min-importance} 时调用一次；
 * 单轮、闭集、temperature=0、最多 {@code ai-max-effects} 条效果。任何失败/解析失败统一降级
 * {@code PARTIAL}，绝不 FAIL（用户决策）。</p>
 *
 * <p><b>架构不变量</b>：本类含 AI 调用，公开方法<b>不得带 {@code @Transactional}</b>；
 * 由 {@code ActionAdjudicationService} 在进入 {@code AgentActionService.execute} 事务前调用。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AdjudicationAiService {

    /** 场景码（PromptSpecRegistry / 用量日志）。 */
    public static final String SCENE = "action_adjudicate";

    /** 决策链路上下文（构造器注入：R03 只禁字段注入，不禁构造器）。 */
    private final TraceContextPort traceContextPort;

    @Autowired
    private AiGateway aiChatGateway;

    @Autowired
    private com.holzyn.actor.shared.port.project.ProjectPort projectRepository;

    @Autowired(required = false)
    private WorldLoopProperties properties;

    /**
     * 调一次 AI 裁决。
     *
     * @param ctx 上下文
     *
     * @return 三态裁决；不可用时 PARTIAL + AI_UNAVAILABLE
     */
    public ActionVerdict adjudicate(AdjudicationContext ctx) {
        if (ctx == null ) {
            return ActionVerdict.of(Verdict.PARTIAL, "AI_UNAVAILABLE",
                    "他试了，但结果一时说不清。", 0, List.of(), "fallback");
        }
        try {
            String system = PromptResources.system(SCENE);
            if (system == null || system.isBlank()) {
                system = "You adjudicate actions in this world. When you cannot tell, answer PARTIAL - "
                        + "never invent world facts. " + PromptPhrases.JSON_ONLY;
            }
            String user = renderUser(ctx);
            AiChatRequest req = new AiChatRequest(null, List.of(
                    new AiChatRequest.ChatMessage("system", system),
                    new AiChatRequest.ChatMessage("user", user)),
                    0.0, 500, true);
            com.holzyn.actor.shared.dto.project.ProjectView project = projectId(ctx) == null
                    ? null : projectRepository.projectOf(projectId(ctx));
            Long userId = project == null ? null : project.userId();
            Long actorId = ctx.getActor() == null ? null : ctx.getActor().characterId();
            AiChatResult result = traceContextPort.traceAiCall(SCENE, actorId,
                    (Supplier<AiChatResult>) () -> aiChatGateway.chatCompletion(
                            userId, projectId(ctx), null, req));
            String text = result == null || result.content() == null ? null : result.content().trim();
            if (text == null || text.isBlank()) {
                return ActionVerdict.of(Verdict.PARTIAL, "AI_UNAVAILABLE",
                        "他试了，但结果一时说不清。", 0, List.of(), "fallback");
            }
            int maxEffects = properties == null || properties.getAdjudicate() == null
                    ? 4 : properties.getAdjudicate().getAiMaxEffects();
            return AdjudicationParse.parse(text, maxEffects);
        } catch (Exception e) {
            log.warn("[裁决][AI] 调用失败（降级 PARTIAL）: project={} : {}",
                    projectId(ctx), e.getMessage());
            return ActionVerdict.of(Verdict.PARTIAL, "AI_UNAVAILABLE",
                    "他试了，但结果一时说不清。", 0, List.of(), "fallback");
        }
    }

    private static Long projectId(AdjudicationContext ctx) {
        return ctx == null ? null : ctx.getProjectId();
    }

    /** 渲染 user 模板（占位符精确替换；缺资源时退回纯文本上下文）。 */
    private String renderUser(AdjudicationContext ctx) {
        String template = PromptResources.user(SCENE);
        if (template == null || template.isBlank()) {
            template = "[Actor] {{actor_name}}\n[Action] {{action}}\n[Intent] {{intent}}\n"
                    + "[Place] {{location}}\n[Known facts] {{known_facts}}\n[Rules] {{rule_hint}}";
        }
        String actorName = ctx.getActor() == null || ctx.getActor().name() == null
                ? "someone" : ctx.getActor().name();
        String actorRef = ctx.getActor() == null ? "" : "npc:" + ctx.getActor().characterId();
        String action = ctx.getDecision() == null ? "" : ctx.getDecision().path("action").asText("");
        String state = "energy=" + (ctx.getEnergy() == null ? "unknown" : ctx.getEnergy())
                + "; reputation=" + (ctx.getReputation() == null ? "unrecorded" : ctx.getReputation());
        String known = knownFacts(ctx);
        String inventory = ctx.isInventoryKnown()
                ? (ctx.getInventory() == null || ctx.getInventory().isEmpty() ? "empty"
                : ctx.getInventory().stream()
                        .map(i -> i.name() + "x" + i.quantity())
                        .collect(Collectors.joining(", ")))
                : "unknown (this world has no item system yet)";
        String relation = ctx.getTargetName() == null || ctx.getTargetName().isBlank()
                ? "(no target)" : ctx.getTargetName() + ": affinity=" + ctx.getRelationToTarget();
        return template
                .replace("{{actor_name}}", actorName)
                .replace("{{actor_ref}}", actorRef)
                .replace("{{intent}}", ctx.getIntent() == null ? "OTHER" : ctx.getIntent().name())
                .replace("{{action}}", action)
                .replace("{{location}}", nullSafe(ctx.getLocationName()))
                .replace("{{game_time}}", "game second " + ctx.getGameSecond())
                .replace("{{state}}", state)
                .replace("{{relation}}", relation)
                .replace("{{known_facts}}", known)
                .replace("{{inventory}}", inventory)
                .replace("{{market}}", market(ctx))
                .replace("{{craft}}", craft(ctx))
                .replace("{{wear}}", wear(ctx))
                .replace("{{rule_hint}}", ruleHint(ctx));
    }

    /**
     * 交易段：柜台有什么、多少钱、我身上有多少钱。
     *
     * <p>同一世界状态下的文本必须逐字节稳定（利于前缀缓存），所以只用
     * 「卖家 ref + 物品名×数量 + 单价 + 资金」这四类确定量，不掺时间戳/随机。</p>
     */
    private static String market(AdjudicationContext ctx) {
        if (ctx.getSellerRef() == null || !ctx.isCounterpartyStockKnown()) {
            return "(no market data)";
        }
        String currency = ctx.getCurrencyKey() == null ? "coin" : ctx.getCurrencyKey();
        String stock = ctx.getCounterpartyStock() == null || ctx.getCounterpartyStock().isEmpty()
                ? "counter empty"
                : ctx.getCounterpartyStock().stream()
                        .map(i -> i.name() + "x" + i.quantity())
                        .collect(Collectors.joining(", "));
        String price = ctx.getUnitPrice() == null ? "no price marked" : ctx.getUnitPrice() + " " + currency;
        String funds = ctx.getFunds() == null ? "unknown" : ctx.getFunds() + " " + currency;
        return "counter " + ctx.getSellerRef() + ": " + stock + "; unit price " + price
                + "; on me " + funds + (ctx.isCredit() ? "; this one is on credit" : "");
    }

    /**
     * 制作段（I3）：要做什么、要哪些材料、要什么设施、手上还有没有活。
     *
     * <p>与交易段同口径：只用确定量（配方键/产出/材料总量/设施名/耗时），
     * 同一世界状态下文本逐字节稳定，利于前缀缓存。</p>
     */
    private static String craft(AdjudicationContext ctx) {
        if (!ctx.isCraftDataKnown()) {
            return "(no crafting data)";
        }
        CraftRecipeView recipe = ctx.getRecipe();
        if (recipe == null) {
            return "(no known recipe for this)";
        }
        int batches = Math.max(1, ctx.getCraftBatches());
        String inputs = recipe.inputs() == null || recipe.inputs().isEmpty() ? "no materials needed"
                : recipe.inputs().stream()
                        .map(i -> i.itemKey() + "x" + i.totalFor(batches))
                        .collect(Collectors.joining(", "));
        String facility;
        if (!recipe.needsFacility()) {
            facility = "can be done anywhere";
        } else if (ctx.getCraftFacilityRef() == null) {
            facility = "missing a " + recipe.facilityType();
        } else {
            facility = recipe.facilityType() + " (" + nullSafe(ctx.getCraftFacilityName()) + ")";
        }
        String busy = ctx.getCraftBusyRecipeKey() == null ? ""
                : "; still unfinished: " + ctx.getCraftBusyRecipeKey();
        return recipe.recipeKey() + " -> " + recipe.outputItemKey() + "x" + recipe.totalOutput(batches)
                + "; materials " + inputs + "; facility " + facility
                + "; takes " + recipe.totalMinutes(batches) + " minutes" + busy;
    }

    /**
     * 装备段（I4）：手上拿着什么、成色如何、身上还带着什么。
     *
     * <p>与交易/制作段同口径：只用确定量（物品名/槽位/成色/耐久），同一世界状态下
     * 文本逐字节稳定，利于前缀缓存。</p>
     */
    private static String wear(AdjudicationContext ctx) {
        if (!ctx.isWearDataKnown()) {
            return "(no wear or equipment data)";
        }
        if (!ctx.isEquipmentKnown()) {
            return "(unknown what he is holding)";
        }
        if (ctx.getEquipment() == null || ctx.getEquipment().isEmpty()) {
            return "empty-handed";
        }
        StringBuilder sb = new StringBuilder();
        for (com.holzyn.actor.shared.dto.item.EquipmentView view : ctx.getEquipment()) {
            if (view == null) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append("; ");
            }
            sb.append(view.slot()).append(": ").append(view.name())
                    .append(" (condition ").append(view.condition())
                    .append(", ").append(view.conditionLabel())
                    .append(", durability ").append(view.durability()).append(')');
        }
        return sb.length() == 0 ? "empty-handed" : sb.toString();
    }

    private static String knownFacts(AdjudicationContext ctx) {
        if (ctx.getKnownFacts() == null || ctx.getKnownFacts().isEmpty()) {
            return "(none)";
        }
        StringBuilder sb = new StringBuilder();
        for (ActorWorldFact f : ctx.getKnownFacts()) {
            if (f == null) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append('\n');
            }
            sb.append("- ").append(nullSafe(f.getName())).append(": ").append(nullSafe(f.getStateText()));
        }
        return sb.length() == 0 ? "(none)" : sb.toString();
    }

    /** Hint from the rule pre-check, the reason a rule verdict came back unsure. */
    private static String ruleHint(AdjudicationContext ctx) {
        if (ctx.getIntent() == null) {
            return "The rules cannot classify this; judge it by common sense.";
        }
        return switch (ctx.getIntent()) {
            case TRADE -> "Something in the stock, price or funds is unknown; do not invent stock or money.";
            case CRAFT -> "Something in the recipe, materials or facility is unknown; do not invent materials or "
                    + "output, and do not finish the work for him.";
            case ATTACK -> "Something in the equipment or durability is unknown; do not invent a weapon, and do "
                    + "not kill anyone (this build has no death).";
            case REPAIR -> "Something in what he holds or wears, or its durability, is unknown; do not repair "
                    + "something he is not carrying.";
            case EQUIP -> "It is unknown what he actually carries; do not hand him equipment out of nowhere.";
            default -> "The rules found no clear obstacle.";
        };
    }

    private static String nullSafe(String s) {
        return s == null ? "" : s;
    }
}

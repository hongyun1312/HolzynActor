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

import com.holzyn.actor.domain.world.adjudicate.model.ActionIntent;
import com.holzyn.actor.domain.world.adjudicate.model.IntentKind;
import com.holzyn.actor.shared.dto.ActionPlanView;
import com.holzyn.actor.shared.util.ActionTexts;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * 计划 JSON → {@link ActionIntent} 的<b>唯一解读点</b>（P4）。
 *
 * <p><b>为什么必须唯一</b>：这段 JSON 有三种历史形态（{@code actionType} 与 {@code type} 并存、
 * 只有 {@code type}、{@code action} 被套成 JSON 字面量），判定顺序本身就是业务口径。
 * 一旦「裁决器按一种顺序读、结论回送按另一种顺序读」，就会出现「规则判成 TRADE、回给角色的
 * 结论写着 OTHER」这类对不上的事故——而且两边各自都「测试通过」。</p>
 *
 * <p><b>为什么是静态工具而不是 Spring Bean</b>：它没有任何状态（分类器由调用方传入），
 * 做成 Bean 只会在 {@code ActionAdjudicationService} 里多一个 {@code @Autowired} 字段
 * （R03 冻结库只减不增），或逼着改它的构造器（既有 15 个用例的构造点）。静态入口同时让
 * 「谁解读过意图」只能有一个答案：{@code ActionIntentReader.of(...)}。</p>
 *
 * <p><b>三条解读口径（顺序不可换）</b>：</p>
 * <ol>
 *   <li>动作类型先读 {@code actionType}、空则读 {@code type}。只读 {@code type} 会把
 *       {@code start_action}/{@code move_to} 这类<b>动作类型</b>当成「语义分类」，于是
 *       {@code rest}/{@code custom}/{@code move}/{@code speak} 全部落进 {@code OTHER}，
 *       规则链整条形同虚设（2026-11-08 整世界长跑：8 个角色 3 游戏小时零 consume / 零 trade）；</li>
 *   <li>动作文本先 {@link ActionTexts#unwrap} 再分类——模型偶尔把内层契约套成字符串，
 *       不解包就是拿整段 JSON 去认买卖词；</li>
 *   <li>词表分类落空、且计划<b>没有</b> {@code actionType} 时，再按自由文本认一次。
 *       旧形态计划（空间候选/发育骨架）只有语义 {@code type}，按词表必然 OTHER，
 *       「在集市口歇脚，等对方买完再进镇买吃食」这类计划会白放过去。绝不覆盖已判出的意图
 *       （否则 speak/move 会被错判成 TRADE）。</li>
 * </ol>
 */
public final class ActionIntentReader {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** 默认紧急度（角色无重要度时）。 */
    private static final int DEFAULT_URGENCY = 3;

    private ActionIntentReader() {
    }

    /**
     * 解读一条计划。
     *
     * @param plan 计划视图（可空；空时返回空的 OTHER 意图）
     *
     * @param classifier 意图分类器（可空=一律 OTHER，规则走 fail-open）
     *
     * @param fallbackUrgency 决策未写 {@code urgency} 时的回退值（通常是角色重要度；{@code null} 按 3）
     *
     * @return 意图（永不 {@code null}）
     */
    public static ActionIntent of(ActionPlanView plan, IntentClassifier classifier, Integer fallbackUrgency) {
        JsonNode decision = readDecision(plan == null ? null : plan.actionJson());
        String actionType = decision.path("actionType").asText("");
        String rawType = decision.path("type").asText("");
        String type = actionType.isBlank() ? rawType : actionType;
        String action = ActionTexts.unwrap(decision.path("action").asText(""));
        if (action == null) {
            action = "";
        }
        IntentKind intent = classifier == null ? IntentKind.OTHER : classifier.classify(type, action);
        if (intent == IntentKind.OTHER && classifier != null && actionType.isBlank() && !action.isBlank()) {
            intent = classifier.classify("start_action", action);
        }
        String target = decision.path("target").asText("");
        if (target.isBlank()) {
            target = decision.path("params").path("move").path("to").asText("");
        }
        int urgency = decision.path("urgency").asInt(
                fallbackUrgency == null ? DEFAULT_URGENCY : fallbackUrgency);
        return new ActionIntent(intent, type, action, target == null ? "" : target.trim(), urgency, decision);
    }

    /**
     * 解析计划 JSON；坏 JSON / 空串返回空对象（裁决仍需有底稿，不能在解析层硬失败）。
     *
     * @param json 计划动作 JSON
     *
     * @return 决策树（永不 {@code null}）
     */
    public static JsonNode readDecision(String json) {
        if (json == null || json.isBlank()) {
            return MAPPER.createObjectNode();
        }
        try {
            return MAPPER.readTree(json);
        } catch (Exception e) {
            return MAPPER.createObjectNode();
        }
    }
}

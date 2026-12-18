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

package com.holzyn.actor.domain.growth.space;

import com.holzyn.actor.shared.dto.decision.ChoiceVerdictView;
import com.holzyn.actor.shared.dto.decision.DecisionOptionView;
import com.holzyn.actor.shared.dto.decision.DecisionSubjectView;
import com.holzyn.actor.shared.dto.decision.DecisionWeightView;
import com.holzyn.actor.shared.dto.decision.SpaceSemanticVerdictView;
import com.holzyn.actor.shared.dto.decision.SubjectBooleanVerdictView;
import com.holzyn.actor.shared.port.decision.DecisionGatePort;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * 空间候选选择 · 判定编排工具。
 * <p><b>职责</b>：把候选集 + precondition 上下文 + 情境文本编排为一次 决策模型 混合判定
 * （1 state = N 个语义条件 boolean + 1 个行动 choice，<b>一次前向</b>）并解析选中候选：</p>
 * <ol>
 * <li><b>precondition 程序化过滤</b>（{@link SpacePreconditionEvaluator}）：可程序化判定的
 * 条件直接过滤（不满足出局）；语义性条件归 UNKNOWN → 交给判定层的 boolean 批量；</li>
 * <li><b>语义判定</b>（{@link DecisionGatePort#judgeSpaceSemantics}）：每个 UNKNOWN 条件一题
 * + 一个行动 choice 题——同 state 一次请求（候选 ≤8 → 题数 ≤9，远低于 96 上限）；</li>
 * <li><b>选中复核</b>：choice 选中项的语义条件 boolean=false → 从可接受集
 * （程序化满足 + 语义条件判定为真）按 choice 分布<b>归一化重采样</b>——模型判据与
 * 程序化事实冲突时以程序化为准（候选描述本身已要求「只选此刻真正可能做的」）；</li>
 * <li><b>失败回退</b>：判定不可用/未启用/可接受集为空 → null（调用方回退 Qwen 现状/程序化，
 * 零阻断）。</li>
 * </ol>
 * <p><b> 换契约</b>：原来这里直接拼 {@code DecisionQuestion}/{@code DecisionState} 并调
 * {@code DecisionGate.mixedDecisions}，现在只交「条件原文 + 候选 + 情境」三个事实，题型/模板/采样
 * 全在判定层。程序化过滤与复核重采样仍留在本类——前者依赖 growth 的上下文，后者是「模型与事实
 * 冲突时信谁」的业务裁决。</p>
 * <p>纯静态可单测（端口用 mock）。</p>
 */
public final class SpaceDecisionServiceUtils {

    private static final org.slf4j.Logger log =
            org.slf4j.LoggerFactory.getLogger(SpaceDecisionServiceUtils.class);

    private SpaceDecisionServiceUtils() {
    }

    /**
     * 空间候选判定编排（一次前向）：precondition 程序化过滤 → 语义条件 + 行动 choice →
     * 选中复核/重采样 → 返回选中候选。
     *
     * @param gate 判定层端口（null → null）
     *
     * @param projectId 项目 ID
     *
     * @param characterId 角色 ID（state id 用）
     *
     * @param candidates 候选集（≥2 项；来自 {@link SpaceDecisionCandidates#candidatesFrom}）
     *
     * @param pctx precondition 程序化判定上下文
     *
     * @param stateText 角色此刻情境文本（含时刻/状态/在场者/天气/地点/内心/事件，判据自包含）
     *
     * @return 选中候选（null=判定不可用/未启用/失败/可接受集为空 → 调用方回退）
     */
    public static SpaceDecisionCandidates.SpaceCandidate decide(
            DecisionGatePort gate, Long projectId, Long characterId,
            List<SpaceDecisionCandidates.SpaceCandidate> candidates,
            SpacePreconditionEvaluator.Context pctx, String stateText) {
        if (gate == null || candidates == null || candidates.size() < 2) {
            return null;
        }
        if (!gate.enabled(DecisionGatePort.SCENE_SPACE_DECISION)) {
            // 判定层没开：社交聚集不跟着失效。「去茶馆坐坐」这类候选自带目标地点、语义上不需要裁决，
            // 若也一起返回 null，整轮运行里聚集候选一次都不会被采纳（实测 4 个游戏日 0 次）。
            // 其余空间候选仍按原口径返回 null，交调用方走程序化路径。
            SpaceDecisionCandidates.SpaceCandidate gather = pickGathering(candidates, projectId, characterId);
            if (gather != null) {
                log.info("[社交聚集] 判定层未启用，程序化直选聚集目标：project={} char={} → {}",
                        projectId, characterId, gather.target());
            }
            return gather;
        }
        try {
            // ① precondition 程序化过滤（NOT_SATISFIED 出局；UNKNOWN 进语义批量）
            List<SpaceDecisionCandidates.SpaceCandidate> kept = new ArrayList<>();
            Map<String, SpaceDecisionCandidates.SpaceCandidate> unknownPc = new LinkedHashMap<>();
            for (SpaceDecisionCandidates.SpaceCandidate c : candidates) {
                if (c.precondition() == null || c.precondition().isBlank()) {
                    kept.add(c);
                    continue;
                }
                SpacePreconditionEvaluator.Verdict v =
                        SpacePreconditionEvaluator.evaluate(c.precondition(), pctx);
                if (v == SpacePreconditionEvaluator.Verdict.SATISFIED) {
                    kept.add(c);
                } else if (v == SpacePreconditionEvaluator.Verdict.UNKNOWN) {
                    unknownPc.put(c.key(), c);
                }
                // NOT_SATISFIED → 候选出局
            }
            kept.addAll(unknownPc.values());
            if (kept.size() < 2) {
                return null;
            }
            // ② 语义判定（N 个 UNKNOWN 条件 + 行动 choice，同一 state 一次前向）
            List<DecisionSubjectView> preconditions = new ArrayList<>();
            for (SpaceDecisionCandidates.SpaceCandidate c : unknownPc.values()) {
                preconditions.add(new DecisionSubjectView(c.key(), c.precondition()));
            }
            List<DecisionOptionView> actions = new ArrayList<>();
            Map<String, SpaceDecisionCandidates.SpaceCandidate> byKey = new LinkedHashMap<>();
            for (SpaceDecisionCandidates.SpaceCandidate c : kept) {
                actions.add(new DecisionOptionView(c.key(), c.questionText()));
                byKey.put(c.key(), c);
            }
            SpaceSemanticVerdictView verdict = gate.judgeSpaceSemantics(projectId, characterId,
                    stateText, preconditions, actions);
            if (verdict == null || !verdict.enabled()) {
                return null;
            }
            // ③ 可接受集（程序化满足项 + 语义条件判定为真项）
            Map<String, Boolean> semanticPassed = new LinkedHashMap<>();
            for (SubjectBooleanVerdictView v : verdict.preconditions()) {
                if (v == null || v.subject() == null || v.verdict() == null) {
                    continue;
                }
                semanticPassed.put(v.subject(),
                        v.verdict().adopted() && Boolean.TRUE.equals(v.verdict().value()));
            }
            List<String> acceptedKeys = new ArrayList<>();
            for (SpaceDecisionCandidates.SpaceCandidate c : kept) {
                if (!unknownPc.containsKey(c.key())) {
                    acceptedKeys.add(c.key());
                    continue;
                }
                if (Boolean.TRUE.equals(semanticPassed.get(c.key()))) {
                    acceptedKeys.add(c.key());
                }
            }
            if (acceptedKeys.isEmpty()) {
                return null;
            }
            ChoiceVerdictView choice = verdict.action();
            if (choice == null || !choice.adopted() || choice.chosen() == null) {
                return null;
            }
            SpaceDecisionCandidates.SpaceCandidate chosen = byKey.get(choice.chosen());
            if (chosen == null) {
                return null;
            }
            if (!acceptedKeys.contains(chosen.key())) {
                // ④ 选中项语义条件不满足 → 从可接受集按 choice 分布归一化重采样
                return reSampleAccepted(gate, choice, acceptedKeys, byKey);
            }
            return chosen;
        } catch (Exception e) {
            return null;
        }
    }

    /** 按 choice 分布 ∩ 可接受集归一化重采样（分布缺失 → 均匀随机）。 */
    private static SpaceDecisionCandidates.SpaceCandidate reSampleAccepted(
            DecisionGatePort gate, ChoiceVerdictView choice,
            List<String> acceptedKeys,
            Map<String, SpaceDecisionCandidates.SpaceCandidate> byKey) {
        Map<String, Double> raw = new LinkedHashMap<>();
        for (DecisionWeightView weight : choice.weights()) {
            if (weight != null && weight.key() != null && weight.weight() > 0) {
                raw.put(weight.key(), weight.weight());
            }
        }
        List<DecisionWeightView> keptWeights = new ArrayList<>();
        double sum = 0;
        for (String key : acceptedKeys) {
            Double p = raw.get(key);
            if (p != null && p > 0) {
                keptWeights.add(new DecisionWeightView(key, p));
                sum += p;
            }
        }
        if (keptWeights.isEmpty()) {
            // 分布不可用时「按可接受集的内容定序」选取，不再 new Random。
            // 这里没有世界时刻/角色上下文可用来派生种子，候选集本身就是唯一稳定的熵源；
            // 用内容哈希的好处是同一个候选集永远选到同一个——改造前同一份输入两次跑可能选到不同项，
            // 回放「为什么这次去了集市」时无法解释。
            int index = Math.floorMod(acceptedKeys.hashCode(), acceptedKeys.size());
            return byKey.get(acceptedKeys.get(index));
        }
        final double total = sum;
        List<DecisionWeightView> normalized = new ArrayList<>();
        for (DecisionWeightView weight : keptWeights) {
            normalized.add(new DecisionWeightView(weight.key(), weight.weight() / total));
        }
        String re = gate.sample(DecisionGatePort.SCENE_SPACE_DECISION, normalized);
        return re == null ? null : byKey.get(re);
    }

    /**
     * 判定层不可用时的社交聚集直选（程序化口径，0 AI）。
     *
     * <p><b>为什么需要它</b>：聚集候选（{@code gatherN}，带目标地点、由
     * {@code SocialGatheringCandidates} 按「独处 + 非深夜 + 不在社交中心」生成）本身不需要语义裁决——
     * 但整条空间候选链在判定层关闭时统一返回 {@code null}，于是「居民自己流向热闹处」这件事
     * 在判定层关闭的世界里一次都不会发生（实测 4 个游戏日 0 次）。因此这里只对聚集候选开口子，
     * 其余候选的行为完全不变。</p>
     *
     * <p>选择用 {@code (projectId, characterId)} 的稳定哈希取模：同一角色每次决策取到同一个中心，
     * 不会因为在两个中心之间反复横跳；不同角色分散到不同中心，世界看起来更像各去各的。</p>
     *
     * @param candidates 候选集（含通用项与空间项）
     *
     * @param projectId 项目 ID
     *
     * @param characterId 角色 ID
     *
     * @return 选中的聚集候选；没有聚集候选时 {@code null}
     */
    static SpaceDecisionCandidates.SpaceCandidate pickGathering(
            List<SpaceDecisionCandidates.SpaceCandidate> candidates, Long projectId, Long characterId) {
        List<SpaceDecisionCandidates.SpaceCandidate> gathers = new ArrayList<>();
        if (candidates != null) {
            for (SpaceDecisionCandidates.SpaceCandidate c : candidates) {
                if (c != null && c.key() != null
                        && c.key().startsWith(SocialGatheringCandidates.KEY_PREFIX)) {
                    gathers.add(c);
                }
            }
        }
        if (gathers.isEmpty()) {
            return null;
        }
        int seed = java.util.Objects.hash(projectId, characterId);
        return gathers.get(Math.floorMod(seed, gathers.size()));
    }
}

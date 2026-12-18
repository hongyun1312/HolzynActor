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

package com.holzyn.actor.ai.decision.plugin;

import com.holzyn.actor.ai.decision.DecisionQuestion;
import com.holzyn.actor.ai.decision.DecisionSampler;
import com.holzyn.actor.ai.decision.DecisionState;
import com.holzyn.actor.ai.decision.gate.DecisionGate;
import com.holzyn.actor.ai.decision.gate.DecisionScenes;
import com.holzyn.actor.ai.decision.gate.DecisionTemplates;
import com.holzyn.actor.shared.dto.decision.BooleanVerdictView;
import com.holzyn.actor.shared.dto.decision.ChoiceVerdictView;
import com.holzyn.actor.shared.dto.decision.DecisionChoiceView;
import com.holzyn.actor.shared.dto.decision.DecisionOptionView;
import com.holzyn.actor.shared.dto.decision.DecisionSubjectView;
import com.holzyn.actor.shared.dto.decision.DecisionWeightView;
import com.holzyn.actor.shared.dto.decision.PersonaShiftVerdictView;
import com.holzyn.actor.shared.dto.decision.RelationDeltaVerdictView;
import com.holzyn.actor.shared.dto.decision.ScoreVerdictView;
import com.holzyn.actor.shared.dto.decision.SpaceSemanticVerdictView;
import com.holzyn.actor.shared.dto.decision.SubjectBooleanVerdictView;
import com.holzyn.actor.shared.dto.decision.SubjectChoiceVerdictView;
import com.holzyn.actor.shared.dto.decision.SubjectScoreVerdictView;
import com.holzyn.actor.shared.port.decision.DecisionGatePort;
import org.springframework.beans.factory.ObjectProvider;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 判定层端口的过渡实现（P102 起； 加宽为 P116 的九动词； 随 decision 构件收口）。
 *
 * <p><b>为什么这里固定用某个模板</b>：本端口的调用方只交「事实」（情境文本、主体、候选项），
 * 「问哪道题」由本层决定。若把模板选择交给调用方，判定层的题型知识与场景注册表就会散落到
 * 每个调用点——那正是 P102 拒绝暴露 {@code DecisionQuestion}/{@code DecisionState} 的原因。</p>
 *
 * <p><b>为什么候选项要转成 {@code LinkedHashMap}</b>：判定层接口收 {@code Map}，而它的提示词
 * 编号是按插入序生成的。契约侧给有序列表，适配器转成 {@code LinkedHashMap} 保住顺序，
 * 否则同一次判定重跑会得到不同 prompt（不可复现）。</p>
 *
 * <p><b>为什么 {@code disabled()} 与 {@code rejected()} 要分开</b>：前者表示「这个场景没开」，
 * 调用方应回到程序化兜底（零 AI 成本）；后者表示「开了但没给出可用答案」，调用方可能升级
 * 更强的模型或保留旧结论。两者的日志与预算处置不同，折叠成一个布尔会让线上问题无法归因。</p>
 */
public class DecisionGatePortAdapter implements DecisionGatePort {

    /** 人群行动单选题的问题键（与 legacy {@code QID_CROWD_ACTION} 同值）。 */
    private static final String QID_CROWD_ACTION = "action";

    /** 意外判定问题键（与 legacy {@code AccidentJudge.QID_ACCIDENT} 同值）。 */
    private static final String QID_ACCIDENT = "accident";

    /** 注意力档位问题键（与 legacy {@code CognitiveAttentionService.QID_ATTENTION_STATE} 同值）。 */
    private static final String QID_ATTENTION_STATE = "attention_state";

    /** 微决策意向问题键（与 legacy {@code QID_MICRO_INTENT} 同值）。 */
    private static final String QID_MICRO_INTENT = "micro_intent";

    /** 事件相关度问题键（与 legacy {@code QID_EVENT_RELEVANCE} 同值）。 */
    private static final String QID_EVENT_RELEVANCE = "event_relevance";

    /** 人格偏移强度问题键（与 legacy {@code QID_SHIFT_STRENGTH} 同值）。 */
    private static final String QID_SHIFT_STRENGTH = "shift_strength";

    /** 人格偏移方向问题键（与 legacy {@code QID_SHIFT_DIRECTION} 同值）。 */
    private static final String QID_SHIFT_DIRECTION = "shift_direction";

    /** 关系量级问题键（与 legacy {@code QID_DELTA_MAGNITUDE} 同值）。 */
    private static final String QID_DELTA_MAGNITUDE = "delta_magnitude";

    /** 关系方向问题键（与 legacy {@code QID_DELTA_DIRECTION} 同值）。 */
    private static final String QID_DELTA_DIRECTION = "delta_direction";

    /** 空间行动选择题的问题键（与 legacy {@code SpaceDecisionServiceUtils.ACTION_QID} 同值）。 */
    private static final String ACTION_QID = "action";

    /** 空间语义前置条件的问题键前缀（与 legacy {@code PRECOND_QID_PREFIX} 同值）。 */
    private static final String PRECOND_QID_PREFIX = "pc";

    /** 生育意愿问题键（与 legacy {@code FertilityJudge.QID} 同值）。 */
    private static final String QID_FERTILITY = "fertility";

    /** 求婚问题键（与 legacy {@code ProposalJudge.QID} 同值）。 */
    private static final String QID_PROPOSAL = "proposal";

    /** 心动问题键（与 legacy {@code RomanceAttractionJudge.QID} 同值）。 */
    private static final String QID_ATTRACT = "attract";

    /** 面具情境问题键（与 legacy {@code MaskContextJudge.QID} 同值）。 */
    private static final String QID_CONTEXT = "context";

    /** 面具破绽问题键（与 legacy {@code MaskBreachJudge.QID} 同值）。 */
    private static final String QID_BREACH = "breach";

    /** 情形文本进 state 时的截断长度（与 legacy {@code SpaceTriggerJudge} 一致）。 */
    private static final int STATE_TEXT_MAX = 200;

    private final ObjectProvider<DecisionGate> gateProvider;

    /**
 * 确定性随机源：{@code sample(scene, weights)} 的加权抽样流。
     *
     * <p><b>为什么种子只能来自「场景 + 权重内容」</b>：P116 的 {@code sample} 签名只收场景与权重，
     * 没有 projectId/characterId/时刻可用来派生种子（改签名等于改冻结契约 + 全部调用点）。
     * 候选集与权重本身就是本方法唯一的稳定输入，用其内容哈希做种子，同一份输入永远抽到同一项——
     * 与 {@code SpaceDecisionServiceUtils} 的「无分布时按内容定序」完全同口径，两条兜底路径不再互相矛盾。</p>
     */
    private final com.holzyn.actor.shared.kernel.DeterministicRandom deterministicRandom;

    /** 社交意愿门控（可空＝未装配时 fail-open 愿意）。 */
    private final ObjectProvider<com.holzyn.actor.ai.decision.social.SocialWillingnessGate> willingnessProvider;

    /** 冲突仲裁判定（可空＝未装配时调用方回退自身协商）。 */
    private final ObjectProvider<com.holzyn.actor.ai.decision.gate.NegotiateJudge> negotiateProvider;

    /**
     * 构造器。
     *
     * @param gateProvider 判定闸（可能不存在：判定层 fail-closed 时）
     *
     * @param willingnessProvider 社交意愿门控（可能不存在）
     *
     * @param negotiateProvider 冲突仲裁判定（可能不存在）
     *
 * @param deterministicRandom 确定性随机源（{@code null}=未装配，采样退化 argmax）
     */
    public DecisionGatePortAdapter(ObjectProvider<DecisionGate> gateProvider,
                                   ObjectProvider<com.holzyn.actor.ai.decision.social.SocialWillingnessGate>
                                           willingnessProvider,
                                   ObjectProvider<com.holzyn.actor.ai.decision.gate.NegotiateJudge>
                                           negotiateProvider,
                                   com.holzyn.actor.shared.kernel.DeterministicRandom deterministicRandom) {
        this.gateProvider = gateProvider;
        this.willingnessProvider = willingnessProvider;
        this.negotiateProvider = negotiateProvider;
        this.deterministicRandom = deterministicRandom;
    }

    @Override
    public boolean enabled(String scene) {
        DecisionGate gate = gateProvider.getIfAvailable();
        if (gate == null) {
            return false;
        }
        String effective = scene == null || scene.isBlank() ? DecisionScenes.CROWD_DECISION : scene;
        return gate.isEnabled(effective);
    }

    @Override
    public DecisionChoiceView choice(long projectId, long characterId, String stateKey,
                                     String stateText, List<DecisionOptionView> options) {
        DecisionGate gate = gateProvider.getIfAvailable();
        if (gate == null || options == null || options.size() < 2) {
            return DecisionChoiceView.rejected();
        }
        Map<String, String> candidates = candidatesOf(options);
        if (candidates.size() < 2) {
            return DecisionChoiceView.rejected();
        }
        Map<String, DecisionQuestion> questions = DecisionState.newQuestions();
        questions.put(QID_CROWD_ACTION, DecisionTemplates.crowdQuestion(candidates));
        DecisionState state = DecisionState.text(stateKey, stateText, questions);
        DecisionGate.ChoiceOutcome outcome = gate.choiceDecision(projectId, characterId,
                DecisionScenes.CROWD_DECISION, state, QID_CROWD_ACTION);
        if (outcome == null || !outcome.adopted() || outcome.chosen() == null || outcome.chosen().isBlank()) {
            return DecisionChoiceView.rejected();
        }
        return new DecisionChoiceView(true, outcome.chosen());
    }

    @Override
    public String samplingMode(String scene) {
        DecisionGate gate = gateProvider.getIfAvailable();
        if (gate == null) {
            return "sample";
        }
        return gate.samplingMode(scene);
    }

    @Override
    public String sample(String scene, List<DecisionWeightView> weights) {
        if (weights == null || weights.isEmpty()) {
            return null;
        }
        Map<String, Double> probabilities = new LinkedHashMap<>();
        double sum = 0;
        for (DecisionWeightView weight : weights) {
            if (weight == null || weight.key() == null || weight.key().isBlank() || weight.weight() <= 0) {
                continue;
            }
            probabilities.put(weight.key(), weight.weight());
            sum += weight.weight();
        }
        if (probabilities.isEmpty() || sum <= 0) {
            return null;
        }
        // 抽样流按「场景 + 权重内容」定种子（见字段注释），同一输入永远同一结果
        long seed = scene == null ? 0L : scene.hashCode();
        for (Map.Entry<String, Double> e : probabilities.entrySet()) {
            seed = seed * 31L + e.getKey().hashCode() * 31L + Double.hashCode(e.getValue());
        }
        String sampled = DecisionSampler.choose(probabilities, samplingMode(scene),
                deterministicRandom == null ? null : deterministicRandom.randomOf(
                        "decision", "scene:" + scene + ":weights:" + seed, 0L, "decision." + scene));
        return sampled;
    }

    @Override
    public PersonaShiftVerdictView judgePersonaShift(long projectId, long characterId, String stateText) {
        DecisionGate gate = gateProvider.getIfAvailable();
        if (gate == null || !gate.isEnabled(DecisionScenes.PERSONA_SHIFT)) {
            return PersonaShiftVerdictView.disabled();
        }
        Map<String, DecisionQuestion> questions = DecisionState.newQuestions();
        questions.put(QID_SHIFT_STRENGTH, DecisionTemplates.personaShiftEvidenceQuestion());
        questions.put(QID_SHIFT_DIRECTION, DecisionTemplates.personaShiftDirectionQuestion());
        DecisionState state = DecisionState.text(DecisionScenes.PERSONA_SHIFT, stateText, questions);
        Map<String, Object> results = gate.mixedDecisions(projectId, characterId,
                DecisionScenes.PERSONA_SHIFT, state, mixedKinds());
        return new PersonaShiftVerdictView(true,
                scoreOf(results == null ? null : results.get(QID_SHIFT_STRENGTH)),
                choiceOf(results == null ? null : results.get(QID_SHIFT_DIRECTION)));
    }

    @Override
    public List<SubjectBooleanVerdictView> judgeAccident(long projectId, List<DecisionSubjectView> subjects) {
        DecisionGate gate = gateProvider.getIfAvailable();
        if (gate == null || subjects == null || subjects.isEmpty()
                || !gate.isEnabled(DecisionScenes.ACCIDENT)) {
            return List.of();
        }
        Map<String, DecisionState> states = new LinkedHashMap<>();
        for (DecisionSubjectView subject : subjects) {
            if (subject == null || subject.subject() == null) {
                continue;
            }
            Map<String, DecisionQuestion> questions = DecisionState.newQuestions();
            questions.put(QID_ACCIDENT, DecisionTemplates.accidentQuestion());
            states.put(subject.subject(),
                    DecisionState.text(subject.subject(), subject.text(), questions));
        }
        if (states.isEmpty()) {
            return List.of();
        }
        Map<String, DecisionGate.BooleanOutcome> results = gate.booleanDecisions(
                projectId, DecisionScenes.ACCIDENT, states, QID_ACCIDENT);
        List<SubjectBooleanVerdictView> out = new ArrayList<>();
        for (DecisionSubjectView subject : subjects) {
            if (subject == null || subject.subject() == null) {
                continue;
            }
            out.add(new SubjectBooleanVerdictView(subject.subject(),
                    booleanOf(results == null ? null : results.get(subject.subject()))));
        }
        return out;
    }

    @Override
    public List<SubjectScoreVerdictView> judgeAttention(long projectId, List<DecisionSubjectView> subjects) {
        return batchScore(projectId, DecisionScenes.ATTENTION, subjects, QID_ATTENTION_STATE,
                DecisionTemplates.attentionStateQuestion());
    }

    @Override
    public List<SubjectChoiceVerdictView> judgeMicroIntent(long projectId, List<DecisionSubjectView> subjects) {
        DecisionGate gate = gateProvider.getIfAvailable();
        if (gate == null || subjects == null || subjects.isEmpty()
                || !gate.isEnabled(DecisionScenes.MICRO_DECISION)) {
            return List.of();
        }
        Map<String, DecisionState> states = singleQuestionStates(subjects, QID_MICRO_INTENT,
                DecisionTemplates.microIntentQuestion());
        if (states.isEmpty()) {
            return List.of();
        }
        Map<String, Map<String, Object>> results = gate.mixedBatchDecisions(projectId,
                DecisionScenes.MICRO_DECISION, states,
                Map.of(QID_MICRO_INTENT, DecisionQuestion.TYPE_CHOICE));
        List<SubjectChoiceVerdictView> out = new ArrayList<>();
        for (DecisionSubjectView subject : subjects) {
            if (subject == null || subject.subject() == null) {
                continue;
            }
            Map<String, Object> per = results == null ? null : results.get(subject.subject());
            out.add(new SubjectChoiceVerdictView(subject.subject(),
                    choiceOf(per == null ? null : per.get(QID_MICRO_INTENT))));
        }
        return out;
    }

    @Override
    public List<SubjectScoreVerdictView> judgeEventRelevance(long projectId, List<DecisionSubjectView> subjects,
                                                             String eventText) {
        return batchScore(projectId, DecisionScenes.ATTENTION, subjects, QID_EVENT_RELEVANCE,
                DecisionTemplates.eventRelevanceQuestion(eventText));
    }

    @Override
    public BooleanVerdictView judgeSpaceTrigger(long projectId, long characterId, String stateKey,
                                                String changeText, String questionKey) {
        DecisionGate gate = gateProvider.getIfAvailable();
        if (gate == null || !gate.isEnabled(DecisionScenes.SPACE_TRIGGER)) {
            return BooleanVerdictView.disabled();
        }
        String key = questionKey == null || questionKey.isBlank() ? DecisionScenes.SPACE_TRIGGER : questionKey;
        Map<String, DecisionQuestion> questions = DecisionState.newQuestions();
        questions.put(key, DecisionTemplates.spaceTriggerQuestion(changeText));
        DecisionState state = DecisionState.text(stateKey, truncate(changeText, STATE_TEXT_MAX), questions);
        return booleanOf(gate.booleanDecision(projectId, characterId, DecisionScenes.SPACE_TRIGGER,
                state, key));
    }

    @Override
    public RelationDeltaVerdictView judgeRelationDelta(long projectId, long characterId, String stateKey,
                                                       String stateText) {
        DecisionGate gate = gateProvider.getIfAvailable();
        if (gate == null || !gate.isEnabled(DecisionScenes.RELATION_DELTA)) {
            return RelationDeltaVerdictView.disabled();
        }
        Map<String, DecisionQuestion> questions = DecisionState.newQuestions();
        questions.put(QID_DELTA_MAGNITUDE, DecisionTemplates.relationDeltaMagnitudeQuestion());
        questions.put(QID_DELTA_DIRECTION, DecisionTemplates.relationDeltaDirectionQuestion());
        DecisionState state = DecisionState.text(stateKey, stateText, questions);
        Map<String, Object> results = gate.mixedDecisions(projectId, characterId,
                DecisionScenes.RELATION_DELTA, state,
                Map.of(QID_DELTA_MAGNITUDE, DecisionQuestion.TYPE_SCORE,
                        QID_DELTA_DIRECTION, DecisionQuestion.TYPE_CHOICE));
        return new RelationDeltaVerdictView(true,
                scoreOf(results == null ? null : results.get(QID_DELTA_MAGNITUDE)),
                choiceOf(results == null ? null : results.get(QID_DELTA_DIRECTION)));
    }

    @Override
    public SpaceSemanticVerdictView judgeSpaceSemantics(long projectId, long characterId, String stateText,
                                                        List<DecisionSubjectView> preconditions,
                                                        List<DecisionOptionView> actions) {
        DecisionGate gate = gateProvider.getIfAvailable();
        Map<String, String> candidates = candidatesOf(actions);
        if (gate == null || candidates.size() < 2 || !gate.isEnabled(DecisionScenes.SPACE_DECISION)) {
            return SpaceSemanticVerdictView.disabled();
        }
        Map<String, DecisionQuestion> questions = DecisionState.newQuestions();
        Map<String, String> qidKinds = new LinkedHashMap<>();
        Map<String, String> qidToSubject = new LinkedHashMap<>();
        if (preconditions != null) {
            int index = 0;
            for (DecisionSubjectView precondition : preconditions) {
                if (precondition == null || precondition.subject() == null) {
                    continue;
                }
                String qid = PRECOND_QID_PREFIX + (index++);
                questions.put(qid, DecisionTemplates.spacePreconditionQuestion(precondition.text()));
                qidKinds.put(qid, DecisionQuestion.TYPE_BOOLEAN);
                qidToSubject.put(qid, precondition.subject());
            }
        }
        questions.put(ACTION_QID, DecisionTemplates.spaceActionQuestion(candidates));
        qidKinds.put(ACTION_QID, DecisionQuestion.TYPE_CHOICE);
        DecisionState state = DecisionState.text("space" + characterId, stateText, questions);
        Map<String, Object> results = gate.mixedDecisions(projectId, characterId,
                DecisionScenes.SPACE_DECISION, state, qidKinds);
        List<SubjectBooleanVerdictView> verdicts = new ArrayList<>();
        for (Map.Entry<String, String> entry : qidToSubject.entrySet()) {
            verdicts.add(new SubjectBooleanVerdictView(entry.getValue(),
                    booleanOutcomeOf(results == null ? null : results.get(entry.getKey()))));
        }
        return new SpaceSemanticVerdictView(true, verdicts,
                choiceOf(results == null ? null : results.get(ACTION_QID)));
    }

    // ==================== 婚育 / 面具场景（P117） ====================

    @Override
    public ScoreVerdictView judgeFertility(long projectId, long characterId, String stateText) {
        DecisionGate gate = gateProvider.getIfAvailable();
        if (gate == null || !gate.isEnabled(DecisionScenes.FERTILITY)) {
            return ScoreVerdictView.disabled();
        }
        Map<String, DecisionQuestion> questions = DecisionState.newQuestions();
        questions.put(QID_FERTILITY, DecisionTemplates.fertilityQuestion());
        DecisionState state = DecisionState.text("fertility" + characterId, stateText, questions);
        return scoreOf(gate.scoreDecision(projectId, characterId, DecisionScenes.FERTILITY,
                state, QID_FERTILITY));
    }

    @Override
    public ChoiceVerdictView judgeProposal(long projectId, long characterId, String stateText) {
        DecisionGate gate = gateProvider.getIfAvailable();
        if (gate == null || !gate.isEnabled(DecisionScenes.PROPOSAL)) {
            return ChoiceVerdictView.disabled();
        }
        Map<String, DecisionQuestion> questions = DecisionState.newQuestions();
        questions.put(QID_PROPOSAL, DecisionTemplates.proposalQuestion());
        DecisionState state = DecisionState.text("proposal" + characterId, stateText, questions);
        return choiceOf(gate.choiceDecision(projectId, characterId, DecisionScenes.PROPOSAL,
                state, QID_PROPOSAL));
    }

    @Override
    public BooleanVerdictView judgeRomanceAttraction(long projectId, long characterId, String stateText) {
        DecisionGate gate = gateProvider.getIfAvailable();
        if (gate == null || !gate.isEnabled(DecisionScenes.ROMANCE_ATTRACT)) {
            return BooleanVerdictView.disabled();
        }
        Map<String, DecisionQuestion> questions = DecisionState.newQuestions();
        questions.put(QID_ATTRACT, DecisionTemplates.romanceAttractQuestion());
        DecisionState state = DecisionState.text("romance" + characterId, stateText, questions);
        return booleanOf(gate.booleanDecision(projectId, characterId, DecisionScenes.ROMANCE_ATTRACT,
                state, QID_ATTRACT));
    }

    @Override
    public ChoiceVerdictView judgeMaskContext(long projectId, long characterId, String stateText,
                                              List<DecisionOptionView> candidates) {
        DecisionGate gate = gateProvider.getIfAvailable();
        Map<String, String> options = candidatesOf(candidates);
        if (gate == null || options.size() < 2 || !gate.isEnabled(DecisionScenes.MASK_CONTEXT)) {
            return ChoiceVerdictView.disabled();
        }
        Map<String, DecisionQuestion> questions = DecisionState.newQuestions();
        // 候选=对象情境码（场合码由程序化判定——让模型选场合码会丢掉对象信息）
        questions.put(QID_CONTEXT, DecisionQuestion.choice(
                "根据情境判断该角色此刻面对的对象最贴切的情境码（选一个）："
                        + "对方身份与关系按字面描述判断。", options));
        DecisionState state = DecisionState.text("maskctx" + characterId, stateText, questions);
        return choiceOf(gate.choiceDecision(projectId, characterId, DecisionScenes.MASK_CONTEXT,
                state, QID_CONTEXT));
    }

    @Override
    public BooleanVerdictView judgeMaskBreach(long projectId, long characterId, String stateText) {
        DecisionGate gate = gateProvider.getIfAvailable();
        if (gate == null || !gate.isEnabled(DecisionScenes.MASK_BREACH)) {
            return BooleanVerdictView.disabled();
        }
        Map<String, DecisionQuestion> questions = DecisionState.newQuestions();
        questions.put(QID_BREACH, DecisionTemplates.maskBreachQuestion());
        DecisionState state = DecisionState.text("breach" + characterId, stateText, questions);
        return booleanOf(gate.booleanDecision(projectId, characterId, DecisionScenes.MASK_BREACH,
                state, QID_BREACH));
    }

    // ==================== 内部工具 ====================

    /** 批量单题 score：按场景一次前向，逐主体回填。 */
    private List<SubjectScoreVerdictView> batchScore(long projectId, String scene,
                                                     List<DecisionSubjectView> subjects,
                                                     String questionId, DecisionQuestion question) {
        DecisionGate gate = gateProvider.getIfAvailable();
        if (gate == null || subjects == null || subjects.isEmpty() || !gate.isEnabled(scene)) {
            return List.of();
        }
        Map<String, DecisionState> states = singleQuestionStates(subjects, questionId, question);
        if (states.isEmpty()) {
            return List.of();
        }
        Map<String, Map<String, Object>> results = gate.mixedBatchDecisions(projectId, scene, states,
                Map.of(questionId, DecisionQuestion.TYPE_SCORE));
        List<SubjectScoreVerdictView> out = new ArrayList<>();
        for (DecisionSubjectView subject : subjects) {
            if (subject == null || subject.subject() == null) {
                continue;
            }
            Map<String, Object> per = results == null ? null : results.get(subject.subject());
            out.add(new SubjectScoreVerdictView(subject.subject(),
                    scoreOf(per == null ? null : per.get(questionId))));
        }
        return out;
    }

    /** 每主体一个「单题 state」。 */
    private static Map<String, DecisionState> singleQuestionStates(List<DecisionSubjectView> subjects,
                                                                   String questionId,
                                                                   DecisionQuestion question) {
        Map<String, DecisionState> states = new LinkedHashMap<>();
        for (DecisionSubjectView subject : subjects) {
            if (subject == null || subject.subject() == null) {
                continue;
            }
            Map<String, DecisionQuestion> questions = DecisionState.newQuestions();
            questions.put(questionId, question);
            states.put(subject.subject(), DecisionState.text(subject.subject(), subject.text(), questions));
        }
        return states;
    }

    /** 人格偏移混批的题型表。 */
    private static Map<String, String> mixedKinds() {
        return Map.of(QID_SHIFT_STRENGTH, DecisionQuestion.TYPE_SCORE,
                QID_SHIFT_DIRECTION, DecisionQuestion.TYPE_CHOICE);
    }

    /** 有序候选项 → 判定层要求的 {@code LinkedHashMap}（保住编号顺序）。 */
    private static Map<String, String> candidatesOf(List<DecisionOptionView> options) {
        Map<String, String> candidates = new LinkedHashMap<>();
        if (options == null) {
            return candidates;
        }
        for (DecisionOptionView option : options) {
            if (option == null || option.key() == null || option.key().isBlank()) {
                continue;
            }
            candidates.put(option.key(), option.text() == null ? option.key() : option.text());
        }
        return candidates;
    }

    /** 判定层 boolean 结论 → 契约视图（{@code null}=已启用但该主体无结论）。 */
    private static BooleanVerdictView booleanOf(DecisionGate.BooleanOutcome outcome) {
        if (outcome == null) {
            return BooleanVerdictView.rejected();
        }
        return new BooleanVerdictView(true, outcome.adopted(), outcome.value(), outcome.pTrue(),
                outcome.top1Prob());
    }

    /** 混批结果里的 boolean 项（{@code mixedDecisions} 的返回是 {@code Object}，按类型取回）。 */
    private static BooleanVerdictView booleanOutcomeOf(Object raw) {
        if (!(raw instanceof DecisionGate.BooleanOutcome outcome)) {
            return BooleanVerdictView.rejected();
        }
        return new BooleanVerdictView(true, outcome.adopted(), outcome.value(), outcome.pTrue(),
                outcome.top1Prob());
    }

    /** 判定层 score 结论 → 契约视图。 */
    private static ScoreVerdictView scoreOf(Object raw) {
        if (!(raw instanceof DecisionGate.ScoreOutcome outcome)) {
            return ScoreVerdictView.rejected();
        }
        return new ScoreVerdictView(true, outcome.adopted(), outcome.level(), outcome.expected());
    }

    /** 判定层 choice 结论 → 契约视图（分布转成有序列表）。 */
    private static ChoiceVerdictView choiceOf(Object raw) {
        if (!(raw instanceof DecisionGate.ChoiceOutcome outcome)) {
            return ChoiceVerdictView.rejected();
        }
        List<DecisionWeightView> weights = new ArrayList<>();
        if (outcome.distribution() != null) {
            for (Map.Entry<String, Double> entry : outcome.distribution().entrySet()) {
                if (entry.getKey() == null || entry.getValue() == null) {
                    continue;
                }
                weights.add(new DecisionWeightView(entry.getKey(), entry.getValue()));
            }
        }
        return new ChoiceVerdictView(true, outcome.adopted(), outcome.chosen(), weights);
    }

    /** 按码点安全截断（与 legacy 各处的 {@code truncate} 同口径）。 */
    private static String truncate(String text, int max) {
        if (text == null) {
            return "";
        }
        return text.length() <= max ? text : text.substring(0, max);
    }

    /**
     * 社交意愿单次判定：委托判定域的门控组件。
     *
     * @param projectId 项目 ID
     *
     * @param characterId 角色 ID（可空）
     *
     * @param npcName 角色名（可空）
     *
     * @param stateText 情境文本
     *
     * @return 判定结果（组件缺省时 fail-open 愿意）
     */
    @Override
    public com.holzyn.actor.shared.dto.decision.SocialWillingnessView evaluateSocialWillingness(
            long projectId, Long characterId, String npcName, String stateText) {
        com.holzyn.actor.ai.decision.social.SocialWillingnessGate gate = willingnessProvider.getIfAvailable();
        if (gate == null) {
            // 门控未装配 = 现状「有求必应」：fail-open 愿意，来源标 fail_open 以便审计区分
            return new com.holzyn.actor.shared.dto.decision.SocialWillingnessView(null, true, "fail_open", "disabled",
                    null, null, 0);
        }
        return toView(null, gate.evaluate(projectId, characterId, npcName, stateText));
    }

    /**
     * 社交意愿批量判定。
     *
     * @param projectId 项目 ID
     *
     * @param queries 成员判定输入
     *
     * @return 与入参等长的结果列表
     */
    @Override
    public java.util.List<com.holzyn.actor.shared.dto.decision.SocialWillingnessView> evaluateSocialWillingnessBatch(
            long projectId, java.util.List<com.holzyn.actor.shared.dto.decision.SocialWillingnessQuery> queries) {
        if (queries == null || queries.isEmpty()) {
            return java.util.List.of();
        }
        java.util.Map<String, com.holzyn.actor.ai.decision.social.SocialWillingnessGate.SocialContext> items =
                new java.util.LinkedHashMap<>();
        for (com.holzyn.actor.shared.dto.decision.SocialWillingnessQuery q : queries) {
            if (q == null || q.key() == null) {
                continue;
            }
            items.put(q.key(), new com.holzyn.actor.ai.decision.social.SocialWillingnessGate.SocialContext(
                    q.characterId(), q.npcName(), q.stateText()));
        }
        com.holzyn.actor.ai.decision.social.SocialWillingnessGate gate = willingnessProvider.getIfAvailable();
        java.util.Map<String, Boolean> willing = gate == null ? null : gate.evaluateBatch(projectId, items);
        java.util.List<com.holzyn.actor.shared.dto.decision.SocialWillingnessView> out = new java.util.ArrayList<>(items.size());
        for (String key : items.keySet()) {
            Boolean value = willing == null ? null : willing.get(key);
            out.add(new com.holzyn.actor.shared.dto.decision.SocialWillingnessView(key,
                    value == null || value, "fail_open", "disabled", null, null, 0));
        }
        return out;
    }

    /**
     * 拒绝台词。
     *
     * @param npcName 角色名
     *
     * @param reason 理由码
     *
     * @return 台词文本
     */
    @Override
    public String socialDenialText(String npcName, String reason) {
        com.holzyn.actor.ai.decision.social.SocialWillingnessGate gate = willingnessProvider.getIfAvailable();
        return gate == null ? "" : gate.denialText(npcName, reason);
    }

    /** 判定结果 → 契约视图。 */
    private static com.holzyn.actor.shared.dto.decision.SocialWillingnessView toView(
            String key, com.holzyn.actor.ai.decision.social.SocialWillingnessGate.WillingnessResult r) {
        if (r == null) {
            return new com.holzyn.actor.shared.dto.decision.SocialWillingnessView(key, true, "fail_open", "failed",
                    null, null, 0);
        }
        return new com.holzyn.actor.shared.dto.decision.SocialWillingnessView(key, r.willing(), r.source(),
                r.disposition(), r.top1Prob(), r.entropy(), r.latencyMs());
    }

    /**
     * 冲突仲裁：委托 {@code NegotiateJudge}，未装配时返回 {@code null} 让调用方回退。
     *
     * @param projectId 项目 ID
     *
     * @param characterId 角色 ID
     *
     * @param stateText 冲突情境文本
     *
     * @return 仲裁结论键；{@code null}=未采纳/未装配
     */
    @Override
    public String judgeNegotiation(long projectId, long characterId, String stateText) {
        com.holzyn.actor.ai.decision.gate.NegotiateJudge judge = negotiateProvider.getIfAvailable();
        if (judge == null || stateText == null || stateText.isBlank()) {
            return null;
        }
        return judge.decide(projectId, characterId, stateText);
    }
}

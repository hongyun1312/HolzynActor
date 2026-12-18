package com.holzyn.actor.ai.decision.gate;

import com.holzyn.actor.ai.decision.DecisionQuestion;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for the runtime question templates (DecisionTemplates).
 *
 * Everything asserted here is static: the shape of each question type (choice 2-255 options,
 * boolean false/true, score with its level count), non-empty instructions and criteria, and the
 * keywords that keep each option self-contained. The keywords are English because the decision
 * layer instructions are English; only the situation text handed in stays in the world language.
 */
class DecisionTemplatesTest {

    @Test
    @DisplayName("社交意愿 boolean 题：契约合法且判据自包含（N2 v2 口径）")
    void socialWillingnessQuestion() {
        DecisionQuestion q = DecisionTemplates.socialWillingnessQuestion();
        assertEquals(DecisionQuestion.TYPE_BOOLEAN, q.type());
        assertNotNull(q.criteria());
        assertEquals(2, q.criteria().size());
        assertTrue(q.criteria().containsKey("false"));
        assertTrue(q.criteria().containsKey("true"));
        assertTrue(q.instructions().contains("willing"));
        assertTrue(q.criteria().get("false").contains("tired"));
        assertTrue(q.criteria().get("true").contains("has energy"));
        assertEquals(1, q.pathCount()); // boolean 计 1 路径
    }

    @Test
    @DisplayName("crowd choice 题：候选合法且通用项恒在（continue/rest/chat）")
    void crowdQuestion() {
        Map<String, String> candidates = DecisionTemplates.commonCrowdCandidates();
        assertTrue(candidates.containsKey("continue_current"));
        assertTrue(candidates.containsKey("rest"));
        assertTrue(candidates.containsKey("chat"));
        DecisionQuestion q = DecisionTemplates.crowdQuestion(candidates);
        assertEquals(DecisionQuestion.TYPE_CHOICE, q.type());
        assertEquals(3, q.criteria().size());
        assertEquals(3, q.pathCount());
        assertTrue(q.instructions().contains("most likely"));
    }

    @Test
    @DisplayName("G4 心动 boolean 题：判据含互动/好感")
    void romanceAttractQuestion() {
        DecisionQuestion q = DecisionTemplates.romanceAttractQuestion();
        assertEquals(DecisionQuestion.TYPE_BOOLEAN, q.type());
        assertTrue(q.criteria().get("true").contains("frequent contact"));
        assertTrue(q.criteria().get("false").contains("little contact"));
    }

    @Test
    @DisplayName("G4 求婚 choice 题：propose/wait/give_up 三态自包含")
    void proposalQuestion() {
        DecisionQuestion q = DecisionTemplates.proposalQuestion();
        assertEquals(DecisionQuestion.TYPE_CHOICE, q.type());
        assertEquals(3, q.criteria().size());
        assertTrue(q.criteria().containsKey("propose"));
        assertTrue(q.criteria().containsKey("wait"));
        assertTrue(q.criteria().containsKey("give_up"));
    }

    @Test
    @DisplayName("G4 生育 score 题：3 档自包含（0 弱/1 一般/2 强）")
    void fertilityQuestion() {
        DecisionQuestion q = DecisionTemplates.fertilityQuestion();
        assertEquals(DecisionQuestion.TYPE_SCORE, q.type());
        assertEquals(3, q.scoreCriteria().size());
        assertEquals(3, q.pathCount()); // score 按档位数计路径
        assertTrue(q.scoreCriteria().get(0).contains("does not want one"));
        assertTrue(q.scoreCriteria().get(2).contains("wants one"));
    }

    @Test
    @DisplayName("G3 面具情境 choice 题：8 情境码候选")
    void maskContextQuestion() {
        DecisionQuestion q = DecisionTemplates.maskContextQuestion();
        assertEquals(DecisionQuestion.TYPE_CHOICE, q.type());
        assertEquals(8, q.criteria().size());
        assertTrue(q.criteria().containsKey("public_place"));
        assertTrue(q.criteria().containsKey("private_place"));
        assertTrue(q.criteria().containsKey("before_authority"));
    }

    @Test
    @DisplayName("G3 面具破绽 boolean 题：判据含触发物")
    void maskBreachQuestion() {
        DecisionQuestion q = DecisionTemplates.maskBreachQuestion();
        assertEquals(DecisionQuestion.TYPE_BOOLEAN, q.type());
        assertTrue(q.criteria().get("true").contains("breach"));
        assertTrue(q.criteria().get("false").contains("nothing happens"));
    }

    @Test
    @DisplayName("打断仲裁 choice 题：proceed/wait/yield/redirect 四态")
    void negotiateQuestion() {
        DecisionQuestion q = DecisionTemplates.negotiateQuestion();
        assertEquals(DecisionQuestion.TYPE_CHOICE, q.type());
        assertEquals(4, q.criteria().size());
        assertTrue(q.criteria().containsKey("proceed"));
        assertTrue(q.criteria().containsKey("wait"));
        assertTrue(q.criteria().containsKey("yield"));
        assertTrue(q.criteria().containsKey("redirect"));
    }

    @Test
    @DisplayName("护栏语义 boolean 题：判据含越界/合规")
    void guardSemanticQuestion() {
        DecisionQuestion q = DecisionTemplates.guardSemanticQuestion();
        assertEquals(DecisionQuestion.TYPE_BOOLEAN, q.type());
        assertTrue(q.criteria().get("true").contains("crosses the line"));
        assertTrue(q.criteria().get("false").contains("on topic"));
    }

    @Test
    @DisplayName("N4 空间前置条件 boolean 题：条件原文自包含（false=不满足/true=满足）")
    void spacePreconditionQuestion() {
        DecisionQuestion q = DecisionTemplates.spacePreconditionQuestion("白天且精力不低于30");
        assertEquals(DecisionQuestion.TYPE_BOOLEAN, q.type());
        assertEquals(2, q.criteria().size());
        assertTrue(q.criteria().containsKey("false"));
        assertTrue(q.criteria().containsKey("true"));
        assertTrue(q.instructions().contains("白天且精力不低于30"));
        assertTrue(q.criteria().get("true").contains("met (the condition holds"));
        assertTrue(q.criteria().get("false").contains("not met"));
        assertEquals(1, q.pathCount());
    }

    @Test
    @DisplayName("N4 空间行动 choice 题：候选键合法且判据自包含（只选此刻真正可能做的）")
    void spaceActionQuestion() {
        Map<String, String> candidates = DecisionTemplates.commonCrowdCandidates();
        candidates.put("space0", "去河边挑水（倾向 80%）");
        DecisionQuestion q = DecisionTemplates.spaceActionQuestion(candidates);
        assertEquals(DecisionQuestion.TYPE_CHOICE, q.type());
        assertEquals(4, q.criteria().size());
        assertEquals(4, q.pathCount());
        assertTrue(q.criteria().containsKey("space0"));
        assertEquals("去河边挑水（倾向 80%）", q.criteria().get("space0"));
        assertTrue(q.instructions().contains("could really do right now"));
    }

    // ==================== N5 认知 LOD + 高频微决策 ====================

    @Test
    @DisplayName("N5 注意力状态 score 题：4 档自包含（无/低/中/高）")
    void attentionStateQuestion() {
        DecisionQuestion q = DecisionTemplates.attentionStateQuestion();
        assertEquals(DecisionQuestion.TYPE_SCORE, q.type());
        assertEquals(4, q.scoreCriteria().size());
        assertEquals(4, q.pathCount());
        assertTrue(q.scoreCriteria().get(0).contains("none (half asleep"));
        assertTrue(q.scoreCriteria().get(3).contains("high (absorbed"));
        assertTrue(q.instructions().contains("attention"));
    }

    @Test
    @DisplayName("N5 事件相关度 score 题：事件原文注入且 4 档自包含")
    void eventRelevanceQuestion() {
        DecisionQuestion q = DecisionTemplates.eventRelevanceQuestion("集市上张屠户与人起了争执");
        assertEquals(DecisionQuestion.TYPE_SCORE, q.type());
        assertEquals(4, q.scoreCriteria().size());
        assertTrue(q.instructions().contains("集市上张屠户与人起了争执"));
        assertTrue(q.scoreCriteria().get(0).contains("nothing to do with her"));
        assertTrue(q.scoreCriteria().get(3).contains("high (her own"));
    }

    @Test
    @DisplayName("N5 即时意向 choice 题：6 候选且「继续当下事」恒在（绝对多数项）")
    void microIntentQuestion() {
        DecisionQuestion q = DecisionTemplates.microIntentQuestion();
        assertEquals(DecisionQuestion.TYPE_CHOICE, q.type());
        assertEquals(6, q.criteria().size());
        assertEquals(6, q.pathCount());
        assertTrue(q.criteria().containsKey("continue_current"));
        assertTrue(q.criteria().containsKey("drift"));
        assertTrue(q.criteria().containsKey("look_around"));
        assertTrue(q.criteria().containsKey("fidget"));
        assertTrue(q.criteria().containsKey("chat"));
        assertTrue(q.criteria().containsKey("move_about"));
    }

    @Test
    @DisplayName("N5 空间重算触发 boolean 题：变化原文注入且 false/true 判据自包含")
    void spaceTriggerQuestion() {
        DecisionQuestion q = DecisionTemplates.spaceTriggerQuestion("情绪从平静变为愤怒");
        assertEquals(DecisionQuestion.TYPE_BOOLEAN, q.type());
        assertEquals(2, q.criteria().size());
        assertTrue(q.criteria().containsKey("false"));
        assertTrue(q.criteria().containsKey("true"));
        assertTrue(q.instructions().contains("情绪从平静变为愤怒"));
        assertTrue(q.criteria().get("true").contains("worth it (a clear change"));
        assertTrue(q.criteria().get("false").contains("not worth it"));
    }

    @Test
    @DisplayName("N5 人格偏移证据强度 score 题：4 档自包含（无/弱/中/强）")
    void personaShiftEvidenceQuestion() {
        DecisionQuestion q = DecisionTemplates.personaShiftEvidenceQuestion();
        assertEquals(DecisionQuestion.TYPE_SCORE, q.type());
        assertEquals(4, q.scoreCriteria().size());
        assertEquals(4, q.pathCount());
        assertTrue(q.scoreCriteria().get(0).contains("no supporting evidence"));
        assertTrue(q.scoreCriteria().get(3).contains("strong (much consistent"));
        assertTrue(q.instructions().contains("persona is shifting"));
    }

    @Test
    @DisplayName("N5 人格偏移方向 choice 题：正/负/不明三态自包含")
    void personaShiftDirectionQuestion() {
        DecisionQuestion q = DecisionTemplates.personaShiftDirectionQuestion();
        assertEquals(DecisionQuestion.TYPE_CHOICE, q.type());
        assertEquals(3, q.criteria().size());
        assertEquals(3, q.pathCount());
        assertTrue(q.criteria().containsKey("positive"));
        assertTrue(q.criteria().containsKey("negative"));
        assertTrue(q.criteria().containsKey("unclear"));
    }

    @Test
    @DisplayName("N5 关系影响幅度 score 题：4 档自包含（无/小/中/大）")
    void relationDeltaMagnitudeQuestion() {
        DecisionQuestion q = DecisionTemplates.relationDeltaMagnitudeQuestion();
        assertEquals(DecisionQuestion.TYPE_SCORE, q.type());
        assertEquals(4, q.scoreCriteria().size());
        assertTrue(q.scoreCriteria().get(0).contains("none (nothing of consequence"));
        assertTrue(q.scoreCriteria().get(3).contains("large ("));
    }

    @Test
    @DisplayName("N5 关系影响方向 choice 题：增进/恶化/无变化三态自包含")
    void relationDeltaDirectionQuestion() {
        DecisionQuestion q = DecisionTemplates.relationDeltaDirectionQuestion();
        assertEquals(DecisionQuestion.TYPE_CHOICE, q.type());
        assertEquals(3, q.criteria().size());
        assertTrue(q.criteria().containsKey("improve"));
        assertTrue(q.criteria().containsKey("worsen"));
        assertTrue(q.criteria().containsKey("unchanged"));
    }

    @Test
    @DisplayName("N5 意外事件 boolean 题：false/true 判据自包含（默认关场景）")
    void accidentQuestion() {
        DecisionQuestion q = DecisionTemplates.accidentQuestion();
        assertEquals(DecisionQuestion.TYPE_BOOLEAN, q.type());
        assertEquals(2, q.criteria().size());
        assertTrue(q.criteria().containsKey("false"));
        assertTrue(q.criteria().containsKey("true"));
        assertTrue(q.criteria().get("false").contains("nothing happens"));
        assertTrue(q.criteria().get("true").contains("accident"));
        assertEquals(1, q.pathCount());
    }
}

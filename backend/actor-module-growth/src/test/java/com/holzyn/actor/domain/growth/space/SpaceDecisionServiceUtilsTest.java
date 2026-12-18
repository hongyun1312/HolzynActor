package com.holzyn.actor.domain.growth.space;

import com.holzyn.actor.shared.dto.decision.BooleanVerdictView;
import com.holzyn.actor.shared.dto.decision.ChoiceVerdictView;
import com.holzyn.actor.shared.dto.decision.DecisionWeightView;
import com.holzyn.actor.shared.dto.decision.SpaceSemanticVerdictView;
import com.holzyn.actor.shared.dto.decision.SubjectBooleanVerdictView;
import com.holzyn.actor.shared.port.decision.DecisionGatePort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * N4 空间候选选择单测：判定编排工具（SpaceDecisionServiceUtils 纯静态 + mock 判定端口）。
 *
 * <p><b> 换契约后的测试面</b>：原来要脚本化「qid → ScoreOutcome/ChoiceOutcome」的混批 map，
 * 现在端口只回一个 {@link SpaceSemanticVerdictView}（前置条件逐条 + 行动选择）。测试因此更直接：
 * 断言「程序化过滤 → 语义条件 → 选中复核/重采样 → null 回退」的行为，而不是判定层的 qid 拼装。</p>
 *
 * <p>所属模块：domain/growth/space（N 轨道 N4 程序化件）</p>
 */
class SpaceDecisionServiceUtilsTest {

    private DecisionGatePort gate;

    @BeforeEach
    void setUp() {
        gate = mock(DecisionGatePort.class);
        when(gate.enabled(DecisionGatePort.SCENE_SPACE_DECISION)).thenReturn(true);
    }

    private static SpaceDecisionCandidates.SpaceCandidate cand(String key, String action, String precondition) {
        return new SpaceDecisionCandidates.SpaceCandidate(key, action,
                action == null ? "" : action, null, precondition, null, false);
    }

    private static SpacePreconditionEvaluator.Context ctx() {
        return new SpacePreconditionEvaluator.Context(10, new SpaceNeedSnapshot(null, null, null, null,
                null, null, null), List.of(), List.of(), "晴", "村口");
    }

    /**
     * 语义判定结果：{@code pcKeys} 里出现在 {@code pcTrue} 的条件判真，其余判假。
     *
     * @param pcTrue 判真的条件键
     *
     * @param pcKeys 全部条件键（顺序无关）
     *
     * @param chosenKey 选中的行动键
     *
     * @param distribution 行动分布（可空）
     *
     * @return 语义判定视图
     */
    private static SpaceSemanticVerdictView verdict(List<String> pcTrue, List<String> pcKeys,
                                                    String chosenKey, Map<String, Double> distribution) {
        List<SubjectBooleanVerdictView> pcs = new ArrayList<>();
        for (String key : pcKeys) {
            pcs.add(new SubjectBooleanVerdictView(key,
                    new BooleanVerdictView(true, true, pcTrue.contains(key), 0.9, 0.9)));
        }
        List<DecisionWeightView> weights = new ArrayList<>();
        if (distribution != null) {
            for (Map.Entry<String, Double> entry : distribution.entrySet()) {
                weights.add(new DecisionWeightView(entry.getKey(), entry.getValue()));
            }
        }
        return new SpaceSemanticVerdictView(true, pcs,
                new ChoiceVerdictView(true, true, chosenKey, weights));
    }

    @Test
    @DisplayName("gate 不可用/候选不足/场景未启用 → null（零阻断回退）")
    void nullFallbacks() {
        assertNull(SpaceDecisionServiceUtils.decide(null, 1L, 1L,
                List.of(cand("a", "甲", null), cand("b", "乙", null)), ctx(), "情境"));
        assertNull(SpaceDecisionServiceUtils.decide(gate, 1L, 1L,
                List.of(cand("a", "甲", null)), ctx(), "情境"));
        when(gate.enabled(DecisionGatePort.SCENE_SPACE_DECISION)).thenReturn(false);
        assertNull(SpaceDecisionServiceUtils.decide(gate, 1L, 1L,
                List.of(cand("a", "甲", null), cand("b", "乙", null)), ctx(), "情境"));
    }

    @Test
    @DisplayName("判定层未启用时不吞掉社交聚集：有 gather 候选 → 程序化直选目标地点（0 AI）")
    void gatheringSurvivesDisabledGate() {
        when(gate.enabled(DecisionGatePort.SCENE_SPACE_DECISION)).thenReturn(false);
        SpaceDecisionCandidates.SpaceCandidate gather = new SpaceDecisionCandidates.SpaceCandidate(
                SocialGatheringCandidates.KEY_PREFIX + "0", "去临溪茶馆坐坐，喝茶闲聊",
                "去临溪茶馆坐坐，喝茶闲聊（倾向 30%）", "临溪茶馆", null, 0.3, false);
        SpaceDecisionCandidates.SpaceCandidate chosen = SpaceDecisionServiceUtils.decide(gate, 3L, 9L,
                List.of(cand("a", "甲", null), gather), ctx(), "情境");
        assertNotNull(chosen, "判定层关闭时聚集候选仍应被采纳，否则『居民自己流向热闹处』永远不触发");
        assertEquals("临溪茶馆", chosen.target());
        // 没有聚集候选时行为不变：仍返回 null，交调用方走程序化路径
        assertNull(SpaceDecisionServiceUtils.pickGathering(List.of(cand("a", "甲", null)), 3L, 9L));
    }

    @Test
    @DisplayName("全部程序化满足（无 precondition）→ 一次前向仅 choice，选中即采纳")
    void noSemanticPrecondition() {
        List<SpaceDecisionCandidates.SpaceCandidate> cands = List.of(
                cand("a", "去河边挑水", null), cand("b", "坐下发呆", null));
        when(gate.judgeSpaceSemantics(eq(1L), eq(1L), any(), any(), any()))
                .thenReturn(verdict(List.of(), List.of(), "b", Map.of("a", 0.2, "b", 0.8)));
        SpaceDecisionCandidates.SpaceCandidate chosen =
                SpaceDecisionServiceUtils.decide(gate, 1L, 1L, cands, ctx(), "情境");
        assertNotNull(chosen);
        assertEquals("b", chosen.key());
    }

    @Test
    @DisplayName("precondition 程序化不满足 → 候选出局（不进判定）")
    void programmaticFilter() {
        // 「下雨」在晴天下程序化出局；只剩一项 → 不足 2 → null（零阻断）
        List<SpaceDecisionCandidates.SpaceCandidate> cands = List.of(
                cand("a", "去河边挑水", "下雨"), cand("b", "坐下发呆", "下雨"));
        assertNull(SpaceDecisionServiceUtils.decide(gate, 1L, 1L, cands, ctx(), "情境"));
    }

    @Test
    @DisplayName("语义条件为真才进可接受集；选中项在集内 → 直接采纳")
    void semanticPreconditionAccepted() {
        List<SpaceDecisionCandidates.SpaceCandidate> cands = List.of(
                cand("a", "去河边挑水", "若有人同去"), cand("b", "坐下发呆", null));
        when(gate.judgeSpaceSemantics(eq(1L), eq(1L), any(), any(), any()))
                .thenReturn(verdict(List.of("a"), List.of("a"), "a", Map.of("a", 0.6, "b", 0.4)));
        SpaceDecisionCandidates.SpaceCandidate chosen =
                SpaceDecisionServiceUtils.decide(gate, 1L, 1L, cands, ctx(), "情境");
        assertNotNull(chosen);
        assertEquals("a", chosen.key());
    }

    @Test
    @DisplayName("选中项语义条件为假 → 从可接受集归一化重采样（以程序化事实为准）")
    void resampleOnConflict() {
        List<SpaceDecisionCandidates.SpaceCandidate> cands = List.of(
                cand("a", "去河边挑水", "若有人同去"), cand("b", "坐下发呆", null));
        // 条件判假：a 出可接受集；choice 仍选 a（模型误判）→ 分布里只剩 a → 均匀回退到唯一可接受项 b
        when(gate.judgeSpaceSemantics(eq(1L), eq(1L), any(), any(), any()))
                .thenReturn(verdict(List.of(), List.of("a"), "a", Map.of("a", 0.9, "b", 0.1)));
        when(gate.sample(eq(DecisionGatePort.SCENE_SPACE_DECISION), any())).thenReturn("b");
        SpaceDecisionCandidates.SpaceCandidate chosen =
                SpaceDecisionServiceUtils.decide(gate, 1L, 1L, cands, ctx(), "情境");
        assertNotNull(chosen);
        assertEquals("b", chosen.key());
    }

    @Test
    @DisplayName("选中键未知 → null；重采样按端口 sample 归一化后取键")
    void unknownChosenOrSampled() {
        List<SpaceDecisionCandidates.SpaceCandidate> cands = List.of(
                cand("a", "去河边挑水", "若有人同去"), cand("b", "坐下发呆", null));
        // ① 未知键 → null
        when(gate.judgeSpaceSemantics(eq(1L), eq(1L), any(), any(), any()))
                .thenReturn(verdict(List.of(), List.of("a"), "bogus", Map.of("bogus", 1.0)));
        assertNull(SpaceDecisionServiceUtils.decide(gate, 1L, 1L, cands, ctx(), "情境"));
        // ② 条件判假 → 从可接受集重采样：分布里同时含可接受项 b → 走端口采样
        when(gate.judgeSpaceSemantics(eq(1L), eq(1L), any(), any(), any()))
                .thenReturn(verdict(List.of(), List.of("a"), "a", Map.of("a", 0.9, "b", 0.1)));
        when(gate.sample(eq(DecisionGatePort.SCENE_SPACE_DECISION), any())).thenReturn("b");
        assertEquals("b", SpaceDecisionServiceUtils.decide(gate, 1L, 1L, cands, ctx(), "情境").key());
    }

    @Test
    @DisplayName("判定失败（未采纳/未启用）→ null（调用方回退程序化）")
    void decisionFailedFallsBack() {
        List<SpaceDecisionCandidates.SpaceCandidate> cands = List.of(
                cand("a", "去河边挑水", "若有人同去"), cand("b", "坐下发呆", null));
        when(gate.judgeSpaceSemantics(anyLong(), anyLong(), any(), any(), any()))
                .thenReturn(SpaceSemanticVerdictView.disabled());
        assertNull(SpaceDecisionServiceUtils.decide(gate, 1L, 1L, cands, ctx(), "情境"));
        when(gate.judgeSpaceSemantics(anyLong(), anyLong(), any(), any(), any())).thenReturn(null);
        assertNull(SpaceDecisionServiceUtils.decide(gate, 1L, 1L, cands, ctx(), "情境"));
    }
}

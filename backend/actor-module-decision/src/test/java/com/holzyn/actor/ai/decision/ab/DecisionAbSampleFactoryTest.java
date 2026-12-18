package com.holzyn.actor.ai.decision.ab;

import com.holzyn.actor.shared.dto.ai.AiCallSampleView;
import com.holzyn.actor.shared.port.ai.AiCallObservationPort;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * N2 A/B 评估单测：DecisionAbSampleFactory 真实情境抽取与三类场景样本构造。
 *
 * <p>测试纪律（V1.3 第六层）：取样端口全 mock（按调用顺序返回脚本化行），
 * 零网络零真实 AI；构造样本断言题面/题型/候选集结构。</p>
 *
 * <p><b> 的口径变化</b>：取样从「直连 {@code ActorAiCallLogRepository} + 自己拼
 * Specification」改成「调 {@link AiCallObservationPort#recentCalls}」。过滤条件（status=success /
 * step_type / prompt 非空）搬到适配器后，本类用例不再伪造 JPA {@code Page}，只声明「这个场景返回这几行」——
 * 这正是端口化想让测试看到的东西。</p>
 *
 * <p>所属模块：ai/decision/ab（N 轨道 N2）</p>
 */
class DecisionAbSampleFactoryTest {

    private AiCallObservationPort aiCallLogPort;
    private CharacterQueryPort characterRepository;
    private CharacterQueryPort ordinaryNpcRepository;
    private DecisionAbProperties properties;
    private DecisionAbSampleFactory factory;

    @BeforeEach
    void setUp() {
        aiCallLogPort = mock(AiCallObservationPort.class);
        characterRepository = mock(CharacterQueryPort.class);
        ordinaryNpcRepository = mock(CharacterQueryPort.class);
        properties = new DecisionAbProperties();
        properties.setEnabled(true);
        properties.setDefaultEmotionQuota(75);
        properties.setDefaultCrowdQuota(75);
        properties.setDefaultSocialQuota(50);
        factory = new DecisionAbSampleFactory(aiCallLogPort, characterRepository,
                ordinaryNpcRepository, properties);
    }

    @Test
    @DisplayName("样本构造：三类场景 × 三题型全部产出（all 范围）")
    void buildSamples_allScopes() {
        // 脚本化：按调用顺序返回各场景行（emotion → action → dialog 各 2 条）
        when(aiCallLogPort.recentCalls(anyLong(), any(), anyInt()))
                .thenReturn(rowsFor("npc_emotion_eval"))
                .thenReturn(rowsFor("action"))
                .thenReturn(rowsFor("dialog"));
        List<AbSample> samples = factory.buildSamples(1L, "all");
        assertNotNull(samples);
        assertTrue(samples.size() >= 6, "三类场景各至少 2 条");
        long emotion = samples.stream().filter(s -> s.scene().equals(AbSample.SCENE_EMOTION_EVAL)).count();
        long crowd = samples.stream().filter(s -> s.scene().equals(AbSample.SCENE_CROWD_DECISION)).count();
        long social = samples.stream().filter(s -> s.scene().equals(AbSample.SCENE_SOCIAL_WILLINGNESS)).count();
        assertEquals(2, emotion);
        assertEquals(2, crowd);
        assertEquals(2, social);
        // 题型断言
        assertTrue(samples.stream().filter(s -> s.scene().equals(AbSample.SCENE_EMOTION_EVAL))
                .allMatch(s -> s.questionType().equals("score")));
        assertTrue(samples.stream().filter(s -> s.scene().equals(AbSample.SCENE_CROWD_DECISION))
                .allMatch(s -> s.questionType().equals("choice")));
        assertTrue(samples.stream().filter(s -> s.scene().equals(AbSample.SCENE_SOCIAL_WILLINGNESS))
                .allMatch(s -> s.questionType().equals("boolean")));
        // 候选选择样本带动态候选集（≥5 项）
        AbSample crowdSample = samples.stream()
                .filter(s -> s.scene().equals(AbSample.SCENE_CROWD_DECISION)).findFirst().orElseThrow();
        assertTrue(crowdSample.question().criteria().size() >= 5);
    }

    @Test
    @DisplayName("样本构造：单场景范围只产出该场景")
    void buildSamples_singleScope() {
        when(aiCallLogPort.recentCalls(anyLong(), any(), anyInt()))
                .thenReturn(rowsFor("npc_emotion_eval"));
        List<AbSample> samples = factory.buildSamples(1L, AbSample.SCENE_EMOTION_EVAL);
        assertEquals(2, samples.size());
        assertTrue(samples.stream().allMatch(s -> s.scene().equals(AbSample.SCENE_EMOTION_EVAL)));
    }

    @Test
    @DisplayName("样本构造：无真实情境时返回空（不伪造样本）")
    void buildSamples_emptyReturnsEmpty() {
        when(aiCallLogPort.recentCalls(anyLong(), any(), anyInt())).thenReturn(List.of());
        List<AbSample> samples = factory.buildSamples(1L, "all");
        assertNotNull(samples);
        assertTrue(samples.isEmpty());
    }

    /** 按场景返回行（每种 scene 2 条；含真实 user_prompt/response）。 */
    private static List<AiCallSampleView> rowsFor(String scene) {
        List<AiCallSampleView> out = new ArrayList<>();
        for (int i = 1; i <= 2; i++) {
            out.add(switch (scene) {
                case "npc_emotion_eval" -> sample("npc_emotion_eval",
                        "青禾村·午后。孙二娘在灵溪河畔洗衣，阿贵路过打招呼。",
                        "{\"emotion\":\"happy\",\"intensity\":62}");
                case "action" -> sample("action",
                        "青禾村·上午。雷铁根在集市摆摊卖菜，天气晴好。",
                        "<decision>{\"action_type\":\"start_action\",\"action_detail\":\"继续招呼客人卖菜\","
                                + "\"candidates\":[{\"action\":\"去灵溪河挑水\"},{\"action\":\"收摊回家做饭\"}]}</decision>");
                default -> sample("dialog",
                        "青禾村·傍晚。赵四娘正在厨房做饭，林秀在门外喊她。",
                        "{\"dialogue\":\"哎，来了来了！\"}");
            });
        }
        return out;
    }

    private static AiCallSampleView sample(String scene, String prompt, String response) {
        return new AiCallSampleView(1L, scene, "trace-" + scene, prompt, response);
    }
}

package com.holzyn.actor.domain.agent.runtime;

import com.holzyn.actor.shared.dto.NpcInnerStateView;
import com.holzyn.actor.shared.port.SandboxStatePort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 微动作（M4）单元测试。
 *
 * <p><b> 改口径</b>：服务改为消费 {@code NpcInnerStateView}（契约投影），
 * 因此夹具从「实体 + setter」换成「测试内可变 builder + build()」——
 * 断言仍是同一批阈值（健康告急最优先、需求最低者胜出、情绪映射、冷却、人群同样适用）。</p>
 */
class MicroMotionServiceTest {

    private RealtimeDecisionProperties props;
    private SandboxStatePort sandboxStateService;
    private MicroMotionService service;

    @BeforeEach
    void setUp() throws Exception {
        props = new RealtimeDecisionProperties();
        sandboxStateService = Mockito.mock(SandboxStatePort.class);
        service = new MicroMotionService(props, com.holzyn.actor.testsupport.ViewFixtures.fixedRandomSource());
        java.lang.reflect.Field f = MicroMotionService.class.getDeclaredField("sandboxStateService");
        f.setAccessible(true);
        f.set(service, sandboxStateService);
    }

    /** 状态夹具：默认「都不告急」，逐个用例覆盖需要的维度。 */
    private static State state() {
        return new State();
    }

    /**
     * {@code NpcInnerStateView} 的可变测试构造器（契约 record 有 16 个分量，只填微动作关心的几列）。
     */
    private static final class State {

        private Integer hunger = 70;
        private Integer thirst = 70;
        private Integer energy = 80;
        private Integer bladder = 50;
        private Integer health = 100;
        private String dominantEmotion;

        State hunger(int v) {
            this.hunger = v;
            return this;
        }

        State thirst(int v) {
            this.thirst = v;
            return this;
        }

        State energy(int v) {
            this.energy = v;
            return this;
        }

        State bladder(int v) {
            this.bladder = v;
            return this;
        }

        State health(int v) {
            this.health = v;
            return this;
        }

        State emotion(String v) {
            this.dominantEmotion = v;
            return this;
        }

        NpcInnerStateView build() {
            return new NpcInnerStateView(hunger, thirst, energy, bladder, health, null, dominantEmotion, null,
                    null, null, null, null, null, null, null, null);
        }
    }

    @Test
    void resolveMotion_healthAlertFirst() {
        NpcInnerStateView st = state().health(20).hunger(10).build(); // 健康告急最优先
        assertEquals("捂着胸口，脸色发白", MicroMotionService.resolveMotion(st));
    }

    @Test
    void resolveMotion_mostUrgentNeedWins() {
        assertEquals("摸了摸咕咕直叫的肚子",
                MicroMotionService.resolveMotion(state().hunger(20).build()), "饥饿最低 → 揉肚子");

        assertEquals("舔了舔干裂的嘴唇",
                MicroMotionService.resolveMotion(state().thirst(15).build()), "口渴最低 → 舔唇");

        assertEquals("不安地挪了挪身子",
                MicroMotionService.resolveMotion(state().bladder(20).build()), "膀胱告急 → 不安挪动");

        assertEquals("打了个哈欠，揉了揉眼睛",
                MicroMotionService.resolveMotion(state().energy(20).build()), "疲劳 → 哈欠揉眼");
    }

    @Test
    void resolveMotion_emotionMapped() {
        assertEquals("轻轻叹了口气", MicroMotionService.resolveMotion(state().emotion("sad").build()));
        assertEquals("攥了攥拳头", MicroMotionService.resolveMotion(state().emotion("anger").build()));
    }

    @Test
    void resolveMotion_noTriggerReturnsNull() {
        assertNull(MicroMotionService.resolveMotion(state().emotion("calm").build()),
                "无状态触发 → null（随机点缀由外层概率门控）");
    }

    @Test
    void randomMotion_deterministicByRef() {
        String a1 = MicroMotionService.randomMotion("special:5");
        String a2 = MicroMotionService.randomMotion("special:5");
        String b = MicroMotionService.randomMotion("special:6");
        assertEquals(a1, a2, "同一 ref 种子稳定");
        assertNotNull(a1);
        assertTrue(!a1.isBlank());
        // 不同 ref 大概率不同（仅做不相等断言，避免偶发相同导致 flaky——这里只验证池非空且稳定）
    }

    @Test
    void maybeMicroMotion_disabledSkips() {
        props.setMicroMotionEnabled(false);
        service.maybeMicroMotion(1L, "special:1", state().build(), 36000L);
        verify(sandboxStateService, never()).publishThought(anyLong(), any(), any(), any(), any());
    }

    @Test
    void maybeMicroMotion_triggersPublish() {
        props.setMicroMotionCooldownGameMinutes(30);
        NpcInnerStateView st = state().energy(15).build();
        service.maybeMicroMotion(1L, "special:1", st, 36000L);
        verify(sandboxStateService).publishThought(Mockito.eq(1L), Mockito.eq("special:1"),
                Mockito.eq("打了个哈欠，揉了揉眼睛"), Mockito.eq("m4_micro"), Mockito.eq(36000L));
    }

    @Test
    void maybeMicroMotion_cooldownBlocksRepeat() {
        props.setMicroMotionCooldownGameMinutes(30);
        NpcInnerStateView st = state().hunger(10).build();
        service.maybeMicroMotion(1L, "special:1", st, 36000L);
        service.maybeMicroMotion(1L, "special:1", st, 36400L); // +400 秒 < 30 分钟冷却
        verify(sandboxStateService, Mockito.times(1)).publishThought(anyLong(), any(), any(), any(), any());

        service.maybeMicroMotion(1L, "special:1", st, 54000L); // +18000 秒 = 冷却已过
        verify(sandboxStateService, Mockito.times(2)).publishThought(anyLong(), any(), any(), any(), any());
    }

    @Test
    void maybeMicroMotion_crowdAlsoApplies() {
        NpcInnerStateView st = state().hunger(5).build(); // 人群也按状态触发小动作（Q7 用户决策：特殊/人群都适用）
        service.maybeMicroMotion(1L, "crowd:12", st, 36000L);
        verify(sandboxStateService).publishThought(Mockito.eq(1L), Mockito.eq("crowd:12"),
                Mockito.eq("摸了摸咕咕直叫的肚子"), Mockito.eq("m4_micro"), Mockito.eq(36000L));
    }
}

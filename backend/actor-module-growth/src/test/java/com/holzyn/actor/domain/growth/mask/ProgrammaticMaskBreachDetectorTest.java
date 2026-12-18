package com.holzyn.actor.domain.growth.mask;

import com.holzyn.actor.domain.growth.persona.PersonaDims;
import com.holzyn.actor.domain.growth.persona.PersonaJson;
import com.holzyn.actor.domain.growth.persona.PersonaProfile;
import com.holzyn.actor.domain.growth.stage.GrowthStage;
import com.holzyn.actor.shared.dto.character.NpcDiagnosticView;
import com.holzyn.actor.shared.port.character.NpcDiagnosticsPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

/**
 * 面具破绽程序化检测单元测试（O6 轨道 G3 验收④）。
 *
 * <p>验收口径：触发物来源三路——档案 ⑪ 面具破绽条目（触发物 → 抑制降幅）、档案 ⑨ 创伤触发物
 * （默认 −0.3）、酒精状态（当前行动含饮酒词 → −0.3）；降幅求和钳制 [0, 0.8]；无命中=无破绽。</p>
 *
 * <p><b>（growth 段）改法</b>：检测器只读四个字段（姓名/档案/当前行动/阶段），
 * 夹具改投影后与生产同形——它不需要实体，也不需要写。</p>
 */
@ExtendWith(MockitoExtension.class)
class ProgrammaticMaskBreachDetectorTest {

    @Mock
    private NpcDiagnosticsPort npcDiagnosticsPort;

    private ProgrammaticMaskBreachDetector detector;

    @BeforeEach
    void setUp() {
        detector = new ProgrammaticMaskBreachDetector(npcDiagnosticsPort);
    }

    private NpcDiagnosticView ch(Long id) {
        return ch(id, null, null);
    }

    private NpcDiagnosticView ch(Long id, String personaJson, String currentActivity) {
        return new NpcDiagnosticView(id, 1L, "测试角色", "special", null, null, null, null,
                null, null, null, null, 30, null, GrowthStage.PRIME.name(), null, null, null, null, null,
                personaJson, currentActivity, null, null, null, null, null);
    }

    /** 档案：⑪ 面具破绽（被提次子 −0.5）+ ⑨ 创伤（孩童咳嗽声）。 */
    private NpcDiagnosticView chWithBreaches(Long id) {
        PersonaProfile p = PersonaProfile.empty(1L, id);
        PersonaDims.Mask m = new PersonaDims.Mask();
        PersonaDims.Breach b = new PersonaDims.Breach();
        b.setTrigger("被提次子");
        b.setSuppressionDelta(-0.5);
        m.getBreaches().add(b);
        p.getDims().setMask(m);
        PersonaDims.Trauma t = new PersonaDims.Trauma();
        t.setTriggers(List.of("孩童咳嗽声"));
        PersonaDims.Experience exp = new PersonaDims.Experience();
        exp.getTraumas().add(t);
        p.getDims().setExperience(exp);
        return ch(id, PersonaJson.write(p), null);
    }

    @Test
    @DisplayName("验收④：档案 ⑪ 面具破绽触发物命中 → 命中，降幅取条目值 0.5")
    void maskBreachTriggerHits() {
        when(npcDiagnosticsPort.characterOf(1L)).thenReturn(chWithBreaches(1L));
        var r = detector.detect(1L, "npc:1", "被提次子当众羞辱我", 1000L);
        assertTrue(r.triggered());
        assertEquals("被提次子", r.trigger());
        assertEquals(0.5, r.suppressionDelta(), 0.0001);
    }

    @Test
    @DisplayName("验收④：档案 ⑨ 创伤触发物命中 → 命中，默认降幅 0.3")
    void traumaTriggerHits() {
        when(npcDiagnosticsPort.characterOf(2L)).thenReturn(chWithBreaches(2L));
        var r = detector.detect(1L, "npc:2", "门外传来孩童咳嗽声", 2000L);
        assertTrue(r.triggered());
        assertEquals("孩童咳嗽声", r.trigger());
        assertEquals(0.3, r.suppressionDelta(), 0.0001);
    }

    @Test
    @DisplayName("验收④：酒精状态命中（当前行动含饮酒词）→ 命中「酒意上头」降幅 0.3（无需文本）")
    void alcoholActivityHits() {
        when(npcDiagnosticsPort.characterOf(3L)).thenReturn(ch(3L, null, "在酒馆喝酒"));
        var r = detector.detect(1L, "npc:3", null, 3000L);
        assertTrue(r.triggered());
        assertEquals("酒意上头", r.trigger());
        assertEquals(0.3, r.suppressionDelta(), 0.0001);
    }

    @Test
    @DisplayName("验收④：无触发物命中 → 无破绽")
    void noTriggerNoBreach() {
        when(npcDiagnosticsPort.characterOf(4L)).thenReturn(chWithBreaches(4L));
        var r = detector.detect(1L, "npc:4", "今天天气不错", 4000L);
        assertFalse(r.triggered());
    }

    @Test
    @DisplayName("验收④：多触发物降幅求和钳制 ≤0.8（0.5+0.6+0.3 → 0.8）")
    void breachDropCappedAt08() {
        PersonaProfile p = PersonaProfile.empty(1L, 5L);
        PersonaDims.Mask m = new PersonaDims.Mask();
        PersonaDims.Breach b1 = new PersonaDims.Breach();
        b1.setTrigger("被提次子");
        b1.setSuppressionDelta(-0.5);
        PersonaDims.Breach b2 = new PersonaDims.Breach();
        b2.setTrigger("次子夭折");
        b2.setSuppressionDelta(-0.6);
        m.getBreaches().add(b1);
        m.getBreaches().add(b2);
        p.getDims().setMask(m);
        when(npcDiagnosticsPort.characterOf(5L)).thenReturn(ch(5L, PersonaJson.write(p), "喝酒"));
        var r = detector.detect(1L, "npc:5", "被提次子夭折后", 5000L);
        assertTrue(r.triggered());
        assertEquals(0.8, r.suppressionDelta(), 0.0001);
    }

    @Test
    @DisplayName("验收④：档案缺失/角色缺失 → 无破绽（零阻断）")
    void missingDataNoBreach() {
        when(npcDiagnosticsPort.characterOf(6L)).thenReturn(null);
        var r = detector.detect(1L, "npc:6", "被提次子", 6000L);
        assertFalse(r.triggered());
    }
}

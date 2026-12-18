package com.holzyn.actor.domain.growth.mask;

import com.holzyn.actor.domain.growth.config.GrowthProperties;
import com.holzyn.actor.domain.growth.evolution.GrowthShiftLogRepository;
import com.holzyn.actor.domain.growth.metrics.GrowthMetricsService;
import com.holzyn.actor.domain.growth.persona.PersonaDims;
import com.holzyn.actor.domain.growth.persona.PersonaJson;
import com.holzyn.actor.domain.growth.persona.PersonaProfile;
import com.holzyn.actor.domain.growth.stage.GrowthStage;
import com.holzyn.actor.shared.dto.character.NpcDiagnosticView;
import com.holzyn.actor.shared.dto.character.NpcStateDiagnosticView;
import com.holzyn.actor.shared.port.character.NpcDiagnosticsPort;
import com.holzyn.actor.shared.port.character.NpcStatePort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 社会面具服务单元测试（O6 轨道 G3 验收③/⑤）。
 *
 * <p>验收口径：</p>
 * <ul>
 *   <li><b>③ 多情境叠加取最大抑制</b>：对权威 + 公共场合同时在场 → 取两者高者；再受阶段上限
 *       （CHILD 0.3）与全局封顶（0.8）钳制；表优先 + 档案兜底；破绽降幅作用于生效抑制；</li>
 *   <li><b>⑤ 双段分离</b>：真实 PAD 与表达 PAD 同时注入且数值分离（真实×（1−抑制））；
 *       独处/私人场所=真实 PAD、不注入双段（零噪音）；表达 PAD 写回经
 *       {@link NpcStatePort#applyExpressed} 一次落库。</li>
 * </ul>
 *
 * <p><b>（growth 段）改法</b>：夹具从 {@code ActorCharacter}/{@code ActorNpcState}
 * 实体换成 {@code shared.dto} 投影。断言随之改为「对端口的一次写入」——实体不再被就地修改，
 * 这正是端口化想要的：写回只有一个可数的出口。</p>
 */
@ExtendWith(MockitoExtension.class)
class MaskServiceTest {

    @Mock
    private MaskContextSource contextSource;
    @Mock
    private MaskBreachDecision breachDecision;
    @Mock
    private NpcDiagnosticsPort npcDiagnosticsPort;
    @Mock
    private NpcStatePort npcStatePort;
    @Mock
    private ActorGrowthMaskRepository maskRepository;
    @Mock
    private GrowthShiftLogRepository shiftLogRepository;
    @Mock
    private GrowthMetricsService growthMetrics;
    @Mock
    private com.holzyn.actor.shared.port.map.SandboxSsePort sandboxSseHub;

    private GrowthProperties properties;
    private MaskService service;

    @BeforeEach
    void setUp() {
        properties = new GrowthProperties();
        service = new MaskService(contextSource, breachDecision, npcDiagnosticsPort, npcStatePort,
                maskRepository, shiftLogRepository, properties, growthMetrics, sandboxSseHub);
    }

    /** 角色投影（27 列；除 id/姓名/阶段外全部空）。 */
    private NpcDiagnosticView ch(Long id, String stage) {
        return view(id, stage, null);
    }

    /** 带 ⑪ 面具维的档案：对权威 0.8 / 公共场合 0.4 抑制；对权威禁止「顶撞上官」。 */
    private NpcDiagnosticView chWithMaskPersona(Long id, String stage) {
        PersonaProfile p = PersonaProfile.empty(1L, id);
        PersonaDims.Mask m = new PersonaDims.Mask();
        m.getContextSuppression().put(MaskContextCode.BEFORE_AUTHORITY, 0.8);
        m.getContextSuppression().put(MaskContextCode.PUBLIC_PLACE, 0.4);
        m.getForbiddenExpressions().put(MaskContextCode.BEFORE_AUTHORITY, List.of("顶撞上官、咒骂上官"));
        m.getAllowedExpressions().put(MaskContextCode.BEFORE_AUTHORITY, List.of("恭敬应答"));
        p.getDims().setMask(m);
        return view(id, stage, PersonaJson.write(p));
    }

    private NpcDiagnosticView view(Long id, String stage, String personaJson) {
        return new NpcDiagnosticView(id, 1L, "测试角色", "special", null, null, null, null,
                null, null, null, null, 30, null, stage, null, null, null, null, null,
                personaJson, null, null, null, null, null, null);
    }

    /** 状态投影（39 列；只填引用与真实 PAD 三列）。 */
    private NpcStateDiagnosticView state(Long id, double p, double a, double d) {
        return new NpcStateDiagnosticView("npc:" + id, "common", "idle", null,
                null, null, null, null, null, null, null, null, null, null,
                p, a, d, null, null, null, null, null, null, null, null, null, null, null, null, null,
                null, null, null, null, null, null, null, null, null);
    }

    // ==================== 验收③：多情境叠加取最大抑制 ====================

    @Test
    @DisplayName("验收③：多情境取最大（对权威 0.6 + 公共场合 0.3 → 0.6），表优先")
    void effectiveSuppressionTakesMaxAcrossContexts() {
        NpcDiagnosticView adult = ch(1L, GrowthStage.PRIME.name());
        ActorGrowthMask authority = new ActorGrowthMask();
        authority.setEffectiveSuppression(0.6);
        ActorGrowthMask publicPlace = new ActorGrowthMask();
        publicPlace.setEffectiveSuppression(0.3);
        when(maskRepository.findFirstByProjectIdAndNpcRefAndContextCode(1L, "npc:1",
                MaskContextCode.BEFORE_AUTHORITY)).thenReturn(Optional.of(authority));
        when(maskRepository.findFirstByProjectIdAndNpcRefAndContextCode(1L, "npc:1",
                MaskContextCode.PUBLIC_PLACE)).thenReturn(Optional.of(publicPlace));
        double sup = service.effectiveSuppression(1L, adult,
                List.of(MaskContextCode.BEFORE_AUTHORITY, MaskContextCode.PUBLIC_PLACE), 0);
        assertEquals(0.6, sup, 0.0001);
    }

    @Test
    @DisplayName("验收③：阶段上限钳制（CHILD 上限 0.3 → 0.8 抑制被压到 0.3）")
    void effectiveSuppressionStageCap() {
        NpcDiagnosticView child = ch(2L, GrowthStage.CHILD.name());
        ActorGrowthMask authority = new ActorGrowthMask();
        authority.setEffectiveSuppression(0.8);
        when(maskRepository.findFirstByProjectIdAndNpcRefAndContextCode(1L, "npc:2",
                MaskContextCode.BEFORE_AUTHORITY)).thenReturn(Optional.of(authority));
        double sup = service.effectiveSuppression(1L, child,
                List.of(MaskContextCode.BEFORE_AUTHORITY), 0);
        assertEquals(0.3, sup, 0.0001);
    }

    @Test
    @DisplayName("验收③：全局封顶（maxSuppression=0.4 → 0.6 抑制被压到 0.4）")
    void effectiveSuppressionGlobalCap() {
        properties.getMask().setMaxSuppression(0.4);
        NpcDiagnosticView adult = ch(3L, GrowthStage.PRIME.name());
        ActorGrowthMask authority = new ActorGrowthMask();
        authority.setEffectiveSuppression(0.6);
        when(maskRepository.findFirstByProjectIdAndNpcRefAndContextCode(1L, "npc:3",
                MaskContextCode.BEFORE_AUTHORITY)).thenReturn(Optional.of(authority));
        double sup = service.effectiveSuppression(1L, adult,
                List.of(MaskContextCode.BEFORE_AUTHORITY), 0);
        assertEquals(0.4, sup, 0.0001);
    }

    @Test
    @DisplayName("验收③：无运行态行 → 档案 ⑪ 维兜底；破绽降幅作用于生效抑制（0.8−0.2=0.6）")
    void suppressionFallsBackToPersonaAndBreachDrop() {
        NpcDiagnosticView adult = chWithMaskPersona(4L, GrowthStage.PRIME.name());
        when(maskRepository.findFirstByProjectIdAndNpcRefAndContextCode(eq(1L), eq("npc:4"), anyString()))
                .thenReturn(Optional.empty());
        // 档案兜底：对陌生人未配置 → 0
        double fallback = service.suppressionOf(1L, adult, MaskContextCode.BEFORE_STRANGER);
        assertEquals(0.0, fallback, 0.0001);
        // 档案兜底：对权威 0.8，破绽降 0.2 → 0.6
        double withBreach = service.effectiveSuppression(1L, adult,
                List.of(MaskContextCode.BEFORE_AUTHORITY), 0.2);
        assertEquals(0.6, withBreach, 0.0001);
    }

    @Test
    @DisplayName("验收③：未知情境码忽略（零抑制），INFANT 无面具")
    void unknownContextIgnoredInfantNoMask() {
        NpcDiagnosticView infant = ch(5L, GrowthStage.INFANT.name());
        assertEquals(0.0, service.effectiveSuppression(1L, infant,
                List.of("not_a_context", MaskContextCode.BEFORE_AUTHORITY), 0), 0.0001);
    }

    // ==================== 验收⑤：双段分离（真实 vs 表达 PAD） ====================

    @Test
    @DisplayName("验收⑤：对权威 + 公共场合 → 双段注入，真实 PAD 与表达 PAD 数值分离，写回 expressed_*")
    void dualSegmentSeparatesRealAndExpressed() {
        NpcDiagnosticView adult = chWithMaskPersona(6L, GrowthStage.PRIME.name());
        NpcStateDiagnosticView st = state(6L, 0.8, 0.6, 0.5);
        when(npcDiagnosticsPort.characterOf(6L)).thenReturn(adult);
        when(npcDiagnosticsPort.stateOf(1L, "npc:6")).thenReturn(st);
        when(contextSource.resolve(1L, "npc:6", List.of("npc:7"), 1000L))
                .thenReturn(List.of(MaskContextCode.BEFORE_AUTHORITY, MaskContextCode.PUBLIC_PLACE));
        when(breachDecision.detect(1L, "npc:6", "对话文本", 1000L)).thenReturn(MaskBreachDecision.BreachResult.none());
        when(maskRepository.findFirstByProjectIdAndNpcRefAndContextCode(eq(1L), eq("npc:6"), anyString()))
                .thenReturn(Optional.empty());

        String seg = service.dualSegment(1L, "npc:6", 1000L, List.of("npc:7"), "对话文本");

        // Suppression 0.8 means expressed PAD equals the real PAD times 0.2.
        assertTrue(seg.contains("【Inside vs shown】"));
        assertTrue(seg.contains("Feeling inside"));
        assertTrue(seg.contains("pleasure +0.80"));
        assertTrue(seg.contains("Feeling shown"));
        assertTrue(seg.contains("pleasure +0.16"));
        assertTrue(seg.contains("arousal +0.12"));
        assertTrue(seg.contains("dominance +0.10"));
        assertTrue(seg.contains("suppression 80%"));
        assertTrue(seg.contains("Must not show"));
        assertTrue(seg.contains("顶撞上官"));
        assertTrue(seg.contains("Allowed to show"));
        assertTrue(seg.contains("恭敬应答"));
        // 表达 PAD 经端口一次写回（表达入口现算 + 写回持久化）
        ArgumentCaptor<String> snapshot = ArgumentCaptor.forClass(String.class);
        verify(npcStatePort).applyExpressed(eq(1L), eq("npc:6"), eq(0.16), eq(0.12), eq(0.10),
                snapshot.capture());
        assertTrue(snapshot.getValue() != null && snapshot.getValue().contains("suppression"));
    }

    @Test
    @DisplayName("验收⑤：独处（私人场所，无抑制）→ 表达=真实 PAD、不注入双段（零噪音）")
    void aloneNoMaskNoSegment() {
        NpcDiagnosticView adult = chWithMaskPersona(7L, GrowthStage.PRIME.name());
        NpcStateDiagnosticView st = state(7L, 0.8, 0.6, 0.5);
        when(npcDiagnosticsPort.characterOf(7L)).thenReturn(adult);
        when(npcDiagnosticsPort.stateOf(1L, "npc:7")).thenReturn(st);
        when(contextSource.resolve(1L, "npc:7", null, 2000L))
                .thenReturn(List.of(MaskContextCode.PRIVATE_PLACE));
        when(breachDecision.detect(1L, "npc:7", null, 2000L)).thenReturn(MaskBreachDecision.BreachResult.none());
        when(maskRepository.findFirstByProjectIdAndNpcRefAndContextCode(eq(1L), eq("npc:7"), anyString()))
                .thenReturn(Optional.empty());

        String seg = service.dualSegment(1L, "npc:7", 2000L, null, null);

        assertEquals("", seg);
        // 表达 PAD = 真实 PAD（面具放下）
        verify(npcStatePort).applyExpressed(eq(1L), eq("npc:7"), eq(0.8), eq(0.6), eq(0.5), any());
    }

    @Test
    @DisplayName("验收⑤：面具总开关关闭 → 双段不注入（表达=真实，且不触碰状态写面）")
    void maskDisabledNoSegment() {
        properties.getMask().setEnabled(false);
        String seg = service.dualSegment(1L, "npc:8", 3000L, List.of("npc:7"), "文本");
        assertEquals("", seg);
        verifyNoInteractions(npcStatePort);
    }
}

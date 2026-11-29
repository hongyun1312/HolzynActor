package com.holzyn.actor.arch;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 架构规则的元测试（设计文档 §8.4）。
 *
 * <p>为什么必须有：ArchUnit 规则是逻辑约束，可以被 {@code enabled=false} 关掉，也可能因为
 * 写错包名而「永远匹配不到类、永远绿色」。这里用真实违规的 fixture 反证规则确实会抛
 * {@link AssertionError}——规则失效时本测试会失败。
 *
 * <p>注意：这里必须用<b>未冻结</b>的原规则（{@code ArchitectureTest.规则_xxx()}）。
 * 对 {@code FreezingArchRule} 跑 fixture 会把它自己的冻结点改写为 fixture 的违规集，
 * 反过来让主规则对真实代码失效——这个坑已经在 R0 踩过一次。
 */
public class ArchGuardMetaTest {

    private static JavaClasses fixtures() {
        return new ClassFileImporter().importPackages("com.holzyn.actor.archfixture");
    }

    @Test
    void R02控制器直连仓库必须被拦下() {
        assertThrows(AssertionError.class, () -> ArchitectureTest.规则_控制器不得直连仓库().check(fixtures()),
                "R02 没有拦住 FakeController -> FakeRepository，说明规则失效");
    }

    @Test
    void H05控制器标注事务必须被拦下() {
        assertThrows(AssertionError.class, () -> ArchitectureTest.规则_控制器不得标注事务().check(fixtures()),
                "H05 没有拦住 @Transactional 的 FakeController，说明规则失效");
    }

    /** T2（R3 最终验证补齐）：适配器内开事务必须被拦下。 */
    @Test
    void T2适配器开事务必须被拦下() {
        assertThrows(AssertionError.class, () -> ArchitectureTest.规则_port实现不得开事务().check(fixtures()),
                "T2 没有拦住 archfixture.plugin.FakePortAdapter 的 @Transactional，说明规则失效");
    }

    /**
     * C01：陪伴域读世界时钟必须被拦下。
     *
     * <p>包名写错（{@code ..company..}）、模拟域改名、规则被顺手禁用，三种失效都会让一条永远绿的
     * 规则看起来像"已经守住了"。fixture 是唯一能在规则失效时才失败的东西。</p>
     */
    @Test
    void C01陪伴域读世界时钟必须被拦下() {
        assertThrows(AssertionError.class, () -> ArchitectureTest.规则_陪伴域不得读世界时钟().check(fixtures()),
                "C01 没有拦住 archfixture.companion.FakeCompanionWorldClockUser 对 SimClock 的引用，说明规则失效");
    }

    /** C02：陪伴域直连 AI 实现必须被拦下。 */
    @Test
    void C02陪伴域直连AI实现必须被拦下() {
        assertThrows(AssertionError.class, () -> ArchitectureTest.规则_陪伴域不得直连AI实现().check(fixtures()),
                "C02 没有拦住 archfixture.companion.FakeCompanionGatewayBypass 对 AiSpringChatGateway 的引用，说明规则失效");
    }

    // =====：ModuleBoundaryTest 的元测试 =====

    /**
     * R10：跨构件 import 必须被识别为越界，指向 shared 的边必须放行。
     *
     * <p>fixture：{@code alpha} 构件同时 import {@code beta}（越界）与 {@code shared.util.NpcRefs}（合法）。
     * 这条测试如果绿，说明构件级坐标系真的生效；如果红，说明「零依赖」只是口号。
     */
    @Test
    void R10跨构件import必须被识别为越界() {
        JavaClasses classes = new ClassFileImporter().importPackages(
                "com.holzyn.actor.archfixture.modalpha",
                "com.holzyn.actor.archfixture.modbeta");
        Map<String, String> classToArtifact = Map.of(
                "com.holzyn.actor.archfixture.modalpha.Alpha", "alpha",
                "com.holzyn.actor.archfixture.modbeta.Beta", "beta",
                "com.holzyn.actor.shared.util.NpcRefs", "shared");

        Set<ModuleBoundaryAnalyzer.Edge> edges = ModuleBoundaryAnalyzer.edges(classes, classToArtifact);
        Set<ModuleBoundaryAnalyzer.Edge> disallowed = ModuleBoundaryAnalyzer.disallowed(edges);

        assertTrue(edges.stream().anyMatch(edge -> edge.from().equals("alpha") && edge.to().equals("shared")),
                "alpha → shared 是合法边，必须被识别为 edge，而不是被规则吞掉：" + edges);
        assertTrue(disallowed.stream().anyMatch(edge -> edge.from().equals("alpha") && edge.to().equals("beta")),
                "alpha → beta 是跨构件边，必须被判越界：" + disallowed);
        assertTrue(disallowed.stream().noneMatch(edge -> edge.to().equals("shared")),
                "指向 shared 的边不得被判越界：" + disallowed);
    }

    /** R12：非 plugin 包实现 port 的「适配器」必须被识别。 */
    @Test
    void R12非plugin包实现port必须被识别() {
        JavaClasses classes = new ClassFileImporter().importPackages("com.holzyn.actor.archfixture.nonplugin");
        Set<String> violations = ModuleBoundaryAnalyzer.portAdaptersOutsidePlugin(
                classes, "com.holzyn.actor.shared.port.");
        assertTrue(violations.contains("com.holzyn.actor.archfixture.nonplugin.FakeNonPluginPortAdapter"),
                "R12 没有识别出非 plugin 包的 port 实现，说明规则失效：" + violations);
    }

    /** R15：同一前 5 段命名空间被两个构件持有，必须被识别为共用。 */
    @Test
    void R15共用命名空间必须被识别() {
        // 两个包的前 5 段都是 com.acme.one.two.alpha，第 6 段不同——正是「同一命名空间、两个主人」。
        Map<String, java.util.SortedSet<String>> groups = ModuleBoundaryAnalyzer.namespaceGroups(List.of(
                new ModuleBoundaryAnalyzer.SourceUnit("alpha", "com.acme.one.two.alpha.deep"),
                new ModuleBoundaryAnalyzer.SourceUnit("beta", "com.acme.one.two.alpha.other")), 5, Set.of());
        assertEquals(Set.of("alpha", "beta"), groups.get("com.acme.one.two.alpha"),
                "R15 没有识别出共用命名空间，说明规则失效：" + groups);
    }
}

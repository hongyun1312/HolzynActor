package com.holzyn.actor.arch;

import com.tngtech.archunit.core.domain.Dependency;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 业务模块耦合预算：整个重构的<b>主指标</b>。
 *
 * <p>归属依据是 {@code architecture/module-dependencies.yaml}（清单①）；本测试把 1164 个类按包前缀映射到
 * 14 个业务模块，统计「模块之间还残留多少条编译期有向边」。目标态是 0（插件之间零编译期依赖）。
 *
 * <p>为什么不直接用 {@code FreezingArchRule}：类级依赖快照在本仓会生成 4.6 MB 的不可读文件，
 * 每次搬包都会产生巨型 diff。这里改成「边集合预算」——一行一条 {@code A -> B}，可评审、可 diff，
 * 并且天然就是 R3 的进度表：每迁出一个模块，行数必须下降。
 *
 * <p>三条判据：
 * <ol>
 *   <li>不得出现基线之外的新边（迁移中不许「顺手多连一条」）；</li>
 *   <li>边数不得增加；</li>
 *   <li>不得出现未在 module-dependencies.yaml 登记的包（新包必须登记归属）。</li>
 * </ol>
 *
 * <p>记录/刷新基线（仅评审通过时）：
 * {@code mvn -f backend/pom.xml test -Dtest=ModuleCouplingBudgetTest -Darch.coupling.record=true}
 */
public class ModuleCouplingBudgetTest {

    private static final Path MAPPING = Paths.get("architecture", "module-dependencies.yaml");
    private static final Path BASELINE = Paths.get("architecture", "module-coupling-baseline.txt");
    /** 项目根包；{@code HolzynActorApplication} 这类根包类归属 actor-app，不参与业务模块预算。 */
    private static final String BASE_PACKAGE = "com.holzyn.actor";
    private static final String APP_MODULE = "app";

    @Test
    void 业务模块耦合不得超出基线() throws IOException {
        Mapping mapping = loadMapping();
        Scan scan = scan(mapping);

        if (Boolean.getBoolean("arch.coupling.record")) {
            writeBaseline(scan.edges);
            System.out.println("[arch] 已记录模块耦合基线：" + BASELINE.toAbsolutePath()
                    + "，共 " + scan.edges.size() + " 条边，覆盖 "
                    + scan.classesMapped + " 个类 / " + mapping.registeredPackages() + " 条包前缀");
            if (!scan.unmappedPackages.isEmpty()) {
                System.out.println("[arch] ⚠ 未登记归属的包：" + scan.unmappedPackages);
            }
            scan.edgeSamples.forEach((edge, sample) -> System.out.println("[arch]   " + edge + "   例：" + sample));
            return;
        }

        assertTrue(scan.unmappedPackages.isEmpty(),
                "以下包未在 " + MAPPING + " 登记归属（新增包必须登记）：" + scan.unmappedPackages);
        assertTrue(Files.exists(BASELINE),
                "缺少耦合基线文件 " + BASELINE.toAbsolutePath() + "；首次建立请运行 -Darch.coupling.record=true");

        Set<String> baseline = Files.readAllLines(BASELINE, StandardCharsets.UTF_8).stream()
                .map(String::trim)
                .filter(line -> !line.isEmpty() && !line.startsWith("#"))
                .collect(Collectors.toCollection(LinkedHashSet::new));

        List<String> newEdges = scan.edges.stream().filter(edge -> !baseline.contains(edge)).toList();
        List<String> removed = baseline.stream().filter(edge -> !scan.edges.contains(edge)).toList();

        StringBuilder report = new StringBuilder();
        report.append("\n业务模块耦合预算（architecture/module-coupling-baseline.txt）\n")
                .append("  基线 ").append(baseline.size()).append(" 条 / 当前 ").append(scan.edges.size()).append(" 条\n");
        if (!removed.isEmpty()) {
            report.append("  已消除 ").append(removed.size()).append(" 条：").append(removed).append('\n');
        }
        if (!newEdges.isEmpty()) {
            report.append("  ⚠ 新增 ").append(newEdges.size()).append(" 条（删掉，或走架构评审后刷新基线）：")
                    .append(newEdges).append('\n');
        }

        assertTrue(newEdges.isEmpty(), "出现基线之外的模块依赖：" + report);
        assertTrue(scan.edges.size() <= baseline.size(), "模块耦合边数反弹：" + report);

        if (!removed.isEmpty()) {
            System.out.println("[arch] 模块耦合已下降 " + (baseline.size() - scan.edges.size()) + " 条");
            System.out.println("[arch] 请同步基线：-Dtest=ModuleCouplingBudgetTest -Darch.coupling.record=true");
        }
    }

    // ===== 归属映射 =====

    private record Mapping(List<Map.Entry<String, String>> prefixes, Set<String> businessModules) {

        int registeredPackages() {
            return prefixes.size();
        }

        /** 最长前缀匹配；未登记返回 null。入参是完整包名（{@code com.holzyn.actor.xxx}）。 */
        String moduleOf(String packageName) {
            if (BASE_PACKAGE.equals(packageName)) {
                return APP_MODULE;
            }
            if (!packageName.startsWith(BASE_PACKAGE + ".")) {
                return null;
            }
            String relative = packageName.substring(BASE_PACKAGE.length() + 1);
            for (Map.Entry<String, String> entry : prefixes) {
                String prefix = entry.getKey();
                if (relative.equals(prefix) || relative.startsWith(prefix + ".")) {
                    return entry.getValue();
                }
            }
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    private Mapping loadMapping() throws IOException {
        assertTrue(Files.exists(MAPPING), "缺少归属表 " + MAPPING.toAbsolutePath());
        Object loaded;
        try (Reader reader = Files.newBufferedReader(MAPPING, StandardCharsets.UTF_8)) {
            loaded = new Yaml().load(reader);
        }
        Map<String, Object> root = (Map<String, Object>) loaded;
        Map<String, Object> modules = (Map<String, Object>) root.get("modules");
        Map<String, Object> packages = (Map<String, Object>) root.get("packages");
        assertTrue(modules != null && !modules.isEmpty(), MAPPING + " 缺少 modules 段");
        assertTrue(packages != null && !packages.isEmpty(), MAPPING + " 缺少 packages 段");

        Object budget = root.get("budget_modules");
        Set<String> budgeted = budget instanceof List<?> list
                ? list.stream().map(String::valueOf).collect(Collectors.toCollection(LinkedHashSet::new))
                : new LinkedHashSet<>(modules.keySet());

        List<Map.Entry<String, String>> prefixes = new ArrayList<>();
        packages.forEach((prefix, module) -> prefixes.add(Map.entry(prefix, String.valueOf(module))));
        prefixes.sort(Comparator.comparingInt((Map.Entry<String, String> e) -> e.getKey().length()).reversed());

        return new Mapping(List.copyOf(prefixes), budgeted);
    }

    // ===== 扫描 =====

    private record Scan(Set<String> edges, Set<String> unmappedPackages, int classesMapped,
                        Map<String, String> edgeSamples) {
    }

    private Scan scan(Mapping mapping) {
        JavaClasses classes = new ClassFileImporter()
                .withImportOption(new ImportOption.DoNotIncludeTests())
                .importPackages("com.holzyn.actor");

        Map<String, String> classModule = new LinkedHashMap<>();
        Set<String> unmapped = new TreeSet<>();
        for (JavaClass javaClass : classes) {
            String packageName = javaClass.getPackageName();
            String module = mapping.moduleOf(packageName);
            if (module == null) {
                unmapped.add(packageName);
            } else {
                classModule.put(javaClass.getName(), module);
            }
        }

        Set<String> edges = new TreeSet<>();
        // 采样：每条边记一个「谁指向谁」的例子。只用于 -Darch.coupling.record=true 的人工复核——
        // 基线文件本身仍是「一行一条边」（可评审、可 diff），但要看某条边凭什么存在时，
        // 不必再写一次一次性扫描脚本。
        Map<String, String> samples = new LinkedHashMap<>();
        for (JavaClass origin : classes) {
            String from = classModule.get(origin.getName());
            if (from == null || !mapping.businessModules().contains(from)) {
                continue;
            }
            for (Dependency dependency : origin.getDirectDependenciesFromSelf()) {
                String to = classModule.get(dependency.getTargetClass().getName());
                if (to != null && mapping.businessModules().contains(to) && !from.equals(to)) {
                    String edge = from + " -> " + to;
                    edges.add(edge);
                    samples.putIfAbsent(edge, origin.getName() + "  →  " + dependency.getTargetClass().getName());
                }
            }
        }
        return new Scan(edges, unmapped, classModule.size(), samples);
    }

    private void writeBaseline(Set<String> edges) throws IOException {
        List<String> lines = new ArrayList<>();
        lines.add("# HolzynActor 业务模块耦合基线（R0，2026-11-10 记录）");
        lines.add("# 口径：全反应堆主源码类按 architecture/module-dependencies.yaml 归属到业务模块，");
        lines.add("#       统计模块之间的编译期有向边（A -> B 表示 A 的类直接引用 B 的类）。目标态 0 条。");
        lines.add("# 规则：只减不增。R3 每迁出一个模块（B5/B6/B7…），本文件行数必须下降。");
        lines.add("# 历史：R3-B2 129 → … → B11 记 19 条；R3-B12（第 152 次）platform 整域闭合，19 → 13；");
        lines.add("#       R3-B13（第 153 次）agent 整域闭合，13 → 7（清掉 agent→decision/infra-ai/memory/ops、");
        lines.add("#       decision→agent、memory→agent 六条）；R3-B14（第 154 次）decision 整域闭合，7 → 4");
        lines.add("#       （清掉 decision→infra-ai、decision→ops、ops→decision 三条）；R3-B15（第 155 次）");
        lines.add("#       ops 整域闭合，4 → 0（清掉 ops→agent/infra-ai/memory/project 四条）——");
        lines.add("#       全反应堆业务模块之间的编译期边第一次归零，此后本文件只剩注释：");
        lines.add("#       它从「预算台账」变成「回归断言」（R7 之后由 Enforcer 的模块禁令接棒）。");
        // 修正：旧命令 -Darch.coupling.record=true 直接写**无效**——Maven 用户属性不进 surefire fork，
        // 测试会走校验分支、只在「边变少」时打印一句「已下降 N 条」，文件其实一个字都没动。
        lines.add("# 刷新：mvn -o -f backend/pom.xml -pl actor-legacy -am test -Dtest=ModuleCouplingBudgetTest"
                + " -Dsurefire.failIfNoSpecifiedTests=false \"-DargLine=-Darch.coupling.record=true\"");
        lines.add("#       必须走 -DargLine 中转；直接写 -Darch.coupling.record=true 不会写文件（见 refactor-baseline §21.4 坑 1）。");
        lines.addAll(edges);
        Files.createDirectories(BASELINE.getParent());
        Files.write(BASELINE, lines, StandardCharsets.UTF_8);
    }
}

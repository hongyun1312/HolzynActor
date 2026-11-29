package com.holzyn.actor.arch;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.holzyn.actor.arch.ModuleBoundaryAnalyzer.Edge;
import com.holzyn.actor.arch.ModuleBoundaryAnalyzer.SourceUnit;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * R8 构件级边界守卫（B0 新建，设计文档 §5.2 R10–R14）。
 *
 * <p>为什么现有 {@code ArchitectureTest} 看不见问题：它用包通配（{@code ..entity..}）表达规则，
 * 而 R7 只搬了文件与 POM，包名仍是旧单体——{@code actor-module-memory} 里的
 * {@code com.holzyn.actor.domain.npc.memory.entity} 在守卫眼里仍属于 {@code domain.npc}。
 * 本测试换坐标系：按构件分别 import 各自的 {@code target/classes}，
 * 用「类 FQN → 构件」索引断言构件之间零编译期依赖。
 *
 * <p>M0/B0 的口径（用户 2026-11-19 裁定）：**债务快照 + 严格开关**。
 * <ul>
 *   <li>默认：当前违规集合必须与 {@code architecture/r8-boundary-baseline.txt} 完全一致，
 *       新增/减少都红（减少说明该重记基线）；</li>
 *   <li>{@code -Darch.boundary.strict=true}：目标态口径（共用命名空间 0、app 内 port 实现 = 8 白名单），
 *       B0 必然红，红输出留作「守卫看得见问题」的证据；B12 清零后转硬规则；</li>
 *   <li>{@code -Darch.boundary.record=true}：重记基线（只允许在评审通过的批次用）。</li>
 * </ul>
 *
 * <p>重记（必须走 {@code -DargLine} 中转，直接 {@code -D} 不会进 surefire fork）：
 * <pre>
 * mvn -o -f backend/pom.xml -pl actor-app -am test -Dtest=ModuleBoundaryTest \
 *   -Dsurefire.failIfNoSpecifiedTests=false "-DargLine=-Darch.boundary.record=true"
 * </pre>
 */
public class ModuleBoundaryTest {

    private static final String BASE_PACKAGE = "com.holzyn.actor";
    private static final String PORT_PREFIX = BASE_PACKAGE + ".shared.port.";
    private static final String APP_PREFIX = BASE_PACKAGE + ".app.";
    private static final String TESTSUPPORT_KEY = BASE_PACKAGE + ".testsupport";
    private static final Path BASELINE = Paths.get("architecture", "r8-boundary-baseline.txt");

    /** B7 之后 app 里允许保留的 port 实现（7 个白名单 + AfterCommitPortAdapter）。 */
    private static final Set<String> STRICT_WHITELIST = Set.of(
            BASE_PACKAGE + ".app.wiring.AfterCommitPortAdapter",
            BASE_PACKAGE + ".app.wiring.ActionPlanPortAdapter",
            BASE_PACKAGE + ".app.wiring.SpaceDecisionPortAdapter",
            BASE_PACKAGE + ".app.wiring.LegacyMemoryPortAdapter",
            BASE_PACKAGE + ".app.wiring.PromptCatalogAdapter",
            BASE_PACKAGE + ".app.wiring.EmbeddingPortAdapter",
            BASE_PACKAGE + ".app.wiring.KnowledgeVectorAdapter",
            BASE_PACKAGE + ".app.wiring.DocsRagAdapter");

    record Artifact(String id, String dir) {
    }

    static final class Model {

        static final Path BACKEND = resolveBackend();
        static final List<Artifact> ARTIFACTS = readArtifacts(BACKEND);
        static final Map<String, JavaClasses> UNIVERSES = readUniverses();
        static final Map<String, String> CLASS_INDEX = indexClasses();
        static final Set<Edge> EDGES = computeEdges();
        static final Set<String> PORT_IMPLS = computePortImplementations();
        static final Set<String> APP_PORT_IMPLS = PORT_IMPLS.stream()
                .filter(name -> name.startsWith(APP_PREFIX))
                .collect(Collectors.toCollection(TreeSet::new));
        static final Set<String> PORT_VIOLATIONS = computePortViolations();
        static final Set<String> PORT_ADAPTER_VIOLATIONS = computePortAdapterViolations();
        static final Map<String, SortedSet<String>> NAMESPACES = scanNamespaces();

        private static Path resolveBackend() {
            Path cwd = Paths.get("").toAbsolutePath();
            if (Files.exists(cwd.resolve("pom.xml")) && Files.isDirectory(cwd.resolve("actor-app"))) {
                return cwd;
            }
            Path nested = cwd.resolve("backend");
            if (Files.exists(nested.resolve("pom.xml"))) {
                return nested;
            }
            throw new IllegalStateException("无法定位 backend/：cwd=" + cwd
                    + "（测试工作目录应为 backend/，见 actor-app/pom.xml 的 surefire workingDirectory）");
        }

        private static List<Artifact> readArtifacts(Path backend) {
            try {
                DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
                factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
                Document document = factory.newDocumentBuilder().parse(backend.resolve("pom.xml").toFile());
                NodeList modules = document.getElementsByTagName("module");
                List<Artifact> artifacts = new ArrayList<>();
                for (int i = 0; i < modules.getLength(); i++) {
                    String dir = modules.item(i).getTextContent().trim();
                    if (!dir.isEmpty()) {
                        artifacts.add(new Artifact(idOf(dir), dir));
                    }
                }
                assertEquals(21, artifacts.size(), "反应堆构件数应为 21；实际 " + artifacts);
                return List.copyOf(artifacts);
            } catch (Exception error) {
                throw new IllegalStateException("读取 backend/pom.xml 的 <modules> 失败", error);
            }
        }

        private static String idOf(String dir) {
            if (dir.equals("actor-infra-ai")) {
                return "infra-ai";
            }
            if (dir.startsWith("actor-module-")) {
                return dir.substring("actor-module-".length());
            }
            return switch (dir) {
                case "actor-shared" -> "shared";
                case "actor-support" -> "support";
                case "actor-runtime" -> "runtime";
                case "actor-app" -> "app";
                default -> throw new IllegalArgumentException("未知构件目录：" + dir);
            };
        }

        private static Map<String, JavaClasses> readUniverses() {
            Map<String, JavaClasses> universes = new LinkedHashMap<>();
            for (Artifact artifact : ARTIFACTS) {
                Path classes = BACKEND.resolve(artifact.dir()).resolve("target/classes");
                if (!Files.isDirectory(classes) || !Files.exists(classes)) {
                    throw new IllegalStateException("缺少 " + classes + "；先执行 mvn -o -q compile（R14 fail-closed）");
                }
                JavaClasses imported = new ClassFileImporter().importPath(classes);
                if (imported.isEmpty()) {
                    throw new IllegalStateException("importPath 导入 0 个类：" + classes + "（R14 fail-closed）");
                }
                universes.put(artifact.id(), imported);
            }
            return Map.copyOf(universes);
        }

        private static Map<String, String> indexClasses() {
            Map<String, String> index = new LinkedHashMap<>();
            UNIVERSES.forEach((artifact, classes) -> {
                for (JavaClass javaClass : classes) {
                    index.put(javaClass.getName(), artifact);
                }
            });
            return Map.copyOf(index);
        }

        private static Set<Edge> computeEdges() {
            Set<Edge> edges = new LinkedHashSet<>();
            UNIVERSES.values().forEach(classes -> edges.addAll(ModuleBoundaryAnalyzer.edges(classes, CLASS_INDEX)));
            return Set.copyOf(edges);
        }

        private static Set<String> computePortImplementations() {
            Set<String> implementations = new TreeSet<>();
            UNIVERSES.values().forEach(classes ->
                    implementations.addAll(ModuleBoundaryAnalyzer.portImplementations(classes, PORT_PREFIX)));
            return Set.copyOf(implementations);
        }

        private static Set<String> computePortViolations() {
            Set<String> violations = new TreeSet<>();
            UNIVERSES.values().forEach(classes ->
                    violations.addAll(ModuleBoundaryAnalyzer.nonPluginPortImplementations(classes, PORT_PREFIX)));
            return Set.copyOf(violations);
        }

        private static Set<String> computePortAdapterViolations() {
            Set<String> violations = new TreeSet<>();
            UNIVERSES.values().forEach(classes ->
                    violations.addAll(ModuleBoundaryAnalyzer.portAdaptersOutsidePlugin(classes, PORT_PREFIX)));
            return Set.copyOf(violations);
        }

        private static Map<String, SortedSet<String>> scanNamespaces() {
            List<SourceUnit> units = new ArrayList<>();
            for (Artifact artifact : ARTIFACTS) {
                for (String kind : List.of("main", "test")) {
                    Path root = BACKEND.resolve(artifact.dir()).resolve("src").resolve(kind).resolve("java");
                    if (!Files.isDirectory(root)) {
                        continue;
                    }
                    try (Stream<Path> files = Files.walk(root)) {
                        files.filter(path -> path.toString().endsWith(".java")).forEach(path -> {
                            String pkg = readPackage(path);
                            if (!pkg.isEmpty()) {
                                units.add(new SourceUnit(artifact.id(), pkg));
                            }
                        });
                    } catch (IOException error) {
                        throw new IllegalStateException("扫描源码失败：" + root, error);
                    }
                }
            }
            return ModuleBoundaryAnalyzer.namespaceGroups(units, 5, Set.of(TESTSUPPORT_KEY));
        }

        private static String readPackage(Path file) {
            try {
                String source = Files.readString(file, StandardCharsets.UTF_8);
                java.util.regex.Matcher matcher = java.util.regex.Pattern
                        .compile("(?m)^package\\s+([\\w.]+)\\s*;")
                        .matcher(source);
                return matcher.find() ? matcher.group(1) : "";
            } catch (IOException error) {
                throw new IllegalStateException("读取源码失败：" + file, error);
            }
        }
    }

    private record Baseline(Map<String, List<String>> namespaces, Set<String> portImpls) {
    }

    @BeforeAll
    static void recordIfRequested() throws IOException {
        boolean record = Boolean.getBoolean("arch.boundary.record");
        boolean strict = Boolean.getBoolean("arch.boundary.strict");
        if (record && strict) {
            fail("不能同时开 -Darch.boundary.record 与 -Darch.boundary.strict");
        }
        if (record) {
            writeBaseline(Model.NAMESPACES, Model.APP_PORT_IMPLS);
            System.out.println("[arch] 已记录 R8 边界债务基线：" + BASELINE.toAbsolutePath()
                    + "（共用命名空间 " + Model.NAMESPACES.size() + " 组，app 内 port 实现 "
                    + Model.APP_PORT_IMPLS.size() + " 个）");
        }
    }

    // ===== R10–R14 =====

    @Test
    void R10_构件之间零编译期依赖() {
        Set<Edge> disallowed = ModuleBoundaryAnalyzer.disallowed(Model.EDGES);
        System.out.println("[arch] 构件级编译期边 " + Model.EDGES.size() + " 条，越界 " + disallowed.size() + " 条");
        assertTrue(disallowed.isEmpty(),
                "出现构件间越界依赖（只允许 → shared / support，app 豁免）：" + describe(disallowed));
    }

    @Test
    void R11_只有app可以依赖全部构件() throws IOException {
        String pom = Files.readString(Model.BACKEND.resolve("actor-app").resolve("pom.xml"), StandardCharsets.UTF_8);
        List<String> missing = Model.ARTIFACTS.stream()
                .filter(artifact -> !artifact.id().equals("app"))
                .filter(artifact -> !pom.contains("<artifactId>" + artifact.dir() + "</artifactId>"))
                .map(Artifact::dir)
                .toList();
        assertTrue(missing.isEmpty(), "actor-app 未声明以下内部构件的依赖：" + missing);
    }

    /**
     * R12：适配器必须住在 {@code plugin} 包。
     *
     * <p>设计文档原文是「只有 plugin 可以实现 shared.port」，实测不成立：28 个服务级实现住在
     * {@code domain.*.service/app}（端口提供方，不是装配适配器），把它们搬进 plugin 会破坏分层。
     * 因此本规则只约束 {@code *Adapter}；服务级实现的数量与清单进基线报告（见 §5.2 的偏差记录）。
     */
    @Test
    void R12_适配器必须住在plugin包() {
        System.out.println("[arch] 非 plugin 的 port 实现 " + Model.PORT_VIOLATIONS.size()
                + " 个（服务级，非适配器，不判违规）");
        // 白名单是唯一的例外：它们必须住在 app.wiring（B7 口径），由 R13 的集合相等断言兜底。
        Set<String> outside = Model.PORT_ADAPTER_VIOLATIONS.stream()
                .filter(name -> !STRICT_WHITELIST.contains(name))
                .collect(Collectors.toCollection(TreeSet::new));
        assertTrue(outside.isEmpty(),
                "以下 *Adapter 实现了 shared.port 却不在 plugin 包（也不在 app.wiring 白名单）：" + outside);
    }

    @Test
    void R13_app内port实现受白名单约束() throws IOException {
        if (strictMode()) {
            assertEquals(STRICT_WHITELIST, Model.APP_PORT_IMPLS,
                    "严格模式：app 内 port 实现必须收敛到 8 个白名单（当前 " + Model.APP_PORT_IMPLS.size() + " 个）");
            return;
        }
        Baseline baseline = readBaseline();
        assertEquals(baseline.portImpls(), Model.APP_PORT_IMPLS,
                "app 内 port 实现集合与基线不一致；本批结构变化请重记基线（见类注释）。\n" + diff(baseline.portImpls(), Model.APP_PORT_IMPLS));
    }

    @Test
    void R14_target_classes必须存在() throws IOException {
        List<String> missing = new ArrayList<>();
        for (Artifact artifact : Model.ARTIFACTS) {
            Path classes = Model.BACKEND.resolve(artifact.dir()).resolve("target/classes");
            if (!Files.isDirectory(classes)) {
                missing.add(artifact.dir() + "/target/classes");
            }
        }
        assertTrue(missing.isEmpty(),
                "以下构件缺少 target/classes（fail-closed，不跳过）：" + missing + "；先执行 mvn -o -q compile");
    }

    @Test
    void R15_命名空间唯一归属() throws IOException {
        if (strictMode()) {
            assertTrue(Model.NAMESPACES.isEmpty(),
                    "严格模式：仍有 " + Model.NAMESPACES.size() + " 组命名空间被多构件共用：" + Model.NAMESPACES);
            return;
        }
        Baseline baseline = readBaseline();
        Map<String, List<String>> current = Model.NAMESPACES.entrySet().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, entry -> List.copyOf(entry.getValue()),
                        (left, right) -> left, TreeMap::new));
        List<String> added = current.keySet().stream().filter(key -> !baseline.namespaces().containsKey(key)).toList();
        List<String> removed = baseline.namespaces().keySet().stream().filter(key -> !current.containsKey(key)).toList();
        List<String> changed = current.keySet().stream()
                .filter(baseline.namespaces()::containsKey)
                .filter(key -> !baseline.namespaces().get(key).equals(current.get(key)))
                .toList();
        String report = "\n共用命名空间（前 5 段，main+test；testsupport 豁免）"
                + "\n  基线 " + baseline.namespaces().size() + " 组 / 当前 " + current.size() + " 组"
                + (added.isEmpty() ? "" : "\n  新增：" + added)
                + (removed.isEmpty() ? "" : "\n  已消失（重记基线后转绿）：" + removed)
                + (changed.isEmpty() ? "" : "\n  持有人变化：" + changed);
        assertTrue(added.isEmpty() && removed.isEmpty() && changed.isEmpty(), report
                + "\n  重记：mvn -o -f backend/pom.xml -pl actor-app -am test -Dtest=ModuleBoundaryTest"
                + " -Dsurefire.failIfNoSpecifiedTests=false \"-DargLine=-Darch.boundary.record=true\"");
    }

    // ===== 基线读写 =====

    private static boolean strictMode() {
        return Boolean.getBoolean("arch.boundary.strict");
    }

    private static Baseline readBaseline() throws IOException {
        if (!Files.exists(BASELINE)) {
            fail("缺少 " + BASELINE.toAbsolutePath() + "；先跑 -Darch.boundary.record=true 建立基线");
        }
        Map<String, List<String>> namespaces = new TreeMap<>();
        Set<String> portImpls = new TreeSet<>();
        String section = "";
        for (String raw : Files.readAllLines(BASELINE, StandardCharsets.UTF_8)) {
            String line = raw.trim();
            if (line.isEmpty()) {
                continue;
            }
            if (line.startsWith("# @section ")) {
                section = line.substring("# @section ".length()).trim();
                continue;
            }
            if (line.startsWith("#")) {
                continue;
            }
            String[] parts = line.split("\t");
            if ("namespace".equals(section) && parts.length >= 2) {
                namespaces.put(parts[0], List.of(parts[1].split(",")));
            } else if ("port-impl".equals(section) && parts.length >= 1) {
                portImpls.add(parts[0]);
            }
        }
        return new Baseline(namespaces, portImpls);
    }

    private static void writeBaseline(Map<String, SortedSet<String>> namespaces, Set<String> portImpls)
            throws IOException {
        List<String> lines = new ArrayList<>();
        lines.add("# HolzynActor R8 边界债务基线（B0，2026-11-19）");
        lines.add("# 口径：namespace = 前 5 段包名被 ≥2 个构件持有（main+test；testsupport 豁免）；");
        lines.add("#       port-impl = actor-app 内实现 shared.port 的类（B7 后收敛到 8 个白名单：7 跨模块 + AfterCommit）");
        lines.add("# 规则：只减不增。默认测试要求「当前集合 == 本文件」；B1–B12 每批减少后重记，");
        lines.add("#       重记必须走 -DargLine=-Darch.boundary.record=true（直接 -D 不进 surefire fork）。");
        lines.add("# 生成：mvn -o -f backend/pom.xml -pl actor-app -am test -Dtest=ModuleBoundaryTest");
        lines.add("#       -Dsurefire.failIfNoSpecifiedTests=false \"-DargLine=-Darch.boundary.record=true\"");
        lines.add("# @section namespace");
        namespaces.forEach((key, owners) -> lines.add(key + "\t" + String.join(",", owners)));
        lines.add("# @section port-impl");
        portImpls.forEach(name -> lines.add(name + "\tapp"));
        Files.createDirectories(BASELINE.getParent());
        Files.write(BASELINE, lines, StandardCharsets.UTF_8);
    }

    private static String describe(Set<Edge> edges) {
        StringBuilder builder = new StringBuilder();
        ModuleBoundaryAnalyzer.bySource(edges).forEach((from, list) -> builder
                .append("\n  ").append(from).append(" → ")
                .append(list.stream().map(edge -> edge.to() + "（" + edge.origin() + "）").collect(Collectors.joining(", "))));
        return builder.toString();
    }

    private static String diff(Set<String> baseline, Set<String> current) {
        Set<String> added = new TreeSet<>(current);
        added.removeAll(baseline);
        Set<String> removed = new TreeSet<>(baseline);
        removed.removeAll(current);
        return "  新增 " + added.size() + "：" + added + "\n  减少 " + removed.size() + "：" + removed;
    }
}

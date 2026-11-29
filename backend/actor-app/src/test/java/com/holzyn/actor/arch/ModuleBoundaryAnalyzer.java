package com.holzyn.actor.arch;

import com.tngtech.archunit.core.domain.Dependency;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * R8 构件边界分析内核（纯函数，便于元测试）。
 *
 * <p>为什么把判定从 {@link ModuleBoundaryTest} 里拆出来：设计文档 §5.2 要求「元测试证明守卫有效」。
 * 如果规则只写在测试方法里、且只接受磁盘上的 {@code target/classes}，就造不出一个可控的违规样本，
 * 元测试只能靠改仓库——那和「故意写一条跨构件 import 看 CI 红」没有区别，且不可重复。
 * 这里把「输入 JavaClasses + 类→构件索引，输出边集合」做成纯函数，元测试用 fixture 直接喂。
 *
 * <p>三条判定（与设计文档 §3.4 唯一合法边一致）：
 * <ul>
 *   <li>构件 i → 构件 j（i≠j）只允许指向 {@code shared} 与 {@code support}；</li>
 *   <li>{@code shared} 不得指向任何构件（它是唯一 fan-in 100% 的契约层）；</li>
 *   <li>只有 {@code app} 可以指向任意构件；任何构件都不得指向 {@code app}。</li>
 * </ul>
 */
final class ModuleBoundaryAnalyzer {

    static final String APP = "app";
    static final String SHARED = "shared";
    static final String SUPPORT = "support";

    private ModuleBoundaryAnalyzer() {
    }

    /** 一条构件级有向边；{@code origin/target} 保留首个样本，便于报告定位。 */
    record Edge(String from, String to, String origin, String target) {

        String key() {
            return from + " -> " + to;
        }

        @Override
        public String toString() {
            return key() + "（例：" + origin + " → " + target + "）";
        }
    }

    /** 命名空间盘点的最小输入：构件 + 包名。 */
    record SourceUnit(String artifact, String packageName) {
    }

    /**
     * 统计一个构件 Universe 发出的跨构件边。
     *
     * @param universe        只导入本构件 {@code target/classes} 的 ArchUnit 集合
     * @param classToArtifact 全仓主源码类 FQN → 构件 id（由 19 个 Universe 合并而来）
     */
    static Set<Edge> edges(JavaClasses universe, Map<String, String> classToArtifact) {
        Map<String, Edge> edges = new TreeMap<>();
        for (JavaClass origin : universe) {
            String from = classToArtifact.get(origin.getName());
            if (from == null) {
                continue;
            }
            for (Dependency dependency : origin.getDirectDependenciesFromSelf()) {
                String targetName = dependency.getTargetClass().getName();
                String to = classToArtifact.get(targetName);
                if (to == null || to.equals(from)) {
                    continue;
                }
                edges.putIfAbsent(from + " -> " + to, new Edge(from, to, origin.getName(), targetName));
            }
        }
        return new LinkedHashSet<>(edges.values());
    }

    /** 唯一合法边判定（见类注释）。 */
    static boolean allowed(Edge edge) {
        String from = edge.from();
        String to = edge.to();
        if (APP.equals(from)) {
            return true;
        }
        if (SHARED.equals(from)) {
            return false;
        }
        if (SHARED.equals(to)) {
            return true;
        }
        return SUPPORT.equals(to) && !SUPPORT.equals(from);
    }

    static Set<Edge> disallowed(Collection<Edge> edges) {
        Set<Edge> result = new LinkedHashSet<>();
        for (Edge edge : edges) {
            if (!allowed(edge)) {
                result.add(edge);
            }
        }
        return result;
    }

    /**
     * 命名空间唯一归属：同一 key 被 ≥2 个构件持有即为共用。
     *
     * @param segments    key 取包名的前几段（R8 口径为 5，如 {@code com.holzyn.actor.domain.npc}）
     * @param exemptKeys  显式豁免（{@code com.holzyn.actor.testsupport}，见 R8 §9.2 U-3）
     */
    static Map<String, SortedSet<String>> namespaceGroups(List<SourceUnit> units, int segments,
                                                          Set<String> exemptKeys) {
        Map<String, SortedSet<String>> groups = new TreeMap<>();
        for (SourceUnit unit : units) {
            String key = keyOf(unit.packageName(), segments);
            if (exemptKeys.contains(key)) {
                continue;
            }
            groups.computeIfAbsent(key, ignored -> new TreeSet<>()).add(unit.artifact());
        }
        groups.entrySet().removeIf(entry -> entry.getValue().size() < 2);
        return groups;
    }

    static String keyOf(String packageName, int segments) {
        String[] parts = packageName.split("\\.");
        if (parts.length <= segments) {
            return packageName;
        }
        return String.join(".", Arrays.copyOfRange(parts, 0, segments));
    }

    /** 所有实现 {@code shared.port} 的类（含继承得到的接口）。 */
    static Set<String> portImplementations(JavaClasses universe, String portPackagePrefix) {
        Set<String> result = new TreeSet<>();
        for (JavaClass javaClass : universe) {
            if (javaClass.isInterface()) {
                continue;
            }
            for (JavaClass iface : javaClass.getAllRawInterfaces()) {
                if (iface.getName().startsWith(portPackagePrefix)) {
                    result.add(javaClass.getName());
                    break;
                }
            }
        }
        return result;
    }

    /** R12：port 实现只允许住在 {@code plugin} 段下（{@code domain.*.plugin} / {@code app.plugin}）。 */
    static Set<String> nonPluginPortImplementations(JavaClasses universe, String portPackagePrefix) {
        Set<String> result = new TreeSet<>();
        for (String className : portImplementations(universe, portPackagePrefix)) {
            if (!isPluginPackage(className)) {
                result.add(className);
            }
        }
        return result;
    }

    /**
     * R12 的严格口径：**适配器**（{@code *Adapter}）必须住在 {@code plugin} 包。
     *
     * <p>为什么不直接断言「所有 port 实现都在 plugin」：实测 28 个服务级实现住在
     * {@code domain.*.service/app}（{@code WorldClockService implements ExternalClockPort}、
     * {@code AiSpringChatGateway implements AiGateway}、{@code JudgeChatClient implements JudgePort}、
     * 各类 {@code *EventSubscriber implements ...Listener}）——它们是端口的<b>提供方</b>，
     * 不是装配点的跨模块适配器；把它们搬进 plugin 反而破坏分层。R8 只约束适配器落点，
     * 服务级实现由 {@link #nonPluginPortImplementations} 统计并写进基线报告。
     */
    static Set<String> portAdaptersOutsidePlugin(JavaClasses universe, String portPackagePrefix) {
        Set<String> result = new TreeSet<>();
        for (String className : nonPluginPortImplementations(universe, portPackagePrefix)) {
            String simpleName = className.substring(className.lastIndexOf('.') + 1);
            if (simpleName.endsWith("Adapter")) {
                result.add(className);
            }
        }
        return result;
    }

    static boolean isPluginPackage(String className) {
        int dot = className.lastIndexOf('.');
        String packageName = dot < 0 ? "" : className.substring(0, dot);
        return Arrays.asList(packageName.split("\\.")).contains("plugin");
    }

    /** 便于报告：把边按 from 分组。 */
    static Map<String, List<Edge>> bySource(Collection<Edge> edges) {
        Map<String, List<Edge>> grouped = new LinkedHashMap<>();
        for (Edge edge : edges) {
            grouped.computeIfAbsent(edge.from(), ignored -> new ArrayList<>()).add(edge);
        }
        return grouped;
    }
}

/*
 * Copyright (c) 2026 HONGYUN
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package com.holzyn.actor;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * R19 守卫：新代码不得 import ops 的 {@code AiCallContext}（追踪只有一个落点）。
 *
 * <p><b>为什么这条规则必须存在</b>：{@code AiCallContext} 住在 {@code domain.debug}（= ops 构件）。
 * R3 已经把 15 处调用点搬去 {@code TraceContextPort}，但「搬完」只是当下的事实——只要 import 还写得出来，
 * 下一个想记 trace 的人就会顺手 import 它，ops 于是重新变成事实上的公共库。
 * 施工图 §5.6 把这条写成 R19，落地形态见下。</p>
 *
 * <p><b>为什么是源码扫描而不是 {@code @ArchTest}</b>：与 R17（{@code RandomSourceGuardTest}）同一口径——
 * legacy 的 {@code ArchitectureTest} 看不见 {@code actor-module-worldgen}（星型拓扑下它不在 legacy 依赖表里），
 * 只扫看得见的构件等于给 worldgen 留后门；而 {@code actor-app} 是唯一看得见全部 16 个构件的装配点。
 * 另有两条只有源码扫描才做得到的好处：① 能区分 {@code src/main} 与 {@code src/test}
 * （13 个测试类合法地 import 它来注册假 sink）；② 能对「扫到 0 个文件」这类扫描器退化直接报错。</p>
 *
 * <p><b>免检范围</b>（施工图 §5.6 的清单 + R8 归位）：ops 自己的包（{@code domain.debug} / {@code domain.dev} /
 * {@code domain.evaluation} / {@code domain.observability} / {@code domain.smoke}）与 ops 的
 * {@code domain.ops.plugin}（把 AI 追踪接到契约上的两个适配器， 从 {@code app.plugin} 下沉而来）。</p>
 */
class TraceContextGuardTest {

    /**
     * 被禁的 import（唯一字符串来源：报错信息与断言都引用它）。
     *
     * <p>R8-M5：{@code TraceContext} 从 {@code actor-support} 归位到唯一消费方 ops
     * （{@code domain.ops.trace}），因此第二条禁线从「support.trace」改为「domain.ops.trace」——
     * 其它构件只能走 {@code shared.port.TraceContextPort}。</p>
     */
    private static final List<String> FORBIDDEN_IMPORTS = List.of(
            "import com.holzyn.actor.domain.debug.service.AiCallContext;",
            "import com.holzyn.actor.domain.ops.trace.TraceContext;");

    /** 免检包前缀（ops 全域，含 R8 起下沉到本构件的 plugin/ 适配器与 trace 门面）。 */
    private static final List<String> ALLOWED_PREFIXES = List.of(
            "com.holzyn.actor.domain.debug.",
            "com.holzyn.actor.domain.dev.",
            "com.holzyn.actor.domain.evaluation.",
            "com.holzyn.actor.domain.observability.",
            "com.holzyn.actor.domain.smoke.",
            "com.holzyn.actor.domain.ops.");

    /** 包声明（取每份源码的第一条 package）。 */
    private static final Pattern PACKAGE = Pattern.compile("^package\\s+([\\w.]+);", Pattern.MULTILINE);

    /** 主源码目录名（构件根下）。 */
    private static final String MAIN_SRC = Path.of("src", "main", "java").toString();

    /**
     * 主源码里除免检包外不得出现 {@code AiCallContext} 的 import。
     *
     * @throws IOException 读源码失败
     */
    @Test
    @DisplayName("R19：ops 之外的主源码 0 处 import AiCallContext")
    void noAiCallContextOutsideOps() throws IOException {
        Path backend = BackendPaths.backendRoot();
        List<String> violations = new ArrayList<>();
        int scanned = 0;
        for (Path root : mainSourceRoots(backend)) {
            try (Stream<Path> files = Files.walk(root)) {
                for (Path file : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                    scanned++;
                    String text = Files.readString(file);
                    if (isViolation(text)) {
                        violations.add(backend.relativize(file).toString());
                    }
                }
            }
        }
        assertTrue(scanned > 800, "扫描器必须真的看到主源码（实际 " + scanned + " 个文件）");
        assertTrue(violations.isEmpty(), "R19 违规（追踪只能走 shared.port.TraceContextPort）：" + violations);
    }

    /**
     * 扫描器自检：违规样式必须被命中、免检包必须被放过。
     *
     * <p><b>为什么要这条</b>：台账清零 / 违规为零之后，一个退化成「永远返回 false」的
     * {@link #isViolation} 也能让上一条全绿。这里用一个**故意违规的字符串**把判定逻辑钉死。</p>
     */
    @Test
    @DisplayName("扫描器自检：违规样式命中、免检包放过")
    void scannerDetectsEveryGuardedShape() {
        String npcSource = """
                package com.holzyn.actor.domain.npc.state.service;

                import com.holzyn.actor.domain.debug.service.AiCallContext;
                """;
        assertTrue(isViolation(npcSource), "npc 包 import AiCallContext 必须判违规");

        String transitionSource = """
                package com.holzyn.actor.domain.ops.plugin;

                import com.holzyn.actor.domain.debug.service.AiCallContext;
                """;
        assertFalse(isViolation(transitionSource), "ops 自己的端口适配器免检（R8-B5 起住 domain.ops.plugin）");

        String opsTraceSource = """
                package com.holzyn.actor.domain.ops.trace;

                import com.holzyn.actor.domain.ops.trace.TraceContext;
                """;
        assertFalse(isViolation(opsTraceSource), "ops 自己的 trace 门面免检（R8-M5 起住 domain.ops.trace）");

        String opsSource = """
                package com.holzyn.actor.domain.debug.service;
                """;
        assertFalse(isViolation(opsSource), "ops 自身免检");

        String traceViolation = """
                package com.holzyn.actor.domain.npc.state.service;

                import com.holzyn.actor.domain.ops.trace.TraceContext;
                """;
        assertTrue(isViolation(traceViolation), "npc import ops 的 TraceContext 必须判违规（应走 TraceContextPort）");

        String cleanSource = """
                package com.holzyn.actor.domain.npc.state.service;

                import com.holzyn.actor.shared.port.TraceContextPort;
                """;
        assertFalse(isViolation(cleanSource), "只 import TraceContextPort 不违规");
        assertFalse(isViolation(""), "空文件不违规");
    }

    /**
     * 判断一份源码是否违反 R19。
     *
     * @param source 源码全文
     *
     * @return true=违规
     */
    private static boolean isViolation(String source) {
        if (source == null || FORBIDDEN_IMPORTS.stream().noneMatch(source::contains)) {
            return false;
        }
        Matcher m = PACKAGE.matcher(source);
        String pkg = m.find() ? m.group(1) : "";
        return ALLOWED_PREFIXES.stream().noneMatch(pkg::startsWith);
    }

    /**
     * 收集全部主源码根（legacy 的 {@code src/main/java} + 每个 actor-* 构件的同名目录）。
     *
     * @param backend backend 目录
     *
     * @return 已存在的主源码根
     */
    private static List<Path> mainSourceRoots(Path backend) {
        List<Path> roots = new ArrayList<>();
        Path legacy = backend.resolve("src").resolve("main").resolve("java");
        if (Files.isDirectory(legacy)) {
            roots.add(legacy);
        }
        try (Stream<Path> dirs = Files.list(backend)) {
            for (Path dir : dirs.filter(Files::isDirectory).toList()) {
                if (!dir.getFileName().toString().startsWith("actor-")) {
                    continue;
                }
                Path main = dir.resolve(MAIN_SRC);
                if (Files.isDirectory(main)) {
                    roots.add(main);
                }
            }
        } catch (IOException e) {
            assertEquals(0, roots.size(), "扫描主源码根失败：" + e.getMessage());
        }
        return roots;
    }
}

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
 * Guard that new code must not import the AI call context of the operations artifact, because tracing has
 * exactly one destination.
 *
 * The rule must exist because the AI call context lives in the debug domain of the operations artifact. The
 * migration already moved 15 call sites to the trace context port, but being moved is only a fact about today:
 * as long as the import can still be written, the next person who wants to record a trace will import it, and
 * the operations artifact becomes a de facto shared library again.
 *
 * Source scanning is used instead of an architecture rule for the same reason as the random source guard. The
 * legacy architecture test cannot see the world generation artifact, which the star topology keeps out of the
 * legacy dependencies, so scanning only what it can see would leave a back door for world generation, while
 * actor-app is the only assembly point that sees all 16 artifacts. Two further benefits exist only with source
 * scanning: it can distinguish src/main from src/test, since 13 test classes legitimately import the context to
 * register a fake sink, and it can fail outright when the scanner degenerates to finding zero files.
 *
 * The exempt packages are those of the operations artifact itself, namely the debug, dev, evaluation,
 * observability, and smoke domains, plus its own plugin package holding the two adapters that connect AI
 * tracing to the contract.
 */
class TraceContextGuardTest {

    /**
     * The forbidden imports, the single source of the strings that both the failure messages and the assertions
     * refer to.
     *
     * The trace context itself moved out of the support artifact into its only consumer, the operations
     * artifact, so the second forbidden line now covers the trace package of the operations artifact, and every
     * other artifact must go through the trace context port.
     */
    private static final List<String> FORBIDDEN_IMPORTS = List.of(
            "import com.holzyn.actor.domain.debug.service.AiCallContext;",
            "import com.holzyn.actor.domain.ops.trace.TraceContext;");

    /** Exempt package prefixes, the whole operations domain including the plugin adapters and trace facade that now live in this artifact. */
    private static final List<String> ALLOWED_PREFIXES = List.of(
            "com.holzyn.actor.domain.debug.",
            "com.holzyn.actor.domain.dev.",
            "com.holzyn.actor.domain.evaluation.",
            "com.holzyn.actor.domain.observability.",
            "com.holzyn.actor.domain.smoke.",
            "com.holzyn.actor.domain.ops.");

    /** The package declaration, taken from the first package line of each source. */
    private static final Pattern PACKAGE = Pattern.compile("^package\\s+([\\w.]+);", Pattern.MULTILINE);

    /** Name of the main source directory under an artifact root. */
    private static final String MAIN_SRC = Path.of("src", "main", "java").toString();

    /**
     * Outside the exempt packages, the main sources must not import the AI call context.
     *
     * An IOException is thrown when a source cannot be read.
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
     * Scanner self-check: a violating shape must be caught and an exempt package must be let through.
     *
     * The check exists because once the ledger is empty and no violation remains, a violation test that
     * degenerates into always returning false would keep the previous assertion green. A deliberately violating
     * string pins the decision logic down instead.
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
     * Decides whether one source violates the rule.
     *
     * The argument is the full source text, and the result is true when it violates the rule.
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
     * Collects every main source root, namely the legacy tree plus the directory of the same name in each
     * artifact.
     *
     * The argument is the backend directory, and the result lists the main source roots that exist.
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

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

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.domain.JavaConstructorCall;
import com.tngtech.archunit.core.domain.JavaMethodCall;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.concurrent.ThreadLocalRandom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Guard over unseeded randomness, from the rule that forbids it outside the container.
 *
 * The only premise of a deterministic world is that one seed plus one set of initial data yields one
 * evolution. new Random(), Math.random(), and ThreadLocalRandom.current() all draw from a seed source inside
 * the JVM and are coupled to call order, so while they exist the world cannot be replayed, and retracing why
 * a character went east yesterday and west today can only ever be guesswork.
 *
 * The rule is a plain test with a ledger rather than an architecture rule field in actor-app, a decision
 * recorded in the acceptance notes. There are three reasons.
 * First, the frozen store may only shrink: at the time 31 existing violations were counted, 23 unseeded and 8
 * explicitly seeded, and expressing the rule as a freezing rule would add 31 lines to the frozen store and
 * break the definition of done that caps it. A hard rule instead would stay red from the start of the batch
 * until the end and rob the gate of any meaning for the whole window.
 * Second, existing violations need a line by line ledger. The replacement work is batched per module, and with
 * a single total of 31 there is no way to prove that each batch replaced exactly the listed sites and missed
 * none. The ledger counts sites per class, so every batch can shrink or remove a line and both progress and
 * scope stay auditable.
 * Third, an architecture rule cannot express the requirement that the ledger stay true. Once a site is
 * replaced its line must be removed, and otherwise the ledger becomes a false account that still reports 31
 * violations. This test also fails when the real count is below the ledger, which is the layer an architecture
 * rule cannot provide, since it only knows whether a violation exists right now.
 *
 * It does not live in the legacy ArchitectureTest because that test classpath has no world generation artifact,
 * which the star topology keeps out of the legacy dependencies. Scanning only the artifacts legacy can see
 * would leave a back door where new unseeded randomness in world generation is never detected, and the whole
 * value of the rule is that it admits no exception. actor-app is the only assembly point that sees all 16
 * artifacts.
 *
 * The ledger file is backend/architecture/random-source-whitelist.txt, with one line of the form fully
 * qualified class name, site count, cleanup batch, and reason. Completion is reached when the file holds
 * nothing but its comment header.
 *
 * The guard does not cover SecureRandom, SplittableRandom, or UUID.randomUUID(). The first is for security
 * use and should not be made deterministic, and the other two appear nowhere in the main sources today. Adding
 * one of them later would require extending both this class and the design document, never relying on nobody
 * checking.
 */
class RandomSourceGuardTest {

    /** Name of the ledger file under backend/architecture/. */
    private static final String WHITELIST_NAME = "random-source-whitelist.txt";

    /** The only package allowed to construct a random source directly, the deterministic implementation the container provides. */
    private static final String CONTAINER_RANDOM_PREFIX = "com.holzyn.actor.runtime.random.";

    private static final String RANDOM_CLASS = "java.util.Random";

    private static final String MATH_CLASS = "java.lang.Math";

    private static final String THREAD_LOCAL_RANDOM_CLASS = "java.util.concurrent.ThreadLocalRandom";

    @Test
    @DisplayName("容器之外没有无种子随机（存量台账只减不增，且必须与实测一致）")
    void noSeedlessRandomSourcesOutsideTheContainer() throws IOException {
        SortedMap<String, List<String>> actual = scanSeedlessRandomSources(importProductionClasses());
        Path whitelistFile = BackendPaths.architecture(WHITELIST_NAME);
        Map<String, Integer> ledger = Files.exists(whitelistFile) ? readWhitelist(whitelistFile) : Map.of();

        List<String> problems = new ArrayList<>();
        for (Map.Entry<String, List<String>> entry : actual.entrySet()) {
            int allowed = ledger.getOrDefault(entry.getKey(), 0);
            int found = entry.getValue().size();
            if (found > allowed) {
                problems.add("超出台账 " + (found - allowed) + " 处：" + entry.getKey()
                        + "（实测 " + found + " / 台账 " + allowed + "）→ " + entry.getValue());
            } else if (found < allowed) {
                problems.add("台账未同步（实测比台账少 " + (allowed - found) + " 处）：" + entry.getKey()
                        + "（实测 " + found + " / 台账 " + allowed + "）→ 替换完成后必须把台账改小或删行");
            }
        }
        for (Map.Entry<String, Integer> entry : ledger.entrySet()) {
            if (!actual.containsKey(entry.getKey())) {
                problems.add("台账残留：" + entry.getKey() + " 已经没有违规，必须删行（台账只减不增）");
            }
        }

        assertTrue(problems.isEmpty(), () -> """
                随机源台账与实测不一致（施工图 §5.6 R17：容器之外不得有无种子随机）
                  %s

                当前实测清单（%d 个类 / %d 处；可直接用于更新 backend/architecture/%s）：
                %s""".formatted(String.join("\n  ", problems), actual.size(), countAll(actual),
                WHITELIST_NAME, render(actual)));
    }

    @Test
    @DisplayName("台账格式纪律：四列齐全、处数为正、原因非空、没有重复行")
    void whitelistStaysReadable() throws IOException {
        Path whitelistFile = BackendPaths.architecture(WHITELIST_NAME);
        if (!Files.exists(whitelistFile)) {
            return; // The ledger does not exist yet, or was emptied when wrapped up; the cases above give the full list.
        }
        // The ledger reader already validates the format; this confirms that the line count equals the number
        // of distinct classes, so that one class written twice cannot make the site count look compliant while
        // actually doubling it.
        List<String> classes = new ArrayList<>();
        for (String line : Files.readAllLines(whitelistFile, StandardCharsets.UTF_8)) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                continue;
            }
            classes.add(trimmed.split("\\|", -1)[0].trim());
        }
        assertEquals(classes.size(), classes.stream().distinct().count(),
                "台账出现重复类名（同一个类只能占一行，处数写在一起）：" + classes);
    }

    @Test
    @DisplayName("护栏自检：三种写法都能被扫到（防止扫描器退化成永远返回空）")
    void scannerDetectsEveryGuardedShape() {
        // This fixture violates the rule on purpose, but it lives in target/test-classes and is imported only
        // explicitly, so it never enters the full scan of production classes. The guard itself needs a guard.
        JavaClasses fixture = new ClassFileImporter().importClasses(RandomFixture.class);

        SortedMap<String, List<String>> found = scanSeedlessRandomSources(fixture);

        List<String> violations = found.get(RandomFixture.class.getName());
        assertTrue(violations != null && violations.size() == 4,
                "扫描器漏掉了违规写法（应命中 new Random() / new Random(seed) / Math.random() / "
                        + "ThreadLocalRandom.current()）：" + found);
        assertTrue(violations.stream().anyMatch(text -> text.contains("Math.random()")),
                "Math.random() 未被识别：" + violations);
        assertTrue(violations.stream().anyMatch(text -> text.contains("ThreadLocalRandom.current()")),
                "ThreadLocalRandom.current() 未被识别：" + violations);
    }

    // ==================== scan ====================

    /**
     * Imports every production class, since the single assembly point sees all 16 artifacts.
     *
     * DoNotIncludeJars is deliberately not added: in the full reactor the upstream artifacts are jars, and that
     * option would leave ArchUnit with no class to scan, which degrades the rule into a false green.
     *
     * The result is the set of production classes.
     */
    private static JavaClasses importProductionClasses() {
        return new ClassFileImporter()
                .withImportOption(new ImportOption.DoNotIncludeTests())
                .importPackages("com.holzyn.actor");
    }

    /**
     * Finds unseeded randomness outside the container.
     *
     * The argument is the set of classes to scan, and the result maps a class name to a description of its
     * violation sites, sorted, and is empty when nothing violates the rule.
     */
    static SortedMap<String, List<String>> scanSeedlessRandomSources(JavaClasses classes) {
        SortedMap<String, List<String>> found = new TreeMap<>();
        for (JavaClass javaClass : classes) {
            if (javaClass.getName().startsWith(CONTAINER_RANDOM_PREFIX)) {
                continue;
            }
            for (JavaConstructorCall call : javaClass.getConstructorCallsFromSelf()) {
                if (RANDOM_CLASS.equals(call.getTargetOwner().getName())) {
                    record(found, javaClass, "L" + call.getLineNumber() + " new Random(...)");
                }
            }
            for (JavaMethodCall call : javaClass.getMethodCallsFromSelf()) {
                String owner = call.getTargetOwner().getName();
                if (MATH_CLASS.equals(owner) && "random".equals(call.getName())) {
                    record(found, javaClass, "L" + call.getLineNumber() + " Math.random()");
                } else if (THREAD_LOCAL_RANDOM_CLASS.equals(owner) && "current".equals(call.getName())) {
                    record(found, javaClass, "L" + call.getLineNumber() + " ThreadLocalRandom.current()");
                }
            }
        }
        return found;
    }

    private static void record(SortedMap<String, List<String>> found, JavaClass javaClass, String detail) {
        found.computeIfAbsent(javaClass.getName(), key -> new ArrayList<>()).add(detail);
    }

    // ==================== ledger reading and writing ====================

    /**
     * Reads the ledger, whose lines carry the class name, site count, cleanup batch, and reason.
     *
     * All four columns are mandatory. A ledger with class names alone cannot express how many sites remain in a
     * class, while the cleanup proceeds batch by batch by site count, and a ledger without a reason column
     * becomes a set of zombie lines that nobody dares delete half a year later.
     *
     * The argument is the ledger file, and the result maps a class name to its allowed site count. An
     * IOException is thrown when reading fails.
     */
    private static Map<String, Integer> readWhitelist(Path whitelistFile) throws IOException {
        Map<String, Integer> ledger = new LinkedHashMap<>();
        int lineNumber = 0;
        for (String line : Files.readAllLines(whitelistFile, StandardCharsets.UTF_8)) {
            final int lineNo = ++lineNumber;
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                continue;
            }
            String[] cells = trimmed.split("\\|", -1);
            assertTrue(cells.length == 4, () -> "台账第 " + lineNo + " 行应为四列"
                    + "（类名 | 处数 | 清理批次 | 原因）：" + trimmed);
            String className = cells[0].trim();
            String countText = cells[1].trim();
            String batch = cells[2].trim();
            String reason = cells[3].trim();
            assertFalse(className.isEmpty(), () -> "台账第 " + lineNo + " 行缺类名：" + trimmed);
            assertFalse(batch.isEmpty(), () -> "台账第 " + lineNo + " 行缺清理批次：" + trimmed);
            assertFalse(reason.isEmpty(), () -> "台账第 " + lineNo + " 行缺原因（为什么还没替换）：" + trimmed);
            Integer previous = ledger.put(className, parseCount(countText, lineNo, trimmed));
            assertTrue(previous == null, () -> "台账第 " + lineNo + " 行重复登记：" + className);
        }
        return ledger;
    }

    private static int parseCount(String text, int lineNumber, String line) {
        try {
            int count = Integer.parseInt(text);
            assertTrue(count > 0, () -> "台账第 " + lineNumber + " 行处数必须为正（0 处就该删行）：" + line);
            return count;
        } catch (NumberFormatException ex) {
            throw new AssertionError("台账第 " + lineNumber + " 行处数不是整数：" + line, ex);
        }
    }

    private static int countAll(Map<String, List<String>> found) {
        return found.values().stream().mapToInt(List::size).sum();
    }

    private static String render(Map<String, List<String>> found) {
        StringBuilder out = new StringBuilder();
        for (Map.Entry<String, List<String>> entry : found.entrySet()) {
            out.append(entry.getKey()).append(" | ").append(entry.getValue().size())
                    .append(" | R4b-B2 | ").append(String.join("，", entry.getValue()))
                    .append(System.lineSeparator());
        }
        return out.toString();
    }

    /**
     * Self-check fixture for the guard, with one site of each of the four guarded shapes.
     *
     * It lives on the test classpath and is imported only by the scanner self-check, because the full scan
     * excludes test classes and therefore never records it in the ledger.
     */
    static final class RandomFixture {

        private final Random seeded = new Random(1L);

        double sample() {
            Random unseeded = new Random();
            return unseeded.nextDouble() + seeded.nextDouble()
                    + Math.random() + ThreadLocalRandom.current().nextDouble();
        }
    }
}

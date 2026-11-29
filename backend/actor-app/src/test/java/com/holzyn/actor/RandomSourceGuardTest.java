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
 * R17 随机源守卫（施工图 §5.6 / R4b-B1 的 L4-9）：无种子随机不得出现在容器之外。
 *
 * <p><b>它守的是什么</b>：确定性世界的唯一前提是「同一个种子 + 同一份初始数据 → 同一条演化」。
 * {@code new Random()} / {@code Math.random()} / {@code ThreadLocalRandom.current()} 三者都从
 * <b>JVM 内部的种子源</b>取值，且与<b>调用顺序</b>耦合——它们在，世界就不可重放，
 * 复盘「这个 NPC 为什么昨天往东今天往西」永远只能是猜测。</p>
 *
 * <p><b>为什么这条规则不在 {@code actor-app} 用 {@code @ArchTest} 字段，而是一个带台账的普通测试</b>
 * （施工图 §5.6 原本写成 {@code ArchitectureTest} 里的 {@code @ArchTest}，B1 起改判，见验收记录 D-B1-2）：</p>
 * <ol>
 *   <li><b>冻结库只减不增</b>：B1 时点有 31 处存量违规（23 处无种子 + 8 处显式种子）。写成
 *       {@code FreezingArchRule} 会给 {@code backend/archunit_store} 增加 31 行，直接撞破
 *       「冻结库 ≤ 940 且只减不增」这条 DoD；写成硬规则则会从 B1 一直红到 B2 结束，
 *       让闸门在整个窗口期失去「绿」的含义。</li>
 *   <li><b>存量需要逐条台账化</b>：B2 要按模块分批替换，如果只有「总数 31」这一个数字，
 *       每批做完无法证明「替换的是名单里的那几处、没有顺手漏掉」。台账按「类 → 处数」记账，
 *       B2 每批删一行或改小一个数字，进度与范围都是可复核的。</li>
 *   <li><b>{@code @ArchTest} 表达不了「台账必须真实」</b>：存量被替换掉之后，白名单里的旧行必须
 *       删掉，否则台账会变成「看起来还有 31 处违规」的假账。本类对「实际 < 台账」也断言失败，
 *       这就是 ArchRule 做不到的那一层（它只知道「现在有没有违规」）。</li>
 * </ol>
 *
 * <p><b>为什么不放进 legacy 的 {@code ArchitectureTest}</b>：legacy 的测试类路径里<b>没有</b>
 * {@code actor-module-worldgen}（星型拓扑下它不在 legacy 的依赖表里）。只扫 legacy 看得见的构件，
 * 等于给 worldgen 留了一个「以后新增无种子随机不会被发现」的后门——而本规则的全部价值就在于
 * 「没有例外」。{@code actor-app} 是唯一看得见全部 16 个构件的装配点。</p>
 *
 * <p><b>台账文件</b>：{@code backend/architecture/random-source-whitelist.txt}。格式
 * {@code 全限定类名 | 处数 | 清理批次 | 原因}；B2 完成判据 = 该文件只剩注释头（0 条）。</p>
 *
 * <p><b>它不覆盖什么</b>：施工图 §5.6 只点了三种写法。{@code SecureRandom} / {@code SplittableRandom} /
 * {@code UUID.randomUUID()} 不在守卫面内——前者是安全用途（不该确定化），后两者当前主源码 0 处。
 * 真要新增，必须先在本类与施工图里同时补上口径，而不是「反正没人查」。</p>
 */
class RandomSourceGuardTest {

    /** 台账文件名（{@code backend/architecture/} 下）。 */
    private static final String WHITELIST_NAME = "random-source-whitelist.txt";

    /** 唯一允许直接构造随机源的包：容器提供的确定性实现。 */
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
            return; // 台账尚未建立（或 B2 收尾时被删空）：上面的用例会给出完整清单
        }
        // readWhitelist 内部已断言格式；这里再确认「行数 = 去重后的类数」，
        // 防止同一个类写两行让「处数」看起来合规而实际翻倍。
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
        // 这个夹具故意违规，但它住在 target/test-classes 且**只被显式导入**，
        // 不会进入 importProductionClasses() 的全量扫描——守卫本身也要有守卫。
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

    // ==================== 扫描 ====================

    /**
     * 导入全部生产类（唯一装配点看得见 16 个构件）。
     *
     * <p>不加 {@code ImportOption.DoNotIncludeJars}：完整反应堆里上游构件是 jar，
     * 加上这条选项会让 ArchUnit 一个类都扫不到，规则退化成假绿（A5 实测踩过）。</p>
     *
     * @return 生产类集合
     */
    private static JavaClasses importProductionClasses() {
        return new ClassFileImporter()
                .withImportOption(new ImportOption.DoNotIncludeTests())
                .importPackages("com.holzyn.actor");
    }

    /**
     * 扫出「容器之外的无种子随机」。
     *
     * @param classes 待扫描的类集合
     *
     * @return 类全名 → 违规点描述（已排序）；无违规时为空表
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

    // ==================== 台账读写 ====================

    /**
     * 读台账：{@code 全限定类名 | 处数 | 清理批次 | 原因}。
     *
     * <p>四列是强制的：只写类名的台账无法表达「这个类还有几处」，而 B2 是按处数分批收敛的；
     * 没有原因列的台账会在半年后变成「不知道能不能删」的僵尸行。</p>
     *
     * @param whitelistFile 台账文件
     *
     * @return 类全名 → 允许处数
     *
     * @throws IOException 读取失败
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
     * 护栏自检夹具：四种被守的写法各一处。
     *
     * <p>它住在测试类路径，只被 {@link #scannerDetectsEveryGuardedShape()} 显式导入；
     * 全量扫描有 {@code DoNotIncludeTests}，所以不会把自己记进台账。</p>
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

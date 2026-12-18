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

package com.holzyn.actor.arch;

import com.holzyn.actor.BackendPaths;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ClassFileImporter;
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
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * Contract inventory guard: every port and record in shared/port and shared/dto must be registered,
 * filed under the capability domain the ledger assigns it, and the port count may never grow.
 *
 * <p>The ledger is backend/architecture/port-inventory.tsv, one row per type with the columns
 * kind/name/domain/owner/consumers/methods/partition/reason. It is the single source of truth for
 * where a contract lives, so the guard checks both directions: a type without a row and a row
 * without a type are both failures. A stale row is as harmful as a missing one, because it makes
 * the file look authoritative while it no longer describes the tree.</p>
 *
 * <p>The port budget is the actual anti-inflation mechanism. Before it, a new interface cost one
 * file and nothing else, so the only thing bounding the count was the author's memory. Raising
 * PORT_BUDGET is now a deliberate, reviewable edit in the same commit as the new contract, while
 * merging a family of thin ports into one lowers it.</p>
 *
 * <p>Rows below the baseline marker require a non-empty reason. That is the admission question
 * stated in one line: why can no existing contract carry this? Existing rows may leave it empty
 * because they predate the rule, and back-filling them would be fiction.</p>
 */
class PortInventoryTest {

    /** Paths of the two contract packages, relative to the shared artifact. */
    private static final String PORT_PACKAGE = "com.holzyn.actor.shared.port";
    private static final String DTO_PACKAGE = "com.holzyn.actor.shared.dto";

    private static final String PORT = "port";
    private static final String DTO = "dto";

    /** Marker that separates the baseline from contracts added later. */
    private static final String BASELINE_MARKER = "# --- baseline 2026-12-08 ends here";

    /** Domains the partition is allowed to use; root is written as a single dash. */
    private static final Set<String> DOMAINS = Set.of(
            "-", "kernel", "character", "agent", "growth", "memory", "dialogue",
            "world", "worldgen", "map", "item", "project", "platform", "ai", "decision", "ops", "unity");

    /**
     * Hard ceiling on the number of port interfaces.
     *
     * It only goes down: merging a thin family into one contract lowers it, a new contract has to
     * earn its slot by deleting another one or by editing this constant with a stated reason.
     *
     * Raised 160 to 161 for RelationWebPort. The relation web and its open slots are written by
     * worldgen and read by the resident fill step, so the data has two owners on purpose and no
     * existing contract owns the rows: WorldGenCastPort is about task lifecycle, NpcProvisionPort is
     * about generating residents, and widening either would push the web's storage shape into a
     * contract that answers a different question. Nothing was merged away to pay for it, which is
     * the debt this number now records.
     */
    private static final int PORT_BUDGET = 161;

    /**
     * Ceiling on optional injection sites in main sources.
     *
     * An `@Autowired(required = false)` injection means "this dependency may be null", and every null
 * check downstream exists because of it: measured 1,064 guard occurrences on such fields. The
     * count is therefore a proxy for scattered optionality, and like the port budget it only goes down.
     * Raising it means answering, in review, why the dependency cannot be required and why the existing
     * contracts cannot answer the question instead.
     *
 * Ports no longer contribute: made every port but the two rows in port-optional.tsv required 
     * the injection point, which deleted 432 annotation sites and 604 dead null checks. What remains are
     * module-internal services, which the optional-injection convention still covers because several of
     * them are test seams rather than contracts. The count ignores comments, so a Javadoc sentence that
     * quotes the annotation no longer counts as a site.
     */
    private static final int OPTIONAL_INJECTION_BUDGET = 404;

    /** Hand-maintained list of ports the assembly may leave unbound, see the file header for the rule. */
    private static final String OPTIONAL_PORTS_FILE = "port-optional.tsv";

    /**
     * Ceiling on how many ports may be optional.
     *
     * A port exists so that a consumer can call a capability without knowing who provides it; an
     * optional port weakens that to "somebody may provide it". Two are real, both because a provider
     * switch decides whether the implementation exists at all. The budget keeps that number from
     * creeping, and every row carries the switch plus the reason in the file itself.
     */
    private static final int OPTIONAL_PORT_BUDGET = 2;

    private record Row(String kind, String name, String domain, String methods, String partition,
                       String reason, boolean afterBaseline, int lineNo) {
    }

    /** One row of port-optional.tsv: the port, the switch that removes its provider, and why. */
    private record OptionalPort(String condition, String reason, int lineNo) {
    }

    private static Map<String, String> portPartitions;
    private static Map<String, String> dtoPartitions;

    @Test
    @DisplayName("台账：每个 port / dto 都有登记，且没有指向已删类型的陈旧行")
    void inventoryCoversEveryContractBothWays() {
        Map<String, Row> rows = readInventory();
        Set<String> actualPorts = contractSimpleNames(PORT_PACKAGE, true);
        Set<String> actualDtos = contractSimpleNames(DTO_PACKAGE, false);

        List<String> problems = new ArrayList<>();
        for (String name : actualPorts) {
            Row row = rows.get(PORT + ":" + name);
            if (row == null) {
                problems.add("端口未登记：" + name + "（在 " + PORT_PACKAGE + " 下）");
            }
        }
        for (String name : actualDtos) {
            if (!rows.containsKey(DTO + ":" + name)) {
                problems.add("DTO 未登记：" + name + "（在 " + DTO_PACKAGE + " 下）");
            }
        }
        for (Row row : rows.values()) {
            Set<String> pool = PORT.equals(row.kind()) ? actualPorts : actualDtos;
            if (!pool.contains(row.name())) {
                problems.add("台账第 " + row.lineNo() + " 行指向不存在的类型：" + row.kind() + " " + row.name());
            }
        }
        if (!problems.isEmpty()) {
            fail("契约台账与源码不一致（backend/architecture/port-inventory.tsv）：\n  "
                    + String.join("\n  ", problems)
                    + "\n  重新生成：node scripts/dev/arch/gen-port-inventory.mjs");
        }
    }

    @Test
    @DisplayName("端口预算：接口总数不得超过上限，减少靠合并而不是靠遗忘")
    void portCountStaysWithinBudget() {
        Map<String, Row> rows = readInventory();
        long ports = rows.values().stream().filter(row -> PORT.equals(row.kind())).count();
        assertTrue(ports <= PORT_BUDGET,
                "端口总数 " + ports + " 超过预算 " + PORT_BUDGET
                        + "：新增契约要么合进既有端口，要么同批删掉一个旧的；确需提高上限时，"
                        + "在同一次提交里改 PortInventoryTest.PORT_BUDGET 并写明理由。");
    }

    @Test
    @DisplayName("分区：domain 必须是已知能力域，partition 必须与真实包一致")
    void everyContractSitsInItsDeclaredPartition() {
        Map<String, Row> rows = readInventory();
        List<String> problems = new ArrayList<>();
        for (Row row : rows.values()) {
            if (!DOMAINS.contains(row.domain())) {
                problems.add("第 " + row.lineNo() + " 行 " + row.name() + " 的 domain 未知：" + row.domain());
            }
            String actual = actualPartition(row.kind(), row.name());
            if (actual == null) {
                continue;
            }
            if (!actual.equals(row.partition())) {
                problems.add("第 " + row.lineNo() + " 行 " + row.name() + " 声明 partition=" + row.partition()
                        + "，实际包是 " + actual);
            }
        }
        if (!problems.isEmpty()) {
            fail("分区与台账不符：\n  " + String.join("\n  ", problems));
        }
    }

    @Test
    @DisplayName("准入：基线之后新增的契约必须写明为什么不复用既有端口")
    void newContractsCarryAReason() {
        Map<String, Row> rows = readInventory();
        List<String> problems = new ArrayList<>();
        for (Row row : rows.values()) {
            if (row.afterBaseline() && row.reason().isBlank()) {
                problems.add("第 " + row.lineNo() + " 行 " + row.name()
                        + " 位于基线之后，reason 为空：需要一句话说明为什么不能被既有契约承载");
            }
        }
        if (!problems.isEmpty()) {
            fail("新增契约缺少准入理由：\n  " + String.join("\n  ", problems));
        }
    }

    @Test
    @DisplayName("可选注入：数量不得超过基线，新增要能说明为什么不能是必选依赖")
    void optionalInjectionsStayWithinBudget() {
        int sites = countOptionalInjections();
        assertTrue(sites <= OPTIONAL_INJECTION_BUDGET,
                "主源码里的可选注入点 " + sites + " 超过基线 " + OPTIONAL_INJECTION_BUDGET
                        + "：要么把依赖改成必选（装配期就失败，而不是每个调用方都判空），"
                        + "要么用既有契约回答这个问题；确需提高基线时，在同一次提交里改 "
                        + "PortInventoryTest.OPTIONAL_INJECTION_BUDGET 并写明理由。");
    }

    @Test
    @DisplayName("绑定：端口注入一律必选，只有 port-optional.tsv 登记的端口允许 required=false")
    void optionalInjectionOnlyForDeclaredOptionalPorts() {
        Map<String, OptionalPort> optional = readOptionalPorts();
        Map<String, Row> rows = readInventory();
        Set<String> portNames = new TreeSet<>();
        for (String key : rows.keySet()) {
            if (key.startsWith(PORT + ":")) {
                portNames.add(key.substring(PORT.length() + 1));
            }
        }
        List<String> problems = new ArrayList<>();
        for (InjectionSite site : scanOptionalPortInjections(portNames)) {
            if (!optional.containsKey(site.type())) {
                problems.add(site.where() + " 以 required=false 注入端口 " + site.type());
            }
        }
        if (!problems.isEmpty()) {
            fail("端口的装配层已经保证绑定，可选注入会把「接线漏了」变成运行期 null 而不是启动失败：\n  "
                    + String.join("\n  ", problems)
                    + "\n  改成必选注入（@Autowired 不带参数）；确实可以缺席的端口，"
                    + "在 backend/architecture/" + OPTIONAL_PORTS_FILE + " 登记装配条件与理由。");
        }
        for (String port : optional.keySet()) {
            if (!rows.containsKey(PORT + ":" + port)) {
                problems.add(OPTIONAL_PORTS_FILE + " 第 " + optional.get(port).lineNo()
                        + " 行登记的 " + port + " 不是台账里的端口（改名或已删，行要跟着改）");
            }
        }
        if (!problems.isEmpty()) {
            fail("可选端口清单与台账不一致：\n  " + String.join("\n  ", problems));
        }
    }

    @Test
    @DisplayName("绑定：可选端口只减不增，每行都要写清装配条件与理由")
    void optionalPortsStayDeclaredWithConditionAndReason() {
        Map<String, OptionalPort> optional = readOptionalPorts();
        assertTrue(optional.size() <= OPTIONAL_PORT_BUDGET,
                "可选端口 " + optional.size() + " 个，超过上限 " + OPTIONAL_PORT_BUDGET
                        + "：端口存在的意义是「调用方不必知道谁来提供」，可选端口把这句话削成「也许有人提供」。"
                        + "确需新增时，在同一次提交里改 PortInventoryTest.OPTIONAL_PORT_BUDGET 并写明理由。");
        List<String> problems = new ArrayList<>();
        for (Map.Entry<String, OptionalPort> entry : optional.entrySet()) {
            OptionalPort row = entry.getValue();
            if (row.condition().isBlank()) {
                problems.add("第 " + row.lineNo() + " 行 " + entry.getKey() + " 没写装配条件："
                        + "说不出哪个开关会让提供方消失，就说明它不是可选端口");
            }
            if (row.reason().isBlank()) {
                problems.add("第 " + row.lineNo() + " 行 " + entry.getKey() + " 没写理由");
            }
        }
        if (!problems.isEmpty()) {
            fail(OPTIONAL_PORTS_FILE + " 登记不完整：\n  " + String.join("\n  ", problems));
        }
    }

    /** One `@Autowired(required = false)` field whose declared type is a port. */
    private record InjectionSite(String type, String where) {
    }

    /**
     * Every optional injection of a port type in main sources, as type plus file:line.
     *
     * The declaration is read from the annotation's following lines because the annotation never carries
     * the type; four lines covers the `@Lazy` and `@Qualifier` shapes used in this repository. Only the
     * contract types named in the ledger count: a module-internal service may legitimately be optional,
     * and flagging it would make the guard demand a rewrite of every such field.
     */
    private static List<InjectionSite> scanOptionalPortInjections(Set<String> portNames) {
        Pattern optional = Pattern.compile("Autowired\\s*\\(\\s*required\\s*=\\s*false\\s*\\)");
        Pattern declaration = Pattern.compile(
                "^\\s*(?:private|protected|public)\\s+(?:final\\s+)?([\\w.$]+)\\s+(\\w+)\\s*;");
        List<InjectionSite> sites = new ArrayList<>();
        for (Path source : mainSources()) {
            List<String> lines;
            try {
                lines = stripComments(Files.readString(source, StandardCharsets.UTF_8)).lines().toList();
            } catch (IOException ex) {
                fail("读取 " + source + " 失败：" + ex.getMessage());
                return sites;
            }
            for (int i = 0; i < lines.size(); i++) {
                if (!optional.matcher(lines.get(i)).find()) {
                    continue;
                }
                for (int j = i + 1; j < Math.min(i + 5, lines.size()); j++) {
                    Matcher declared = declaration.matcher(lines.get(j));
                    if (!declared.find()) {
                        continue;
                    }
                    String type = declared.group(1);
                    String simple = type.substring(type.lastIndexOf('.') + 1);
                    if (!portNames.contains(simple)) {
                        break;
                    }
                    sites.add(new InjectionSite(simple, source.getFileName() + ":" + (j + 1)));
                    break;
                }
            }
        }
        return sites;
    }

    /** Reads the optional-port list into port to row; the header line and blanks are skipped. */
    private static Map<String, OptionalPort> readOptionalPorts() {
        Path file = BackendPaths.architecture(OPTIONAL_PORTS_FILE);
        Map<String, OptionalPort> rows = new LinkedHashMap<>();
        if (!Files.isRegularFile(file)) {
            fail("找不到可选端口清单：" + file);
            return rows;
        }
        try {
            List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
            for (int i = 0; i < lines.size(); i++) {
                String line = lines.get(i);
                if (line.isBlank() || line.startsWith("#") || line.startsWith("port\t")) {
                    continue;
                }
                String[] cell = line.split("\t", -1);
                if (cell.length < 3) {
                    fail(OPTIONAL_PORTS_FILE + " 第 " + (i + 1) + " 行列数不足 3：" + line);
                }
                rows.put(cell[0], new OptionalPort(cell[1], cell[2], i + 1));
            }
        } catch (IOException ex) {
            fail("读取 " + OPTIONAL_PORTS_FILE + " 失败：" + ex.getMessage());
        }
        return rows;
    }

    /** Main java sources of the reactor, target directories excluded. */
    private static List<Path> mainSources() {
        try (Stream<Path> walk = Files.walk(BackendPaths.backendRoot())) {
            return walk.filter(Files::isRegularFile)
                    .filter(PortInventoryTest::isMainJavaSource)
                    .toList();
        } catch (IOException ex) {
            fail("扫描主源码失败：" + ex.getMessage());
            return List.of();
        }
    }

    /** Optional injection sites in main sources: the annotation, not the field, because parameters count too. */
    private static int countOptionalInjections() {
        Pattern optional = Pattern.compile("Autowired\\s*\\(\\s*required\\s*=\\s*false\\s*\\)");
        int total = 0;
        for (Path source : mainSources()) {
            try {
                String text = stripComments(Files.readString(source, StandardCharsets.UTF_8));
                for (Matcher m = optional.matcher(text); m.find(); ) {
                    total++;
                }
            } catch (IOException ex) {
                fail("读取 " + source + " 失败：" + ex.getMessage());
            }
        }
        return total;
    }

    /**
     * Drops comments while preserving line breaks, so line numbers stay valid.
     *
     * Without this, a Javadoc sentence that quotes {@code @Autowired(required=false)} counts as an
     * injection site and the guard reports a field that is already required.
     */
    private static String stripComments(String text) {
        StringBuilder out = new StringBuilder(text.length());
        boolean inBlock = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            char next = i + 1 < text.length() ? text.charAt(i + 1) : '\0';
            if (inBlock) {
                if (c == '*' && next == '/') {
                    inBlock = false;
                    i++;
                } else if (c == '\n') {
                    out.append('\n');
                }
                continue;
            }
            if (c == '/' && next == '*') {
                inBlock = true;
                i++;
                continue;
            }
            if (c == '/' && next == '/') {
                while (i < text.length() && text.charAt(i) != '\n') {
                    i++;
                }
                out.append('\n');
                continue;
            }
            out.append(c);
        }
        return out.toString();
    }

    private static boolean isMainJavaSource(Path path) {
        String normalized = path.toString().replace('\\', '/');
        return normalized.endsWith(".java")
                && normalized.contains("/src/main/java/")
                && !normalized.contains("/target/");
    }

    /**
     * Reads the ledger into kind:name to row, preserving the order so the baseline marker can split
     * existing rows from later additions.
     */
    private static Map<String, Row> readInventory() {
        Path file = BackendPaths.architecture("port-inventory.tsv");
        if (!Files.isRegularFile(file)) {
            fail("找不到契约台账：" + file);
        }
        Map<String, Row> rows = new LinkedHashMap<>();
        try {
            List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
            boolean afterBaseline = false;
            for (int i = 0; i < lines.size(); i++) {
                String line = lines.get(i);
                if (line.startsWith("#")) {
                    if (line.startsWith(BASELINE_MARKER)) {
                        afterBaseline = true;
                    }
                    continue;
                }
                if (line.isBlank()) {
                    continue;
                }
                String[] cell = line.split("\t", -1);
                if (cell.length < 8) {
                    fail("台账第 " + (i + 1) + " 行列数不足 8：" + line);
                }
                if ("kind".equals(cell[0])) {
                    continue;
                }
                Row row = new Row(cell[0], cell[1], cell[2], cell[5], cell[6], cell[7], afterBaseline, i + 1);
                rows.put(row.kind() + ":" + row.name(), row);
            }
        } catch (IOException ex) {
            fail("读取契约台账失败：" + ex.getMessage());
        }
        return rows;
    }

    /** Simple names of the interfaces (or records) in one contract package, subpackages included. */
    private static Set<String> contractSimpleNames(String packageName, boolean interfacesOnly) {
        Set<String> names = new TreeSet<>();
        for (JavaClass javaClass : new ClassFileImporter().importPackages(packageName)) {
            if (javaClass.getEnclosingClass().isPresent()) {
                continue;
            }
            if (javaClass.getPackageName().equals(packageName)
                    || javaClass.getPackageName().startsWith(packageName + ".")) {
                if (!interfacesOnly || javaClass.isInterface()) {
                    names.add(javaClass.getSimpleName());
                }
            }
        }
        return names;
    }

    /** Partition actually on disk, written the way the ledger writes it: a dash for the root package. */
    private static String actualPartition(String kind, String simpleName) {
        return partitions(PORT.equals(kind)).get(simpleName);
    }

    /**
     * Simple name to partition for one package, built once.
     *
     * Importing the same package per row would parse every class 357 times, which turns a fast guard
     * into a minute-long one; ArchUnit has no incremental cache to lean on here.
     */
    private static Map<String, String> partitions(boolean ports) {
        Map<String, String> map = ports ? portPartitions : dtoPartitions;
        if (map != null) {
            return map;
        }
        String pkg = ports ? PORT_PACKAGE : DTO_PACKAGE;
        Map<String, String> built = new LinkedHashMap<>();
        for (JavaClass javaClass : new ClassFileImporter().importPackages(pkg)) {
            if (javaClass.getEnclosingClass().isPresent()) {
                continue;
            }
            String packageName = javaClass.getPackageName();
            String partition = packageName.equals(pkg) ? "(root)" : packageName.substring(pkg.length() + 1);
            built.put(javaClass.getSimpleName(), partition);
        }
        if (ports) {
            portPartitions = built;
        } else {
            dtoPartitions = built;
        }
        return built;
    }
}

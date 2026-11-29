package com.holzyn.actor.app.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 迁移号段守卫：世界库基线 {@code V2000–V2009}、目录库按 schema 各一份基线（{@code V1100–V1106}），
 * 增量迁移只允许追加在本库基线号段之后；旧号段已归档。
 *
 * <p>为什么号段要守：Flyway 的版本号是 schema 的唯一权威，而 R5 把「一份大迁移」换成了
 * 「每 schema 一份基线 + 每 schema 一份历史表」。号段一旦重叠（例如有人在 world/sys 里写了 V2001，
 * 或把增量迁移编号成 2005），症状不是报错而是<b>某次启动少跑一份迁移</b>：历史表里已经有该版本记录，
 * Flyway 认为它执行过，于是那个 schema 永久缺表——之后每次启动都"迁移成功"。</p>
 *
 * <p>同时确认旧号段（V100–V105 / V200–V219）已经搬到 {@code db/frozen/split-v1/}：只要它们还在
 * {@code db/migration} 下，Flyway 就会在新建的世界库里把旧结构再跑一遍。</p>
 *
 * <p>所属模块：test/config（系统底层 schema 治理）</p>
 */
class MigrationNumberingTest {

    private static final Path MIGRATION = Paths.get("actor-module-project", "src", "main", "resources",
            "db", "migration");
    private static final Path LEGACY = Paths.get("actor-module-project", "src", "main", "resources",
            "db", "frozen", "split-v1");

    @Test
    @DisplayName("世界库：10 个 schema 各一份基线（2000–2009），增量迁移排在基线之后且号段不重复")
    void worldBaselineNumbering() throws IOException {
        assertEquals(List.of("act", "eco", "mnd", "ops", "per", "sct", "soc", "spc", "sys", "wld"),
                directories(MIGRATION.resolve("world")), "世界库 schema 目录集合变了");

        List<String> versions = new ArrayList<>();
        List<String> increments = new ArrayList<>();
        for (String schema : directories(MIGRATION.resolve("world"))) {
            List<String> files = sqlFiles(MIGRATION.resolve("world").resolve(schema));
            // 基线：每个 schema 恰好一份，且名形如 V<4 位>__<schema>_baseline.sql
            List<String> baselines = files.stream().filter(f -> f.endsWith("_" + schema + "_baseline.sql")).toList();
            assertEquals(1, baselines.size(), schema + " 应恰好一份基线，实际：" + files);
            String file = baselines.get(0);
            assertTrue(file.matches("V\\d{4}__" + schema + "_baseline\\.sql"),
                    schema + " 的基线文件名不符合 V<4 位>__<schema>_baseline.sql：" + file);
            versions.add(file.substring(1, 5));
            // 增量：基线之后追加的迁移。号段必须排在 2009 之后——否则会落在「历史表已记录、
            // 但基线里没有这段结构」的区间里，症状是该 schema 永久缺表而不是报错。
            for (String other : files) {
                if (other.equals(file)) {
                    continue;
                }
                int split = other.indexOf("__");
                assertTrue(split > 1, schema + " 的迁移文件名缺少 __ 分隔：" + other);
                String version = other.substring(1, split);
                assertTrue(version.matches("\\d{4}"), schema + " 的增量迁移版本号必须是 4 位数字：" + other);
                assertTrue(Integer.parseInt(version) > 2009,
                        schema + " 的增量迁移必须排在基线号段（2000–2009）之后：" + other);
                increments.add(version);
            }
        }
        assertEquals(List.of("2000", "2001", "2002", "2003", "2004", "2005", "2006", "2007", "2008", "2009"),
                versions, "世界库号段必须连续 2000–2009，且与 schema 字母序一一对应");
        // 增量号段在同一个世界库内必须唯一：Flyway 的版本是全局的，两份同号会让其中一份被静默跳过
        assertEquals(increments.size(), new TreeSet<>(increments).size(),
                "世界库增量迁移号段重复：" + increments);
    }

    @Test
    @DisplayName("目录库：7 个 schema 各一份基线（1100–1106），增量迁移排在基线之后且号段不重复")
    void registryBaselineNumbering() throws IOException {
        assertEquals(List.of("act", "cmp", "ops", "per", "sct", "soc", "sys"),
                directories(MIGRATION.resolve("registry")), "目录库 schema 目录集合变了");

        List<String> versions = new ArrayList<>();
        List<String> increments = new ArrayList<>();
        for (String schema : directories(MIGRATION.resolve("registry"))) {
            List<String> files = sqlFiles(MIGRATION.resolve("registry").resolve(schema));
            // 基线：每个 schema 恰好一份，且名形如 V<4 位>__<schema>_baseline.sql；其余是该 schema 的增量
            List<String> baselines = files.stream().filter(f -> f.endsWith("_" + schema + "_baseline.sql")).toList();
            assertEquals(1, baselines.size(), schema + " 应恰好一份基线，实际：" + files);
            String file = baselines.get(0);
            assertTrue(file.matches("V\\d{4}__" + schema + "_baseline\\.sql"),
                    schema + " 的基线文件名不符合 V<4 位>__<schema>_baseline.sql：" + file);
            versions.add(file.substring(1, 5));
            for (String other : files) {
                if (other.equals(file)) {
                    continue;
                }
                int split = other.indexOf("__");
                assertTrue(split > 1, schema + " 的迁移文件名缺少 __ 分隔：" + other);
                String version = other.substring(1, split);
                assertTrue(version.matches("\\d{4}"), schema + " 的增量迁移版本号必须是 4 位数字：" + other);
                // 增量必须排在整段基线号段之后：落在中间会插进「历史表已记录、基线里没有」的区间
                assertTrue(Integer.parseInt(version) > 1106,
                        schema + " 的增量迁移必须排在基线号段（1100–1106）之后：" + other);
                increments.add(version);
            }
        }
        // 号段按数值排序比对，不按目录名：新增 schema 只能把基线追加在末尾（已有的版本号
        // 一旦重排，Flyway 历史表里记录的就是另一段结构，症状是那个 schema 永久缺表）。
        assertEquals(List.of("1100", "1101", "1102", "1103", "1104", "1105", "1106"),
                new ArrayList<>(new TreeSet<>(versions)), "目录库号段必须连续 1100–1106 且不重复");
        assertEquals(increments.size(), new TreeSet<>(increments).size(),
                "目录库增量迁移号段重复：" + increments);
    }

    @Test
    @DisplayName("db/migration 下只允许 world/ 与 registry/，不得残留旧号段 SQL")
    void migrationRootHasNoLegacySql() throws IOException {
        assertEquals(List.of("registry", "world"), directories(MIGRATION), "db/migration 下只允许两个目录");
        List<String> loose = new ArrayList<>();
        try (Stream<Path> stream = Files.list(MIGRATION)) {
            for (Path path : stream.toList()) {
                if (Files.isRegularFile(path) && path.getFileName().toString().endsWith(".sql")) {
                    loose.add(path.getFileName().toString());
                }
            }
        }
        assertTrue(loose.isEmpty(), "db/migration 根目录不应有散落的 SQL（会被当成全局迁移执行）：" + loose);
    }

    @Test
    @DisplayName("旧号段已归档：world V200–V219（V204 当年并入 V203）、global V100–V105")
    void legacyNumberingArchived() throws IOException {
        // V204 在 R3 期间被并入 V203（同一次表结构变更拆成了两份脚本），归档里本就没有这一号；
        // 这里按归档实况断言，避免"为了对齐文档而补一个空迁移文件"这种假归档。
        assertEquals(List.of("200", "201", "202", "203", "205", "206", "207", "208", "209",
                        "210", "211", "212", "213", "214", "215", "216", "217", "218", "219"),
                versions(LEGACY.resolve("world").resolve("legacy")), "世界库旧号段必须完整归档（19 份）");
        assertEquals(List.of("100", "101", "102", "103", "104", "105"),
                versions(LEGACY.resolve("global").resolve("legacy")), "目录库旧号段必须完整归档（6 份）");
    }

    @Test
    @DisplayName("搬迁清单不在 db/migration 内：非迁移资源一律放 db/ledger/")
    void ledgerOutsideMigrationTree() throws IOException {
        // U-2（R9）：mapping.json 不是迁移脚本，却被放在 migration/registry/ 里——「migration/ 下都是
        // 给 Flyway 扫的文件」这句话因此不成立，读者要靠文件名猜。搬走之后这条断言把它钉住：
        // 一旦有人再把非 .sql 资源塞回迁移树，这里立刻红。
        Path ledger = Paths.get("actor-module-project", "src", "main", "resources",
                "db", "ledger", "mapping.json");
        assertTrue(Files.isRegularFile(ledger), "缺少目录库搬迁清单：" + ledger.toAbsolutePath());

        List<String> strays = new ArrayList<>();
        try (Stream<Path> stream = Files.walk(MIGRATION)) {
            for (Path path : stream.toList()) {
                if (Files.isRegularFile(path) && !path.getFileName().toString().endsWith(".sql")) {
                    strays.add(MIGRATION.relativize(path).toString());
                }
            }
        }
        assertTrue(strays.isEmpty(), "db/migration 树内只允许 .sql（非迁移资源放 db/ledger/）：" + strays);
    }

    private static List<String> directories(Path dir) throws IOException {
        assertTrue(Files.isDirectory(dir), "缺少目录：" + dir.toAbsolutePath());
        try (Stream<Path> stream = Files.list(dir)) {
            return stream.filter(Files::isDirectory)
                    .map(p -> p.getFileName().toString())
                    .sorted()
                    .toList();
        }
    }

    private static List<String> sqlFiles(Path dir) throws IOException {
        try (Stream<Path> stream = Files.list(dir)) {
            return stream.filter(Files::isRegularFile)
                    .map(p -> p.getFileName().toString())
                    .filter(name -> name.endsWith(".sql"))
                    .sorted()
                    .toList();
        }
    }

    private static List<String> versions(Path dir) throws IOException {
        assertTrue(Files.isDirectory(dir), "缺少归档目录：" + dir.toAbsolutePath());
        List<String> out = new ArrayList<>(new TreeSet<String>());
        for (String name : sqlFiles(dir)) {
            assertTrue(name.startsWith("V"), "归档文件名应以 V 开头：" + name);
            out.add(name.substring(1, name.indexOf("__")));
        }
        return out;
    }
}

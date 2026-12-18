package com.holzyn.actor.app.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Guard over the migration layout: one schema, one V1 baseline, nothing else.
 *
 * The version number is the only authority over a schema, so the layout needs a guard. Every schema now
 * owns exactly one {@code V1__<schema>_baseline.sql} that describes its final structure; later changes are
 * appended as {@code V2}, {@code V3} and so on inside the same schema directory. Two things must never
 * happen: a second V1 (two bases for one schema), and any SQL outside the per-schema directories, since
 * Flyway scans the configured location and would execute whatever it finds there.
 *
 * The test also pins that the retired chains are gone from {@code db/}: the frozen split, the monolithic
 * baselines and the registry ledger were all inputs of the removed generator chain and must not come back as
 * a second source of truth.
 */
class MigrationNumberingTest {

    private static final Path DB = Paths.get("actor-module-project", "src", "main", "resources", "db");
    private static final Path MIGRATION = DB.resolve("migration");

    private static final List<String> WORLD_SCHEMAS =
            List.of("act", "eco", "mnd", "ops", "per", "sct", "soc", "spc", "sys", "wld");

    private static final List<String> REGISTRY_SCHEMAS =
            List.of("act", "cmp", "ops", "per", "sct", "soc", "sys");

    @Test
    @DisplayName("世界库：10 个 schema 各恰好一份 V1__<schema>_baseline.sql")
    void worldHasOneV1PerSchema() throws IOException {
        assertEquals(WORLD_SCHEMAS, directories(MIGRATION.resolve("world")), "世界库 schema 目录集合变了");
        for (String schema : WORLD_SCHEMAS) {
            assertSingleBaseline(MIGRATION.resolve("world"), schema);
        }
    }

    @Test
    @DisplayName("目录库：7 个 schema 各恰好一份 V1__<schema>_baseline.sql")
    void registryHasOneV1PerSchema() throws IOException {
        assertEquals(REGISTRY_SCHEMAS, directories(MIGRATION.resolve("registry")), "目录库 schema 目录集合变了");
        for (String schema : REGISTRY_SCHEMAS) {
            assertSingleBaseline(MIGRATION.resolve("registry"), schema);
        }
    }

    @Test
    @DisplayName("db/migration 下只允许 world/ 与 registry/，且 SQL 只能落在 <库>/<schema>/ 里")
    void migrationTreeHoldsOnlySchemaDirectories() throws IOException {
        assertEquals(List.of("registry", "world"), directories(MIGRATION), "db/migration 下只允许两个库目录");
        List<String> strays = new ArrayList<>();
        try (Stream<Path> stream = Files.walk(MIGRATION)) {
            for (Path path : stream.toList()) {
                if (!Files.isRegularFile(path) || !path.getFileName().toString().endsWith(".sql")) {
                    continue;
                }
                // A script outside migration/<database>/<schema>/ would be picked up by a Flyway location that
                // does not expect it, or silently ignored, and both outcomes are invisible until startup.
                if (MIGRATION.relativize(path).getNameCount() != 3) {
                    strays.add(MIGRATION.relativize(path).toString());
                }
            }
        }
        assertTrue(strays.isEmpty(), "SQL 只能放在 db/migration/<库>/<schema>/ 下：" + strays);
    }

    @Test
    @DisplayName("历史链路已退役：db/ 下不再有 frozen、legacy、ledger")
    void retiredChainsAreGone() {
        for (String name : List.of("frozen", "legacy", "ledger")) {
            Path path = DB.resolve(name);
            assertFalse(Files.exists(path), "db/" + name + " 已退役，不得恢复：" + path.toAbsolutePath());
        }
    }

    /**
     * Checks one schema directory: exactly one V1 baseline, and every other script is a V2+ increment for
     * that same schema.
     */
    private static void assertSingleBaseline(Path database, String schema) throws IOException {
        List<String> files = names(database.resolve(schema));
        assertTrue(files.contains("V1__" + schema + "_baseline.sql"),
                schema + " 缺少 V1__" + schema + "_baseline.sql，实际：" + files);
        for (String file : files) {
            assertTrue(file.matches("V\\d+__" + schema + "_[a-z0-9_]+\\.sql"),
                    schema + " 的迁移文件名不符合 V<n>__" + schema + "_<描述>.sql：" + file);
            int version = Integer.parseInt(file.substring(1, file.indexOf("__")));
            if (version == 1) {
                assertEquals("V1__" + schema + "_baseline.sql", file,
                        schema + " 只允许一份 V1，且必须叫 V1__" + schema + "_baseline.sql");
            } else {
                assertTrue(version >= 2, schema + " 的增量迁移版本号必须 >= 2：" + file);
            }
        }
        assertEquals(1, files.stream().filter(f -> f.startsWith("V1__")).count(),
                schema + " 只允许一份 V1 基线：" + files);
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

    private static List<String> names(Path dir) throws IOException {
        assertTrue(Files.isDirectory(dir), "缺少目录：" + dir.toAbsolutePath());
        try (Stream<Path> stream = Files.list(dir)) {
            return stream.filter(Files::isRegularFile)
                    .map(p -> p.getFileName().toString())
                    .filter(name -> name.endsWith(".sql"))
                    .sorted()
                    .toList();
        }
    }
}

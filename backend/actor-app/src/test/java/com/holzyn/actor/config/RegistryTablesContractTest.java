package com.holzyn.actor.app.config;

import com.holzyn.actor.domain.worldstore.MirrorTables;
import com.holzyn.actor.domain.worldstore.RegistrySchema;
import com.holzyn.actor.domain.worldstore.RegistryTables;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Consistency between the catalog table inventory and the baseline: 20 tables after companion removal.
 *
 * The baseline files must really be read because the runtime table inventory is hard-coded to avoid adding a failure
 * point at startup, while the Flyway baseline is the only authority that creates tables. If the two diverge, the
 * symptom is that the validator believes a table belongs to the catalog database while the database has no such
 * table, so at startup the structure validator creates it and world tables end up mixed into the catalog database.
 *
 * The class belongs to the schema governance tests of the config test module.
 */
class RegistryTablesContractTest {

    private static final Pattern CREATE_TABLE = Pattern.compile(
            "(?im)^create\\s+table\\s+(?:if\\s+not\\s+exists\\s+)?([a-z0-9_]+)\\.([a-z0-9_]+)\\s*\\(");

    private static final Pattern DROP_TABLE = Pattern.compile(
            "(?im)^drop\\s+table\\s+(?:if\\s+exists\\s+)?([a-z0-9_]+)\\.([a-z0-9_]+)");

    /** Baseline directory, relative to the backend working directory. */
    private static final Path REGISTRY_DIR =
            Path.of("actor-module-project/src/main/resources/db/migration/registry");

    private static Set<String> baselineTables() throws IOException {
        assertTrue(Files.isDirectory(REGISTRY_DIR), "找不到目录库基线目录：" + REGISTRY_DIR.toAbsolutePath());
        Set<String> out = new LinkedHashSet<>();
        try (Stream<Path> files = Files.walk(REGISTRY_DIR)) {
            for (Path p : files.filter(f -> f.toString().endsWith(".sql")).sorted().toList()) {
                Matcher m = CREATE_TABLE.matcher(Files.readString(p, StandardCharsets.UTF_8));
                    while (m.find()) {
                        out.add(m.group(1).toLowerCase(Locale.ROOT) + "." + m.group(2).toLowerCase(Locale.ROOT));
                    }
                    Matcher drop = DROP_TABLE.matcher(Files.readString(p, StandardCharsets.UTF_8));
                    while (drop.find()) {
                        out.remove(drop.group(1).toLowerCase(Locale.ROOT) + "." + drop.group(2).toLowerCase(Locale.ROOT));
                    }
            }
        }
        return out;
    }

    @Test
    @DisplayName("RegistryTables 与注册基线逐表相等（20 张，带 schema）")
    void registryTablesMatchBaseline() throws IOException {
        Set<String> inSql = baselineTables();
        assertEquals(20, inSql.size(), "目录库基线应有 20 张表，实际=" + inSql);
        assertEquals(new TreeSet<>(inSql), new TreeSet<>(RegistryTables.ALL),
                "RegistryTables 与基线不一致（多=" + minus(RegistryTables.SET, inSql)
                        + " 少=" + minus(inSql, RegistryTables.SET) + "）");
    }

    @Test
    @DisplayName("每个目录库表都在白名单 schema 内（sys/ops/soc/act/per/sct）")
    void registryTablesLiveInDeclaredSchemas() throws IOException {
        Set<String> schemas = new TreeSet<>();
        for (String table : baselineTables()) {
            schemas.add(table.substring(0, table.indexOf('.')));
        }
        Set<String> expected = new TreeSet<>(RegistrySchema.SCHEMAS);
        expected.remove("cmp");
        assertEquals(expected, schemas, "有业务表的目录库 schema 集合必须与 RegistrySchema.SCHEMAS 对齐");
    }

    @Test
    @DisplayName("12 张镜像表全部属于目录库（镜像不可能由世界库独有）")
    void mirrorTablesAreSubsetOfRegistry() {
        Set<String> registryBare = new TreeSet<>();
        for (String table : RegistryTables.ALL) {
            registryBare.add(table.substring(table.indexOf('.') + 1));
        }
        Set<String> notInRegistry = new TreeSet<>(MirrorTables.ENTRIES.stream()
                .map(e -> e.registryTable().substring(e.registryTable().indexOf('.') + 1))
                .toList());
        notInRegistry.removeAll(registryBare);
        assertTrue(notInRegistry.isEmpty(), "镜像表不在目录库清单里：" + notInRegistry);
    }

    private static Set<String> minus(Set<String> a, Set<String> b) {
        Set<String> out = new TreeSet<>(a);
        out.removeAll(b);
        return out;
    }

    /** Kept for editor hints, so that a change in list length is noticed here first. */
    @SuppressWarnings("unused")
    private static final List<String> SCHEMA_ORDER = RegistrySchema.SCHEMAS;
}

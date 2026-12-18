package com.holzyn.actor.app.config;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import java.util.List;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Guard requiring full comment coverage for the tables and columns of the world and catalog databases.
 *
 * Comments are treated as a contract because they are not decoration: they feed the field descriptions of the front
 * end, editor completion, and the structure validator. The old structure had fewer than half of its 1,816 columns
 * documented, which surfaced as a set of raw English column names in the settings page and the attribute panel.
 * Comments are the only metadata that neither the compiler nor the runtime ever validates, so a test has to guard
 * them, otherwise one regenerated DDL silently wipes them out.
 *
 * The 20 catalog tables are part of the new baseline as well and are equally covered, since guarding only the world
 * database would let the catalog database degrade into the undocumented half.
 *
 * The class belongs to the schema governance tests of the config test module.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class SchemaCommentCoverageTest {

    private static final String DB = "r5_comments";

    private static String worldUrl() {
        return R5Baseline.worldUrl(DB);
    }

    private static String registryUrl() {
        return R5Baseline.registryUrl(DB);
    }

    @BeforeAll
    void migrate() {
        R5Baseline.migrateWorld(DB);
        R5Baseline.migrateRegistry(DB);
    }

    @Test
    @DisplayName("世界库：140 张表的注释一条不缺")
    void worldComments() {
        assertEquals(140, R5Baseline.scalar(worldUrl(), "select count(*) from information_schema.tables "
                + "where lower(table_schema) in (" + R5Baseline.schemaIn(R5Baseline.WORLD_SCHEMAS) + ") "
                + "and lower(table_name) not like 'flyway%'"), "世界库表数变了，注释守卫的比例口径也要跟着改");

        List<String> tables = R5Baseline.rows(worldUrl(), "select table_schema || '.' || table_name "
                + "from information_schema.tables where lower(table_schema) in ("
                + R5Baseline.schemaIn(R5Baseline.WORLD_SCHEMAS) + ") "
                + "and lower(table_name) not like 'flyway%' and (remarks is null or trim(remarks) = '')");
        assertTrue(tables.isEmpty(), "以下表缺表注释：" + new TreeSet<>(tables));

        List<String> columns = R5Baseline.rows(worldUrl(),
                "select table_schema || '.' || table_name || '.' || column_name "
                        + "from information_schema.columns where lower(table_schema) in ("
                        + R5Baseline.schemaIn(R5Baseline.WORLD_SCHEMAS) + ") "
                        + "and lower(table_name) not like 'flyway%' "
                        + "and (remarks is null or trim(remarks) = '')");
        assertTrue(columns.isEmpty(), "以下列缺列注释（前端字段说明会空白）：" + new TreeSet<>(columns));
    }

    @Test
    @DisplayName("目录库：20 张表的表注释与列注释同样 100%")
    void registryComments() {
        assertEquals(20, R5Baseline.scalar(registryUrl(), "select count(*) from information_schema.tables "
                + "where lower(table_schema) in (" + R5Baseline.schemaIn(R5Baseline.REGISTRY_SCHEMAS) + ") "
                + "and lower(table_name) not like 'flyway%'"), "目录库应为 20 张表");

        List<String> tables = R5Baseline.rows(registryUrl(), "select table_schema || '.' || table_name "
                + "from information_schema.tables where lower(table_schema) in ("
                + R5Baseline.schemaIn(R5Baseline.REGISTRY_SCHEMAS) + ") "
                + "and lower(table_name) not like 'flyway%' and (remarks is null or trim(remarks) = '')");
        assertTrue(tables.isEmpty(), "目录库以下表缺表注释：" + new TreeSet<>(tables));

        List<String> columns = R5Baseline.rows(registryUrl(),
                "select table_schema || '.' || table_name || '.' || column_name "
                        + "from information_schema.columns where lower(table_schema) in ("
                        + R5Baseline.schemaIn(R5Baseline.REGISTRY_SCHEMAS) + ") "
                        + "and lower(table_name) not like 'flyway%' "
                        + "and (remarks is null or trim(remarks) = '')");
        assertTrue(columns.isEmpty(), "目录库以下列缺列注释：" + new TreeSet<>(columns));
    }
}

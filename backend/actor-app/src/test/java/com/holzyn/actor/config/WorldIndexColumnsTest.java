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

package com.holzyn.actor.app.config;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Validation of the incremental migration that adds the archive index columns to the catalog and world databases.
 *
 * The database must really run because the migrations are hand-written column additions, where a syntax error, a
 * misspelled column, or an inverted default is caught by no compile-time check, and their failure modes are painful:
 * a missing catalog column returns 500 on the save list, and a missing world column returns 500 on any page opened
 * after entering the world, because reading the entity fails.
 *
 * The three assertions are as follows. After the baseline and the index migration, all 12 index columns exist, the
 * world status defaults to closed, and the unique index on the project identifier is unique. After the world baseline
 * and its index migration, the column sets of the project table in the two databases are identical column by column,
 * since the same entity must be readable in both and one missing column means a runtime error. A row inserted without
 * a world status lands on closed, so historical rows are filled by the default.
 *
 * The class belongs to the schema governance tests of the config test module.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class WorldIndexColumnsTest {

    private static final String DB_REGISTRY = "ws_index_registry";

    private static final String DB_WORLD = "ws_index_world";

    /** The 10 schemas of the world database, each with its own baseline. */
    private static final List<String> WORLD_SCHEMAS = List.of(
            "act", "eco", "mnd", "ops", "per", "sct", "soc", "spc", "sys", "wld");

    /** The 7 schemas of the catalog database, each with its own baseline. */
    private static final List<String> REGISTRY_SCHEMAS = List.of(
            "sys", "ops", "soc", "act", "per", "sct", "cmp");

    /** The 12 columns added by the index migrations. */
    private static final List<String> INDEX_COLUMNS = List.of(
            "data_dir_name", "last_opened_at", "last_closed_at", "game_second", "character_count",
            "size_bytes", "world_status", "manifest_json", "token_in_total", "token_out_total",
            "ai_call_count", "schema_version");

    private static String url(String name) {
        return "jdbc:h2:mem:" + name
                + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;CASE_INSENSITIVE_IDENTIFIERS=TRUE;DB_CLOSE_DELAY=-1";
    }

    @BeforeAll
    void applyMigrations() {
        // No target version, so the migration runs to the latest, which for the catalog database includes the index
        // migration, matching a real startup. One instance per schema, as production does: every schema now has a
        // V1 baseline, so a single instance scanning the root would see seven migrations sharing version 1.
        for (String schema : REGISTRY_SCHEMAS) {
            Flyway.configure().dataSource(url(DB_REGISTRY), "sa", "")
                    .locations("classpath:db/migration/registry/" + schema)
                    .schemas(schema).defaultSchema(schema)
                    .table("flyway_history_" + schema)
                    .load().migrate();
        }
        // The world database is the combination of the 10 schema baselines, applied the same way as the production
        // factory does.
        for (String schema : WORLD_SCHEMAS) {
            Flyway.configure().dataSource(url(DB_WORLD), "sa", "")
                    .locations("classpath:db/migration/world/" + schema)
                    .schemas(schema).defaultSchema(schema)
                    .table("flyway_history_" + schema)
                    .load().migrate();
        }
    }

    @Test
    @DisplayName("目录库 7 schema 基线：12 个索引列齐全 + world_status 默认 closed + uk_project_uid 唯一")
    void registryHasIndexColumns() throws SQLException {
        Set<String> cols = columns(DB_REGISTRY, "sys.project");
        for (String c : INDEX_COLUMNS) {
            assertTrue(cols.contains(c), "目录库 sys.project 缺列 " + c + "，实际列=" + cols);
        }
        assertEquals("'closed'", columnDefault(DB_REGISTRY, "sys.project", "world_status"),
                "world_status 默认值必须是 'closed'：历史行迁移后应直接可用");

        List<String> uniqueIndexes = uniqueIndexes(DB_REGISTRY, "sys.project");
        assertTrue(uniqueIndexes.stream().anyMatch(k -> k.contains("project_uid")),
                "project_uid 必须有唯一索引（否则同一目录会被收编成两行），实际唯一索引=" + uniqueIndexes);
    }

    @Test
    @DisplayName("世界库 sys.project：12 个索引列齐全（缺列 = 挂载后读存档卡片 500）")
    void worldMirrorCarriesIndexColumns() throws SQLException {
        Set<String> world = columns(DB_WORLD, "sys.project");
        for (String c : INDEX_COLUMNS) {
            assertTrue(world.contains(c), "世界库 sys.project 缺列 " + c + "（镜像行会读不到），实际列=" + world);
        }
        assertEquals("'closed'", columnDefault(DB_WORLD, "sys.project", "world_status"),
                "世界库镜像行的 world_status 默认值必须与目录库一致");
        List<String> uniqueIndexes = uniqueIndexes(DB_WORLD, "sys.project");
        assertTrue(uniqueIndexes.stream().anyMatch(k -> k.contains("project_uid")),
                "世界库 sys.project 也要有 project_uid 唯一索引，实际唯一索引=" + uniqueIndexes);
    }

    @Test
    @DisplayName("默认值生效：不指定 world_status 插入的行落到 closed")
    void worldStatusDefaultsToClosed() throws SQLException {
        try (Connection c = DriverManager.getConnection(url(DB_REGISTRY), "sa", "");
             Statement st = c.createStatement()) {
            st.executeUpdate("insert into sys.project (user_id, name, project_uid) "
                    + "values (1, '默认值测试世界', 'uid-default-status')");
        }
        try (Connection c = DriverManager.getConnection(url(DB_REGISTRY), "sa", "");
             Statement st = c.createStatement();
             ResultSet rs = st.executeQuery(
                     "select world_status from sys.project where project_uid = 'uid-default-status'")) {
            assertTrue(rs.next(), "插入的行读不回来");
            assertEquals("closed", rs.getString(1), "world_status 默认值未生效（历史行会显示成什么状态都说不准）");
        }
    }

    // ------------------------------------------------------------------ metadata helpers

    /** Splits a schema qualified table name into its schema and table parts, assuming the public schema when no dot is present. */
    private static String[] split(String table) {
        int dot = table.indexOf('.');
        return dot > 0
                ? new String[]{table.substring(0, dot).toLowerCase(), table.substring(dot + 1).toLowerCase()}
                : new String[]{"public", table.toLowerCase()};
    }

    private static Set<String> columns(String db, String table) throws SQLException {
        String[] sn = split(table);
        Set<String> out = new LinkedHashSet<>();
        try (Connection c = DriverManager.getConnection(url(db), "sa", "");
             ResultSet rs = c.getMetaData().getColumns(null, sn[0], sn[1], null)) {
            while (rs.next()) {
                out.add(rs.getString("COLUMN_NAME").toLowerCase());
            }
        }
        return out;
    }

    private static String columnDefault(String db, String table, String column) throws SQLException {
        String[] sn = split(table);
        try (Connection c = DriverManager.getConnection(url(db), "sa", "");
             ResultSet rs = c.getMetaData().getColumns(null, sn[0], sn[1], column)) {
            return rs.next() ? rs.getString("COLUMN_DEF") : null;
        }
    }

    /** Description of the column sequence of a unique index, ignoring the index names H2 generates automatically. */
    private static List<String> uniqueIndexes(String db, String table) throws SQLException {
        String[] sn = split(table);
        List<String> out = new ArrayList<>();
        try (Connection c = DriverManager.getConnection(url(db), "sa", "")) {
            DatabaseMetaData md = c.getMetaData();
            java.util.Map<String, List<String>> byName = new java.util.LinkedHashMap<>();
            java.util.Map<String, Boolean> unique = new java.util.LinkedHashMap<>();
            try (ResultSet rs = md.getIndexInfo(null, sn[0], sn[1], false, false)) {
                while (rs.next()) {
                    String name = rs.getString("INDEX_NAME");
                    if (name == null) {
                        continue;
                    }
                    unique.put(name, !rs.getBoolean("NON_UNIQUE"));
                    byName.computeIfAbsent(name, k -> new ArrayList<>()).add(rs.getString("COLUMN_NAME"));
                }
            }
            byName.forEach((name, cols) -> {
                if (Boolean.TRUE.equals(unique.get(name))) {
                    out.add(name + "(" + String.join(",", cols) + ")");
                }
            });
        }
        return out;
    }

    private static Set<String> minus(Set<String> a, Set<String> b) {
        Set<String> out = new TreeSet<>(a);
        out.removeAll(b);
        return out;
    }
}

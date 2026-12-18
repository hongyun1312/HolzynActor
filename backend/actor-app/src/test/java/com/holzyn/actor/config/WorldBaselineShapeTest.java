package com.holzyn.actor.app.config;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Shape acceptance of the world database baseline: 10 schemas, 2,169 columns, comments, identity codes, booleans,
 * and game seconds.
 *
 * The numbers are asserted rather than documented because the baseline is generated. If someone hand-edits one file
 * or the rules break, the symptom is not a build failure but a missing column in one table after a world opens, or a
 * table without comments, which leaves the front-end field descriptions blank. These numbers are the external
 * expression of the generator contract, and a loss means the generator is broken.
 *
 * The class belongs to the schema governance tests of the config test module.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class WorldBaselineShapeTest {

    private static final String DB = "r5_baseline_shape";

    /** The 10 schemas of the world database, in the same order as the production schema list. */
    private static final List<String> SCHEMAS = List.of(
            "act", "eco", "mnd", "ops", "per", "sct", "soc", "spc", "sys", "wld");

    /** Columns allowed to keep the reference suffix, which point at aggregates, origins, or facilities rather than at an identity. */
    private static final Set<String> ALLOWED_REFS = Set.of(
            "provenance_ref", "aggregate_ref", "source_ref", "place_ref", "owner_home_ref", "facility_ref",
            // Columns without the suffix are unaffected, so only the reference columns are listed here.
            "external_ref");

    private static String url() {
        return "jdbc:h2:mem:" + DB
                + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;CASE_INSENSITIVE_IDENTIFIERS=TRUE;DB_CLOSE_DELAY=-1";
    }

    @BeforeAll
    void migrateAllSchemas() {
        for (String schema : SCHEMAS) {
            Flyway.configure().dataSource(url(), "sa", "")
                    .locations("classpath:db/migration/world/" + schema)
                    .schemas(schema).defaultSchema(schema)
                    .table("flyway_history_" + schema)
                    .load().migrate();
        }
    }

    private static long scalar(String sql) throws SQLException {
        try (Connection c = DriverManager.getConnection(url(), "sa", "");
             var st = c.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            rs.next();
            return rs.getLong(1);
        }
    }

    private static List<String> rows(String sql) throws SQLException {
        List<String> out = new ArrayList<>();
        try (Connection c = DriverManager.getConnection(url(), "sa", "");
             var st = c.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            while (rs.next()) {
                out.add(rs.getString(1));
            }
        }
        return out;
    }

    private static String schemaIn() {
        return "'" + String.join("','", SCHEMAS) + "'";
    }

    @Test
    @DisplayName("表：140 张，分布在全部 10 个 schema，且没有表名带 actor_ 前缀")
    void tableCountAndSchemas() throws SQLException {
        assertEquals(140, scalar("select count(*) from information_schema.tables "
                + "where lower(table_schema) in (" + schemaIn() + ") and lower(table_name) not like 'flyway%'"),
                "世界库应为 140 张表（10 个 schema 的基线合计，陪伴影子表已随 V2 下线）");
        assertEquals(10, scalar("select count(distinct table_schema) from information_schema.tables "
                + "where lower(table_schema) in (" + schemaIn() + ")"),
                "每个 schema 都必须至少有一张表（漏建 schema 会让该域整片查询 500）");

        List<String> prefixed = rows("select table_schema || '.' || table_name from information_schema.tables "
                + "where lower(table_schema) in (" + schemaIn() + ") and lower(table_name) like 'actor\\_%' escape '\\'");
        assertTrue(prefixed.isEmpty(), "R5 表名不得再带 actor_ 前缀：" + prefixed);
    }

    @Test
    @DisplayName("列：2,241 列；每张表都有注释（前端字段说明不能空白）")
    void columnCountAndComments() throws SQLException {
        // The per schema Flyway history tables are excluded, since their 10 columns each are not business columns.
        assertEquals(2241, scalar("select count(*) from information_schema.columns "
                + "where lower(table_schema) in (" + schemaIn() + ") and lower(table_name) not like 'flyway%'"),
                "世界库应为 2,241 列（2,256 列减去 V2 下线的陪伴影子表 15 列）");

        List<String> noComment = rows("select table_schema || '.' || table_name from information_schema.tables "
                + "where lower(table_schema) in (" + schemaIn() + ") and lower(table_name) not like 'flyway%' "
                + "and (remarks is null or trim(remarks) = '')");
        assertTrue(noComment.isEmpty(), "以下表缺少表注释：" + noComment);
    }

    @Test
    @DisplayName("身份收敛：60 个 *identity_code 列；除白名单外不得再有 *_ref 形态的身份列")
    void identityCodeAdopted() throws SQLException {
        assertEquals(60, scalar("select count(*) from information_schema.columns "
                + "where lower(table_schema) in (" + schemaIn() + ") "
                + "and lower(column_name) like '%identity\\_code' escape '\\'"),
                "应为 60 个 identity_code / *_identity_code 列（life_* 的 12 个已随 V2011 下线）");

        List<String> strayRefs = new ArrayList<>();
        for (String col : rows("select distinct lower(column_name) from information_schema.columns "
                + "where lower(table_schema) in (" + schemaIn() + ") and lower(column_name) like '%\\_ref' escape '\\'")) {
            if (!ALLOWED_REFS.contains(col)) {
                strayRefs.add(col);
            }
        }
        assertTrue(strayRefs.isEmpty(),
                "R5 要求身份列统一为 identity_code，以下 *_ref 列不在白名单：" + new TreeSet<>(strayRefs));
    }

    @Test
    @DisplayName("布尔：52 个布尔语义列一律 BOOLEAN")
    void booleanColumnsAreBoolean() throws SQLException {
        assertEquals(52, scalar("select count(*) from information_schema.columns "
                + "where lower(table_schema) in (" + schemaIn() + ") and lower(table_name) not like 'flyway%' "
                + "and data_type = 'BOOLEAN'"),
                "应为 52 个 BOOLEAN 列（排除 flyway_history_* 的 success 列；陪伴影子表的两列已随 V2 下线）");
        // Counter-check: a column named with a boolean prefix such as is, has, or can must no longer be an integer.
        List<String> fakeBooleans = rows("select table_schema || '.' || table_name || '.' || column_name "
                + "from information_schema.columns where lower(table_schema) in (" + schemaIn() + ") "
                + "and data_type in ('INTEGER','BIGINT','SMALLINT','TINYINT') "
                + "and (lower(column_name) like 'is\\_%' escape '\\' or lower(column_name) like 'has\\_%' escape '\\' "
                + "or lower(column_name) like 'can\\_%' escape '\\')");
        assertTrue(fakeBooleans.isEmpty(), "以下列看着是布尔却仍是整数类型：" + fakeBooleans);
    }

    @Test
    @DisplayName("时间：134 张表带 game_second（其余表按设计不带）")
    void gameSecondCoverage() throws SQLException {
        assertEquals(134, scalar("select count(distinct table_schema || '.' || table_name) from information_schema.columns "
                + "where lower(table_schema) in (" + schemaIn() + ") and lower(column_name) = 'game_second'"),
                "应为 134 张表带 game_second（陪伴影子表已随 V2 下线）");
        // Audit columns come in pairs: a table with a game second column must also carry a row version column.
        List<String> missingRowVersion = rows(
                "select t.table_schema || '.' || t.table_name from information_schema.tables t "
                        + "where lower(t.table_schema) in (" + schemaIn() + ") and lower(t.table_name) not like 'flyway%' "
                        + "and exists (select 1 from information_schema.columns c "
                        + "  where c.table_schema = t.table_schema and c.table_name = t.table_name "
                        + "  and lower(c.column_name) = 'game_second') "
                        + "and not exists (select 1 from information_schema.columns c "
                        + "  where c.table_schema = t.table_schema and c.table_name = t.table_name "
                        + "  and lower(c.column_name) = 'row_version')");
        assertTrue(missingRowVersion.isEmpty(), "以下表有 game_second 却没有 row_version：" + missingRowVersion);
    }

    @Test
    @DisplayName("命名：所有标识符都是小写字母/数字/下划线，schema 名在 10 个白名单内")
    void identifiersAreNormalized() throws SQLException {
        List<String> bad = new ArrayList<>();
        try (Connection c = DriverManager.getConnection(url(), "sa", "");
             var st = c.createStatement();
             ResultSet rs = st.executeQuery("select table_schema, table_name, column_name "
                     + "from information_schema.columns where lower(table_schema) in (" + schemaIn() + ")")) {
            while (rs.next()) {
                for (String id : new String[]{rs.getString(1), rs.getString(2), rs.getString(3)}) {
                    if (!id.matches("[a-z0-9_]+")) {
                        bad.add(id);
                    }
                }
            }
        }
        assertTrue(bad.isEmpty(), "出现非规范标识符（大写/中文/特殊字符）：" + new TreeSet<>(bad));
        assertFalse(SCHEMAS.isEmpty());
    }
}

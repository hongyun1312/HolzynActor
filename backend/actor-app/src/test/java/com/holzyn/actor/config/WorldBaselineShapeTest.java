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
 * R5 世界库基线的形状验收（10 schema / 2,106 列 / 注释 / identity_code / 布尔 / game_second）。
 *
 * <p>为什么这些数字要写成断言而不是留在文档里：基线是<b>生成</b>的（{@code gen-r5-baseline.mjs}），
 * 一旦有人手改一份、或规则文件被改坏，症状不是编译失败，而是某个世界打开后某张表少一列、
 * 或某张表没有注释（前端字段说明空白）。这些数字是生成器契约的外部表征，掉了就说明生成器坏了。</p>
 *
 * <p>所属模块：test/config（系统底层 schema 治理）</p>
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class WorldBaselineShapeTest {

    private static final String DB = "r5_baseline_shape";

    /** 世界库的 10 个 schema（顺序与 WorldSchemas.ALL 一致） */
    private static final List<String> SCHEMAS = List.of(
            "act", "eco", "mnd", "ops", "per", "sct", "soc", "spc", "sys", "wld");

    /** 允许保留 {@code *_ref} 形态的列（指向聚合/出处/facility 等非身份标识，见 column-rules.yaml） */
    private static final Set<String> ALLOWED_REFS = Set.of(
            "provenance_ref", "aggregate_ref", "source_ref", "place_ref", "owner_home_ref", "facility_ref",
            // sys.project.project_uid 之类不含 ref 的不受影响；这里只列 *_ref 白名单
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
    @DisplayName("表：146 张，分布在全部 10 个 schema，且没有表名带 actor_ 前缀")
    void tableCountAndSchemas() throws SQLException {
        assertEquals(146, scalar("select count(*) from information_schema.tables "
                + "where lower(table_schema) in (" + schemaIn() + ") and lower(table_name) not like 'flyway%'"),
                "世界库应为 146 张表（136 张旧结构 + 生活记忆 10 张 life_*）");
        assertEquals(10, scalar("select count(distinct table_schema) from information_schema.tables "
                + "where lower(table_schema) in (" + schemaIn() + ")"),
                "每个 schema 都必须至少有一张表（漏建 schema 会让该域整片查询 500）");

        List<String> prefixed = rows("select table_schema || '.' || table_name from information_schema.tables "
                + "where lower(table_schema) in (" + schemaIn() + ") and lower(table_name) like 'actor\\_%' escape '\\'");
        assertTrue(prefixed.isEmpty(), "R5 表名不得再带 actor_ 前缀：" + prefixed);
    }

    @Test
    @DisplayName("列：2,323 列；每张表都有注释（前端字段说明不能空白）")
    void columnCountAndComments() throws SQLException {
        // 排除各 schema 的 flyway_history_*（10 张 × 10 列 = 100 列，不是业务列）
        assertEquals(2323, scalar("select count(*) from information_schema.columns "
                + "where lower(table_schema) in (" + schemaIn() + ") and lower(table_name) not like 'flyway%'"),
                "世界库应为 2,323 列（2,166 旧结构 + 生活记忆 10 张表的 154 列 + V2016 缓存 token 账本 2 列"
                        + " + V2018 时钟锚点 1 列）");

        List<String> noComment = rows("select table_schema || '.' || table_name from information_schema.tables "
                + "where lower(table_schema) in (" + schemaIn() + ") and lower(table_name) not like 'flyway%' "
                + "and (remarks is null or trim(remarks) = '')");
        assertTrue(noComment.isEmpty(), "以下表缺少表注释：" + noComment);
    }

    @Test
    @DisplayName("身份收敛：72 个 *identity_code 列；除白名单外不得再有 *_ref 形态的身份列")
    void identityCodeAdopted() throws SQLException {
        assertEquals(72, scalar("select count(*) from information_schema.columns "
                + "where lower(table_schema) in (" + schemaIn() + ") "
                + "and lower(column_name) like '%identity\\_code' escape '\\'"),
                "应为 72 个 identity_code / *_identity_code 列（60 旧结构 + 生活记忆的 12 个）");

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
    @DisplayName("布尔：55 个布尔语义列一律 BOOLEAN（50 列旧结构 + 生活记忆 4 列 + 时钟锚点 1 列）")
    void booleanColumnsAreBoolean() throws SQLException {
        assertEquals(55, scalar("select count(*) from information_schema.columns "
                + "where lower(table_schema) in (" + schemaIn() + ") and lower(table_name) not like 'flyway%' "
                + "and data_type = 'BOOLEAN'"),
                "应为 55 个 BOOLEAN 列（排除 flyway_history_* 的 success 列）");
        // 反证：名为 is_/has_/can_ 的列不应还是整数
        List<String> fakeBooleans = rows("select table_schema || '.' || table_name || '.' || column_name "
                + "from information_schema.columns where lower(table_schema) in (" + schemaIn() + ") "
                + "and data_type in ('INTEGER','BIGINT','SMALLINT','TINYINT') "
                + "and (lower(column_name) like 'is\\_%' escape '\\' or lower(column_name) like 'has\\_%' escape '\\' "
                + "or lower(column_name) like 'can\\_%' escape '\\')");
        assertTrue(fakeBooleans.isEmpty(), "以下列看着是布尔却仍是整数类型：" + fakeBooleans);
    }

    @Test
    @DisplayName("时间：140 张表带 game_second（其余表按设计不带）")
    void gameSecondCoverage() throws SQLException {
        assertEquals(140, scalar("select count(distinct table_schema || '.' || table_name) from information_schema.columns "
                + "where lower(table_schema) in (" + schemaIn() + ") and lower(column_name) = 'game_second'"),
                "应为 140 张表带 game_second（130 旧结构 + 生活记忆的 10 张）");
        // 审计列成对出现：有 game_second 的表必须有 row_version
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

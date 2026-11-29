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
 * L7-5 守卫：世界库与目录库的表、列注释覆盖率 100%。
 *
 * <p>为什么注释要当契约守：R5 的列注释不是「好看的说明」，它是前端字段说明、IDE 补全与
 * {@code DatabaseStructureValidator} 的注释来源；旧结构 1,816 列里注释覆盖不到一半，症状是
 * 设置页/属性面板出现一堆英文列名。注释是<b>唯一</b>不会被编译器或运行时校验的元数据，
 * 所以必须有测试守着，否则一次 DDL 重生成就能静默把它清空。</p>
 *
 * <p>目录库那 31 张表同样是本次新基线，注释一并不缺——只守世界库会让目录库慢慢退化成"没注释的那一半"。</p>
 *
 * <p>所属模块：test/config（系统底层 schema 治理）</p>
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
    @DisplayName("世界库：146 张表、2,320 列的注释一条不缺")
    void worldComments() {
        assertEquals(146, R5Baseline.scalar(worldUrl(), "select count(*) from information_schema.tables "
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
    @DisplayName("目录库：31 张表的表注释与列注释同样 100%")
    void registryComments() {
        assertEquals(31, R5Baseline.scalar(registryUrl(), "select count(*) from information_schema.tables "
                + "where lower(table_schema) in (" + R5Baseline.schemaIn(R5Baseline.REGISTRY_SCHEMAS) + ") "
                + "and lower(table_name) not like 'flyway%'"), "目录库应为 31 张表");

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

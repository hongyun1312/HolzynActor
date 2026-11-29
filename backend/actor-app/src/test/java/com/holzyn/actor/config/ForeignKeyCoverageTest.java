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
 * L7-3 守卫：外键覆盖面——跨 schema 0 条、库内 FK 集合与计划一致。
 *
 * <p><b>本期实测是 0 条 FK，这是明确决策而不是遗漏</b>（施工图 §3.2 非目标 + §4.3 D3）：
 * 角色引用列本期只收敛到 {@code identity_code}（varchar），真正的外键要等 {@code identity_id}
 * 切列（R6）。此刻若按列名猜着建 FK，指向的 {@code act.identity.id} 在现有数据里根本对不上——
 * 一旦有人导入旧世界就会整库插入失败。所以本守卫守的是三条可判定判据：</p>
 * <ol>
 *   <li>跨 schema 外键 = 0（分段 schema 的前提：删一个 schema 不能牵动另一个域）；</li>
 *   <li>库内外键总数与「计划集合」一致（现在是 0；谁要加 FK，必须同批改这个常量 + 施工图）；</li>
 *   <li>已建外键的命名与指向必须规范（{@code fk_<table>_<ref>}，同 schema）。</li>
 * </ol>
 *
 * <p>所属模块：test/config（系统底层 schema 治理）</p>
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ForeignKeyCoverageTest {

    private static final String DB = "r5_foreign_key";

    /** 计划内的外键条数（R5 为 0：identity_id + FK 是 R6 的前置）。 */
    private static final long PLANNED_WORLD_FKS = 0;

    /** 目录库同样本期不建 FK（它只有 18 张表，且身份/项目关系由应用层保证）。 */
    private static final long PLANNED_REGISTRY_FKS = 0;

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
    @DisplayName("世界库：跨 schema 外键 0 条，总数与计划一致")
    void worldForeignKeysMatchPlan() {
        String in = R5Baseline.schemaIn(R5Baseline.WORLD_SCHEMAS);
        long total = R5Baseline.scalar(worldUrl(), "select count(*) from information_schema.table_constraints "
                + "where lower(table_schema) in (" + in + ") and constraint_type = 'FOREIGN KEY'");
        assertEquals(PLANNED_WORLD_FKS, total,
                "世界库外键数与计划不一致：加 FK 必须同批更新本守卫、施工图 §3.2/§4.3 与验收报告");

        List<String> crossSchema = R5Baseline.rows(worldUrl(),
                "select distinct kcu.table_schema || '.' || kcu.table_name || ' → ' || ccu.table_schema "
                        + "from information_schema.table_constraints tc "
                        + "join information_schema.key_column_usage kcu on kcu.constraint_name = tc.constraint_name "
                        + "  and kcu.table_schema = tc.table_schema "
                        + "join information_schema.constraint_column_usage ccu on ccu.constraint_name = tc.constraint_name "
                        + "  and ccu.table_schema = tc.table_schema "
                        + "where lower(tc.table_schema) in (" + in + ") and tc.constraint_type = 'FOREIGN KEY' "
                        + "and lower(kcu.table_schema) <> lower(ccu.table_schema)");
        assertTrue(crossSchema.isEmpty(), "出现跨 schema 外键（schema 分段就失去意义了）：" + new TreeSet<>(crossSchema));
    }

    @Test
    @DisplayName("目录库：外键 0 条（同计划），且没有跨 schema 指向")
    void registryForeignKeysMatchPlan() {
        long total = R5Baseline.scalar(registryUrl(), "select count(*) from information_schema.table_constraints "
                + "where lower(table_schema) in (" + R5Baseline.schemaIn(R5Baseline.REGISTRY_SCHEMAS) + ") "
                + "and constraint_type = 'FOREIGN KEY'");
        assertEquals(PLANNED_REGISTRY_FKS, total, "目录库外键数与计划不一致");
    }

    @Test
    @DisplayName("已建外键的命名与指向必须规范（fk_<table>_<ref>）")
    void foreignKeyNamingIsNormalized() {
        List<String> badNames = R5Baseline.rows(worldUrl(),
                "select lower(constraint_name) from information_schema.table_constraints where lower(table_schema) in ("
                        + R5Baseline.schemaIn(R5Baseline.WORLD_SCHEMAS) + ") and constraint_type = 'FOREIGN KEY' "
                        + "and lower(constraint_name) not like 'fk\\_%' escape '\\'");
        assertTrue(badNames.isEmpty(), "外键命名必须 fk_<table>_<ref>：" + new TreeSet<>(badNames));
    }
}

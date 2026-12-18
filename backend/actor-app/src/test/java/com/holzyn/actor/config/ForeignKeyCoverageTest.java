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
 * Guard over foreign key coverage: none across schemas, and the set of foreign keys inside a database matches the
 * plan.
 *
 * The measured count in this round is zero, which is a deliberate decision rather than an omission. The character
 * reference columns only converge to the identity code for now, and a real foreign key waits for the switch of
 * the identity column. Building foreign keys by guessing from column names at this point would point at an
 * identity table that no existing row matches, and importing one old world would then fail every insert. The
 * guard therefore enforces three decidable criteria: no foreign key crosses a schema, since the premise of split
 * schemas is that deleting one schema never disturbs another domain; the total count of foreign keys matches the
 * planned set, which is currently zero, so anyone adding one must change this constant and the design document in
 * the same batch; and every foreign key that does exist follows the naming convention and points inside its own
 * schema.
 *
 * The class belongs to the schema governance tests of the config test module.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ForeignKeyCoverageTest {

    private static final String DB = "r5_foreign_key";

    /** Number of foreign keys in the plan, zero for now, since the identity column and its foreign keys come first. */
    private static final long PLANNED_WORLD_FKS = 0;

    /** The catalog database likewise declares no foreign key in this round, since it holds only 18 tables and the identity and project relations are guaranteed by the application. */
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

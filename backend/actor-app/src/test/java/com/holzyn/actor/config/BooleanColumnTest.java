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
 * Guard over the boolean semantic columns of the world database.
 *
 * The rule is kept rather than fixed once because a partial rollback along this chain never raises an error:
 * the schema uses real {@code boolean} columns while the Java side keeps the 0/1 semantics through a converter,
 * so an integer column would still accept writes and only later let dirty values (2, -1, null) break queries
 * that filter on flags.
 *
 * Two layers: the total number of boolean columns must match, and no column shaped like a flag
 * ({@code is_}, {@code has_}, {@code can_}) may be left as an integer.
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class BooleanColumnTest {

    private static final String DB = "r5_boolean";

    /** Boolean columns after the companion shadow table was removed. */
    private static final long EXPECTED_BOOLEAN_COLUMNS = 52;

    private static String url() {
        return R5Baseline.worldUrl(DB);
    }

    @BeforeAll
    void migrate() {
        R5Baseline.migrateWorld(DB);
    }

    @Test
    @DisplayName("全库恰好 52 个 BOOLEAN 列")
    void totalBooleanColumnCount() {
        assertEquals(EXPECTED_BOOLEAN_COLUMNS, R5Baseline.scalar(url(),
                "select count(*) from information_schema.columns "
                        + "where lower(table_schema) in (" + R5Baseline.schemaIn(R5Baseline.WORLD_SCHEMAS) + ") "
                        + "and lower(table_name) not like 'flyway%' and data_type = 'BOOLEAN'"),
                "布尔列总数应为 " + EXPECTED_BOOLEAN_COLUMNS
                        + "（移除陪伴影子表的两列后的口径）");
    }

    @Test
    @DisplayName("反向：is_/has_/can_ 形态的列不得残留在整数类型上")
    void noFakeBooleansLeftAsIntegers() {
        List<String> left = R5Baseline.rows(url(), "select table_schema || '.' || table_name || '.' || column_name "
                + "from information_schema.columns where lower(table_schema) in ("
                + R5Baseline.schemaIn(R5Baseline.WORLD_SCHEMAS) + ") "
                + "and data_type in ('INTEGER','BIGINT','SMALLINT','TINYINT') "
                + "and (lower(column_name) like 'is\\_%' escape '\\' or lower(column_name) like 'has\\_%' escape '\\' "
                + "or lower(column_name) like 'can\\_%' escape '\\')");
        assertTrue(left.isEmpty(), "以下列看着是布尔却仍是整数类型：" + new TreeSet<>(left));
    }
}

package com.holzyn.actor.app.common;

import com.holzyn.actor.app.common.DatabaseStructureValidator.ExpectedColumn;
import com.holzyn.actor.app.common.DatabaseStructureValidator.ExpectedTable;
import com.holzyn.actor.app.common.DatabaseStructureValidator.Repair;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import javax.sql.DataSource;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit test of the database structure validator.
 * It covers the loop of validating the structure, computing differences, applying repairs, and checking again.
 * An in-memory H2 schema is created first and synthetic expected structures are built: a matching table, a
 * table missing a column, and a missing table. The test asserts that the diff produces the right repairs and
 * that the re-check passes after the repairs run as ALTER or CREATE, and it also verifies reading of the
 * information schema under H2 in MySQL compatibility mode.
 */
class DatabaseStructureValidatorTest {

    private DataSource dataSource;
    private DatabaseStructureValidator validator;

    @BeforeEach
    void setUp() {
        dataSource = new DriverManagerDataSource("jdbc:h2:mem:structtest;MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
                "sa", "");
        // The expected schema is normally read from Hibernate metadata, which the context smoke test covers, so
        // the session factory is mocked here to avoid that dependency.
        validator = new DatabaseStructureValidator(dataSource, Mockito.mock(SessionFactory.class));
    }

    @AfterEach
    void tearDown() {
        // Release the in-memory database.
    }

    /** Helper that builds an expected table structure. */
    private static ExpectedTable table(String name, String[][] cols, List<String> pk) {
        LinkedHashMap<String, ExpectedColumn> m = new LinkedHashMap<>();
        for (String[] c : cols) {
            m.put(c[0].toLowerCase(), new ExpectedColumn(c[0], c[1], Boolean.parseBoolean(c[2])));
        }
        return new ExpectedTable(name, m, pk);
    }

    /**
     * A matching table, where expected and actual agree, yields no repair.
     */
    @Test
    void diffMatchesWhenIdentical() {
        try (var conn = dataSource.getConnection(); var st = conn.createStatement()) {
            st.execute("CREATE TABLE actor_test_match (id bigint NOT NULL, name varchar(255), PRIMARY KEY (id))");
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        Map<String, ExpectedTable> expected = Map.of("public.actor_test_match",
                table("public.actor_test_match",
                        new String[][]{{"id", "bigint", "false"}, {"name", "varchar(255)", "true"}},
                        List.of("id")));

        Map<String, Set<String>> actual = validator.loadActualColumns();
        List<Repair> repairs = validator.diff(expected, actual);

        assertTrue(repairs.isEmpty(), "结构一致应无修复项");
    }

    /**
     * A table missing a column, where the column is expected but absent, yields an ALTER TABLE ADD COLUMN repair.
     */
    @Test
    void diffFindsMissingColumn() {
        try (var conn = dataSource.getConnection(); var st = conn.createStatement()) {
            st.execute("CREATE TABLE actor_test_col (id bigint NOT NULL, PRIMARY KEY (id))");
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        Map<String, ExpectedTable> expected = Map.of("public.actor_test_col",
                table("public.actor_test_col",
                        new String[][]{{"id", "bigint", "false"}, {"note", "varchar(255)", "true"}},
                        List.of("id")));

        List<Repair> repairs = validator.diff(expected, validator.loadActualColumns());

        assertEquals(1, repairs.size());
        Repair r = repairs.get(0);
        assertEquals("column", r.type());
        assertEquals("public.actor_test_col", r.table());
        assertEquals("note", r.column());
        assertTrue(r.ddl().contains("ADD COLUMN note varchar(255)"), "DDL 应含补列语句");
    }

    /**
     * A missing table, expected but absent, yields a CREATE TABLE repair including columns and primary key.
     */
    @Test
    void diffFindsMissingTable() {
        Map<String, ExpectedTable> expected = Map.of("public.actor_test_tbl",
                table("public.actor_test_tbl",
                        new String[][]{{"id", "bigint", "false"}, {"label", "varchar(64)", "true"}},
                        List.of("id")));

        List<Repair> repairs = validator.diff(expected, validator.loadActualColumns());

        assertEquals(1, repairs.size());
        Repair r = repairs.get(0);
        assertEquals("table", r.type());
        assertEquals("public.actor_test_tbl", r.table());
        assertTrue(r.ddl().startsWith("CREATE TABLE public.actor_test_tbl ("), "DDL 应为 CREATE TABLE");
        assertTrue(r.ddl().contains("PRIMARY KEY (id)"), "DDL 应含主键");
    }

    /**
     * Repair loop: a missing column and a missing table are repaired, and the re-check passes afterwards.
     */
    @Test
    void repairThenRevalidatePasses() {
        try (var conn = dataSource.getConnection(); var st = conn.createStatement()) {
            st.execute("CREATE TABLE actor_test_rep (id bigint NOT NULL, PRIMARY KEY (id))");
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        Map<String, ExpectedTable> expected = new LinkedHashMap<>();
        expected.put("public.actor_test_rep", table("public.actor_test_rep",
                new String[][]{{"id", "bigint", "false"}, {"extra", "varchar(100)", "true"}}, List.of("id")));
        expected.put("public.actor_test_new", table("public.actor_test_new",
                new String[][]{{"id", "bigint", "false"}, {"val", "integer", "true"}}, List.of("id")));

        List<Repair> repairs = validator.diff(expected, validator.loadActualColumns());
        assertEquals(2, repairs.size(), "应发现缺列 + 缺失表共 2 处");
        int fixed = validator.applyRepairs(repairs);
        assertEquals(2, fixed, "应成功修复 2 处");

        List<Repair> remaining = validator.diff(expected, validator.loadActualColumns());
        assertTrue(remaining.isEmpty(), "修复后复检应通过");
    }

    /**
     * An extra table or column produces no repair, since it only reaches the INFO path and never the diff.
     */
    @Test
    void diffIgnoresObsoleteTablesAndColumns() {
        try (var conn = dataSource.getConnection(); var st = conn.createStatement()) {
            st.execute("CREATE TABLE actor_test_obs (id bigint NOT NULL, old_col varchar(10), PRIMARY KEY (id))");
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        Map<String, ExpectedTable> expected = Map.of("public.actor_test_obs",
                table("public.actor_test_obs", new String[][]{{"id", "bigint", "false"}}, List.of("id")));

        List<Repair> repairs = validator.diff(expected, validator.loadActualColumns());

        assertTrue(repairs.isEmpty(), "多余列不应触发修复");
    }

    /**
     * Parsing of create table statements must recognise letter case, an if not exists clause, and both quoted
     * and unquoted names, and must not mistake an alter table or a comment on table for a create table.
     */
    @Test
    void parseCreateTablesHandlesCommonForms() {
        String sql = "-- sys 基线\nCREATE TABLE sys.project (\n    id bigint\n);\n"
                + "create table if not exists \"ops\".\"dev_audit\" (id bigint);\n"
                + "create  table  sct.worldgen_workflow (id bigint);\n"
                + "comment on table sys.project is '项目';\n"
                + "alter table sys.project add column note varchar(16);\n";

        Set<String> tables = DatabaseStructureValidator.parseCreateTables(sql);

        assertEquals(Set.of("sys.project", "ops.dev_audit", "sct.worldgen_workflow"), tables);
    }

    /**
     * The migration ledger on the real classpath must be readable: all 20 tables of the catalog database appear
     * in the create table scripts, and the schema metadata and developer audit tables have no entity mapping,
     * which is exactly where the historical false alarms came from.
     */
    @Test
    void loadMigrationTablesReadsClasspathLedger() {
        Set<String> tables = validator.loadMigrationTables();

        assertTrue(tables.size() >= 20, "迁移台账应覆盖目录库 20 张表，实际 " + tables.size() + "：" + tables);
        assertTrue(tables.contains("sys.project"), "台账应含 sys.project");
        assertTrue(tables.contains("sys.schema_meta"), "台账应含 sys.schema_meta");
        assertTrue(tables.contains("ops.dev_audit"), "台账应含 ops.dev_audit");
        assertTrue(!tables.contains("cmp.companion"), "已删除的表不应留在迁移台账里");
    }

    /**
     * Tables declared by migrations are no longer reported when an entity does not map them, which is exactly
     * what produced the screen of false warnings in the startup log.
     */
    @Test
    void classifyTreatsMigrationDeclaredExtrasAsNormal() {
        Map<String, ExpectedTable> expected = Map.of("sys.project",
                table("sys.project", new String[][]{{"id", "bigint", "false"}}, List.of("id")));
        Map<String, Set<String>> actual = new LinkedHashMap<>();
        actual.put("sys.project", new LinkedHashSet<>(List.of("id", "world_status", "init_done")));
        actual.put("sys.schema_meta", new LinkedHashSet<>(List.of("meta_key")));
        Set<String> ledger = Set.of("sys.project", "sys.schema_meta");

        var report = validator.classifyObsolete(expected, actual, ledger);

        assertTrue(report.unknownTables().isEmpty(), "迁移声明过的表不应报来历不明：" + report.unknownTables());
        assertTrue(report.unknownCols().isEmpty(), "迁移声明过的表，未映射列应视为正常：" + report.unknownCols());
        assertEquals(2, report.migrationOwnedCols(), "应统计到 2 处迁移维护列");
        assertEquals(List.of("sys.schema_meta"), report.migrationOwnedTables());
    }

    /**
     * A table that exists in the catalog list but no migration declares must be reported as of unknown origin,
     * since it may be a leftover of an earlier automatic schema update.
     */
    @Test
    void classifyReportsTableWithoutMigrationDeclaration() {
        Map<String, ExpectedTable> expected = Map.of("sys.project",
                table("sys.project", new String[][]{{"id", "bigint", "false"}}, List.of("id")));
        Map<String, Set<String>> actual = new LinkedHashMap<>();
        actual.put("sys.project", new LinkedHashSet<>(List.of("id", "mystery_col")));
        actual.put("ops.dev_audit", new LinkedHashSet<>(List.of("id")));

        var report = validator.classifyObsolete(expected, actual, Set.of());

        assertEquals(List.of("ops.dev_audit"), report.unknownTables(), "无迁移声明的表应报来历不明");
        assertEquals(List.of("mystery_col"), report.unknownCols().get("sys.project"), "无迁移声明的表列应报来历不明");
        assertEquals(0, report.migrationOwnedCols());
    }
}

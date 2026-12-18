package com.holzyn.actor.app.config;

import com.holzyn.actor.domain.worldstore.LegacyBaselineGuard;
import com.holzyn.actor.domain.worldstore.WorldSchemas;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Guard over the rejection of databases created by the retired V1100+/V2000+ chain.
 *
 * The decision matters because the two failure modes are silent: a legacy database that reaches Flyway
 * either fails checksum validation for a script nobody has any more, or records the new V1 on top of an old
 * history, which leaves the schema half migrated. The guard must therefore reject before Flyway runs, accept a
 * database that already has V1, and leave an empty database alone.
 */
class LegacyBaselineGuardTest {

    private static final String PARAMS =
            ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;CASE_INSENSITIVE_IDENTIFIERS=TRUE;DB_CLOSE_DELAY=-1";

    private static final String DB_LABEL = "D:/tmp/world.mv.db";
    private static final String RESET_HINT = "删除该世界目录";

    @Test
    @DisplayName("旧号段（V2000）历史 → 拒绝，消息含库路径、schema 与最高版本")
    void legacyWorldIsRejected() throws SQLException {
        JdbcDataSource ds = database("guard_legacy", "act", "2000");
        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> LegacyBaselineGuard.verify(ds, WorldSchemas.ALL, DB_LABEL, RESET_HINT));
        String message = e.getMessage();
        assertTrue(message.contains(DB_LABEL), "消息必须给出库路径：" + message);
        assertTrue(message.contains("act"), "消息必须给出命中的 schema：" + message);
        assertTrue(message.contains("2000"), "消息必须给出最高版本：" + message);
        assertTrue(message.contains(RESET_HINT), "消息必须给出处置步骤：" + message);
    }

    @Test
    @DisplayName("目录库旧号段（V1105）同样被拒")
    void legacyRegistryIsRejected() throws SQLException {
        JdbcDataSource ds = database("guard_legacy_registry", "sys", "1105");
        assertThrows(IllegalStateException.class,
                () -> LegacyBaselineGuard.verify(ds, List.of("sys", "ops"), DB_LABEL, RESET_HINT));
    }

    @Test
    @DisplayName("已有 V1 历史 → 放行（重复启动必须幂等）")
    void v1DatabaseIsAccepted() throws SQLException {
        JdbcDataSource ds = database("guard_v1", "act", "1");
        assertDoesNotThrow(() -> LegacyBaselineGuard.verify(ds, WorldSchemas.ALL, DB_LABEL, RESET_HINT));
    }

    @Test
    @DisplayName("没有历史表 → 放行（空库由 Flyway 正常建）")
    void emptyDatabaseIsAccepted() throws SQLException {
        JdbcDataSource ds = new JdbcDataSource();
        ds.setURL("jdbc:h2:mem:guard_empty" + PARAMS);
        ds.setUser("sa");
        ds.setPassword("");
        assertDoesNotThrow(() -> LegacyBaselineGuard.verify(ds, WorldSchemas.ALL, DB_LABEL, RESET_HINT));
    }

    @Test
    @DisplayName("V2..V99 的增量 → 交给 Flyway 判定，不在这里拒绝")
    void smallVersionsAreNotTreatedAsLegacy() throws SQLException {
        JdbcDataSource ds = database("guard_small", "act", "2");
        assertDoesNotThrow(() -> LegacyBaselineGuard.verify(ds, WorldSchemas.ALL, DB_LABEL, RESET_HINT));
    }

    /** Builds an in-memory database whose catalog database holds one schema with a single history row. */
    private static JdbcDataSource database(String name, String schema, String version) throws SQLException {
        String url = "jdbc:h2:mem:" + name + PARAMS;
        try (Connection c = DriverManager.getConnection(url, "sa", "");
             Statement st = c.createStatement()) {
            st.execute("create schema if not exists " + schema);
            st.execute("create table " + schema + ".flyway_history_" + schema + " ("
                    + "installed_rank int not null, version varchar(50), description varchar(200),"
                    + "type varchar(20), script varchar(1000), checksum int, installed_by varchar(100),"
                    + "installed_on timestamp, execution_time int, success boolean)");
            st.execute("insert into " + schema + ".flyway_history_" + schema
                    + " (installed_rank, version, description, type, script, success)"
                    + " values (1, '" + version + "', 'baseline', 'SQL', 'V" + version + "__baseline.sql', true)");
        }
        JdbcDataSource ds = new JdbcDataSource();
        ds.setURL(url);
        ds.setUser("sa");
        ds.setPassword("");
        return ds;
    }
}

package com.holzyn.actor.app.config;

import org.flywaydb.core.Flyway;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/**
 * Shared fixture of the data guards: it really runs the generated baseline into H2 and lets each guard query the
 * result.
 *
 * The guards run against a migrated database rather than parsing the SQL text, because text parsing only proves what
 * a file says and never that H2 accepts the DDL, since reserved words, type widths, comment syntax, and constraint
 * name conflicts only surface on execution. Every guard therefore follows the same path of creating the database
 * with Flyway and querying the information schema, at the cost of a few seconds of migration per guard class.
 */
final class R5Baseline {

    /** The 10 schemas of the world database, in the same order as the production schema list. */
    static final List<String> WORLD_SCHEMAS = List.of(
            "act", "eco", "mnd", "ops", "per", "sct", "soc", "spc", "sys", "wld");

    /** The 7 schemas of the catalog database, in the same order as the production schema list. */
    static final List<String> REGISTRY_SCHEMAS = List.of("act", "cmp", "ops", "per", "sct", "soc", "sys");

    private R5Baseline() {
    }

    static String worldUrl(String db) {
        return "jdbc:h2:mem:" + db
                + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;CASE_INSENSITIVE_IDENTIFIERS=TRUE;DB_CLOSE_DELAY=-1";
    }

    static String registryUrl(String db) {
        return "jdbc:h2:mem:" + db + "_registry"
                + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;CASE_INSENSITIVE_IDENTIFIERS=TRUE;DB_CLOSE_DELAY=-1";
    }

    static void migrateWorld(String db) {
        for (String schema : WORLD_SCHEMAS) {
            Flyway.configure().dataSource(worldUrl(db), "sa", "")
                    .locations("classpath:db/migration/world/" + schema)
                    .schemas(schema).defaultSchema(schema)
                    .table("flyway_history_" + schema)
                    .load().migrate();
        }
    }

    static void migrateRegistry(String db) {
        for (String schema : REGISTRY_SCHEMAS) {
            Flyway.configure().dataSource(registryUrl(db), "sa", "")
                    .locations("classpath:db/migration/registry/" + schema)
                    .schemas(schema).defaultSchema(schema)
                    .table("flyway_history_" + schema)
                    .load().migrate();
        }
    }

    static String schemaIn(List<String> schemas) {
        return "'" + String.join("','", schemas) + "'";
    }

    static long scalar(String url, String sql) {
        try (Connection c = DriverManager.getConnection(url, "sa", "");
             Statement st = c.createStatement();
             ResultSet rs = st.executeQuery(sql)) {
            rs.next();
            return rs.getLong(1);
        } catch (SQLException e) {
            throw new IllegalStateException("查询失败：" + sql, e);
        }
    }

    static List<String> rows(String url, String sql) {
        List<String> out = new ArrayList<>();
        try (Connection c = DriverManager.getConnection(url, "sa", "");
             Statement st = c.createStatement();
             ResultSet rs = st.executeQuery(sql)) {
            while (rs.next()) {
                out.add(rs.getString(1));
            }
        } catch (SQLException e) {
            throw new IllegalStateException("查询失败：" + sql, e);
        }
        return out;
    }
}

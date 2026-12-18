package com.holzyn.actor.domain.worldstore;

import org.flywaydb.core.Flyway;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import javax.sql.DataSource;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Locale;

/**
 * Support code for the world store tests.
 *
 * It uses {@code DriverManagerDataSource} instead of the H2 {@code JdbcDataSource} because H2 is a runtime
 * dependency here and its classes are not available at test compile time. This implementation needs no H2
 * class and still opens a fresh connection per call, while the in-memory database survives through
 * {@code DB_CLOSE_DELAY=-1}.
 *
 * Module: test/domain/worldstore.
 */
final class WorldStoreTestSupport {

    static final String USER = "sa";

    static final String PASS = "";

    /** Catalog migration root; the constant is expanded to one Flyway instance per schema. */
    static final String REGISTRY = "classpath:db/migration/registry";

    /** World migration root; the constant is expanded to one Flyway instance per schema. */
    static final String WORLD = "classpath:db/migration/world";

    /** Production world schemas, in the same order as {@link WorldSchemas#ALL}. */
    static final List<String> WORLD_SCHEMAS = List.of(
            "act", "eco", "mnd", "ops", "per", "sct", "soc", "spc", "sys", "wld");

    /** Production catalog schemas, in the same order as {@link RegistrySchema#SCHEMAS}. */
    static final List<String> REGISTRY_SCHEMAS = List.of(
            "sys", "ops", "soc", "act", "per", "sct", "cmp");

    private WorldStoreTestSupport() {
    }

    /** In-memory database counter: with DB_CLOSE_DELAY=-1 the same name survives across test methods. */
    private static final java.util.concurrent.atomic.AtomicInteger SEQ = new java.util.concurrent.atomic.AtomicInteger();

    /** In-memory URL with the production parameters, so casing and dialect differences cannot mask a failure. */
    static String memUrl(String name) {
        return "jdbc:h2:mem:" + name + "_" + SEQ.incrementAndGet()
                + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;CASE_INSENSITIVE_IDENTIFIERS=TRUE;DB_CLOSE_DELAY=-1";
    }

    /** Creates an in-memory database, migrates it and returns a one-shot DataSource on it. */
    static DataSource mem(String name, String... locations) {
        String url = memUrl(name);
        migrate(url, locations);
        return new DriverManagerDataSource(url, USER, PASS);
    }

    /**
     * Runs the given locations.
     *
     * A database root is expanded into one Flyway instance per schema, exactly like production: since every
     * schema now has a V1 baseline, a single instance scanning the root would see ten migrations sharing
     * version 1.
     */
    static void migrate(String url, String... locations) {
        for (String location : locations) {
            if (REGISTRY.equals(location)) {
                migrateSchemas(url, REGISTRY, REGISTRY_SCHEMAS);
            } else if (WORLD.equals(location)) {
                migrateSchemas(url, WORLD, WORLD_SCHEMAS);
            } else {
                Flyway.configure().dataSource(url, USER, PASS).locations(location).load().migrate();
            }
        }
    }

    private static void migrateSchemas(String url, String root, List<String> schemas) {
        for (String schema : schemas) {
            Flyway.configure().dataSource(url, USER, PASS)
                    .locations(root + "/" + schema)
                    .schemas(schema)
                    .defaultSchema(schema)
                    .table("flyway_history_" + schema)
                    .load().migrate();
        }
    }

    /** Storage properties for tests: defaults with a small pool. */
    static WorldStoreProperties props(String rootDir) {
        WorldStoreProperties p = new WorldStoreProperties();
        p.setRootDir(rootDir == null ? "" : rootDir);
        p.setPoolSize(2);
        return p;
    }

    /** Path authority rooted at a temporary directory. */
    static WorldPaths paths(Path tmp) {
        return new WorldPaths(props(tmp.resolve("worlds").toString()), tmp.resolve("data").toString());
    }

    static void exec(DataSource ds, String... sqls) {
        try (Connection c = ds.getConnection(); Statement st = c.createStatement()) {
            for (String sql : sqls) {
                st.execute(sql);
            }
        } catch (SQLException e) {
            throw new IllegalStateException("执行失败：" + String.join(" ; ", sqls), e);
        }
    }

    static long count(DataSource ds, String table) {
        return scalar(ds, "select count(*) from " + table);
    }

    /**
     * Number of user tables of a world database across its ten schemas, excluding every
     * {@code flyway_history_*} table.
     *
     * Counting only {@code PUBLIC} would return zero, since no table lives there any more.
     */
    static long worldTableCount(DataSource ds) {
        return scalar(ds, "select count(*) from information_schema.tables "
                + "where lower(table_schema) in ('act','eco','mnd','ops','per','sct','soc','spc','sys','wld') "
                + "and lower(table_name) not like 'flyway%'");
    }

    /** Number of user tables in one schema. */
    static long schemaTableCount(DataSource ds, String schema) {
        return scalar(ds, "select count(*) from information_schema.tables "
                + "where lower(table_schema) = '" + schema.toLowerCase(Locale.ROOT) + "' "
                + "and lower(table_name) not like 'flyway%'");
    }

    static long scalar(DataSource ds, String sql) {
        try (Connection c = ds.getConnection(); Statement st = c.createStatement();
             ResultSet rs = st.executeQuery(sql)) {
            rs.next();
            return rs.getLong(1);
        } catch (SQLException e) {
            throw new IllegalStateException("查询失败：" + sql, e);
        }
    }

    static String text(DataSource ds, String sql) {
        try (Connection c = ds.getConnection(); Statement st = c.createStatement();
             ResultSet rs = st.executeQuery(sql)) {
            return rs.next() ? rs.getString(1) : null;
        } catch (SQLException e) {
            throw new IllegalStateException("查询失败：" + sql, e);
        }
    }
}

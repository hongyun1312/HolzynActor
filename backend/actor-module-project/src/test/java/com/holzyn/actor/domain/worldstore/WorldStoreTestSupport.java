package com.holzyn.actor.domain.worldstore;

import org.flywaydb.core.Flyway;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import javax.sql.DataSource;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * 世界存档存储测试支撑（V1.1.2-beta.1）。
 *
 * <p>只用 {@code DriverManagerDataSource} 而不是 H2 的 {@code JdbcDataSource}：H2 依赖在
 * 本仓库是 runtime scope，测试编译期拿不到它的类；用 Spring 的这个实现既不需要 H2 类，
 * 又保持"每次 getConnection 新开连接"的语义（内存库靠 DB_CLOSE_DELAY=-1 存活）。</p>
 *
 * <p>所属模块：test/domain/worldstore</p>
 */
final class WorldStoreTestSupport {

    static final String USER = "sa";

    static final String PASS = "";

    /**
     * 目录库迁移根（R5 起 6 个 schema 各一份基线，文件自带 {@code create schema}）。
     *
     * <p>测试里用单个 Flyway 跑整根目录即可：每份基线自己 {@code create schema if not exists}，
     * 不像生产那样需要"每 schema 一个历史表"（测试不关心历史表放哪，只关心表建出来）。</p>
     */
    static final String REGISTRY = "classpath:db/migration/registry";

    /** 世界库迁移根（R5 起是 10 个 schema 子目录，每份基线自带 {@code create schema}） */
    static final String WORLD = "classpath:db/migration/world";

    /** 生产世界库的 10 个 schema（顺序与 WorldSchemas.ALL 一致） */
    static final java.util.List<String> WORLD_SCHEMAS = java.util.List.of(
            "act", "eco", "mnd", "ops", "per", "sct", "soc", "spc", "sys", "wld");

    private WorldStoreTestSupport() {
    }

    /** 内存库序号：同名库在 DB_CLOSE_DELAY=-1 下会跨测试方法存活，必须每次唯一 */
    private static final java.util.concurrent.atomic.AtomicInteger SEQ = new java.util.concurrent.atomic.AtomicInteger();

    /** 内存库 URL（与生产同参数，避免大小写/方言差异导致测试假绿） */
    static String memUrl(String name) {
        return "jdbc:h2:mem:" + name + "_" + SEQ.incrementAndGet()
                + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;CASE_INSENSITIVE_IDENTIFIERS=TRUE;DB_CLOSE_DELAY=-1";
    }

    /** 建内存库并跑指定迁移，返回其上的一次性 DataSource */
    static DataSource mem(String name, String... locations) {
        String url = memUrl(name);
        migrate(url, locations);
        return new DriverManagerDataSource(url, USER, PASS);
    }

    static void migrate(String url, String... locations) {
        Flyway.configure().dataSource(url, USER, PASS).locations(locations).load().migrate();
    }

    /** 测试用存储配置（默认值，poolSize 小一点） */
    static WorldStoreProperties props(String rootDir) {
        WorldStoreProperties p = new WorldStoreProperties();
        p.setRootDir(rootDir == null ? "" : rootDir);
        p.setPoolSize(2);
        return p;
    }

    /** 以临时目录为根的路径权威 */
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
     * 世界库的用户表数量（10 个 schema，排除各 schema 的 {@code flyway_history_*}）。
     *
     * <p>不能只数 {@code PUBLIC}：R5 之后世界库一张表都不在 {@code PUBLIC} 里，
     * 旧写法会得到 0 —— 那是"看起来库是空的"假绿/假红。</p>
     */
    static long worldTableCount(DataSource ds) {
        return scalar(ds, "select count(*) from information_schema.tables "
                + "where lower(table_schema) in ('act','eco','mnd','ops','per','sct','soc','spc','sys','wld') "
                + "and lower(table_name) not like 'flyway%'");
    }

    /** 某个 schema 里的用户表数量 */
    static long schemaTableCount(DataSource ds, String schema) {
        return scalar(ds, "select count(*) from information_schema.tables "
                + "where lower(table_schema) = '" + schema.toLowerCase(java.util.Locale.ROOT) + "' "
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

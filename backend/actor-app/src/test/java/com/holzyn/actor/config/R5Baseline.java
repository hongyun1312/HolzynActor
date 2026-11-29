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
 * R5 数据守卫的共用夹具：把生成出来的基线真的跑进 H2，再让各守卫去查。
 *
 * <p>为什么守卫要在「跑过基线的库」上做而不是解析 SQL 文本：文本解析只能证明文件里写了什么，
 * 证明不了 H2 真的接受这堆 DDL（保留字、类型宽度、注释语法、约束名冲突都只有执行时才暴露）。
 * R5 的守卫因此统一走「Flyway 建库 → information_schema 查询」这条路，代价是每个守卫类多花
 * 两三秒迁移时间。</p>
 */
final class R5Baseline {

    /** 世界库 10 个 schema（顺序与 WorldSchemas.ALL 一致）。 */
    static final List<String> WORLD_SCHEMAS = List.of(
            "act", "eco", "mnd", "ops", "per", "sct", "soc", "spc", "sys", "wld");

    /** 目录库 7 个 schema（顺序与 RegistrySchema.SCHEMAS 一致）。 */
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

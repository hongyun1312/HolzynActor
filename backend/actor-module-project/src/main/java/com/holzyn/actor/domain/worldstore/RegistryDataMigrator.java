/*
 * Copyright (c) 2026 HONGYUN
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package com.holzyn.actor.domain.worldstore;

import lombok.extern.slf4j.Slf4j;
import org.flywaydb.core.Flyway;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 目录库一次性重建：旧 {@code PUBLIC.actor_*} → R5 的 6 schema（数据原样保留）。
 *
 * <p>为什么必须"在线搬"而不是"重建即清空"：目录库里是用户的世界列表、账户、模型供应商、
 * 提示词模板、用量账本——清空等于把用户的一切外部配置抹掉。R5 只允许改结构，不允许丢数据。</p>
 *
 * <p>为什么不做成 Flyway 迁移：Flyway SQL 无法表达"旧表在就搬、不在就跳过"，而这段逻辑必须
 * 在**空库首次启动**（没有旧表）和**老用户升级**（有旧表）两种情况下都成立。放成 SQL 要么在
 * 空库上报"表不存在"，要么在升级时被基线跳过。</p>
 *
 * <p>为什么在创建连接池<b>之前</b>执行：搬完就删旧表，任何已经建立的长连接/JPA 会话都可能
 * 拿着旧语句缓存撞上"表已删除"。因此这里自己开一条 JDBC 连接跑完全部工作再交给 Hikari，
 * 备份也发生在任何连接打开之前（H2 文件锁会阻止热拷贝）。</p>
 *
 * <p>搬迁清单来自 {@code db/ledger/mapping.json}——由
 * {@code scripts/dev/arch/gen-r5-baseline.mjs} 与基线同源生成，避免"Java 手写一份表名映射"。</p>
 *
 * <p>所属模块：domain/worldstore（世界存档存储）</p>
 */
@Slf4j
public final class RegistryDataMigrator {

    /** 旧目录库的标志表（只在 V100 时代存在） */
    private static final String LEGACY_MARKER = "actor_project";

    /** 搬迁清单资源（生成物，禁止手改） */
    private static final String MAPPING_RESOURCE = "db/ledger/mapping.json";

    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    private RegistryDataMigrator() {
    }

    /**
     * 确保目录库已是 R5 形态：需要时先备份、建新 schema、把旧表数据搬进新表、删除旧表。
     *
     * @param paths    路径权威（决定库文件与备份目录）
     * @param username 数据库用户名
     * @param password 数据库密码
     *
     * @return 搬迁报告（{@code moved=false} 表示本来就是新库或空库）
     */
    public static Report ensureV2(WorldPaths paths, String username, String password) {
        Path dbFile = paths.registryDbFile();
        if (!Files.isRegularFile(dbFile)) {
            // 新装：建池时 Flyway 直接建出 6 schema，没有数据要搬
            return new Report(false, null, 0, 0, List.of());
        }
        String url = paths.registryDbUrl();
        // 先探一次"是不是旧库"：探测连接用完立刻关，备份必须发生在任何写操作之前
        boolean legacy;
        try (Connection probe = DriverManager.getConnection(url, username, password)) {
            legacy = tableExists(probe, "PUBLIC", LEGACY_MARKER);
        } catch (SQLException e) {
            throw new IllegalStateException("打开目录库失败：" + e.getMessage(), e);
        }
        if (!legacy) {
            return new Report(false, null, 0, 0, List.of());
        }
        Path backup = backup(dbFile);
        log.warn("[world-store] 检测到 R5 之前的目录库，开始在线重建（旧库已备份到 {}）", backup);
        List<TableCopy> copies;
        try (Connection c = DriverManager.getConnection(url, username, password)) {
            migrateSchemas(url, username, password);
            copies = loadMapping();
            long rows = 0;
            List<String> skipped = new ArrayList<>();
            for (TableCopy t : copies) {
                rows += copyTable(c, t, skipped);
            }
            verifyAndResetIdentity(c, copies);
            dropLegacyTables(c, copies);
            log.info("[world-store] 目录库重建完成：表={} 行={} 备份={}", copies.size(), rows, backup);
            return new Report(true, backup, copies.size(), rows, skipped);
        } catch (SQLException e) {
            throw new IllegalStateException("目录库重建失败（旧库仍在，可修复后重试）：" + e.getMessage(), e);
        }
    }

    /** 建 6 个 schema 的基线（与 {@link RegistrySchema} 同一套位置/历史表规则） */
    private static void migrateSchemas(String url, String username, String password) {
        for (String schema : RegistrySchema.SCHEMAS) {
            Flyway.configure()
                    .dataSource(url, username, password)
                    .locations(RegistrySchema.LOCATION + "/" + schema)
                    .schemas(schema)
                    .defaultSchema(schema)
                    .table("flyway_history_" + schema)
                    .baselineOnMigrate(false)
                    .failOnMissingLocations(true)
                    .load()
                    .migrate();
        }
    }

    /**
     * 复制一张表：先清空目标（重跑幂等），再 {@code insert ... select}。
     *
     * <p>布尔列用 {@code case when 1 then true else false} 显式转换：旧库是 {@code integer}、
     * 新库是 {@code boolean}，直接 {@code insert ... select} 会因类型不匹配整表失败。</p>
     */
    private static long copyTable(Connection c, TableCopy table, List<String> skipped) throws SQLException {
        if (!tableExists(c, "PUBLIC", table.oldTable())) {
            skipped.add(table.oldTable() + "（旧库没有该表）");
            return 0;
        }
        List<String> targets = new ArrayList<>();
        List<String> exprs = new ArrayList<>();
        for (ColumnCopy col : table.columns()) {
            if (!columnExists(c, "PUBLIC", table.oldTable(), col.from())) {
                skipped.add(table.oldTable() + "." + col.from() + "（旧库缺列）");
                continue;
            }
            targets.add(col.to());
            if (col.isBoolean()) {
                exprs.add("case when " + col.from() + " = 1 then true else false end");
                continue;
            }
            // 旧库可空、新库 NOT NULL 的列必须兜底：R5 把 game_second 拉齐成 not null default 0，
            // 而旧库里这一列有大量 NULL（当年「没记时间」就是 NULL）。直接搬会整表失败，
            // 兜底值取目标列的 default（没有 default 时按类型给零值），语义与 DDL 默认一致。
            exprs.add(nonNullExpression(c, table.newTable(), col.to(), col.from()));
        }
        if (targets.isEmpty()) {
            return 0;
        }
        String sql = "insert into " + table.newTable()
                + " (" + String.join(", ", targets) + ") select "
                + String.join(", ", exprs) + " from PUBLIC." + table.oldTable();
        try (Statement st = c.createStatement()) {
            st.executeUpdate("delete from " + table.newTable());
            int inserted = st.executeUpdate(sql);
            long expected = count(c, "PUBLIC." + table.oldTable());
            if (inserted != expected) {
                throw new SQLException("搬迁行数不符：" + table.oldTable() + " 期望 " + expected + " 实际 " + inserted);
            }
            return inserted;
        }
    }

    /** 复制后把每张表的 identity 推到 {@code max(id)+1}（显式 id 不会自动推进序列） */
    private static void verifyAndResetIdentity(Connection c, List<TableCopy> copies) throws SQLException {
        for (TableCopy t : copies) {
            if (!columnExists(c, "PUBLIC", t.oldTable(), "id")) {
                continue;
            }
            if (!isIdentityColumn(c, t.newTable(), "id")) {
                continue;
            }
            long max = scalar(c, "select coalesce(max(id), 0) from " + t.newTable());
            try (Statement st = c.createStatement()) {
                st.execute("alter table " + t.newTable() + " alter column id restart with " + (max + 1));
            }
        }
    }

    /** 删除旧表（数据已在新表里且逐表校验过行数） */
    private static void dropLegacyTables(Connection c, List<TableCopy> copies) throws SQLException {
        try (Statement st = c.createStatement()) {
            for (TableCopy t : copies) {
                if (tableExists(c, "PUBLIC", t.oldTable())) {
                    st.execute("drop table PUBLIC." + t.oldTable());
                }
            }
        }
    }

    /** 备份旧库文件（H2 文件锁：必须在任何连接打开前调用） */
    private static Path backup(Path dbFile) {
        Path dir = dbFile.getParent().resolve("backup");
        try {
            Files.createDirectories(dir);
            Path target = dir.resolve("registry-pre-r5-" + LocalDateTime.now().format(TS) + ".mv.db");
            Files.copy(dbFile, target, StandardCopyOption.COPY_ATTRIBUTES);
            return target;
        } catch (IOException e) {
            throw new IllegalStateException("目录库备份失败（未做任何修改）：" + e.getMessage(), e);
        }
    }

    // ------------------------------------------------------------------ 元数据与清单

    private static boolean tableExists(Connection c, String schema, String table) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "select 1 from information_schema.tables where upper(table_schema) = ? and lower(table_name) = ?")) {
            ps.setString(1, schema.toUpperCase(Locale.ROOT));
            ps.setString(2, table.toLowerCase(Locale.ROOT));
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    private static boolean columnExists(Connection c, String schema, String table, String column) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "select 1 from information_schema.columns where upper(table_schema) = ? "
                        + "and lower(table_name) = ? and lower(column_name) = ?")) {
            ps.setString(1, schema.toUpperCase(Locale.ROOT));
            ps.setString(2, table.toLowerCase(Locale.ROOT));
            ps.setString(3, column.toLowerCase(Locale.ROOT));
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    private static boolean isIdentityColumn(Connection c, String qualifiedTable, String column) throws SQLException {
        int dot = qualifiedTable.indexOf('.');
        String schema = dot > 0 ? qualifiedTable.substring(0, dot) : "PUBLIC";
        String table = dot > 0 ? qualifiedTable.substring(dot + 1) : qualifiedTable;
        try (PreparedStatement ps = c.prepareStatement(
                "select is_identity from information_schema.columns where upper(table_schema) = ? "
                        + "and lower(table_name) = ? and lower(column_name) = ?")) {
            ps.setString(1, schema.toUpperCase(Locale.ROOT));
            ps.setString(2, table.toLowerCase(Locale.ROOT));
            ps.setString(3, column.toLowerCase(Locale.ROOT));
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && "YES".equalsIgnoreCase(rs.getString(1));
            }
        }
    }

    /**
     * 把「旧库可空列」包成新库 NOT NULL 列能接受的表达式。
     *
     * <p>为什么需要它：R5 把 {@code game_second} 拉齐成 {@code not null default 0}，而旧库里这一列
     * 有大量 {@code NULL}（当年「没记时间」就写 NULL）。直接 {@code insert ... select} 会在第一张表
     * 就报 {@code NULL not allowed for column}，整库搬不动。兜底值优先取目标列的 {@code default}
     * （语义与 DDL 完全一致），没有 default 时按类型给零值。</p>
     */
    private static String nonNullExpression(Connection c, String qualifiedTable, String column, String source)
            throws SQLException {
        int dot = qualifiedTable.indexOf('.');
        String schema = dot > 0 ? qualifiedTable.substring(0, dot) : "PUBLIC";
        String table = dot > 0 ? qualifiedTable.substring(dot + 1) : qualifiedTable;
        String nullable = null;
        String defaultValue = null;
        String dataType = null;
        try (PreparedStatement ps = c.prepareStatement(
                "select is_nullable, column_default, data_type from information_schema.columns "
                        + "where upper(table_schema) = ? and lower(table_name) = ? and lower(column_name) = ?")) {
            ps.setString(1, schema.toUpperCase(Locale.ROOT));
            ps.setString(2, table.toLowerCase(Locale.ROOT));
            ps.setString(3, column.toLowerCase(Locale.ROOT));
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    nullable = rs.getString(1);
                    defaultValue = rs.getString(2);
                    dataType = rs.getString(3);
                }
            }
        }
        if (nullable == null || "YES".equalsIgnoreCase(nullable)) {
            return source;
        }
        String fallback = defaultValue != null && !defaultValue.isBlank()
                ? defaultValue
                : fallbackFor(dataType);
        return "coalesce(" + source + ", " + fallback + ")";
    }

    /** 没有 default 时的类型兜底值 */
    private static String fallbackFor(String dataType) {
        String type = dataType == null ? "" : dataType.toUpperCase(Locale.ROOT);
        if (type.contains("INT") || type.contains("DECIMAL") || type.contains("NUMERIC")
                || type.contains("DOUBLE") || type.contains("REAL")) {
            return "0";
        }
        if (type.contains("BOOL")) {
            return "false";
        }
        if (type.contains("TIME") || type.contains("DATE")) {
            return "current_timestamp";
        }
        return "''";
    }

    private static long count(Connection c, String qualifiedTable) throws SQLException {
        return scalar(c, "select count(*) from " + qualifiedTable);
    }

    private static long scalar(Connection c, String sql) throws SQLException {
        try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            rs.next();
            return rs.getLong(1);
        }
    }

    /** 读搬迁清单（生成物）：{@code {tables:[{oldTable,newTable,columns:[{from,to,boolean}]}]}} */
    @SuppressWarnings("unchecked")
    private static List<TableCopy> loadMapping() {
        try (InputStream in = RegistryDataMigrator.class.getClassLoader().getResourceAsStream(MAPPING_RESOURCE)) {
            if (in == null) {
                throw new IllegalStateException("缺少目录库搬迁清单：" + MAPPING_RESOURCE);
            }
            tools.jackson.databind.JsonNode root = new tools.jackson.databind.ObjectMapper().readTree(in);
            List<TableCopy> out = new ArrayList<>();
            for (tools.jackson.databind.JsonNode t : root.get("tables")) {
                List<ColumnCopy> cols = new ArrayList<>();
                for (tools.jackson.databind.JsonNode col : t.get("columns")) {
                    cols.add(new ColumnCopy(col.get("from").asString(), col.get("to").asString(),
                            col.get("boolean").asBoolean()));
                }
                out.add(new TableCopy(t.get("oldTable").asString(), t.get("newTable").asString(), cols));
            }
            return out;
        } catch (IOException e) {
            throw new IllegalStateException("读取目录库搬迁清单失败：" + e.getMessage(), e);
        }
    }

    /** 一张表的搬迁计划 */
    private record TableCopy(String oldTable, String newTable, List<ColumnCopy> columns) {
    }

    /** 一列的搬迁规则（{@code boolean=true} 表示旧 integer 0/1 → 新 boolean） */
    private record ColumnCopy(String from, String to, boolean isBoolean) {
    }

    /**
     * 重建报告。
     *
     * @param moved   是否真的搬了数据
     * @param backup  备份文件路径（未搬迁时为 null）
     * @param tables  搬迁表数
     * @param rows    搬迁总行数
     * @param skipped 跳过的表/列（旧库缺表或缺列，需人工确认）
     */
    public record Report(boolean moved, Path backup, int tables, long rows, List<String> skipped) {
    }
}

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

package com.holzyn.actor.app.common;

import com.holzyn.actor.domain.worldstore.RegistryTables;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.hibernate.SessionFactory;
import org.hibernate.metamodel.MappingMetamodel;
import org.hibernate.metamodel.mapping.AttributeMapping;
import org.hibernate.metamodel.mapping.JdbcMapping;
import org.hibernate.metamodel.mapping.SelectableConsumer;
import org.hibernate.metamodel.mapping.SelectableMapping;
import org.hibernate.persister.entity.EntityPersister;
import org.hibernate.type.descriptor.jdbc.JdbcType;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.core.io.support.ResourcePatternResolver;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 数据库结构校验器（轮，用户需求：校验数据库结构是否符合最新结构，
 * 不符合则修改、符合则不作修改，并输出日志）。
 * <p>职责：应用启动时（Hibernate ddl-auto=update 已建表之后）把<b>当前数据库实际结构</b>
 * 与<b>最新实体映射结构</b>（Hibernate 运行时映射元模型 {@code MappingMetamodel} = 权威「最新结构」）比对：</p>
 * <ul>
 * <li><b>符合</b>：输出 {@code [数据库] 结构校验通过：N 张实体表结构与最新版本一致，无需修改}；</li>
 * <li><b>不符合</b>：输出差异清单（缺失表 / 缺失列），并<b>自动修复</b>——
 * 缺失列执行 {@code ALTER TABLE ... ADD COLUMN}（列类型取 Hibernate 方言 SQL 类型）、
 * 缺失表执行 {@code CREATE TABLE}（列 + 主键取自实体映射），修复后<b>复检</b>并输出结果；</li>
 * <li><b>多余表/列</b>：不删除，也不当成异常——判定口径是<b>迁移脚本台账</b>：凡是
 * {@code db/migration/registry} 下 {@code create table schema.table} 声明过的表，它的列归 Flyway
 * 与原生 SQL 所有（实体本来就只映射其中一部分，例如 {@code sys.project} 的 init/world_status 等列），
 * 一律不提示；只有「既没有实体映射、也没有任何迁移脚本声明过」的表或列才 WARN（那才是来历不明的遗留）。
 * 详细清单走 DEBUG，默认不刷屏。</li>
 * <li><b>失败</b>：WARN 且<b>不阻断启动</b>（幂等，下次启动重试，对齐 OldCrowdTableCleaner 语义）。</li>
 * </ul>
 * <p>实际结构经 JDBC {@code information_schema} 读取（H2 MODE=MySQL 与远程 MySQL 均兼容）；
 * 期望结构经 {@code SessionFactory.getMetamodel()}（Hibernate 7.4 运行时映射元模型）读取，
 * 读取失败时降级跳过（WARN），不影响启动。</p>
 */
@Slf4j
@Component
@Order(2)
@RequiredArgsConstructor
public class DatabaseStructureValidator implements ApplicationRunner {

    private final DataSource dataSource;
    private final SessionFactory sessionFactory;

    /**
     * 迁移脚本里「建表」语句的匹配式：{@code create table [if not exists] schema.table}。
     *
     * <p>只认行首的建表语句：本仓库的基线脚本一字不折行地写在一条语句里（{@code create table sys.project (}），
     * 表名必在首行；{@code alter table ... add column} 不需要单独解析——列归属跟着表走。</p>
     */
    private static final Pattern CREATE_TABLE = Pattern.compile(
            "(?i)^\\s*create\\s+table\\s+(?:if\\s+not\\s+exists\\s+)?\"?([a-z0-9_$]+)\"?\\s*\\.\\s*\"?([a-z0-9_$]+)");

    /** 目录库迁移脚本位置（世界库由各自 Flyway 管，不参与目录库校验） */
    private static final String REGISTRY_MIGRATION_PATTERN = "classpath*:db/migration/registry/**/*.sql";

    /** classpath 扫描器（jar 内资源与展开目录都适用） */
    private static final ResourcePatternResolver RESOLVER = new PathMatchingResourcePatternResolver();

    /**
     * 期望的表结构（实体映射 = 最新版本权威来源）。
     *
     * @param name 表名
     *
     * @param columns 期望列（列名 → 列定义[类型/nullable]）
     *
     * @param pk 主键列名（有序；仅用于缺失表 CREATE TABLE）
     */
    record ExpectedTable(String name, LinkedHashMap<String, ExpectedColumn> columns, List<String> pk) {
    }

    /**
     * 期望列定义。
     *
     * @param name 列名
     *
     * @param sqlType Hibernate 方言 SQL 类型（如 varchar(255)/bigint/timestamp(6)）
     *
     * @param nullable 是否可空（仅修复 ALTER 时附加 NOT NULL）
     */
    record ExpectedColumn(String name, String sqlType, boolean nullable) {
    }

    /** 项（缺失列/缺失表统一描述，便于日志与执行） */
    record Repair(String type, String table, String column, String sqlType, String ddl) {
    }

    /**
     * 启动时校验并（必要时）修复数据库结构。
     *
     * @param args 启动参数（未使用）
     */
    @Override
    public void run(ApplicationArguments args) {
        try {
            Map<String, ExpectedTable> expected = loadExpectedSchema();
            if (expected == null || expected.isEmpty()) {
                log.warn("[数据库] 结构校验跳过：未能读取实体映射元数据（不影响启动）");
                return;
            }
            Map<String, Set<String>> actual = loadActualColumns();
            Set<String> migrationTables = loadMigrationTables();
            log.debug("[数据库] 迁移脚本台账：{} 张表归 Flyway 维护", migrationTables.size());
            List<Repair> repairs = diff(expected, actual);
            if (repairs.isEmpty()) {
                log.info("[数据库] 结构校验通过：{} 张实体表结构与最新版本一致，无需修改", expected.size());
                logObsolete(expected, actual, migrationTables);
                return;
            }
            // 存在差异 → 输出差异并自动修复
            log.warn("[数据库] 结构校验发现差异 {} 处（缺失表 {} 张 / 缺失列 {} 处），开始自动修复...",
                    repairs.size(),
                    repairs.stream().filter(r -> "table".equals(r.type())).count(),
                    repairs.stream().filter(r -> "column".equals(r.type())).count());
            for (Repair r : repairs) {
                log.warn("[数据库]   差异：{} {}", r.type().equals("table") ? "缺失表" : "缺失列",
                        r.type().equals("table") ? r.table() : (r.table() + "." + r.column()));
            }
            int fixed = applyRepairs(repairs);
            // 后复检：重新读取实际结构，确认差异已消除
            Map<String, Set<String>> actualAfter = loadActualColumns();
            List<Repair> remaining = diff(expected, actualAfter);
            if (remaining.isEmpty()) {
                log.info("[数据库] 结构校验完成：已修复 {} 处差异，复检通过（数据库结构已与最新版本一致）", fixed);
            } else {
                log.warn("[数据库] 结构校验完成：修复 {} 处差异，仍有 {} 处未能自动修复（{}），请人工检查",
                        fixed, remaining.size(),
                        remaining.stream().map(r -> r.type().equals("table") ? r.table()
                                : r.table() + "." + r.column()).reduce((a, b) -> a + "," + b).orElse("-"));
            }
            logObsolete(expected, actualAfter, migrationTables);
        } catch (Exception e) {
            // 校验失败不阻断启动（幂等，下次启动重试）
            log.warn("[数据库] 结构校验失败（不影响启动，下次启动重试）: {}", e.getMessage());
        }
    }

    /**
     * 读取期望结构：Hibernate 运行时映射元模型（{@code SessionFactory.getMetamodel()} →
     * {@code MappingMetamodel.forEachEntityDescriptor} → 实体持久化描述符：
     * 表名 + 主键列 + 全部属性列（经 {@code forEachSelectable} 取 SelectableMapping 列名与 JDBC 类型码）。
     * <p>注：Hibernate 7.4 不支持 {@code unwrap(MetadataImplementor.class)}（运行时返回
     * "cannot unwrap EntityManagerFactory as MetadataImplementor"），故改走公开的运行时映射元模型。</p>
     *
     * @return 表名（小写） → 期望表结构；元数据不可用时返回空 Map
     */
    Map<String, ExpectedTable> loadExpectedSchema() {
        // SessionFactory 接口 getMetamodel() 编译期返回 jakarta Metamodel；Hibernate 实现运行时即
        // MappingMetamodel（公开 API），显式转型后走 forEachEntityDescriptor
        MappingMetamodel metamodel = (MappingMetamodel) sessionFactory.getMetamodel();
        if (metamodel == null) {
            return Collections.emptyMap();
        }
        Map<String, ExpectedTable> result = new LinkedHashMap<>();
        metamodel.forEachEntityDescriptor(persister -> {
            String tableName = persister.getTableName();
            if (tableName == null || tableName.isBlank()) {
                return;
            }
            LinkedHashMap<String, ExpectedColumn> cols = new LinkedHashMap<>();
            List<String> pk = new ArrayList<>();
            // 主键列（根表）
            for (String idCol : persister.getIdentifierColumnNames()) {
                pk.add(idCol);
                cols.putIfAbsent(idCol.toLowerCase(), new ExpectedColumn(idCol, null, false));
            }
            // 属性列（仅归属根表；经 SelectableMapping 取列名 + JDBC 类型码供修复）
            SelectableConsumer collect = (index, selectable) -> {
                if (selectable.isFormula()) {
                    return;
                }
                String colName = selectable.getSelectableName();
                if (colName == null || colName.isBlank()) {
                    return;
                }
                cols.putIfAbsent(colName.toLowerCase(),
                        new ExpectedColumn(colName, resolveSqlType(selectable), true));
            };
            persister.forEachAttributeMapping(attr -> {
                String containing = attr.getContainingTableExpression();
                if (containing != null && !containing.equalsIgnoreCase(tableName)) {
                    return; // 次级表（本仓库无 @SecondaryTable，防御性跳过）
                }
                attr.forEachSelectable(collect);
            });
            result.put(tableName.toLowerCase(), new ExpectedTable(tableName, cols, pk));
        });
        // V1.1.2-beta.1 分档：113 个实体里只有 16 张属于目录库，另外 97 张是世界库专属表
        // （世界库有它自己的 113 张基线，由 WorldDataSourceFactory 的 Flyway 建）。
        // 不过滤的话，切到目录库后这里会把 97 张世界表当成"缺失表"CREATE 进目录库——
        // 两个库一旦混杂，分档的全部收益（独立备份/搬运/故障隔离）当场归零。
        int mapped = result.size();
        result.keySet().retainAll(RegistryTables.SET);
        if (mapped != result.size()) {
            log.info("[数据库] 分档校验口径：只校验目录库 {} 张表（跳过世界库专属 {} 张，由世界库 Flyway 负责）",
                    result.size(), mapped - result.size());
        }
        return result;
    }

    /**
     * 解析列 SQL 类型：从 SelectableMapping 的 JDBC 类型码映射 H2/MySQL 通用类型（修复 DDL 用）。
     *
     * @param selectable 可选项映射
     *
     * @return 可执行的 SQL 类型串（永不为 null；映射失败回退 varchar(255)）
     */
    private static String resolveSqlType(SelectableMapping selectable) {
        try {
            JdbcMapping jm = selectable.getJdbcMapping();
            if (jm != null) {
                JdbcType jdbcType = jm.getJdbcType();
                if (jdbcType != null) {
                    String mapped = JDBC_TYPE_FALLBACK.get(jdbcType.getDdlTypeCode());
                    if (mapped != null) {
                        return mapped;
                    }
                }
            }
        } catch (Exception ignored) {
            // 个别列类型解析失败 → 通用兜底
        }
        return "varchar(255)";
    }

    /** JDBC 类型码 → H2/MySQL 通用兜底类型（SelectableMapping 类型解析失败时用） */
    private static final Map<Integer, String> JDBC_TYPE_FALLBACK = Map.ofEntries(
            Map.entry(java.sql.Types.BIGINT, "bigint"),
            Map.entry(java.sql.Types.INTEGER, "integer"),
            Map.entry(java.sql.Types.SMALLINT, "smallint"),
            Map.entry(java.sql.Types.BOOLEAN, "boolean"),
            Map.entry(java.sql.Types.DOUBLE, "double precision"),
            Map.entry(java.sql.Types.FLOAT, "double precision"),
            Map.entry(java.sql.Types.NUMERIC, "numeric(19,2)"),
            Map.entry(java.sql.Types.DECIMAL, "decimal(19,2)"),
            Map.entry(java.sql.Types.VARCHAR, "varchar(255)"),
            Map.entry(java.sql.Types.CHAR, "char(1)"),
            Map.entry(java.sql.Types.CLOB, "clob"),
            Map.entry(java.sql.Types.LONGVARCHAR, "clob"),
            Map.entry(java.sql.Types.DATE, "date"),
            Map.entry(java.sql.Types.TIME, "time"),
            Map.entry(java.sql.Types.TIMESTAMP, "timestamp(6)"),
            Map.entry(java.sql.Types.BLOB, "blob"),
            Map.entry(java.sql.Types.VARBINARY, "varbinary(255)")
    );

    /**
     * 读取实际结构：information_schema（H2/MySQL 兼容，仅 BASE TABLE 用户表）。
     *
     * <p>R5 起表名带 schema（{@code sys.project}）：实体侧 {@code persister.getTableName()} 返回的是
     * 限定名，若这里仍只按裸表名索引，每张表都会被判成"缺失"并执行 {@code CREATE TABLE}
     * ——目录库里会凭空多出一套同名表。故按 {@code schema.table} 建索引。</p>
     *
     * @return 表名（{@code schema.table} 小写） → 列名集合（小写）
     */
    Map<String, Set<String>> loadActualColumns() {
        Map<String, Set<String>> result = new TreeMap<>();
        try (Connection conn = dataSource.getConnection();
             Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery(
                     "SELECT table_name, column_name, table_schema FROM information_schema.columns")) {
            while (rs.next()) {
                String schema = rs.getString("table_schema");
                if (schema != null && schema.toUpperCase().contains("INFORMATION_SCHEMA")) {
                    continue;
                }
                String table = rs.getString("table_name");
                String column = rs.getString("column_name");
                if (table == null || column == null) {
                    continue;
                }
                String key = schema == null ? table.toLowerCase() : schema.toLowerCase() + "." + table.toLowerCase();
                result.computeIfAbsent(key, k -> new LinkedHashSet<>())
                        .add(column.toLowerCase());
            }
        } catch (Exception e) {
            // 读取失败抛给上层统一降级
            throw new IllegalStateException("读取数据库实际结构失败: " + e.getMessage(), e);
        }
        return result;
    }

    /**
     * 差异计算：期望表/列 与 实际表/列 比对，产出缺失修复项。
     * <p>多余表/列不在此（单独 INFO 提示）；期望列与实际列均按小写归一比较（H2 DATABASE_TO_LOWER）。</p>
     *
     * @param expected 期望结构（实体映射）
     *
     * @param actual 实际结构（information_schema）
     *
     * @return 缺失修复项列表（空=完全符合）
     */
    List<Repair> diff(Map<String, ExpectedTable> expected, Map<String, Set<String>> actual) {
        List<Repair> repairs = new ArrayList<>();
        for (Map.Entry<String, ExpectedTable> e : expected.entrySet()) {
            ExpectedTable et = e.getValue();
            Set<String> actualCols = actual.get(e.getKey());
            if (actualCols == null || actualCols.isEmpty()) {
                // 整表缺失 → CREATE TABLE
                repairs.add(new Repair("table", et.name(), null, null, buildCreateTable(et)));
                continue;
            }
            for (ExpectedColumn ec : et.columns().values()) {
                if (!actualCols.contains(ec.name().toLowerCase())) {
                    String ddl = "ALTER TABLE " + et.name() + " ADD COLUMN " + ec.name() + " " + typeOrFallback(ec.sqlType())
                            + (ec.nullable() ? "" : " NOT NULL");
                    repairs.add(new Repair("column", et.name(), ec.name(), ec.sqlType(), ddl));
                }
            }
        }
        return repairs;
    }

    /**
     * 生成缺失表的 CREATE TABLE DDL（列 + 主键取自实体映射）。
     *
     * @param et 期望表结构
     *
     * @return CREATE TABLE 语句
     */
    private static String buildCreateTable(ExpectedTable et) {
        StringBuilder sb = new StringBuilder("CREATE TABLE ").append(et.name()).append(" (");
        boolean first = true;
        for (ExpectedColumn ec : et.columns().values()) {
            if (!first) {
                sb.append(", ");
            }
            first = false;
            sb.append(ec.name()).append(' ').append(typeOrFallback(ec.sqlType()));
            if (!ec.nullable()) {
                sb.append(" NOT NULL");
            }
        }
        if (!et.pk().isEmpty()) {
            sb.append(", PRIMARY KEY (");
            sb.append(String.join(", ", et.pk()));
            sb.append(')');
        }
        sb.append(')');
        return sb.toString();
    }

    /**
     * 列类型兜底：主键列（实体 id）在映射元模型中常无 JDBC 类型可解析（为 null），
     * 统一回退 bigint（本仓库主键均为 Long）。避免生成非法 DDL（如 {@code id null NOT NULL}）。
     *
     * @param sqlType 解析出的类型（可能 null/空）
     *
     * @return 可用类型串
     */
    private static String typeOrFallback(String sqlType) {
        return (sqlType == null || sqlType.isBlank()) ? "bigint" : sqlType;
    }

    /**
     * 执行修复（逐条 SQL，失败单条隔离不中断后续，均输出日志）。
     *
     * @param repairs 修复项列表
     *
     * @return 成功修复条数
     */
    int applyRepairs(List<Repair> repairs) {
        int fixed = 0;
        try (Connection conn = dataSource.getConnection(); Statement st = conn.createStatement()) {
            for (Repair r : repairs) {
                try {
                    st.execute(r.ddl());
                    fixed++;
                    log.info("[数据库]   已修复：{}（{}）", r.type().equals("table") ? "创建表 " + r.table()
                            : "补列 " + r.table() + "." + r.column(), r.ddl());
                } catch (Exception e) {
                    log.warn("[数据库]   修复失败（单条隔离继续）: {} : {}", r.ddl(), e.getMessage());
                }
            }
        } catch (Exception e) {
            log.warn("[数据库] 修复执行异常（连接/语句）: {}", e.getMessage());
        }
        return fixed;
    }

    /**
     * 「不在实体映射里」的表/列的分类结果。
     *
     * @param unknownTables        既无实体映射也无迁移声明的表（来历不明，需人工确认）
     *
     * @param unknownCols          同上口径的列（表 → 列名）
     *
     * @param migrationOwnedTables 只有迁移声明、实体不映射的表（正常，只记 DEBUG）
     *
     * @param migrationOwnedCols   迁移声明过、实体未映射的列数（正常，只记 DEBUG）
     */
    record ObsoleteReport(List<String> unknownTables, Map<String, List<String>> unknownCols,
                          List<String> migrationOwnedTables, int migrationOwnedCols) {
    }

    /**
     * 输出「不在实体映射里」的表/列提示。
     *
     * <p><b>为什么不再逐条 INFO 列出</b>：{@code ddl-auto=none} 下 schema 的唯一权威是 Flyway——
     * 实体只映射业务读写需要的那部分列（{@code sys.project} 的 init/world_status/manifest_json
     * 等 19 列由 {@code WorldIndexDao} 用原生 SQL 维护），把「迁移建过、实体没映射」当成异常，
     * 每次启动都会刷出一屏假的「多余列」，真正的遗留反而被淹没。</p>
     *
     * <p>判定口径：迁移脚本声明过的表 → 该表的一切列都归 Flyway/原生 SQL 所有，只记 DEBUG；
     * 既无实体映射又无迁移声明的表与列 → 来历不明，WARN 一次。</p>
     *
     * @param expected        期望结构（实体映射）
     *
     * @param actual          实际结构（information_schema）
     *
     * @param migrationTables 迁移脚本声明过的表（{@code schema.table} 小写）
     */
    private void logObsolete(Map<String, ExpectedTable> expected, Map<String, Set<String>> actual,
                             Set<String> migrationTables) {
        ObsoleteReport report = classifyObsolete(expected, actual, migrationTables);
        if (!report.migrationOwnedTables().isEmpty() || report.migrationOwnedCols() > 0) {
            log.debug("[数据库] 迁移脚本维护、实体未映射（正常）：表 {} 张 {}，列 {} 处",
                    report.migrationOwnedTables().size(), report.migrationOwnedTables(),
                    report.migrationOwnedCols());
        }
        if (report.unknownTables().isEmpty() && report.unknownCols().isEmpty()) {
            return;
        }
        log.warn("[数据库] 发现既无实体映射、也无迁移脚本声明的表/列（未删除，请人工确认来历）：表 {} 张 {}，表列 {} 处 {}",
                report.unknownTables().size(), report.unknownTables(),
                report.unknownCols().size(), report.unknownCols());
    }

    /**
     * 把「不在实体映射里」的表/列按迁移台账分类。
     *
     * @param expected        期望结构（实体映射）
     *
     * @param actual          实际结构（information_schema）
     *
     * @param migrationTables 迁移脚本声明过的表（{@code schema.table} 小写）
     *
     * @return 分类结果
     */
    ObsoleteReport classifyObsolete(Map<String, ExpectedTable> expected, Map<String, Set<String>> actual,
                                    Set<String> migrationTables) {
        List<String> unknownTables = new ArrayList<>();
        Map<String, List<String>> unknownCols = new TreeMap<>();
        List<String> migrationOwnedTables = new ArrayList<>();
        int migrationOwnedCols = 0;
        for (Map.Entry<String, Set<String>> a : actual.entrySet()) {
            if (!RegistryTables.isRegistryTable(a.getKey())) {
                // 世界库专属表（97 张）不参与目录库校验，也不该在这里被报成"多余表"
                continue;
            }
            boolean declaredByMigration = migrationTables.contains(a.getKey());
            ExpectedTable et = expected.get(a.getKey());
            if (et == null) {
                if (declaredByMigration) {
                    migrationOwnedTables.add(a.getKey());
                } else {
                    unknownTables.add(a.getKey());
                }
                continue;
            }
            List<String> cols = new ArrayList<>();
            for (String c : a.getValue()) {
                boolean found = false;
                for (ExpectedColumn ec : et.columns().values()) {
                    if (ec.name().equalsIgnoreCase(c)) {
                        found = true;
                        break;
                    }
                }
                if (!found) {
                    cols.add(c);
                }
            }
            if (cols.isEmpty()) {
                continue;
            }
            if (declaredByMigration) {
                migrationOwnedCols += cols.size();
            } else {
                unknownCols.put(a.getKey(), cols);
            }
        }
        return new ObsoleteReport(unknownTables, unknownCols, migrationOwnedTables, migrationOwnedCols);
    }

    /**
     * 从建表语句文本里抽取全部 {@code schema.table}（小写）。
     *
     * @param sql 脚本内容（可为 null）
     *
     * @return 表名集合（保持出现顺序，去重）
     */
    static Set<String> parseCreateTables(CharSequence sql) {
        Set<String> out = new LinkedHashSet<>();
        if (sql == null || sql.isEmpty()) {
            return out;
        }
        for (String line : sql.toString().split("\\R")) {
            Matcher m = CREATE_TABLE.matcher(line);
            if (m.find()) {
                out.add((m.group(1) + "." + m.group(2)).toLowerCase(Locale.ROOT));
            }
        }
        return out;
    }

    /**
     * 读取迁移脚本台账（{@code db/migration/registry} 下所有 {@code create table}）。
     *
     * <p>读不到时返回空集合而不是抛错：台账只影响「多余表/列」的提示口径，不该拖累结构校验。</p>
     *
     * @return 表名集合（{@code schema.table} 小写）
     */
    Set<String> loadMigrationTables() {
        Set<String> out = new LinkedHashSet<>();
        try {
            for (Resource r : RESOLVER.getResources(REGISTRY_MIGRATION_PATTERN)) {
                try (var in = r.getInputStream()) {
                    out.addAll(parseCreateTables(new String(in.readAllBytes(), StandardCharsets.UTF_8)));
                } catch (IOException e) {
                    log.debug("[数据库] 迁移脚本不可读（{}）：{}", r, e.getMessage());
                }
            }
        } catch (IOException | RuntimeException e) {
            log.debug("[数据库] 迁移脚本目录不可枚举：{}", e.getMessage());
        }
        return out;
    }
}

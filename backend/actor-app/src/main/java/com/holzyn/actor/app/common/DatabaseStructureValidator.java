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
import java.util.Comparator;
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
 * Database structure validator. At startup it checks whether the database structure matches the latest
 * entity structure, repairs it when it does not, leaves it untouched when it does, and logs the outcome.
 *
 * The check runs at startup, after Hibernate ddl-auto=update has created the tables, and compares the
 * actual database structure against the latest entity mapping structure, taking the Hibernate runtime
 * mapping metamodel (MappingMetamodel) as the authoritative description of the latest structure.
 *
 * A match logs that validation passed for N entity tables and that nothing needed changing. A mismatch
 * logs the list of missing tables and missing columns and then repairs it automatically: a missing column
 * becomes ALTER TABLE ... ADD COLUMN with the SQL type from the Hibernate dialect, and a missing table
 * becomes CREATE TABLE with the columns and primary key taken from the entity mapping. The structure is
 * rechecked afterwards and the result logged.
 *
 * Surplus tables and columns are neither dropped nor treated as errors. The migration ledger decides what
 * belongs in the schema: every table declared by create table schema.table under db/migration/registry
 * owns its columns through Flyway and native SQL, and entities map only part of them, such as the init and
 * world_status columns of sys.project, so those columns are never reported. Only tables and columns that
 * neither an entity maps nor any migration declares raise a WARN, because those are leftovers of unknown
 * origin. The detailed list goes to DEBUG so that the log is not flooded by default.
 *
 * A validation failure logs a WARN and never blocks startup: the check is idempotent and the next start
 * retries, matching the semantics of OldCrowdTableCleaner.
 *
 * The actual structure is read from the JDBC information_schema, which works for H2 in MODE=MySQL and for
 * remote MySQL alike. The expected structure is read from SessionFactory.getMetamodel(), the Hibernate 7.4
 * runtime mapping metamodel, and a read failure degrades to skipping the check with a WARN rather than
 * affecting startup.
 */
@Slf4j
@Component
@Order(2)
@RequiredArgsConstructor
public class DatabaseStructureValidator implements ApplicationRunner {

    private final DataSource dataSource;
    private final SessionFactory sessionFactory;

    /**
     * Pattern matching the table creation statements of migration scripts, in the form create table
     * [if not exists] schema.table.
     *
     * Only statements that start a line are considered, because the baseline scripts of this repository
     * write each statement on a single line, as in create table sys.project (, so the table name is always
     * on the first line. Alter table ... add column needs no separate parsing, because a column follows
     * the ownership of its table.
     */
    private static final Pattern CREATE_TABLE = Pattern.compile(
            "(?i)^\\s*create\\s+table\\s+(?:if\\s+not\\s+exists\\s+)?\"?([a-z0-9_$]+)\"?\\s*\\.\\s*\"?([a-z0-9_$]+)");

    /** Pattern matching drop table statements, so a table removed by a later migration leaves the ledger. */
    private static final Pattern DROP_TABLE = Pattern.compile(
            "(?i)^\\s*drop\\s+table\\s+(?:if\\s+exists\\s+)?\"?([a-z0-9_$]+)\"?\\s*\\.\\s*\"?([a-z0-9_$]+)");

    /** Location of the catalog database migrations; world databases run their own Flyway and take no part in catalog validation. */
    private static final String REGISTRY_MIGRATION_PATTERN = "classpath*:db/migration/registry/**/*.sql";

    /** Classpath scanner that works both for resources inside a jar and for an exploded directory. */
    private static final ResourcePatternResolver RESOLVER = new PathMatchingResourcePatternResolver();

    /**
     * Expected table structure, where the entity mapping is the authoritative source of the latest
     * version.
     *
     * The name is the table name, columns maps expected column names to their definitions, including type
     * and nullability, and pk holds the ordered primary key columns, which are used only when a missing
     * table has to be created.
     */
    record ExpectedTable(String name, LinkedHashMap<String, ExpectedColumn> columns, List<String> pk) {
    }

    /**
     * Expected column definition.
     *
     * The name is the column name, sqlType is the type from the Hibernate dialect such as varchar(255),
     * bigint, or timestamp(6), and nullable reports whether the column accepts nulls, which decides
     * whether a repair appends NOT NULL.
     */
    record ExpectedColumn(String name, String sqlType, boolean nullable) {
    }

    /** Repair item that describes a missing column or a missing table in one shape, so that logging and execution share it. */
    record Repair(String type, String table, String column, String sqlType, String ddl) {
    }

    /**
     * Validates the database structure at startup and repairs it when necessary.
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
            // Differences exist, so log them and repair automatically.
            log.warn("[数据库] 结构校验发现差异 {} 处（缺失表 {} 张 / 缺失列 {} 处），开始自动修复...",
                    repairs.size(),
                    repairs.stream().filter(r -> "table".equals(r.type())).count(),
                    repairs.stream().filter(r -> "column".equals(r.type())).count());
            for (Repair r : repairs) {
                log.warn("[数据库]   差异：{} {}", r.type().equals("table") ? "缺失表" : "缺失列",
                        r.type().equals("table") ? r.table() : (r.table() + "." + r.column()));
            }
            int fixed = applyRepairs(repairs);
            // Recheck: read the actual structure again and confirm that the differences are gone.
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
            // A failed validation never blocks startup: the check is idempotent and the next start
            // retries.
            log.warn("[数据库] 结构校验失败（不影响启动，下次启动重试）: {}", e.getMessage());
        }
    }

    /**
     * Reads the expected structure from the Hibernate runtime mapping metamodel, walking from
     * SessionFactory.getMetamodel() through MappingMetamodel.forEachEntityDescriptor to each entity
     * persister and collecting the table name, the primary key columns, and every attribute column with
     * its name and JDBC type code from forEachSelectable and SelectableMapping.
     *
     * Hibernate 7.4 cannot unwrap MetadataImplementor, because the runtime reports that the
     * EntityManagerFactory cannot be unwrapped as MetadataImplementor, so the public runtime mapping
     * metamodel is used instead. The result maps lower-case table names to expected tables and is empty
     * when the metadata is unavailable.
     */
    Map<String, ExpectedTable> loadExpectedSchema() {
        // SessionFactory.getMetamodel() is declared to return the jakarta Metamodel, but the Hibernate
        // implementation returns a MappingMetamodel at runtime through the public API, so the cast is
        // explicit and forEachEntityDescriptor can then be used.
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
            // Primary key columns of the root table.
            for (String idCol : persister.getIdentifierColumnNames()) {
                pk.add(idCol);
                cols.putIfAbsent(idCol.toLowerCase(), new ExpectedColumn(idCol, null, false));
            }
            // Attribute columns, restricted to the root table, with the column name and the JDBC type
            // code taken from SelectableMapping for the repair path.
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
                    return; // A secondary table; this repository has no @SecondaryTable, so the check is
                            // defensive.
                }
                attr.forEachSelectable(collect);
            });
            result.put(tableName.toLowerCase(), new ExpectedTable(tableName, cols, pk));
        });
        // Since V1.1.2-beta.1 the model is split: only 16 of the 113 entities belong to the catalog
        // database, while the other 97 are world-only tables, because a world database has its own
        // baseline of 113 tables created by the Flyway run in WorldDataSourceFactory. Without filtering,
        // switching to the catalog database would create those 97 world tables here as missing tables, and
        // once the two databases are mixed the whole benefit of the split, namely independent backup,
        // copying, and fault isolation, disappears at once.
        int mapped = result.size();
        result.keySet().retainAll(RegistryTables.SET);
        if (mapped != result.size()) {
            log.info("[数据库] 分档校验口径：只校验目录库 {} 张表（跳过世界库专属 {} 张，由世界库 Flyway 负责）",
                    result.size(), mapped - result.size());
        }
        return result;
    }

    /**
     * Resolves a column SQL type by mapping the JDBC type code of the SelectableMapping to a type that
     * both H2 and MySQL accept, for use in repair DDL. The result is never null and falls back to
     * varchar(255) when the mapping cannot be resolved.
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
            // A column type that cannot be resolved falls back to the generic type.
        }
        return "varchar(255)";
    }

    /** Fallback types understood by both H2 and MySQL, keyed by JDBC type code, used when the SelectableMapping type cannot be resolved. */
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
     * Reads the actual structure from information_schema, which works for H2 and MySQL and returns only
     * the columns of user BASE TABLEs.
     *
 * Table names carry a schema, as in sys.project, and the entity side returns qualified names
     * from persister.getTableName(). Indexing by bare table name here would mark every table as missing
     * and run CREATE TABLE, which would silently add a second set of same-named tables to the catalog
     * database, so the index is keyed by schema.table. The result maps lower-case schema.table keys to
     * lower-case column names.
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
            // A read failure is thrown to the caller, which degrades uniformly.
            throw new IllegalStateException("读取数据库实际结构失败: " + e.getMessage(), e);
        }
        return result;
    }

    /**
     * Computes the missing tables and columns by comparing the expected with the actual structure and
     * returns the repair items. Surplus tables and columns are not handled here and are reported
     * separately. Expected and actual columns are compared in lower case, matching DATABASE_TO_LOWER in
     * H2.
     */
    List<Repair> diff(Map<String, ExpectedTable> expected, Map<String, Set<String>> actual) {
        List<Repair> repairs = new ArrayList<>();
        for (Map.Entry<String, ExpectedTable> e : expected.entrySet()) {
            ExpectedTable et = e.getValue();
            Set<String> actualCols = actual.get(e.getKey());
            if (actualCols == null || actualCols.isEmpty()) {
                // The whole table is missing, so a CREATE TABLE repair is produced.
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
     * Builds the CREATE TABLE DDL of a missing table from the columns and primary key of the entity
     * mapping.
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
     * Falls back to a usable column type. Primary key columns, the entity ids, usually have no resolvable
     * JDBC type in the mapping metamodel and return null, and this repository uses Long for every primary
     * key, so the type becomes bigint. That prevents illegal DDL such as "id null NOT NULL".
     */
    private static String typeOrFallback(String sqlType) {
        return (sqlType == null || sqlType.isBlank()) ? "bigint" : sqlType;
    }

    /**
     * Executes the repairs one statement at a time, isolating a failure so that the remaining statements
     * still run, and logs every outcome.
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
     * Classification of the tables and columns that fall outside the entity mapping.
     *
     * unknownTables holds tables that neither an entity maps nor a migration declares and that need a
     * human to confirm their origin, unknownCols holds columns under the same rule keyed by table,
     * migrationOwnedTables holds tables declared only by migrations and not mapped by entities, and
     * migrationOwnedCols counts columns declared by migrations and not mapped by entities.
     */
    record ObsoleteReport(List<String> unknownTables, Map<String, List<String>> unknownCols,
                          List<String> migrationOwnedTables, int migrationOwnedCols) {
    }

    /**
     * Reports the tables and columns that fall outside the entity mapping.
     *
     * They are no longer listed one INFO line at a time, because Flyway is the single authority for the
     * schema under ddl-auto=none. Entities map only the columns that business reads and writes need, while
     * native SQL in WorldIndexDao maintains the other 19 columns of sys.project such as init,
     * world_status, and manifest_json. Treating "declared by a migration but not mapped by an entity" as
     * an anomaly printed a screenful of false surplus columns on every startup and drowned the real
     * leftovers.
     *
     * The rule is that every column of a table declared by a migration belongs to Flyway and native SQL
     * and is logged at DEBUG, while a table or column that neither an entity maps nor a migration declares
     * has an unknown origin and raises one WARN.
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
     * Classifies the tables and columns that fall outside the entity mapping against the migration
     * ledger.
     */
    ObsoleteReport classifyObsolete(Map<String, ExpectedTable> expected, Map<String, Set<String>> actual,
                                    Set<String> migrationTables) {
        List<String> unknownTables = new ArrayList<>();
        Map<String, List<String>> unknownCols = new TreeMap<>();
        List<String> migrationOwnedTables = new ArrayList<>();
        int migrationOwnedCols = 0;
        for (Map.Entry<String, Set<String>> a : actual.entrySet()) {
            if (!RegistryTables.isRegistryTable(a.getKey())) {
                // The 97 world-only tables take no part in catalog validation and must not be reported
                // here as surplus tables.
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
     * Extracts every lower-case schema.table from the text of create table statements.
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
     * Applies create and drop statements in the order they appear, so dropped tables are removed from the ledger.
     */
    private static void applyMigrationStatements(Set<String> tables, CharSequence sql) {
        if (sql == null || sql.isEmpty()) {
            return;
        }
        for (String line : sql.toString().split("\\R")) {
            Matcher create = CREATE_TABLE.matcher(line);
            if (create.find()) {
                tables.add((create.group(1) + "." + create.group(2)).toLowerCase(Locale.ROOT));
                continue;
            }
            Matcher drop = DROP_TABLE.matcher(line);
            if (drop.find()) {
                tables.remove((drop.group(1) + "." + drop.group(2)).toLowerCase(Locale.ROOT));
            }
        }
    }

    /**
     * Reads the migration ledger, meaning every create table statement under db/migration/registry.
     *
     * An unreadable ledger yields an empty set instead of an error, because the ledger only affects how
     * surplus tables and columns are reported and must not affect structure validation.
     */
    Set<String> loadMigrationTables() {
        Set<String> out = new LinkedHashSet<>();
        try {
            List<Resource> resources = new ArrayList<>(List.of(RESOLVER.getResources(REGISTRY_MIGRATION_PATTERN)));
            resources.sort(Comparator.comparing(r -> {
                try {
                    return r.getURL().toString();
                } catch (IOException e) {
                    return r.getDescription();
                }
            }));
            for (Resource r : resources) {
                try (var in = r.getInputStream()) {
                    applyMigrationStatements(out, new String(in.readAllBytes(), StandardCharsets.UTF_8));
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

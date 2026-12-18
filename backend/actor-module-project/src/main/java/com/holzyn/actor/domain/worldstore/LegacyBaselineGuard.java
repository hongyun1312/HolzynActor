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

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import javax.sql.DataSource;

/**
 * Refuses databases that were created by the retired V1100+/V2000+ chain.
 *
 * Every schema is now described by a single {@code V1__<schema>_baseline.sql}, so a database whose
 * history stops at V1100+/V2000+ cannot be validated or upgraded: its rows would either fail checksum
 * validation or be treated as future migrations. Failing here, before Flyway runs, keeps such a database
 * untouched instead of leaving it half-migrated.
 *
 * The check is read-only: it opens a connection, looks for {@code flyway_history_<schema>} and reads
 * the versions. Deleting or rebuilding the database stays a manual, documented step.
 *
 * Module: domain/worldstore (world archive storage).
 */
public final class LegacyBaselineGuard {

    /**
     * Lowest version of the retired chain (V1100 for the catalog, V2000 for worlds).
     *
     * The new chain starts at V1 and will not reach 100 for a long time, so "max version >= 100" is a
     * sufficient legacy signal. Revisit this threshold before the first increment approaches 99.
     */
    private static final int LEGACY_VERSION_FLOOR = 100;

    private static final String TABLE_LOOKUP = "select count(*) from information_schema.tables"
            + " where table_schema = ? and table_name = ?";

    private LegacyBaselineGuard() {
    }

    /**
     * Verifies every schema before Flyway migrates it.
     *
     * Opens one connection from the pool, so the caller must pass a pool whose database is the one to
     * inspect. {@code dbLabel} is printed as the file location, {@code resetHint} as the last line of the
     * failure message; both are operator-facing text. Throws {@code IllegalStateException} when any schema
     * still carries the retired chain, and when the history tables cannot be read at all.
     */
    public static void verify(DataSource dataSource, List<String> schemas, String dbLabel, String resetHint) {
        try (Connection connection = dataSource.getConnection()) {
            verify(connection, schemas, dbLabel, resetHint);
        } catch (SQLException e) {
            throw new IllegalStateException("[world-store] 无法读取迁移历史，旧基线检查未完成：" + dbLabel, e);
        }
    }

    static void verify(Connection connection, List<String> schemas, String dbLabel, String resetHint)
            throws SQLException {
        for (String schema : schemas) {
            String history = WorldSchemas.historyTable(schema);
            if (!tableExists(connection, schema, history)) {
                continue;
            }
            List<Integer> versions = versions(connection, schema, history);
            if (versions.isEmpty() || versions.contains(1)) {
                continue;
            }
            int max = versions.stream().mapToInt(Integer::intValue).max().orElse(Integer.MIN_VALUE);
            if (max >= LEGACY_VERSION_FLOOR) {
                throw legacy(schema, history, max, dbLabel, resetHint);
            }
        }
    }

    private static boolean tableExists(Connection connection, String schema, String table) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(TABLE_LOOKUP)) {
            ps.setString(1, schema);
            ps.setString(2, table);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1) > 0;
            }
        }
    }

    private static List<Integer> versions(Connection connection, String schema, String history)
            throws SQLException {
        List<Integer> parsed = new ArrayList<>();
        String sql = "select version from " + schema + "." + history + " where success = true";
        try (Statement st = connection.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            while (rs.next()) {
                String raw = rs.getString(1);
                if (raw == null || raw.isBlank()) {
                    continue;
                }
                try {
                    parsed.add(Integer.parseInt(raw.trim()));
                } catch (NumberFormatException ignored) {
                    // A non-numeric version cannot come from our chain; ignore it instead of misreporting.
                }
            }
        }
        return parsed;
    }

    private static IllegalStateException legacy(String schema, String history, int max, String dbLabel,
                                                String resetHint) {
        return new IllegalStateException("[world-store] 检测到旧基线数据库，拒绝启动：" + System.lineSeparator()
                + "  库文件：" + dbLabel + System.lineSeparator()
                + "  schema：" + schema + "，历史表：" + history + "，最高版本：" + max + System.lineSeparator()
                + "  本版本每个 schema 只认 V1 基线；V1100+ / V2000+ 的旧库不再兼容。" + System.lineSeparator()
                + "  处置：1) 停止应用；2) 备份 data/ 目录；3) " + resetHint + "；" + System.lineSeparator()
                + "        4) 重启后重新创建世界（目录库还要重新录入模型供应商与项目）。");
    }
}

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

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A4 副本演练：拿<b>真实目录库的副本</b>跑一遍 R5 重建，逐表比对行数。
 *
 * <p>为什么必须用真实库而不是造一个：造出来的库只有测试里那几列，而真实库里可能有历史遗留列、
 * 空表、超长文本、以及「用户真的有的 3 个世界」。{@link RegistryDataMigratorTest} 证的是逻辑，
 * 本测试证的是<b>这一份数据</b>能过去——两者缺一不可，而后者是唯一能提前发现「某表某列搬不动」的办法。</p>
 *
 * <p>安全边界：只读 {@code data/holzyn-registry.mv.db}，把副本复制到 JUnit 的临时目录里操作，
 * 原文件一个字节都不动。库里没有旧 {@code PUBLIC.actor_*} 表时（已经重建过）本测试退化为
 * 「幂等性验证」，仍然会跑。</p>
 *
 * <p>所属模块：test/domain/worldstore</p>
 */
class RegistryRehearsalTest {

    private static final Logger log = LoggerFactory.getLogger(RegistryRehearsalTest.class);

    private static final String MAPPING_RESOURCE = "db/ledger/mapping.json";

    /** 仓库根下的真实目录库（测试工作目录是 {@code backend/actor-module-project}）。 */
    private static final Path REAL_REGISTRY = Path.of("..", "..", "data", "holzyn-registry.mv.db");

    @Test
    @DisplayName("真实目录库副本：逐表行数一致、旧表删除、重跑幂等")
    void rehearsesOnRealRegistryCopy(@TempDir Path tmp) throws Exception {
        Assumptions.assumeTrue(Files.isRegularFile(REAL_REGISTRY),
                "本机没有 data/holzyn-registry.mv.db，跳过副本演练（CI 上正常跳过）");

        WorldPaths paths = WorldStoreTestSupport.paths(tmp);
        Files.createDirectories(paths.dataDir());
        Path copy = paths.dataDir().resolve("holzyn-registry.mv.db");
        Files.copy(REAL_REGISTRY, copy, StandardCopyOption.REPLACE_EXISTING);
        log.info("[R5-A4] 副本演练：{} → {}（{} KB）", REAL_REGISTRY, copy, Files.size(copy) / 1024);

        String url = paths.registryDbUrl();

        List<TableCopy> mapping = loadMapping();
        Map<String, Long> before = new LinkedHashMap<>();
        boolean hasLegacy = false;
        try (Connection c = DriverManager.getConnection(url, "sa", "");
             Statement st = c.createStatement()) {
            for (TableCopy table : mapping) {
                long rows = count(st, table.oldTable());
                if (rows >= 0) {
                    hasLegacy = true;
                    before.put(table.oldTable(), rows);
                }
            }
        }
        log.info("[R5-A4] 旧表 {} 张，合计 {} 行", before.size(),
                before.values().stream().mapToLong(Long::longValue).sum());

        RegistryDataMigrator.Report report = RegistryDataMigrator.ensureV2(paths, "sa", "");
        log.info("[R5-A4] 重建结果：moved={} tables={} rows={} backup={}",
                report.moved(), report.tables(), report.rows(), report.backup());

        if (hasLegacy) {
            assertTrue(report.moved(), "有旧表就必须真的搬数据");
            assertTrue(report.backup() != null && Files.isRegularFile(report.backup()),
                    "重建前必须留备份（搬错了好回退）");
        } else {
            assertFalse(report.moved(), "没有旧表时重建必须是空操作（幂等）");
        }

        try (Connection c = DriverManager.getConnection(url, "sa", "");
             Statement st = c.createStatement()) {
            for (TableCopy table : mapping) {
                long actual = count(st, table.newTable());
                assertEquals(0, actual == -1 ? 1 : 0, "新表缺失：" + table.newTable());
                Long expected = before.get(table.oldTable());
                if (expected != null) {
                    assertEquals(expected.longValue(), actual,
                            table.oldTable() + " → " + table.newTable() + " 行数不一致（数据丢失）");
                }
                log.info("[R5-A4]   {} → {}：{} 行", table.oldTable(), table.newTable(), actual);
            }
            // 旧表必须消失：留着就会有人继续往废弃表写
            List<String> leftovers = new ArrayList<>();
            try (ResultSet rs = st.executeQuery("select table_name from information_schema.tables "
                    + "where upper(table_schema) = 'PUBLIC' and lower(table_name) like 'actor\\_%' escape '\\'")) {
                while (rs.next()) {
                    leftovers.add(rs.getString(1));
                }
            }
            assertTrue(leftovers.isEmpty(), "旧表未被删除：" + leftovers);
        }

        RegistryDataMigrator.Report again = RegistryDataMigrator.ensureV2(paths, "sa", "");
        assertFalse(again.moved(), "重建完成后重跑必须是空操作（否则每次启动都会搬一遍）");
    }

    private static long count(Statement st, String table) throws Exception {
        try (ResultSet rs = st.executeQuery("select count(*) from " + table)) {
            rs.next();
            return rs.getLong(1);
        } catch (Exception e) {
            return -1;
        }
    }

    @SuppressWarnings("unchecked")
    private static List<TableCopy> loadMapping() {
        try (InputStream in = RegistryRehearsalTest.class.getClassLoader().getResourceAsStream(MAPPING_RESOURCE)) {
            assertTrue(in != null, "缺少搬迁清单：" + MAPPING_RESOURCE);
            var root = new tools.jackson.databind.ObjectMapper().readTree(in);
            List<TableCopy> out = new ArrayList<>();
            for (var t : root.get("tables")) {
                out.add(new TableCopy(t.get("oldTable").asString(), t.get("newTable").asString()));
            }
            return out;
        } catch (Exception e) {
            throw new IllegalStateException("读取搬迁清单失败：" + e.getMessage(), e);
        }
    }

    /** 一张表的旧名与新名 */
    private record TableCopy(String oldTable, String newTable) {
    }
}

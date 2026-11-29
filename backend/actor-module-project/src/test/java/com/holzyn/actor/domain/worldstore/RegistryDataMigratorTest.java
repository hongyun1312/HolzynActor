package com.holzyn.actor.domain.worldstore;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 目录库一次性重建（R5）：旧 {@code PUBLIC.actor_*} → 6 schema，数据一条不丢。
 *
 * <p>这是本版本唯一会动用户目录库数据的代码，所以要证明四件事：</p>
 * <ol>
 *   <li>旧库被备份（出错能回退），且搬完旧表被删（不会再被误用）；</li>
 *   <li>行数与内容对得上，布尔列 {@code 0/1} 真的变成 {@code false/true}；</li>
 *   <li>identity 被推到 {@code max(id)+1}（否则下一次新建世界会主键冲突）；</li>
 *   <li>重跑是幂等的（{@code moved=false}，不会重复插入）。</li>
 * </ol>
 *
 * <p>所属模块：test/domain/worldstore</p>
 */
class RegistryDataMigratorTest {

    private static final String LEGACY = "classpath:db/frozen/split-v1/global/legacy";

    @Test
    @DisplayName("旧目录库：备份 + 搬数据 + 删旧表 + identity 续号 + 重跑幂等")
    void rebuildsLegacyRegistryPreservingData(@TempDir Path tmp) throws Exception {
        WorldPaths paths = WorldStoreTestSupport.paths(tmp);
        Files.createDirectories(paths.dataDir());
        String url = paths.registryDbUrl();

        // 造一个 R5 之前的目录库（V100..V105）并塞入用户数据
        Flyway.configure().dataSource(url, "sa", "").locations(LEGACY).load().migrate();
        try (Connection c = DriverManager.getConnection(url, "sa", "");
             Statement st = c.createStatement()) {
            st.execute("insert into actor_project (id, project_uid, user_id, name, status, deleted, world_status) "
                    + "values (42, 'uid-42', 7, '青禾村', 0, 0, 'closed')");
            st.execute("insert into actor_setting (id, setting_key, setting_value) values (1, 'ui.theme', 'dark')");
            st.execute("insert into actor_model_provider (id, user_id, name, base_url, enabled, api_key_cipher) "
                    + "values (3, 7, 'ark', 'https://ark.example', 1, 'cipher')");
        }

        RegistryDataMigrator.Report report = RegistryDataMigrator.ensureV2(paths, "sa", "");

        assertTrue(report.moved(), "旧库必须被识别并重建");
        assertEquals(18, report.tables(), "应搬 18 张表");
        assertTrue(report.backup() != null && Files.isRegularFile(report.backup()), "必须留下旧库备份");

        try (Connection c = DriverManager.getConnection(url, "sa", "");
             Statement st = c.createStatement()) {
            // 数据搬到了新 schema
            try (ResultSet rs = st.executeQuery(
                    "select name, deleted from sys.project where id = 42")) {
                assertTrue(rs.next(), "sys.project 里应能找到原来那条世界");
                assertEquals("青禾村", rs.getString(1));
                assertFalse(rs.getBoolean(2), "deleted 0 必须变成 false");
            }
            try (ResultSet rs = st.executeQuery(
                    "select setting_value from sys.setting where setting_key = 'ui.theme'")) {
                assertTrue(rs.next());
                assertEquals("dark", rs.getString(1));
            }
            try (ResultSet rs = st.executeQuery(
                    "select enabled from sys.model_provider where id = 3")) {
                assertTrue(rs.next());
                assertTrue(rs.getBoolean(1), "enabled 1 必须变成 true");
            }
            // 旧表已删
            try (ResultSet rs = st.executeQuery(
                    "select count(*) from information_schema.tables "
                            + "where upper(table_schema) = 'PUBLIC' and lower(table_name) = 'actor_project'")) {
                rs.next();
                assertEquals(0, rs.getLong(1), "旧表必须删除，否则会有人继续往废弃表写");
            }
            // identity 续号：不显式给 id 也能插入（不会与 42 冲突）
            st.execute("insert into sys.project (project_uid, user_id, name) values ('uid-new', 7, '新世界')");
        }

        RegistryDataMigrator.Report again = RegistryDataMigrator.ensureV2(paths, "sa", "");
        assertFalse(again.moved(), "重建完成后重跑必须是空操作（幂等）");
    }
}

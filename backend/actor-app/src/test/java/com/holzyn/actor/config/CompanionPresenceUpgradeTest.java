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

package com.holzyn.actor.app.config;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 陪伴入场迁移的<b>存量库升级</b>守卫：库先停在「入场之前」的版本，写入存量行，再迁移到最新。
 *
 * <p>为什么空库跑通不算数：V2014 与 V1108 都只新增表/列，空库上它们必然成功；真实升级时
 * 库里已经有世界项目、化身、陪伴主档与记忆，迁移要同时满足两件事——新结构建得出来，
 * 旧行一行不丢。尤其 {@code cmp.companion_memory.scope} 是新增可空列，一旦脚本误写成
 * {@code not null} 或触发重建表，症状不是启动失败，而是「所有旧记忆的分域标签变成某个默认值」，
 * 从此「这条记忆发生在哪个世界」再也分不清。</p>
 *
 * <p>演练口径：世界库把 {@code wld} 停在 V2013（影子表之前），目录库把 {@code cmp} 停在
 * V1107（分域标签之前），各自插入一行存量数据（一个世界项目 + 一份化身 + 一份时钟、
 * 一个陪伴角色 + 一条记忆），随后升级到最新，逐项核对新表为空、旧行原值、老记忆
 * 的 {@code scope} 保持空。</p>
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class CompanionPresenceUpgradeTest {

    /** 独立内存库：与其它迁移守卫互不共享状态。 */
    private static final String DB = "companion_presence_upgrade";

    @BeforeAll
    void upgradeFromStock() throws SQLException {
        for (String schema : R5Baseline.WORLD_SCHEMAS) {
            migrateWorld(schema, "wld".equals(schema) ? "2013" : null);
        }
        executeWorld("insert into sys.project (id, user_id, name, deleted, game_second, row_version)"
                + " values (911, 1, '存量世界', false, 0, 0)");
        executeWorld("insert into wld.player_avatar (project_id, name, location_key, game_second)"
                + " values (911, '阿禾', '集市', 432000)");
        executeWorld("insert into wld.world_clock (project_id, rate, world_start_game_hour, last_game_hour,"
                + " paused, world_running, dropped_game_seconds, game_second, row_version)"
                + " values (911, 24, 0, 120, false, true, 0, 432000, 0)");

        for (String schema : R5Baseline.REGISTRY_SCHEMAS) {
            migrateRegistry(schema, "cmp".equals(schema) ? "1107" : null);
        }
        executeRegistry("insert into cmp.companion (id, name, persona_json, created_at, updated_at)"
                + " values (911, '小鱼', '{}', current_timestamp, current_timestamp)");
        executeRegistry("insert into cmp.companion_memory"
                + " (companion_id, kind, content, importance, source, created_at)"
                + " values (911, 'about_user', '他爱喝茶', 3, 'chat', current_timestamp)");

        migrateWorld("wld", null);
        migrateRegistry("cmp", null);
    }

    @Test
    @DisplayName("世界侧：影子表建成且为空，存量项目/化身/时钟原值保留")
    void worldSideAddsPresenceTableWithoutTouchingStockRows() {
        String url = R5Baseline.worldUrl(DB);
        assertEquals(0, R5Baseline.scalar(url, "select count(*) from wld.companion_presence"),
                "新表不能带出任何行：存量世界从未有过陪伴影子");
        assertEquals(List.of("911|阿禾|集市|432000"), R5Baseline.rows(url,
                        "select project_id || '|' || name || '|' || location_key || '|' || game_second"
                                + " from wld.player_avatar where project_id = 911"),
                "升级不得改动化身的位置与游戏秒");
        assertEquals(1, R5Baseline.scalar(url,
                        "select count(*) from sys.project where id = 911 and deleted = false"),
                "存量项目必须仍在且未被删除");
        assertEquals(1, R5Baseline.scalar(url,
                        "select count(*) from wld.world_clock where project_id = 911 and game_second = 432000"),
                "时钟行与游戏秒必须原样保留");
    }

    @Test
    @DisplayName("目录库：链接表建成且为空，老记忆保留且分域标签为空")
    void registrySideAddsScopeWithoutRewritingOldMemories() {
        String url = R5Baseline.registryUrl(DB);
        assertEquals(0, R5Baseline.scalar(url, "select count(*) from cmp.companion_world_link"),
                "新表不能带出任何行：存量角色从未入过场");
        assertEquals(List.of("小鱼"), R5Baseline.rows(url,
                        "select name from cmp.companion where id = 911"),
                "存量陪伴主档必须仍在");
        assertEquals(List.of("他爱喝茶"), R5Baseline.rows(url,
                        "select content from cmp.companion_memory where companion_id = 911"),
                "存量记忆正文不得被迁移改写");
        assertEquals(1, R5Baseline.scalar(url,
                        "select count(*) from cmp.companion_memory where companion_id = 911 and scope is null"),
                "老记忆分域标签必须保持空（空=陪伴空间），不能被回填成任何世界的标签");
    }

    /** 执行一条世界库写入（夹具用，失败即抛）。 */
    private static void executeWorld(String sql) throws SQLException {
        execute(R5Baseline.worldUrl(DB), sql);
    }

    /** 执行一条目录库写入（夹具用，失败即抛）。 */
    private static void executeRegistry(String sql) throws SQLException {
        execute(R5Baseline.registryUrl(DB), sql);
    }

    private static void execute(String url, String sql) throws SQLException {
        try (Connection c = DriverManager.getConnection(url, "sa", "");
             Statement st = c.createStatement()) {
            st.execute(sql);
        }
    }

    /**
     * 迁移世界库某个 schema。
     *
     * @param schema 世界库 schema
     * @param target 目标版本（{@code null}=到最新）
     */
    private static void migrateWorld(String schema, String target) {
        migrate(R5Baseline.worldUrl(DB), "db/migration/world/" + schema, schema, target);
    }

    /**
     * 迁移目录库某个 schema。
     *
     * @param schema 目录库 schema
     * @param target 目标版本（{@code null}=到最新）
     */
    private static void migrateRegistry(String schema, String target) {
        migrate(R5Baseline.registryUrl(DB), "db/migration/registry/" + schema, schema, target);
    }

    private static void migrate(String url, String location, String schema, String target) {
        org.flywaydb.core.api.configuration.FluentConfiguration config = Flyway.configure()
                .dataSource(url, "sa", "")
                .locations("classpath:" + location)
                .schemas(schema).defaultSchema(schema)
                .table("flyway_history_" + schema);
        if (target != null) {
            config = config.target(target);
        }
        config.load().migrate();
    }
}

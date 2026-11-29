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
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 运行模式迁移的<b>升级路径</b>守卫：存量库在跑完基线之后插入业务行，再应用增量迁移，回填必须正确。
 *
 * <p>为什么要专门测这条路径：迁移脚本在空库上「跑通」证明不了任何事——回填语句
 * （{@code insert ... select ... left join}）在空 {@code sys.project} 下一行都不会执行，
 * 语法错、类型错、列错全都照不到。真实升级时库里有几十个项目，那时才第一次执行 SELECT：
 * 一个 boolean 列被当整数比较、一个 LEFT JOIN 少写条件，症状都是「Flyway 迁移失败，应用起不来」
 * 或更糟的「起来了但每个项目的预设快照全空」。</p>
 *
 * <p>做法：先把 10 个 schema 迁到基线（target=2009），插入三种形态的项目（有时钟行且开着、
 * 有时钟行但停着、根本没有时钟行），再迁移到最新版本，逐个核对回填结果。</p>
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class OperatingModeBackfillTest {

    /** 独立内存库：避免与其它守卫共用状态（各自迁一次，互不污染） */
    private static final String DB = "operating_mode_backfill";

    @BeforeAll
    void upgradeFromBaseline() throws SQLException {
        // 1) 只跑到基线：增量迁移（V2010 起）留到有存量数据之后再跑。
        //    目标版本只对已有增量迁移的 schema 指定——Flyway 找不到该版本的迁移会直接失败。
        for (String schema : R5Baseline.WORLD_SCHEMAS) {
            migrate(schema, "wld".equals(schema) ? "2009" : null);
        }
        // 2) 存量数据：项目 A（时钟在跑、实时决策开）、项目 B（时钟停着）、项目 C（没有时钟行）
        execute("insert into sys.project (id, user_id, name, deleted, game_second, row_version)"
                + " values (901, 1, '回填A', false, 0, 0)");
        execute("insert into sys.project (id, user_id, name, deleted, game_second, row_version)"
                + " values (902, 1, '回填B', false, 0, 0)");
        execute("insert into sys.project (id, user_id, name, deleted, game_second, row_version)"
                + " values (903, 1, '回填C', false, 0, 0)");
        execute("insert into wld.world_clock (project_id, rate, world_start_game_hour, last_game_hour,"
                + " paused, world_running, dropped_game_seconds, game_second, row_version)"
                + " values (901, 24, 0, 120, false, true, 0, 432000, 0)");
        execute("insert into ops.world_engine (project_id, realtime_decision_enabled, game_second, row_version)"
                + " values (901, true, 432000, 0)");
        execute("insert into wld.world_clock (project_id, rate, world_start_game_hour, last_game_hour,"
                + " paused, world_running, dropped_game_seconds, game_second, row_version)"
                + " values (902, 24, 0, 0, true, false, 0, 0, 0)");
        // 3) 迁移到最新：V2012 在这里第一次面对有数据的库
        for (String schema : R5Baseline.WORLD_SCHEMAS) {
            migrate(schema, null);
        }
    }

    @Test
    @DisplayName("回填：每个存量项目一行，模式=world、预设快照取回填瞬间的开关值、未标记自定义")
    void backfillsEveryProjectWithCurrentSwitches() {
        String url = R5Baseline.worldUrl(DB);
        assertEquals(3, R5Baseline.scalar(url, "select count(*) from wld.operating_mode"),
                "每个存量项目都应回填一行（包括没有时钟行的项目）");
        assertEquals(List.of("world"), R5Baseline.rows(url,
                "select distinct mode from wld.operating_mode"), "回填模式应为世界模式");
        assertEquals(0, R5Baseline.scalar(url, "select count(*) from wld.operating_mode where customized"),
                "回填后不应有任何项目被标记为自定义");
        assertEquals(List.of("system"), R5Baseline.rows(url,
                "select distinct last_switch_src from wld.operating_mode"), "回填来源应记为 system");
    }

    @Test
    @DisplayName("回填：开着的世界 → 预设（未暂停 / 常驻 / 实时决策开）")
    void runningWorldKeepsItsSwitches() {
        assertEquals(List.of("false|true|true"), R5Baseline.rows(R5Baseline.worldUrl(DB),
                "select lower(preset_paused || '|' || preset_world_running || '|' || preset_realtime_decision)"
                        + " from wld.operating_mode where project_id = 901"),
                "时钟在跑、实时决策开的世界，预适应与现值一致（否则一回填就显示「自定义」）");
    }

    @Test
    @DisplayName("回填：停着的世界 → 预设（已暂停 / 未常驻 / 实时决策关）")
    void pausedWorldKeepsItsSwitches() {
        assertEquals(List.of("true|false|false"), R5Baseline.rows(R5Baseline.worldUrl(DB),
                "select lower(preset_paused || '|' || preset_world_running || '|' || preset_realtime_decision)"
                        + " from wld.operating_mode where project_id = 902"));
    }

    @Test
    @DisplayName("回填：没有时钟行与引擎行的项目 → 预设全关，不因 LEFT JOIN 产生空值")
    void projectWithoutClockFallsBackToOff() {
        assertEquals(List.of("false|false|false"), R5Baseline.rows(R5Baseline.worldUrl(DB),
                "select lower(preset_paused || '|' || preset_world_running || '|' || preset_realtime_decision)"
                        + " from wld.operating_mode where project_id = 903"),
                "LEFT JOIN 命中不到时必须落成 false，不能让预设列变 NULL（NULL 会被读成「不参与比对」）");
        assertTrue(R5Baseline.scalar(R5Baseline.worldUrl(DB),
                        "select count(*) from wld.operating_mode where preset_paused is null") == 0,
                "预设三列不允许 NULL：回填后的行必须能被逐项比对");
    }

    /** 执行一条写入语句（夹具用，失败即抛）。 */
    private static void execute(String sql) throws SQLException {
        try (Connection c = DriverManager.getConnection(R5Baseline.worldUrl(DB), "sa", "");
             Statement st = c.createStatement()) {
            st.execute(sql);
        }
    }

    /**
     * 迁移某个 schema。
     *
     * @param schema 世界库 schema
     *
     * @param target 目标版本（{@code null}=到最新）
     */
    private static void migrate(String schema, String target) {
        org.flywaydb.core.api.configuration.FluentConfiguration config = Flyway.configure()
                .dataSource(R5Baseline.worldUrl(DB), "sa", "")
                .locations("classpath:db/migration/world/" + schema)
                .schemas(schema).defaultSchema(schema)
                .table("flyway_history_" + schema);
        if (target != null) {
            config = config.target(target);
        }
        config.load().migrate();
    }
}

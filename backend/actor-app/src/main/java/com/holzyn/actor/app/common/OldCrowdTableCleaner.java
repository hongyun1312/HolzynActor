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

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.Statement;

/**
 * Startup migration that removes obsolete tables and columns left by the ordinary NPC
 * restructuring.
 *
 * The cleanup runs at startup, after Hibernate has created the current tables, and is
 * idempotent. Three steps are involved.
 *
 * Step one replaced the actor_crowd and actor_crowd_member tables, the crowd group plus
 * programmatic pool design, with the single actor_ordinary_npc table.
 *
 * Step two replaced the AI profession taxonomy: it drops actor_crowd_category and removes
 * the category_l1 and category_l2 columns from actor_ordinary_npc. A category is now
 * aggregated by the AI from two fields chosen among affiliation, profession, and race, with
 * the field dictionary stored in actor_npc_field_dict and the primary and secondary fields
 * stored in actor_crowd_runtime.
 *
 * The character profile unification physically retired actor_profile_ordinary and
 * actor_profile_card: an ordinary NPC is now expressed by actor_profile.type='common' and
 * the profile content merged into actor_profile.persona_json. Those two tables are no longer
 * cleaned or rewritten and only raise a warning when leftovers remain.
 *
 * Every statement uses DROP ... IF EXISTS, so the first run performs the cleanup and later
 * runs are no-ops. A failure never blocks startup and only logs a warning.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OldCrowdTableCleaner implements ApplicationRunner {

    private final DataSource dataSource;

    /**
     * Removes the obsolete tables and columns at startup.
     */
    @Override
    public void run(ApplicationArguments args) {
        try (Connection conn = dataSource.getConnection(); Statement st = conn.createStatement()) {
            // Step one: retire the crowd group and programmatic pool tables.
            st.execute("DROP TABLE IF EXISTS actor_crowd_member");
            st.execute("DROP TABLE IF EXISTS actor_crowd");
            // Step two: retire the AI profession taxonomy table.
            st.execute("DROP TABLE IF EXISTS actor_crowd_category");
            // The character profile unification physically retired actor_profile_ordinary, the
            // ordinary NPC table, and actor_profile_card, the character card table. An ordinary
            // NPC is now expressed by actor_profile.type='common' and the profile content merged
            // into actor_profile.persona_json. Neither table exists in the current baseline
            // database, so no ALTER is issued against them here; the previous code altered a
            // missing table and printed a misleading WARN on every startup.
            // Only a presence probe remains: a legacy database may still carry these tables, and
            // one warning is enough. They are never dropped automatically, because their rows are
            // a historical snapshot in a different id space and a silent DROP would destroy the
            // only remaining copy of the legacy crowd.
            warnIfLegacyTablePresent(conn, "actor_profile_ordinary", "普通型 NPC（G1a 前）");
            warnIfLegacyTablePresent(conn, "actor_profile_card", "角色卡（G1a 前）");
            // No success INFO is logged here: DatabaseStructureValidator validates the schema
            // and writes that log entry.
        } catch (Exception e) {
            // A cleanup failure never blocks startup: the statements are idempotent, the next
            // start retries, and the failure is only recorded.
            log.warn("[迁移] 清理废弃旧表失败（不影响启动，下次启动重试）: {}", e.getMessage());
        }
    }

    /**
     * Probes whether a legacy table from before the G1a restructuring still exists and warns
     * when it does, without deleting it.
     */
    private void warnIfLegacyTablePresent(Connection conn, String table, String label) {
        try (java.sql.ResultSet rs = conn.getMetaData().getTables(null, null, table, new String[]{"TABLE"})) {
            if (rs.next()) {
                log.warn("[迁移] 检测到 G1a 之前的旧表 {}（{}）——本版本已不再读写该表；"
                        + "如确认无需保留历史数据，可手工 DROP TABLE {}", table, label, table);
            }
        } catch (Exception e) {
            // A failed probe does not affect startup.
            log.debug("[迁移] 旧表探测失败（忽略）: {}", e.getMessage());
        }
    }
}

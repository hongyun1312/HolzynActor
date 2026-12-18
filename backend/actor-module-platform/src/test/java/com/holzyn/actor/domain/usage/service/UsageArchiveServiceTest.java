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

package com.holzyn.actor.domain.usage.service;

import com.holzyn.actor.shared.port.project.WorldStoreAccessPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.sql.Connection;
import java.sql.Statement;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

/**
 * Cross-world usage archive behaviour.
 *
 * Covers the copy itself, the resolved character names, the cursor that keeps repeated page loads
 * from rescanning a world, and the graceful "not available" answer when the deployment has no world
 * store port.
 */
class UsageArchiveServiceTest {

    private DriverManagerDataSource registry;
    private DriverManagerDataSource world;
    private WorldStoreAccessPort worldStore;
    private UsageArchiveService service;

    @BeforeEach
    void setUp() throws Exception {
        registry = new DriverManagerDataSource(
                "jdbc:h2:mem:usage_archive_registry_" + System.nanoTime() + ";DB_CLOSE_DELAY=-1", "sa", "");
        world = new DriverManagerDataSource(
                "jdbc:h2:mem:usage_archive_world_" + System.nanoTime() + ";DB_CLOSE_DELAY=-1", "sa", "");
        createRegistry();
        createWorld();
        try (Connection c = registry.getConnection(); Statement st = c.createStatement()) {
            st.execute("insert into sys.project (id, user_id, name, deleted, world_status, updated_at) "
                    + "values (33, 7, '青禾村', false, 'closed', timestamp '2026-12-01 10:00:00')");
        }
        try (Connection c = world.getConnection(); Statement st = c.createStatement()) {
            st.execute("insert into act.profile (id, name) values (1, '沈守拙'), (2, '林听竹')");
            st.execute("insert into sys.usage_log (id, user_id, project_id, character_id, scene, model, "
                    + "token_in, token_out, prompt_cache_hit_tokens, prompt_cache_miss_tokens, duration_ms, "
                    + "created_at) values (1, 7, 33, 1, 'dialog', 'deepseek', 100, 10, 40, 60, 1200, "
                    + "timestamp '2026-12-01 09:00:00')");
            st.execute("insert into sys.usage_log (id, user_id, project_id, character_id, scene, model, "
                    + "token_in, token_out, prompt_cache_hit_tokens, prompt_cache_miss_tokens, duration_ms, "
                    + "created_at) values (2, 7, 33, 2, 'action', 'deepseek', 200, 20, 50, 150, 800, "
                    + "timestamp '2026-12-01 09:05:00')");
        }
        worldStore = mock(WorldStoreAccessPort.class);
        doAnswer(inv -> {
            Consumer<Connection> action = inv.getArgument(1);
            try (Connection c = world.getConnection()) {
                action.accept(c);
            }
            return null;
        }).when(worldStore).withWorldDb(eq(33L), any());
        service = new UsageArchiveService(registry, worldStore);
    }

    @Test
    @DisplayName("first read copies the world rows and resolves character names")
    void firstReadArchivesWorldRows() {
        UsageArchiveService.Slice slice = service.read(7L, null, null, null);

        assertTrue(slice.available());
        assertEquals(2, slice.logs().size());
        assertEquals("沈守拙", slice.characterNames().get(1L));
        assertEquals("deepseek", slice.logs().get(0).getModel());
        assertEquals(200, slice.logs().get(0).getTokenIn(), "newest row first");
    }

    @Test
    @DisplayName("cursor prevents rescanning an unchanged closed world")
    void secondReadSkipsUnchangedWorld() {
        service.read(7L, null, null, null);
        service.read(7L, null, null, null);

        org.mockito.Mockito.verify(worldStore, org.mockito.Mockito.times(1)).withWorldDb(eq(33L), any());
    }

    @Test
    @DisplayName("a newer project timestamp triggers an incremental copy")
    void touchedProjectCopiesNewRowsOnly() throws Exception {
        service.read(7L, null, null, null);
        try (Connection c = registry.getConnection(); Statement st = c.createStatement()) {
            st.execute("update sys.usage_archive_cursor set updated_at = timestamp '2026-12-01 00:00:00' "
                    + "where world_id = 33");
            st.execute("update sys.project set updated_at = timestamp '2026-12-01 11:00:00' where id = 33");
        }
        try (Connection c = world.getConnection(); Statement st = c.createStatement()) {
            st.execute("insert into sys.usage_log (id, user_id, project_id, character_id, scene, model, "
                    + "token_in, token_out, prompt_cache_hit_tokens, prompt_cache_miss_tokens, duration_ms, "
                    + "created_at) values (3, 7, 33, 1, 'dialog', 'deepseek', 300, 30, 90, 210, 500, "
                    + "timestamp '2026-12-01 10:30:00')");
        }

        UsageArchiveService.Slice slice = service.read(7L, null, null, null);

        assertEquals(3, slice.logs().size());
        org.mockito.Mockito.verify(worldStore, org.mockito.Mockito.times(2)).withWorldDb(eq(33L), any());
    }

    @Test
    @DisplayName("no world store port means the archive reports itself unavailable")
    void unavailableWithoutWorldStore() {
        UsageArchiveService noStore = new UsageArchiveService(registry, null);
        assertFalse(noStore.read(7L, null, null, null).available());
    }

    private void createRegistry() throws Exception {
        try (Connection c = registry.getConnection(); Statement st = c.createStatement()) {
            st.execute("create schema if not exists sys");
            st.execute("create table sys.project (id bigint primary key, user_id bigint, name varchar(100), "
                    + "deleted boolean, world_status varchar(20), updated_at timestamp)");
            st.execute("create table sys.usage_archive (id bigint generated by default as identity, "
                    + "world_id bigint not null, source_id bigint not null, user_id bigint not null, "
                    + "project_id bigint, character_id bigint, character_name varchar(64), provider_id bigint, "
                    + "scene varchar(48), model varchar(100), token_in int, token_out int, "
                    + "cache_hit_tokens int, cache_miss_tokens int, duration_ms int, cost numeric(10,4), "
                    + "game_second bigint, created_at timestamp, "
                    + "constraint uk_usage_archive_world_source unique (world_id, source_id))");
            st.execute("create table sys.usage_archive_cursor (world_id bigint primary key, "
                    + "archived_id bigint not null default 0, updated_at timestamp not null default current_timestamp)");
        }
    }

    private void createWorld() throws Exception {
        try (Connection c = world.getConnection(); Statement st = c.createStatement()) {
            st.execute("create schema if not exists sys");
            st.execute("create schema if not exists act");
            st.execute("create table act.profile (id bigint primary key, name varchar(64))");
            st.execute("create table sys.usage_log (id bigint primary key, user_id bigint, project_id bigint, "
                    + "character_id bigint, provider_id bigint, scene varchar(48), model varchar(100), "
                    + "token_in int, token_out int, prompt_cache_hit_tokens int, prompt_cache_miss_tokens int, "
                    + "duration_ms int, cost numeric(10,4), game_second bigint, created_at timestamp)");
        }
    }
}

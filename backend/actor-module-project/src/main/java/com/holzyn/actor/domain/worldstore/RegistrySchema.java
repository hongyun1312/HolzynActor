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

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.output.MigrateResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.sql.DataSource;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Catalog schema migration: one programmatic Flyway instance per schema.
 *
 * Boot's Flyway auto-configuration is not used because it only reads {@code spring.datasource.url}, while
 * the catalog location must derive from {@link WorldPaths#registryDbUrl()}. Both resolve
 * {@code holzyn.actor.data-dir} independently, so when only one of them sees the environment variable the
 * worlds and the catalog land in different directories.
 *
 * Every schema has its own baseline, Flyway instance and {@code flyway_history_<schema>} table. One shared
 * instance would put all baselines in {@code PUBLIC} while schema-qualified names create objects elsewhere,
 * and after a failure nobody could tell which schema had been migrated.
 *
 * {@code baselineOnMigrate(false)}: an empty database is created by this version, and baselining a database
 * that already holds data would silently cover an accident. {@link LegacyBaselineGuard} rejects retired
 * databases before Flyway runs, so a V1100+ file never reaches this point.
 *
 * Module: domain/worldstore (world archive storage).
 */
public final class RegistrySchema {

    /** The seven catalog schemas, in fixed order (fewer dependencies first). */
    public static final java.util.List<String> SCHEMAS = java.util.List.of(
            "sys", "ops", "soc", "act", "per", "sct", "cmp");

    /** Migration root; every schema has its own sub-directory. */
    public static final String LOCATION = "classpath:db/migration/registry";

    private static final Logger log = LoggerFactory.getLogger(RegistrySchema.class);

    private RegistrySchema() {
    }

    /**
     * Migrates the catalog schemas that are not at their latest version yet.
     *
     * Returns the number of migrations executed across all schemas, which is 0 on every start after the
     * first one.
     */
    public static int migrate(DataSource dataSource) {
        int executed = 0;
        Map<String, String> versions = new LinkedHashMap<>();
        for (String schema : SCHEMAS) {
            MigrateResult result = configure(dataSource, schema).load().migrate();
            executed += result.migrationsExecuted;
            versions.put(schema, result.targetSchemaVersion);
        }
        log.info("[world-store] 目录库 schema 迁移完成：执行={} 各 schema 版本={}", executed, versions);
        return executed;
    }

    /**
     * Assembles a Flyway instance for the schema status endpoint.
     *
     * It is loaded but never migrated: migration already ran when the pool was created. The {@code sys}
     * instance represents the whole catalog, since all schemas advance in the same batch.
     */
    public static Flyway load(DataSource dataSource) {
        return configure(dataSource, SCHEMAS.get(0)).load();
    }

    private static org.flywaydb.core.api.configuration.FluentConfiguration configure(
            DataSource dataSource, String schema) {
        return Flyway.configure()
                .dataSource(dataSource)
                .locations(LOCATION + "/" + schema)
                .schemas(schema)
                .defaultSchema(schema)
                .table("flyway_history_" + schema)
                .baselineOnMigrate(false)
                // A missing location would otherwise migrate zero scripts and look successful.
                .failOnMissingLocations(true);
    }
}

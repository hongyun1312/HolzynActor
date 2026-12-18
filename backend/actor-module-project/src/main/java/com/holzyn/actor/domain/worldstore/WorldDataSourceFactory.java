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

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Opens, migrates and releases the pool of one world database.
 *
 * The responsibility is deliberately narrow: turn {@code <world>/world.mv.db} into a usable
 * {@code DataSource}. Whether a world should be opened at all belongs to {@link WorldSessionService}, and
 * mirror refresh belongs to the sync service.
 *
 * Three decisions have to live here. Migration happens while the pool is created, because a new world
 * directory starts empty and migrating later leaves a window where the world is mounted but the tables do
 * not exist. Release runs {@code SHUTDOWN COMPACT}, since H2 compacts for only about 200 ms on close and
 * keeps uncompressed pages afterwards. Pool names carry the uid, so a leaked pool is identifiable from the
 * log alone.
 *
 * Module: domain/worldstore (world archive storage).
 */
@Slf4j
@Component
public class WorldDataSourceFactory {

    /** Root of the world migration scripts, one sub-directory per schema (see {@link WorldSchemas}). */
    public static final String WORLD_MIGRATION_ROOT = "classpath:db/migration/world";

    private final WorldPaths paths;

    private final WorldStoreProperties properties;

    private final String username;

    private final String password;

    /** uid to open pool. */
    private final Map<String, HikariDataSource> pools = new ConcurrentHashMap<>();

    public WorldDataSourceFactory(WorldPaths paths,
                                  WorldStoreProperties properties,
                                  @Value("${spring.datasource.username:sa}") String username,
                                  @Value("${spring.datasource.password:}") String password) {
        this.paths = paths;
        this.properties = properties;
        this.username = username;
        this.password = password;
    }

    /**
     * Opens the world database, creating and migrating it when needed.
     *
     * Idempotent (an open world returns the same pool) and concurrency safe (one pool per uid).
     */
    public DataSource worldDataSource(String worldUid) {
        WorldPaths.requireSafeUid(worldUid);
        return pools.computeIfAbsent(worldUid, this::createAndMigrate);
    }

    /**
     * Returns an already open world pool without creating one, or {@code null} when the world is not open.
     */
    public DataSource peek(String worldUid) {
        return pools.get(worldUid);
    }

    /** Number of currently open world databases. */
    public int openCount() {
        return pools.size();
    }

    /** Read-only snapshot of the open world uids. */
    public Set<String> openWorlds() {
        return Set.copyOf(pools.keySet());
    }

    /**
     * Closes one world: compact to disk first when configured, then close the pool. Unknown uids are ignored.
     */
    public void release(String worldUid) {
        HikariDataSource ds = pools.remove(worldUid);
        if (ds == null) {
            return;
        }
        if (properties.isCompactOnClose()) {
            compact(worldUid, ds);
        }
        ds.close();
        log.info("[world-store] 已关闭世界库 uid={}", worldUid);
    }

    /** Closes every world pool, called on shutdown. */
    public void releaseAll() {
        for (String uid : Set.copyOf(pools.keySet())) {
            release(uid);
        }
    }

    /** Creates the pool and runs the world migrations. */
    private HikariDataSource createAndMigrate(String worldUid) {
        Path dbFile = paths.worldDbFile(worldUid);
        try {
            Files.createDirectories(dbFile.getParent());
        } catch (Exception e) {
            throw new IllegalStateException("创建世界目录失败：" + dbFile.getParent(), e);
        }

        HikariConfig cfg = new HikariConfig();
        cfg.setJdbcUrl(paths.worldDbUrl(worldUid));
        cfg.setUsername(username);
        cfg.setPassword(password);
        cfg.setPoolName("world-" + worldUid);
        cfg.setMaximumPoolSize(Math.max(1, properties.getPoolSize()));
        cfg.setMinimumIdle(0);
        cfg.setAutoCommit(true);
        // The database file is opened exclusively, so allow a generous connect timeout: a long engine
        // transaction must not turn into a mount failure.
        cfg.setConnectionTimeout(10_000L);
        HikariDataSource ds = new HikariDataSource(cfg);

        boolean fresh = !Files.exists(dbFile);
        try {
            migrate(worldUid, ds);
        } catch (RuntimeException e) {
            ds.close();
            throw e;
        }
        log.info("[world-store] 世界库已打开 uid={} 新建={} 池={} 上限={}",
                worldUid, fresh, cfg.getPoolName(), cfg.getMaximumPoolSize());
        return ds;
    }

    /**
     * Runs programmatic Flyway with one instance per schema.
     *
     * Not one instance scanning the whole tree: each schema owns its tables and its
     * {@code flyway_history_<schema>} table, so a failure in one module stays local and a rerun cannot mark
     * another schema as out of order. Schemas have no cross-schema foreign keys, so the order only exists to
     * keep logs and failure diagnosis comparable.
     *
     * {@code LegacyBaselineGuard} runs first, between pool creation and Flyway: detecting an old database
     * needs a connection, and running it before Flyway keeps a legacy file from being recorded as migrated.
     */
    private void migrate(String worldUid, DataSource ds) {
        LegacyBaselineGuard.verify(ds, WorldSchemas.ALL, paths.worldDbFile(worldUid).toString(),
                "删除该世界目录（" + paths.worldDbFile(worldUid).getParent() + "）");
        for (String schema : WorldSchemas.ALL) {
            try {
                var result = org.flywaydb.core.Flyway.configure()
                        .dataSource(ds)
                        .locations(WorldSchemas.location(schema))
                        .schemas(schema)
                        .defaultSchema(schema)
                        .table(WorldSchemas.historyTable(schema))
                        // A world is always created by this version. A non-empty schema without history means
                        // the file was changed outside the app, and failing loudly beats baselining silently.
                        .baselineOnMigrate(false)
                        // A missing location would otherwise migrate zero scripts and look successful.
                        .failOnMissingLocations(true)
                        .load()
                        .migrate();
                if (result.migrationsExecuted > 0) {
                    log.info("[world-store] 世界库迁移完成 uid={} schema={} 执行={} 版本={}",
                            worldUid, schema, result.migrationsExecuted, result.targetSchemaVersion);
                }
            } catch (RuntimeException e) {
                throw new IllegalStateException("世界库迁移失败：" + worldUid + " schema=" + schema
                        + "（" + paths.worldDbFile(worldUid) + "）", e);
            }
        }
    }

    /** Compacts the file on close; a failure only warns, since it must not block closing a world. */
    private void compact(String worldUid, DataSource ds) {
        try (Connection c = ds.getConnection(); Statement st = c.createStatement()) {
            st.execute("SHUTDOWN COMPACT");
        } catch (SQLException e) {
            // SHUTDOWN closes the connection actively, so the driver often reports it as a closed connection.
            log.debug("[world-store] 关闭压缩返回异常（通常为连接被主动断开）uid={}：{}", worldUid, e.getMessage());
        } catch (RuntimeException e) {
            log.warn("[world-store] 关闭压缩失败 uid={}（不阻止关闭）：{}", worldUid, e.toString());
        }
    }
}

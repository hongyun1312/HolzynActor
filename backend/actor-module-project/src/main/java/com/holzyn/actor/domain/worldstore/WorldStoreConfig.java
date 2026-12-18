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
import org.flywaydb.core.Flyway;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.hibernate.autoconfigure.HibernatePropertiesCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

import javax.sql.DataSource;

/**
 * Spring wiring for world archive storage.
 *
 * Two pools plus a routing data source replace the single Boot-managed pool:
 *
 * dataSource(@Primary, routing) ──┬─▶ registryDataSource (catalog, direct)
 *                                 └─▶ world pools (lazy per uid, WorldDataSourceFactory)
 *
 * Four choices are deliberate. The routing data source must be {@code @Primary}, or JPA, JdbcTemplate and
 * Flyway keep resolving the catalog pool by type and the routing silently does nothing. The catalog pool is
 * a named bean because the index DAO and the mirror sync need a connection physically bound to the catalog.
 * The routing data source is not closeable, so each pool owns its own lifecycle. The write guard is
 * registered as an instance, because naming the class in yml would let Hibernate instantiate it with an
 * always-empty {@code MountedWorld}.
 *
 * Module: domain/worldstore (world archive storage).
 */
@Slf4j
@Configuration
public class WorldStoreConfig {

    /** Hibernate property holding the {@code StatementInspector} instance. */
    private static final String STATEMENT_INSPECTOR_KEY = "hibernate.session_factory.statement_inspector";

    /**
     * Catalog pool, connected directly and outside the routing.
     *
     * The JDBC URL comes from {@code WorldPaths#registryDbUrl()} rather than {@code spring.datasource.url},
     * so the world root and the catalog root always derive from the same {@code holzyn.actor.data-dir}
     * value. Flyway runs right after the pool is created, before any bean (JPA, index DAO, mirror sync) can
     * observe an empty schema; handing migration to a separate bean would depend on bean creation order,
     * and this repository has no full {@code @SpringBootTest} to catch a broken order.
     */
    @Bean(name = "registryDataSource", destroyMethod = "close")
    public DataSource registryDataSource(WorldPaths paths,
                                         @Value("${spring.datasource.username:sa}") String username,
                                         @Value("${spring.datasource.password:}") String password) {
        HikariConfig cfg = new HikariConfig();
        cfg.setJdbcUrl(paths.registryDbUrl());
        cfg.setUsername(username);
        cfg.setPassword(password);
        cfg.setPoolName("registry");
        // The catalog holds indexes and global settings: short, low-concurrency work, so eight connections
        // are enough without saturating the H2 write lock.
        cfg.setMaximumPoolSize(8);
        cfg.setMinimumIdle(1);
        cfg.setAutoCommit(true);
        cfg.setConnectionTimeout(10_000L);
        HikariDataSource dataSource = new HikariDataSource(cfg);
        log.info("[world-store] 目录库连接池已创建 pool=registry url={}", paths.registryDbUrl());
        LegacyBaselineGuard.verify(dataSource, RegistrySchema.SCHEMAS, paths.registryDbFile().toString(),
                "删除该目录库文件（holzyn-registry.mv.db）");
        // An empty file gets its seven schemas here (sys/ops/soc/act/per/sct/cmp).
        RegistrySchema.migrate(dataSource);
        return dataSource;
    }

    /**
     * Catalog Flyway instance, exposed for the schema status endpoint.
     *
     * It is only assembled, not executed: migration already happened when the pool was created. Declaring
     * the bean also makes Boot's Flyway auto-configuration back off, so two instances never fight over the
     * same database.
     */
    @Bean
    public Flyway registryFlyway(@Qualifier("registryDataSource") DataSource registry) {
        return RegistrySchema.load(registry);
    }

    /**
     * Primary data source: two-state routing between the catalog and the mounted world.
     *
     * Refuses to start when {@code allow-multi-mount} is true: with several worlds mounted there is no
     * unique default route, so a lost request context could write into another world.
     */
    @Bean(name = "dataSource")
    @Primary
    public DataSource dataSource(@Qualifier("registryDataSource") DataSource registry,
                                 WorldDataSourceFactory factory,
                                 MountedWorld mountedWorld,
                                 WorldStoreProperties properties) {
        if (properties.isAllowMultiMount()) {
            // Single active world is the only reason a lost request context still writes to the right place.
            throw new IllegalStateException("holzyn.actor.world-store.allow-multi-mount 必须为 false："
                    + "并行挂载多个世界会让默认路由（当前挂载世界）失去唯一性，"
                    + "此时丢失线程上下文就可能把数据写进另一个世界。");
        }
        return new WorldRoutingDataSource(registry, mountedWorld, factory::peek);
    }

    /**
     * Mount session service, the single entry point for mount and unmount.
     *
     * The index resolver is passed as a function so the session service never holds the catalog DAO, and the
     * catalog pool is attached afterwards for the read side of the mirror sync.
     */
    @Bean
    public WorldSessionService worldSessionService(WorldDataSourceFactory factory,
                                                   MountedWorld mountedWorld,
                                                   WorldPaths paths,
                                                   WorldManifestService manifests,
                                                   WorldMirrorSyncService mirrors,
                                                   WorldStoreProperties properties,
                                                   WorldIndexDao indexDao,
                                                   @Qualifier("registryDataSource") DataSource registry) {
        WorldSessionService service = new WorldSessionService(factory, mountedWorld, paths, manifests,
                mirrors, properties, indexDao::findIdByUid);
        service.setRegistryDataSource(registry);
        return service;
    }

    /**
     * Registers the global mirror write guard as Hibernate's {@code StatementInspector}.
     *
     * The guard is the Spring-managed instance holding {@code MountedWorld}, not a class name, so Hibernate
     * cannot build a second guard with an empty mount state.
     */
    @Bean
    public HibernatePropertiesCustomizer globalMirrorWriteGuardCustomizer(GlobalMirrorWriteGuard guard) {
        return properties -> properties.put(STATEMENT_INSPECTOR_KEY, guard);
    }
}

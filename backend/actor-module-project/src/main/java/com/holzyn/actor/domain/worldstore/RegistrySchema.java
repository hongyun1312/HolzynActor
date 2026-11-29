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
 * 目录库 schema 迁移（程序化 Flyway，V1.1.2-beta.1 起；R5 起 6 schema）。
 *
 * <p><b>为什么不再用 Boot 的 Flyway 自动装配</b>：自动装配只认 {@code spring.datasource.url}，
 * 而分档后"目录库在哪"必须由 {@link WorldPaths#registryDbUrl()} 单一派生。实测过两者会分叉：
 * {@code spring.datasource.url} 里的 {@code ${HOLOZYN_ACTOR_DATA_DIR:./data}} 与
 * {@code holzyn.actor.data-dir} 是两处独立解析，环境变量只改得动其中一处时，就会出现
 * "世界放在 A 目录、索引库在 B 目录"——这是分档方案最不能有的错（备份搬走的是一半）。</p>
 *
 * <p>于是目录库与世界库走<b>同一套</b>程序化迁移：位置在代码里写死（{@link #LOCATION}），
 * 连接串来自 {@link WorldPaths}，{@code spring.datasource.url} 降级为兜底（仅供 {@code remote}
 * 等遗留 profile 使用）。</p>
 *
 * <p><b>R5 起目录库按 schema 拆基线</b>（{@code sys/ops/soc/act/per/sct}，陪伴域上线后追加 {@code cmp}）：
 * 每个 schema 一份基线、
 * 一个 Flyway 实例、一张独立历史表 {@code flyway_history_<schema>}。为什么不合并成一个 Flyway：
 * 合并后所有基线都会落在 {@code PUBLIC}，而表名里带 schema 时 H2 会建在别处、历史表却留在
 * {@code PUBLIC}，一旦某个 schema 迁移失败，"哪些 schema 已迁移"就说不清了。</p>
 *
 * <p>为什么 {@code baselineOnMigrate(false)}：空库由本版本首次创建；若在承载历史数据的库上
 * 打基线，会把"旧库被误当目录库"这类事故悄悄盖住——这一步之后紧接着由
 * {@link RegistryDataMigrator} 显式搬数据，搬没搬得动必须留证据。</p>
 *
 * <p>所属模块：domain/worldstore（世界存档存储）</p>
 */
public final class RegistrySchema {

    /** 目录库的 7 个 schema（顺序固定：依赖少的先建） */
    public static final java.util.List<String> SCHEMAS = java.util.List.of(
            "sys", "ops", "soc", "act", "per", "sct", "cmp");

    /** 目录库迁移脚本根；每个 schema 一个子目录（R5 起） */
    public static final String LOCATION = "classpath:db/migration/registry";

    private static final Logger log = LoggerFactory.getLogger(RegistrySchema.class);

    private RegistrySchema() {
    }

    /**
     * 在给定连接池上执行目录库迁移（幂等：已是最新则什么都不做）。
     *
     * @param dataSource 目录库连接池
     *
     * @return 本次实际执行的迁移数（各 schema 合计）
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
     * 装配目录库 Flyway 实例（供 {@code /api/system/schema} 查询迁移状态）。
     *
     * <p>只 {@code load()} 不 {@code migrate()}：真正的迁移在建池时就做完了；
     * 返回 {@code sys} 那个实例即可代表整体版本（其余 schema 与它同批演进）。</p>
     *
     * @param dataSource 目录库连接池
     *
     * @return Flyway 实例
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
                .failOnMissingLocations(true);
    }
}

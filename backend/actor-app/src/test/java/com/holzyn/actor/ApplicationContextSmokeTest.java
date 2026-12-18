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

package com.holzyn.actor;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Wiring smoke test, added during the refactor to close a known gap of the engineering rules.
 *
 * It is mandatory because a real measurement found 465 test files and 4,285 cases in this repository,
 * none of which loaded the Spring context. Problems such as a mistyped yml key, a broken placeholder, a
 * bean cycle, or an artifact that was never wired therefore stayed green in unit tests and only failed on
 * a real start, and a refactor is exactly when such problems appear, as when a module is missed after
 * splitting artifacts or a scan path is written wrong. The design document lists a green test suite that
 * cannot start as a circuit breaker, and this test is the probe of that breaker.
 *
 * It lives in actor-app because the application class sits in the only packaging point. Placing it in the
 * legacy artifact would create a reverse legacy to app dependency, which the star topology forbids.
 *
 * Isolation discipline applies and no real data may be touched. The data directory, upload directory, and
 * catalog database URL all point into target/smoke-* and disappear with mvn clean. The H2 TCP server on
 * port 9092 and the demo world injection are switched off, so no real port is taken and no real database is
 * written. The port is RANDOM_PORT, so port 18080 is not occupied.
 *
 * It is not an integration test: it creates no world, calls no AI, and mounts no world database. It answers
 * one question only, whether these 1,100 classes still start under today's wiring and whether the catalog
 * database still migrates.
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                // Two independent lookups, the fallback of spring.datasource.url and holzyn.actor.data-dir,
                // must point at the same place, otherwise the old incident repeats in which the world lived
                // in one directory and the index database in another.
                "HOLOZYN_ACTOR_DATA_DIR=target/smoke-data",
                "holzyn.actor.data-dir=target/smoke-data",
                "HOLOZYN_ACTOR_UPLOAD_DIR=target/smoke-uploads",
                "holzyn.actor.upload-dir=target/smoke-uploads",
                "spring.datasource.url=jdbc:h2:file:target/smoke-data/holzyn-registry;MODE=MySQL;DATABASE_TO_LOWER=TRUE;CASE_INSENSITIVE_IDENTIFIERS=TRUE;LOCK_TIMEOUT=10000",
                "holzyn.actor.h2.tcp-enabled=false",
                "holzyn.actor.demo-world.seed-enabled=false",
        })
class ApplicationContextSmokeTest {

    @Autowired
    private ApplicationContext context;

    @Autowired
    private DataSource dataSource;

    /** The random port is written to local.server.port by the test framework, which avoids depending on the @LocalServerPort package path that may move in Boot 4. */
    private int webPort() {
        String value = context.getEnvironment().getProperty("local.server.port");
        return value == null ? -1 : Integer.parseInt(value);
    }

    /**
     * The context starts and the bean count is on the expected order of magnitude.
     *
     * The threshold is 300 rather than an exact number because the bean count grows with every feature,
     * and pinning it would plant a false alarm. What must be caught is a collapse in magnitude, such as a
     * missed package scan or an unwired module; the real full count is far above 300.
     */
    @Test
    void 全量上下文可以装配起来() {
        assertNotNull(context, "ApplicationContext 未创建");
        int beanCount = context.getBeanDefinitionCount();
        System.out.println("[smoke] Bean 定义数 = " + beanCount + "，Web 端口 = " + webPort());
        assertTrue(beanCount > 300, "Bean 定义数异常偏低（" + beanCount + "），疑似构件未装配或扫包路径写错");
    }

    /** The web container really started, rather than only an empty ApplicationContext. */
    @Test
    void Web服务已监听随机端口() {
        assertTrue(webPort() > 0, "内嵌 Web 容器未启动，local.server.port=" + webPort());
    }

    /**
     * The programmatic Flyway migration of the catalog database, which runs the baseline of each schema,
     * really executed at startup.
     *
     * The assertion earns its place because the refactor changed the build and wiring, moving resources
     * from the legacy source tree into the jar. If a resource never reaches the classpath, Flyway fails
     * outright with failOnMissingLocations(true); conversely, if the location is right but the script never
     * runs, the history tables stay empty. Both cases are caught here.
     *
     * Since the schema split each schema has its own history table named flyway_history_<schema>, and the
     * assertions run per schema so that a single domain left unmigrated cannot hide behind a healthy total.
     */
    @Test
    void 目录库迁移已执行() {
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        int total = 0;
        for (String schema : com.holzyn.actor.domain.worldstore.RegistrySchema.SCHEMAS) {
            List<Integer> installed = jdbc.queryForList(
                    "SELECT installed_rank FROM " + schema + ".flyway_history_" + schema + " ORDER BY installed_rank",
                    Integer.class);
            assertTrue(!installed.isEmpty(),
                    "目录库 schema " + schema + " 的迁移历史为空（检查 classpath:db/migration/registry/" + schema
                            + " 是否打进构件）");
            total += installed.size();
        }
        System.out.println("[smoke] 目录库已执行迁移 " + total + " 个（"
                + com.holzyn.actor.domain.worldstore.RegistrySchema.SCHEMAS.size() + " 个 schema）");
    }

    /**
     * The AI budget block binds to its bean, key for key.
     *
     * <p>A typo in a yml key is silent: relaxed binding leaves the field at its Java default and the
     * guard then runs with a different configuration than the file on disk. Nothing outside a real
     * context can catch that, which is why the assertion lives here and not in the unit test that
     * constructs the guard by hand.</p>
     *
     * <p>The cap is pinned deliberately: it is a contract with the operator (a ceiling, and the
     * number the report quotes), so changing it must be a conscious edit in both places.</p>
     */
    @Test
    void AI预算配置已绑定() {
        com.holzyn.actor.ai.budget.AiBudgetGuard guard =
                context.getBean(com.holzyn.actor.ai.budget.AiBudgetGuard.class);
        assertTrue(guard.isEnabled(), "holzyn.actor.ai.budget.enabled 未绑定");
        assertEquals(10_000_000L, guard.getInputTokensPerGameDay(),
                "holzyn.actor.ai.budget.input-tokens-per-game-day 未绑定（改默认值请同步 application.yml 与本断言）");
        assertNotNull(guard.getSimClock(), "预算按游戏日结算，SimClock 必须注入");
    }
}

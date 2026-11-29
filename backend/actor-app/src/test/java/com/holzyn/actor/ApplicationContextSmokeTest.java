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

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 装配冒烟（重构 R1 补齐的护栏，对应 AGENTS.md §8.4.3 的已知缺口）。
 *
 * <p><b>为什么必须有它</b>：R0 实测本仓 465 个测试文件、4,285 个用例，<b>没有一个</b>加载 Spring 上下文。
 * 于是「yml 键名拼错、占位符写坏、Bean 环、构件没装配上」这类问题在单测里永远绿，
 * 只在真实启动时炸——而重构正是最容易造出这类问题的时候（拆构件后漏一个模块、扫包路径写错）。
 * 设计文档 §11.7 把「用例全绿但起不来」列为熔断条件，本测试就是那条熔断的探针。</p>
 *
 * <p><b>为什么放 actor-app</b>：启动类在唯一打包点（设计文档 §4.7）。放在 legacy 会形成
 * legacy → app 的反向依赖（星型拓扑明令禁止）。</p>
 *
 * <p><b>隔离纪律</b>（不许碰真实数据）：
 * <ul>
 *   <li>数据目录/上传目录/目录库 URL 全部指向 {@code target/smoke-*}（随 {@code mvn clean} 消失）；</li>
 *   <li>关掉 H2 TCP Server（9092）与示例世界注入，避免抢占真实端口/写真实库；</li>
 *   <li>端口用随机端口（{@code RANDOM_PORT}），不占 18080。</li>
 * </ul></p>
 *
 * <p>它<b>不是</b>集成测试：不建世界、不调 AI、不挂载世界库。它只回答一个问题——
 * 「把这 1,100+ 个类按今天的装配方式装起来，能不能起、目录库能不能迁移」。</p>
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                // 两处独立解析（spring.datasource.url 的兜底 + holzyn.actor.data-dir）必须指向同一处，
                // 否则就是历史上「世界在 A 目录、索引库在 B 目录」那个事故的重演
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

    /** 随机端口由测试框架写入 {@code local.server.port}，避免依赖 Boot 4 里可能搬迁的 {@code @LocalServerPort} 包路径。 */
    private int webPort() {
        String value = context.getEnvironment().getProperty("local.server.port");
        return value == null ? -1 : Integer.parseInt(value);
    }

    /**
     * 上下文能起来，且 Bean 数量在合理量级。
     *
     * <p>阈值取 300 而不是精确值：Bean 数会随功能增加而涨，钉死数字等于给自己埋一条假红灯；
     * 真正要拦的是「扫包漏了/模块没装配」这种量级坍塌（实测全量远大于 300）。</p>
     */
    @Test
    void 全量上下文可以装配起来() {
        assertNotNull(context, "ApplicationContext 未创建");
        int beanCount = context.getBeanDefinitionCount();
        System.out.println("[smoke] Bean 定义数 = " + beanCount + "，Web 端口 = " + webPort());
        assertTrue(beanCount > 300, "Bean 定义数异常偏低（" + beanCount + "），疑似构件未装配或扫包路径写错");
    }

    /** Web 容器真的起来了（不是只有 ApplicationContext 的空壳）。 */
    @Test
    void Web服务已监听随机端口() {
        assertTrue(webPort() > 0, "内嵌 Web 容器未启动，local.server.port=" + webPort());
    }

    /**
     * 目录库程序化 Flyway 迁移（RegistrySchema → 6 个 schema 基线）在启动时真的跑了。
     *
     * <p>这条断言的价值：R1 改的是构建与装配（资源从 ``backend/src/main/resources`` 由 legacy 打进 jar），
     * 一旦资源没进 classpath，Flyway 会以 {@code failOnMissingLocations(true)} 直接失败；
     * 反过来，如果迁移位置对了但脚本没执行，历史表就是空的。两者都能被这里抓住。</p>
     *
     * <p>R5 起每个 schema 一张历史表（{@code flyway_history_<schema>}）：逐 schema 断言，
     * 避免"sys 跑了、ops 没跑"这种只错一个域的情况被总数掩盖。</p>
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
}

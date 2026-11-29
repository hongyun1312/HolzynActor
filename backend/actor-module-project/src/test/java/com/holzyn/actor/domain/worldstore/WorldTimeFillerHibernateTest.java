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

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.hibernate.Transaction;
import org.hibernate.boot.registry.StandardServiceRegistry;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.hibernate.cfg.Configuration;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 标准列填充在<b>真实 Hibernate flush 流程</b>下的验收（R5-A3）。
 *
 * <p>为什么必须起 SessionFactory：{@link WorldTimeFiller} 继承
 * {@code DefaultFlushEntityEventListener}，它能生效的前提是「注册后确实接管了
 * {@code FLUSH_ENTITY} 事件、且脏检查发生在补值之后」。这两件事在纯单元测试里都测不出来：
 * 前者要 Hibernate 的监听器注册表，后者取决于补值发生在脏检查之前还是之后——顺序错了，
 * {@code updated_at} 不会进 UPDATE 语句，而且<b>不会报任何错</b>（列只是不更新）。</p>
 *
 * <p>断言的就是施工图 A3 的三条退出判据：
 * ① 新增行有 {@code game_second}（取世界时钟当前秒）；② {@code @Version} 两次写 +1；
 * ③ 业务显式写入的 {@code game_second} 不被覆盖（那些列是「事件发生时间」不是「落库时间」）。</p>
 *
 * <p>主键用 IDENTITY 而不是手工赋值：手工赋值的主键在 Hibernate 眼里是「游离实体」，
 * {@code persist} 会走游离插入并把版本号从 0 抬到 1——那测的是 Hibernate 的游离语义，
 * 不是真实世界的「自增主键新增」路径。</p>
 *
 * <p>所属模块：test/domain/worldstore</p>
 */
class WorldTimeFillerHibernateTest {

    private static final AtomicInteger SEQ = new AtomicInteger();

    private static final long GAME_SECOND = 86_400L * 3 + 3_600L; // D3 01:00

    private SessionFactory sessionFactory;

    private String url;

    /** 探针实体：映射到世界库形态的一张表（game_second / created_at / updated_at / row_version 齐全）。 */
    @Entity
    @Table(name = "zz_time_probe", schema = "wld")
    public static class Probe {

        @Id
        @GeneratedValue(strategy = GenerationType.IDENTITY)
        private Long id;

        @Column(name = "project_id")
        private Long projectId;

        @Column(name = "name")
        private String name;

        @Column(name = "game_second")
        private Long gameSecond;

        @Column(name = "created_at")
        private LocalDateTime createdAt;

        @Column(name = "updated_at")
        private LocalDateTime updatedAt;

        @Version
        @Column(name = "row_version", nullable = false)
        private long rowVersion;

        public Probe() {
        }

        Probe(Long projectId, String name) {
            this.projectId = projectId;
            this.name = name;
        }
    }

    /** 无世界时钟列的表（目录库形态）：填充器只补审计列，不得去查 wld.world_clock。 */
    @Entity
    @Table(name = "zz_time_registry", schema = "sys")
    public static class RegistryProbe {

        @Id
        @GeneratedValue(strategy = GenerationType.IDENTITY)
        private Long id;

        @Column(name = "name")
        private String name;

        @Column(name = "created_at")
        private LocalDateTime createdAt;

        @Column(name = "updated_at")
        private LocalDateTime updatedAt;

        @Version
        @Column(name = "row_version", nullable = false)
        private long rowVersion;

        public RegistryProbe() {
        }

        RegistryProbe(String name) {
            this.name = name;
        }
    }

    /**
     * 有世界时间列、但<b>没有项目归属列</b>的表（{@code act.action_log} / {@code soc.dialogue_message} /
     * {@code soc.talk_message} 的真实形态）：填充器必须回退读活动世界时钟，而不是写 0。
     */
    @Entity
    @Table(name = "zz_time_bare", schema = "act")
    public static class NoProjectProbe {

        @Id
        @GeneratedValue(strategy = GenerationType.IDENTITY)
        private Long id;

        @Column(name = "summary")
        private String summary;

        @Column(name = "game_second")
        private Long gameSecond;

        @Column(name = "created_at")
        private LocalDateTime createdAt;

        @Column(name = "updated_at")
        private LocalDateTime updatedAt;

        @Version
        @Column(name = "row_version", nullable = false)
        private long rowVersion;

        public NoProjectProbe() {
        }

        NoProjectProbe(String summary) {
            this.summary = summary;
        }
    }

    @BeforeEach
    void setUp() {
        url = "jdbc:h2:mem:time_filler_" + SEQ.incrementAndGet()
                + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE;CASE_INSENSITIVE_IDENTIFIERS=TRUE;DB_CLOSE_DELAY=-1";
        try (Connection c = DriverManager.getConnection(url, "sa", "");
             Statement st = c.createStatement()) {
            st.execute("create schema if not exists wld");
            st.execute("create schema if not exists sys");
            st.execute("create schema if not exists act");
            st.execute("create table wld.world_clock (project_id bigint primary key, last_game_second bigint)");
            st.execute("create table wld.zz_time_probe (id bigint generated by default as identity primary key, "
                    + "project_id bigint, name varchar(32), game_second bigint, created_at timestamp(6), "
                    + "updated_at timestamp(6), row_version bigint not null default 0)");
            st.execute("create table sys.zz_time_registry (id bigint generated by default as identity primary key, "
                    + "name varchar(32), created_at timestamp(6), updated_at timestamp(6), "
                    + "row_version bigint not null default 0)");
            st.execute("create table act.zz_time_bare (id bigint generated by default as identity primary key, "
                    + "summary varchar(64), game_second bigint, created_at timestamp(6), "
                    + "updated_at timestamp(6), row_version bigint not null default 0)");
            st.execute("insert into wld.world_clock (project_id, last_game_second) values (7, " + GAME_SECOND + ")");
        } catch (SQLException e) {
            throw new IllegalStateException("准备测试库失败", e);
        }

        StandardServiceRegistry registry = new StandardServiceRegistryBuilder()
                .applySetting("hibernate.connection.driver_class", "org.h2.Driver")
                .applySetting("hibernate.connection.url", url)
                .applySetting("hibernate.connection.username", "sa")
                .applySetting("hibernate.connection.password", "")
                .applySetting("hibernate.dialect", "org.hibernate.dialect.H2Dialect")
                .applySetting("hibernate.hbm2ddl.auto", "none")
                .applySetting("hibernate.show_sql", "true")
                .applySetting("hibernate.format_sql", "false")
                .build();
        sessionFactory = new Configuration()
                .addAnnotatedClass(Probe.class)
                .addAnnotatedClass(RegistryProbe.class)
                .addAnnotatedClass(NoProjectProbe.class)
                .buildSessionFactory(registry);

        WorldTimeFiller filler = new WorldTimeFiller(null, new WorldSecondReader());
        filler.installOn(sessionFactory.unwrap(SessionFactoryImplementor.class));
    }

    @AfterEach
    void tearDown() {
        if (sessionFactory != null) {
            sessionFactory.close();
        }
    }

    private long column(String sql) {
        try (Connection c = DriverManager.getConnection(url, "sa", "");
             Statement st = c.createStatement();
             ResultSet rs = st.executeQuery(sql)) {
            assertTrue(rs.next(), "查询无结果：" + sql);
            return rs.getLong(1);
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    private Object object(String sql) {
        try (Connection c = DriverManager.getConnection(url, "sa", "");
             Statement st = c.createStatement();
             ResultSet rs = st.executeQuery(sql)) {
            assertTrue(rs.next(), "查询无结果：" + sql);
            return rs.getObject(1);
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
    }

    private long persist(Probe probe) {
        try (Session session = sessionFactory.openSession()) {
            Transaction tx = session.beginTransaction();
            session.persist(probe);
            tx.commit();
        }
        assertNotNull(probe.id, "自增主键应被回填");
        return probe.id;
    }

    @Test
    @DisplayName("新增：game_second 取世界时钟当前秒，created_at/updated_at 自动补齐")
    void fillsGameSecondAndAuditColumnsOnInsert() {
        long id = persist(new Probe(7L, "第一次写入"));
        assertEquals(GAME_SECOND, column("select game_second from wld.zz_time_probe where id = " + id),
                "game_second 应由填充器从 wld.world_clock 取当前秒");
        assertNotNull(object("select created_at from wld.zz_time_probe where id = " + id), "created_at 应被填充");
        assertNotNull(object("select updated_at from wld.zz_time_probe where id = " + id), "updated_at 应被填充");
    }

    @Test
    @DisplayName("更新：row_version 两次写 +1（@Version 生效），game_second 不被覆盖")
    void bumpsRowVersionAndKeepsBusinessGameSecond() {
        long id = persist(new Probe(7L, "首写"));
        assertEquals(0L, column("select row_version from wld.zz_time_probe where id = " + id), "首次写入版本应为 0");

        touch(id, "改一次");
        assertEquals(1L, column("select row_version from wld.zz_time_probe where id = " + id),
                "更新一次版本应为 1（@Version 生效的判据）");

        touch(id, "改两次");
        assertEquals(2L, column("select row_version from wld.zz_time_probe where id = " + id), "更新两次版本应为 2");
        assertEquals(GAME_SECOND, column("select game_second from wld.zz_time_probe where id = " + id),
                "已存在的 game_second 不得被「落库时间」覆盖");
    }

    private void touch(long id, String name) {
        try (Session session = sessionFactory.openSession()) {
            Transaction tx = session.beginTransaction();
            session.find(Probe.class, id).name = name;
            tx.commit();
        }
    }

    @Test
    @DisplayName("业务值优先：显式写入的 game_second（事件发生秒）不被填充器改写")
    void keepsExplicitGameSecond() {
        Probe probe = new Probe(7L, "记忆形成");
        probe.gameSecond = 999L;
        long id = persist(probe);
        assertEquals(999L, column("select game_second from wld.zz_time_probe where id = " + id),
                "服务层显式写入的事件时刻优先于填充器的兜底值");
    }

    @Test
    @DisplayName("目录库形态（无 game_second 列）：不查世界时钟，只补审计列")
    void doesNotTouchWorldClockForRegistryTables() {
        RegistryProbe probe = new RegistryProbe("目录库行");
        try (Session session = sessionFactory.openSession()) {
            Transaction tx = session.beginTransaction();
            session.persist(probe);
            tx.commit();
        }
        long id = probe.id;
        assertNotNull(object("select created_at from sys.zz_time_registry where id = " + id), "created_at 应被填充");
        assertEquals(0L, column("select row_version from sys.zz_time_registry where id = " + id), "首次写入版本 0");
    }

    @Test
    @DisplayName("无项目归属列（action_log / dialogue_message / talk_message 形态）：game_second 取活动世界时钟，不再恒为 0")
    void fillsGameSecondWithoutProjectId() {
        NoProjectProbe probe = new NoProjectProbe("行动流水");
        try (Session session = sessionFactory.openSession()) {
            Transaction tx = session.beginTransaction();
            session.persist(probe);
            tx.commit();
        }
        assertEquals(GAME_SECOND, column("select game_second from act.zz_time_bare where id = " + probe.id),
                "没有 project_id 的表应回退读活动世界时钟，写入真实游戏秒而不是 0");
    }
}

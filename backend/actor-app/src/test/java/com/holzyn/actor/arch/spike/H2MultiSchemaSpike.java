package com.holzyn.actor.arch.spike;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.output.MigrateResult;
import org.hibernate.SessionFactory;
import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.registry.StandardServiceRegistry;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.hibernate.cfg.AvailableSettings;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 决策门 spike（设计文档 §7.2 / L0-5 / Q13）：H2 单文件库内「按模块分 schema」到底能不能用。
 *
 * <p>验证四件事，全部在一张临时 H2 文件库上做——<b>不启动应用、不碰 data/ 真库</b>：
 * <ol>
 *   <li>H2 单文件库内 {@code create schema} 多 schema 可行；</li>
 *   <li>JPA 实体逐类 {@code @Table(schema=...)} 后 CRUD 与关联正常（用 {@code hbm2ddl=validate} 反证映射与迁移一致）；</li>
 *   <li>程序化 Flyway 按 schema 分别 {@code schemas()/defaultSchema()/table()} 可行，各自独立历史表；</li>
 *   <li>跨 schema 查询（同库同用户）可用，含跨 schema 外键。</li>
 * </ol>
 *
 * <p>不参与默认 {@code mvn test}（类名不以 Test 结尾）。单独执行：
 * {@code mvn -f backend/pom.xml test -Dtest=H2MultiSchemaSpike}
 * 结论记录在 docs/架构/adr/ADR-0003-H2多schema数据隔离决策门.md。
 */
@DisplayName("spike: H2 单文件库多 schema（决策门 §7.2）")
public class H2MultiSchemaSpike {

    private static Path dbDir;
    private static String url;
    private static SessionFactory sessionFactory;

    @BeforeAll
    static void setUp() throws Exception {
        dbDir = Files.createTempDirectory("holzyn-h2-multischema-spike");
        url = "jdbc:h2:file:" + dbDir.resolve("world") + ";MODE=MySQL;DATABASE_TO_LOWER=TRUE"
                + ";CASE_INSENSITIVE_IDENTIFIERS=TRUE;LOCK_TIMEOUT=10000";
    }

    @AfterAll
    static void tearDown() throws Exception {
        if (sessionFactory != null) {
            sessionFactory.close();
        }
        try (Stream<Path> walk = Files.walk(dbDir)) {
            walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (Exception ignored) {
                    // 临时目录清理失败不影响结论
                }
            });
        }
    }

    @Test
    @DisplayName("① 多 schema + ② JPA @Table(schema) + ③ 多 Flyway 历史表 + ④ 跨 schema 查询")
    void 四项决策门() throws Exception {
        // ===== ① 多 schema：两张独立 Flyway 各自建 schema =====
        MigrateResult wld = Flyway.configure()
                .dataSource(url, "sa", "")
                .schemas("wld")
                .defaultSchema("wld")
                .table("flyway_history_wld")
                .locations("classpath:db/spike/wld")
                .load().migrate();

        MigrateResult act = Flyway.configure()
                .dataSource(url, "sa", "")
                .schemas("act")
                .defaultSchema("act")
                .table("flyway_history_act")
                .locations("classpath:db/spike/act")
                .load().migrate();

        assertEquals(1, wld.migrationsExecuted, "wld schema 应执行 1 个迁移");
        assertEquals(1, act.migrationsExecuted, "act schema 应执行 1 个迁移");

        // ===== ③ 两个独立历史表，互不覆盖 =====
        try (Connection connection = DriverManager.getConnection(url, "sa", "")) {
            assertEquals(1, count(connection,
                    "select count(*) from information_schema.tables "
                            + "where table_schema = 'wld' and table_name = 'flyway_history_wld'"),
                    "wld schema 内应有自己的迁移历史表");
            assertEquals(1, count(connection,
                    "select count(*) from information_schema.tables "
                            + "where table_schema = 'act' and table_name = 'flyway_history_act'"),
                    "act schema 内应有自己的迁移历史表");
            assertEquals(0, count(connection,
                    "select count(*) from information_schema.tables "
                            + "where table_schema = 'wld' and table_name = 'flyway_history_act'"),
                    "act 的历史表不得串到 wld schema");
            assertEquals(1, count(connection,
                    "select count(*) from wld.world_thing where 1 = 0") + 1,
                    "wld.world_thing 可查询");
        }

        // ===== ② JPA：@Table(schema=) + 关联；hbm2ddl=validate 反证映射与 Flyway DDL 一致 =====
        sessionFactory = buildSessionFactory();
        Long worldId;
        try (var session = sessionFactory.openSession()) {
            session.beginTransaction();
            WorldThing world = new WorldThing();
            world.name = "青屿镇";
            world.createdAt = LocalDateTime.now();
            session.persist(world);

            ActorThing actor = new ActorThing();
            actor.name = "沈砚";
            actor.worldId = world.id;
            actor.createdAt = LocalDateTime.now();
            session.persist(actor);
            session.getTransaction().commit();
            worldId = world.id;
            assertNotNull(worldId, "identity 主键应回填");
        }

        try (var session = sessionFactory.openSession()) {
            WorldThing loaded = session.find(WorldThing.class, worldId);
            assertNotNull(loaded, "跨 schema 映射的实体应能按主键读回");
            assertEquals("青屿镇", loaded.name);
        }

        // ===== ④ 跨 schema 查询 + 跨 schema 外键 =====
        try (Connection connection = DriverManager.getConnection(url, "sa", "")) {
            assertEquals(1, count(connection,
                    "select count(*) from act.actor_thing a join wld.world_thing w on w.id = a.world_id "
                            + "where w.name = '青屿镇'"),
                    "同一用户下跨 schema join 应可用");
            // 跨 schema 外键必须真实生效：删父表行应被拒绝
            boolean fkEnforced = false;
            try (Statement statement = connection.createStatement()) {
                statement.executeUpdate("delete from wld.world_thing where id = " + worldId);
            } catch (Exception expected) {
                fkEnforced = true;
            }
            assertTrue(fkEnforced, "跨 schema 外键应真实生效（否则域内一致性没有物理保障）");
        }

        System.out.println("""
                ============================================================
                [spike] H2 多 schema 决策门：4/4 通过
                  ① 单文件库 create schema（wld / act）            PASS
                  ② JPA @Table(schema=) CRUD + identity 主键       PASS
                     （hbm2ddl=validate 通过 = 实体映射与 Flyway DDL 一致）
                  ③ 每 schema 独立 Flyway 历史表                    PASS
                  ④ 跨 schema join + 跨 schema 外键约束             PASS
                结论：可采用「世界库内按模块分 8 个 schema」（设计文档 §7.2 判定规则第 1 分支）
                ============================================================""");
    }

    private static SessionFactory buildSessionFactory() {
        StandardServiceRegistry registry = new StandardServiceRegistryBuilder()
                .applySetting(AvailableSettings.JAKARTA_JDBC_URL, url)
                .applySetting(AvailableSettings.JAKARTA_JDBC_USER, "sa")
                .applySetting(AvailableSettings.JAKARTA_JDBC_PASSWORD, "")
                .applySetting(AvailableSettings.DIALECT, "org.hibernate.dialect.H2Dialect")
                .applySetting(AvailableSettings.HBM2DDL_AUTO, "validate")
                .applySetting(AvailableSettings.SHOW_SQL, "false")
                .build();
        MetadataSources sources = new MetadataSources(registry);
        sources.addAnnotatedClass(WorldThing.class);
        sources.addAnnotatedClass(ActorThing.class);
        return sources.buildMetadata().buildSessionFactory();
    }

    private static int count(Connection connection, String sql) throws Exception {
        try (Statement statement = connection.createStatement();
             ResultSet rs = statement.executeQuery(sql)) {
            return rs.next() ? rs.getInt(1) : -1;
        }
    }

    // ===== spike 专用实体（只在测试期存在，不进主源码） =====

    @Entity
    @Table(name = "world_thing", schema = "wld")
    public static class WorldThing {
        @Id
        @GeneratedValue(strategy = GenerationType.IDENTITY)
        public Long id;

        @Column(length = 64, nullable = false)
        public String name;

        @Column(name = "created_at")
        public LocalDateTime createdAt;
    }

    @Entity
    @Table(name = "actor_thing", schema = "act")
    public static class ActorThing {
        @Id
        @GeneratedValue(strategy = GenerationType.IDENTITY)
        public Long id;

        @Column(length = 64, nullable = false)
        public String name;

        @Column(name = "world_id", nullable = false)
        public Long worldId;

        @Column(name = "created_at")
        public LocalDateTime createdAt;
    }
}

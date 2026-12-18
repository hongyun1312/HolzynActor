package com.holzyn.actor.app.config;

import com.holzyn.actor.shared.util.DataDirResolver;
import org.h2.tools.Server;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit test of the H2 TCP server configuration.
 * It covers resolution of the data directory, which prefers the system property and otherwise makes the default
 * relative data directory absolute, and the create, start, and stop lifecycle of the TCP server together with its
 * port and running state.
 */
class H2TcpServerConfigTest {

    /**
     * Data directory resolution: the system property wins, since the resolver already normalises it, and the
     * result is made absolute.
     */
    @Test
    void resolvedDataDirPrefersSystemProperty() {
        System.setProperty(DataDirResolver.ENV_DATA_DIR, "C:/any/data");
        try {
            String dir = H2TcpServerConfig.resolvedDataDir();
            assertTrue(Path.of(dir).isAbsolute(), "必须为绝对路径");
            assertTrue(dir.replace('\\', '/').endsWith("/data"), "应使用系统属性目录");
        } finally {
            System.clearProperty(DataDirResolver.ENV_DATA_DIR);
        }
    }

    /**
     * Data directory resolution: without an explicit setting the default relative data directory is used, made
     * absolute against the working directory.
     * The default branch is asserted only when the machine sets no data directory environment variable, since a
     * test cannot clear one, so the case is skipped as an assumption otherwise.
     */
    @Test
    void resolvedDataDirDefaultsToDataDir() {
        org.junit.jupiter.api.Assumptions.assumeTrue(
                System.getenv(DataDirResolver.ENV_DATA_DIR) == null,
                "本机设置了 HOLOZYN_ACTOR_DATA_DIR，跳过默认分支断言");
        System.clearProperty(DataDirResolver.ENV_DATA_DIR);
        String dir = H2TcpServerConfig.resolvedDataDir();
        assertTrue(Path.of(dir).isAbsolute(), "默认 ./data 也应绝对化");
        assertTrue(dir.endsWith("data"), "缺省应指向 <工作目录>/data，实际=" + dir);
    }

    /**
     * TCP server lifecycle: created but not started, then running on the right port after start, then stopped after stop.
     */
    @Test
    void createsAndStartsTcpServer() throws SQLException {
        Server server = new H2TcpServerConfig().h2TcpServer(19092, false);
        assertNotNull(server);
        assertFalse(server.isRunning(false), "创建后不应自动启动（由 Spring initMethod 启动）");
        server.start();
        try {
            assertTrue(server.isRunning(false), "start 后应运行");
            assertEquals(19092, server.getPort(), "监听端口应与配置一致");
        } finally {
            server.stop();
        }
        assertFalse(server.isRunning(false), "stop 后应停止");
    }
}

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

package com.holzyn.actor.app.config;

import com.holzyn.actor.shared.util.DataDirResolver;
import org.h2.tools.Server;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.nio.file.Path;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/**
 * H2 TCP server configuration that lets external tools connect while the application is running.
 *
 * The local H2 file database (jdbc:h2:file:...) is held under an exclusive file lock by the
 * application process, so tools such as DataGrip cannot open the file while the application runs.
 * This configuration starts an H2 TCP server inside the same JVM as the application: a client
 * connecting to jdbc:h2:tcp://localhost:9092/holzyn-registry is resolved by that server against
 * exactly the same absolute path as the datasource, because resolvedDataDir() uses the same
 * resolution as DataDirResolver, and the database instance already open in the JVM is reused. No
 * second file lock is created, the file is never opened twice, and both sides share one copy of
 * the data without risking corruption. The server closes automatically when the application
 * stops, through the bean destroy method.
 *
 * Since V1.1.2-beta.1, when world data moved into per-save files, TCP exposes the catalog
 * database only: the database name changed from holzyn-actor to holzyn-registry, and the catalog
 * database has been reduced to the 16 index and global tables. World databases live in
 * worlds/<uid>/world.mv.db and are deliberately not exposed, because design decision U5 requires
 * external tools to stay away from the file lock while a world is mounted. To inspect a world
 * database read-only, close the world, stop the application, and copy the file out.
 *
 * The JDBC URL sets MODE=MySQL, DATABASE_TO_LOWER=TRUE, and CASE_INSENSITIVE_IDENTIFIERS=TRUE, the
 * account is sa with an empty password, and the server listens on loopback only, because
 * -tcpAllowOthers is off by default and must be enabled explicitly for LAN or remote DataGrip
 * access.
 *
 * The switches are holzyn.actor.h2.tcp-enabled (default true), holzyn.actor.h2.tcp-port (default
 * 9092), and holzyn.actor.h2.tcp-allow-others (default false).
 */
@Configuration
public class H2TcpServerConfig {

    /** Default H2 TCP port, kept clear of the main 18080 port and used by DataGrip connections. */
    public static final int DEFAULT_TCP_PORT = 9092;

    /**
     * H2 TCP server bean, with start and stop managed by Spring.
     *
     * The port comes from holzyn.actor.h2.tcp-port (default 9092) and allowOthers from
     * holzyn.actor.h2.tcp-allow-others (default false, meaning loopback only). A creation failure
     * such as a port already in use propagates as a SQLException.
     */
    @Bean(initMethod = "start", destroyMethod = "stop")
    @ConditionalOnProperty(name = "holzyn.actor.h2.tcp-enabled", havingValue = "true", matchIfMissing = true)
    public Server h2TcpServer(
            @Value("${holzyn.actor.h2.tcp-port:9092}") int tcpPort,
            @Value("${holzyn.actor.h2.tcp-allow-others:false}") boolean allowOthers) throws SQLException {
        List<String> args = new ArrayList<>();
        args.add("-tcpPort");
        args.add(String.valueOf(tcpPort));
        // The -baseDir must resolve to the same absolute data directory as the datasource: a
        // client URL such as jdbc:h2:tcp://localhost:9092/holzyn-registry then maps to
        // <data dir>/holzyn-registry, the same database name as the application file URL, so the
        // instance already open in this JVM is reused.
        args.add("-baseDir");
        args.add(resolvedDataDir());
        if (allowOthers) {
            // Loopback only by default; LAN or remote DataGrip access needs this flag. The
            // database has no authentication, so it must never be exposed to the internet.
            args.add("-tcpAllowOthers");
        }
        return Server.createTcpServer(args.toArray(String[]::new));
    }

    /**
     * Resolves the absolute data directory with exactly the rules the datasource uses, and is
     * testable on its own.
     *
     * The precedence matches DataDirResolver: the system property, which DataDirResolver sets
     * during main, then the environment variable, then the default ./data. The path is made
     * absolute and normalized so that the TCP base directory and the datasource file URL point at
     * the same location, for example C:\Users\...\HolzynActor\data.
     */
    static String resolvedDataDir() {
        String dir = System.getProperty(DataDirResolver.ENV_DATA_DIR);
        if (dir == null || dir.isBlank()) {
            dir = System.getenv(DataDirResolver.ENV_DATA_DIR);
        }
        if (dir == null || dir.isBlank()) {
            dir = "./data";
        }
        return Path.of(dir).toAbsolutePath().normalize().toString();
    }
}

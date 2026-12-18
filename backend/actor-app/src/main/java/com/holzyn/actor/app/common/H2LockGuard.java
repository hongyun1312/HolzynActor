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

package com.holzyn.actor.app.common;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationEnvironmentPreparedEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.core.env.Environment;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

/**
 * Startup guard for the H2 database file lock.
 *
 * Before the Spring context and Hibernate initialize, it probes whether the local H2 file
 * database is already held exclusively by another HolzynActor instance and, if so, prints a
 * clear message and exits instead of surfacing a screenful of raw H2 stack trace such as
 * "Database may be already in use" or "The file is locked", which users misread as a code
 * defect.
 *
 * The guard listens to ApplicationEnvironmentPreparedEvent, where the environment is ready
 * and the datasource URL has been resolved including environment variables, and inspects
 * only jdbc:h2:file: URLs, because the exclusive lock exists only for file databases while
 * in-memory stores and remote MySQL are skipped. The probe opens one JDBC connection with
 * the same URL: success proves the database is free, and closing the probe releases its
 * lock so startup continues. A failure reporting already in use, locked, or 90020 means
 * another instance holds the database, so a clear message is printed and System.exit(1) is
 * called. Every other failure, such as a missing driver or an invalid path, fails open and
 * leaves the precise error to the regular startup path, so the guard never blocks a
 * legitimate start.
 *
 * The lock is an OS-level file lock, which is why two backends cannot share one dataset.
 * Typical triggers are IntelliJ and java -jar or run.bat running at the same time, or a
 * leftover background jar that never exited.
 */
public class H2LockGuard implements ApplicationListener<ApplicationEnvironmentPreparedEvent> {

    private static final Logger log = LoggerFactory.getLogger(H2LockGuard.class);

    @Override
    public void onApplicationEvent(ApplicationEnvironmentPreparedEvent event) {
        Environment env = event.getEnvironment();
        String url = env.getProperty("spring.datasource.url", "");
        // Only local H2 file databases are checked: the exclusive lock applies to files,
        // while in-memory stores and remote MySQL are skipped.
        if (url == null || !url.startsWith("jdbc:h2:file:")) {
            return;
        }
        try {
            Class.forName("org.h2.Driver");
        } catch (ClassNotFoundException e) {
            return; // The H2 driver is missing, which cannot happen in normal operation:
                    // fail open and let the subsequent startup path report the failure.
        }
        String user = env.getProperty("spring.datasource.username", "sa");
        String pass = env.getProperty("spring.datasource.password", "");
        try (Connection ignored = DriverManager.getConnection(url, user, pass)) {
            // A successful connection means the database is free; closing the probe releases
            // its lock and startup continues.
        } catch (SQLException e) {
            String msg = e.getMessage() == null ? "" : e.getMessage();
            boolean locked = msg.contains("already in use") || msg.contains("locked")
                    || msg.contains("90020");
            if (locked) {
                // Another instance holds the database: print a clear message and exit. This is
                // the expected outcome of the single-instance file lock, not a code defect.
                System.err.println();
                System.err.println("============================================================");
                System.err.println("[HolzynActor] 启动失败：H2 数据库被另一个实例占用");
                System.err.println("  数据库：" + url);
                System.err.println("  H2 为单实例文件锁：同一时刻只允许一个后端进程访问 data/holzyn-actor.mv.db。");
                System.err.println("  请先关闭其他后端进程（IntelliJ 运行 / run.bat / java -jar / 后台残留 java），");
                System.err.println("  再重新启动本应用。");
                System.err.println("============================================================");
                System.err.println();
                System.exit(1);
            } else {
                // Any other connection error, such as an invalid path: warn only and let the
                // regular startup path report the precise cause.
                log.warn("H2 连接预检异常（放行，交由启动流程处理）: {}", msg);
            }
        }
    }
}

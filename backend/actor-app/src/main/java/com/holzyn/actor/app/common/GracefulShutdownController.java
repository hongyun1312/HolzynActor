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

import com.holzyn.actor.shared.error.R;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ApplicationContext;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Graceful shutdown controller.
 *
 * Exposes POST /api/system/shutdown, which the desktop client calls before updating or
 * quitting so that the Spring context closes normally, the datasource is released, H2
 * flushes cleanly, and the JVM then exits on its own. The Electron main process waits for
 * that exit and kills the process tree only after a timeout (desktop/main.js
 * stopBackendGracefully).
 *
 * Security: the endpoint carries local shutdown semantics only, the desktop client uses a
 * random port bound to 127.0.0.1, and remote deployments can disable the endpoint with the
 * HOLZYN_ACTOR_SYSTEM_SHUTDOWN_ENABLED=false environment variable.
 */
@RestController
@RequestMapping("/api/system")
public class GracefulShutdownController {

    private static final Logger log = LoggerFactory.getLogger(GracefulShutdownController.class);

    private final ApplicationContext context;
    private final boolean shutdownEnabled;

    public GracefulShutdownController(ApplicationContext context,
                                      @Value("${holzyn.actor.system.shutdown-enabled:true}") boolean shutdownEnabled) {
        this.context = context;
        this.shutdownEnabled = shutdownEnabled;
    }

    /**
     * Graceful shutdown endpoint: the response is flushed first, then the Spring context is
     * closed 300 ms later so that the client receives its acknowledgement in time.
     */
    @PostMapping("/shutdown")
    public R<Map<String, Object>> shutdown() {
        if (!shutdownEnabled) {
            log.warn("[system] 优雅关闭端点已被禁用（shutdown-enabled=false）");
            return R.fail(403, "shutdown disabled");
        }
        log.info("[system] 收到优雅关闭请求，300ms 后关闭 Spring 上下文（H2 干净落盘）");
        // Shutdown timing fix: the previous implementation used
        // Executors.newSingleThreadExecutor with a non-daemon thread and never shut the pool
        // down. SpringApplication.exit() closes the context but does not end the JVM, so the
        // lingering non-daemon thread kept the process alive and the desktop client could only
        // kill it after the full 8 s timeout (real log: the context closed at 19:20:04.459 and
        // taskkill ran at 19:20:12.132). A daemon thread plus an explicit System.exit after the
        // context closes preserves the flush semantics and cuts exit time from about 8 s to
        // under 1 s.
        Thread shutdownThread = new Thread(() -> {
            try {
                Thread.sleep(300);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            int code = SpringApplication.exit(context, () -> 0);
            log.info("[system] Spring 上下文已关闭，exitCode={}，随后结束 JVM（守护线程，不拖延退出）", code);
            // End the JVM explicitly: closing the context only releases resources, and whether
            // the process exits still depends on any remaining non-daemon threads.
            exitJvm(code);
        }, "holzyn-graceful-shutdown");
        shutdownThread.setDaemon(true);
        shutdownThread.start();
        return R.ok(Map.of("status", "shutting-down"));
    }

    /**
     * Ends the current JVM (production implementation).
     *
     * It is an overridable package-private method only so that the regression test can assert
 * that the JVM really ends once the context has closed. The incident missed
     * exactly that step: the context was closed while the JVM stayed alive because of
     * lingering non-daemon threads, so every desktop exit waited the full 8 s timeout before
     * the process was killed (real log: 19:20:04.459 to 19:20:12.132). Calling System.exit
     * directly from a test would also take the Surefire process down, hence this seam.
     */
    void exitJvm(int code) {
        System.exit(code);
    }
}

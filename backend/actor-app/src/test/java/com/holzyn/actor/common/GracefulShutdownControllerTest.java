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

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.ExitCodeGenerator;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;

import java.util.Collections;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Regression test pinning the requirement that graceful shutdown really ends the JVM, which came from the
 * desktop incident where quitting waited eight seconds.
 *
 * The desktop log of the incident read as follows: the shutdown request arrived at 19:20:04, the Spring context
 * closed at 19:20:04 with exit code 0, so the flush itself took only 0.33 seconds, and at 19:20:12 the graceful
 * exit timed out and the process tree was killed, meaning the JVM had idled another eight seconds before the
 * kill.
 *
 * There were two root causes and both were needed. First, SpringApplication.exit closes the context but never
 * ends the JVM. Second, the original implementation used a single thread executor whose thread was not a daemon
 * and whose pool was never shut down, so the pool thread stayed alive after the task finished and the JVM could
 * never exit.
 *
 * The test guards both points: the exit must be called after the context closes, and the executing thread must
 * be a daemon. The production code keeps a replaceable exit point for this test, because calling the real system
 * exit would take the test process down with it.
 *
 * The class belongs to the system level shutdown endpoint of the common module.
 */
class GracefulShutdownControllerTest {

    /** A testable controller that intercepts the JVM exit, recording the exit code and the executing thread so that the test JVM is never really terminated. */
    private static final class TestableController extends GracefulShutdownController {

        private final AtomicInteger exitCode = new AtomicInteger(Integer.MIN_VALUE);
        private final AtomicReference<Thread> exitThread = new AtomicReference<>();

        private TestableController(ApplicationContext context) {
            super(context, true);
        }

        @Override
        void exitJvm(int code) {
            exitCode.set(code);
            exitThread.set(Thread.currentThread());
        }
    }

    @Test
    @DisplayName("优雅关闭：关闭上下文后必须结束 JVM，且执行线程是守护线程")
    void shutdown_endsJvmOnDaemonThreadAfterClosingContext() throws Exception {
        ConfigurableApplicationContext context = mock(ConfigurableApplicationContext.class);
        when(context.getBeansOfType(ExitCodeGenerator.class)).thenReturn(Collections.emptyMap());

        TestableController controller = new TestableController(context);
        R<Map<String, Object>> result = controller.shutdown();

        assertEquals(200, result.getCode(), "关闭请求应立即受理（先返回响应，再由后台线程收尾）");
        assertEquals("shutting-down", result.getData().get("status"));

        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (controller.exitCode.get() == Integer.MIN_VALUE && System.nanoTime() < deadline) {
            Thread.sleep(20);
        }

        assertNotEquals(Integer.MIN_VALUE, controller.exitCode.get(),
                "上下文关闭后必须结束 JVM：漏掉这一步，JVM 会因残留非守护线程不退出，桌面端只能等 8s 强杀");
        assertEquals(0, controller.exitCode.get(), "无损关闭应以 0 退出");
        verify(context, timeout(3000)).close();

        Thread shutdownThread = controller.exitThread.get();
        assertNotNull(shutdownThread, "必须记录到执行退出的线程");
        assertTrue(shutdownThread.isDaemon(),
                "关闭线程必须是守护线程：非守护线程残留本身就是 JVM 无法退出的根因");
        assertEquals("holzyn-graceful-shutdown", shutdownThread.getName());
    }

    @Test
    @DisplayName("端点被禁用时不关闭上下文、不结束 JVM")
    void shutdownDisabled_doesNothing() {
        ConfigurableApplicationContext context = mock(ConfigurableApplicationContext.class);
        GracefulShutdownController controller = new GracefulShutdownController(context, false);

        R<Map<String, Object>> result = controller.shutdown();

        assertEquals(403, result.getCode());
        verifyNoInteractions(context);
    }
}

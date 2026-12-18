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
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.awt.Desktop;
import java.awt.Desktop.Action;
import java.net.URI;

/**
 * Packaged desktop mode: opens the local web UI in the default browser once startup
 * completes (desktop packaging).
 *
 * Background: jpackage turns the application into a console-less executable that starts a
 * local service on http://127.0.0.1:18080 and gives no visible sign of a successful start,
 * which leaves users unsure whether anything happened. This component opens that address
 * in the default browser as soon as the context is ready and thereby supplies the start-up
 * feedback a desktop application needs.
 *
 * The component is registered only in packaged desktop mode, selected by
 * -Dholzyn.actor.packaged=true (injected through jpackage --java-options and sharing its
 * source with DataDirResolver.isPackaged), so development and server modes leave it
 * unregistered and unaffected. Opening can be disabled with the property
 * holzyn.actor.packaged.auto-open (default true) set to false, or by passing --no-open on
 * the command line for troubleshooting and unattended runs.
 *
 * Failures degrade silently with a WARN and never block startup; when no browser is
 * installed or the environment is headless, the log prints the address to open manually.
 * The implementation follows the DemoWorldSeeder pattern: an ApplicationRunner whose
 * failure does not abort startup.
 */
@Component
@ConditionalOnProperty(name = "holzyn.actor.packaged", havingValue = "true")
public class DesktopAutoOpen implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DesktopAutoOpen.class);

    /** Opt-out argument: either --no-open or no-open skips opening the browser. */
    static final String DISABLE_ARG = "no-open";

    @Value("${server.port:18080}")
    private int port;

    @Value("${holzyn.actor.packaged.auto-open:true}")
    private boolean autoOpen;

    @Override
    public void run(ApplicationArguments args) {
        if (!autoOpen || containsArg(args, DISABLE_ARG)) {
            return;
        }
        String url = "http://127.0.0.1:" + port;
        try {
            openBrowser(url);
            log.info("[桌面端] 已在默认浏览器打开 {}（关闭控制台窗口即退出应用）", url);
        } catch (Exception e) {
            log.warn("[桌面端] 自动打开浏览器失败（可手动访问 {}）：{}", url, e.getMessage());
        }
    }

    /**
     * Checks whether the start-up arguments carry the given flag, accepting both the
     * --name option form and the bare name non-option form.
     */
    static boolean containsArg(ApplicationArguments args, String name) {
        if (args == null) {
            return false;
        }
        for (String nonOption : args.getNonOptionArgs()) {
            if (("--" + name).equals(nonOption) || name.equals(nonOption)) {
                return true;
            }
        }
        for (String option : args.getOptionNames()) {
            if (name.equals(option) || ("--" + name).equals(option)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Opens the address in the default browser using a cross-platform fallback chain:
     * java.awt.Desktop first, then rundll32 on Windows, open on macOS, and xdg-open on
     * Linux. Failures propagate to the caller, which downgrades them to a WARN.
     */
    static void openBrowser(String url) throws Exception {
        if (Desktop.isDesktopSupported()) {
            Desktop desktop = Desktop.getDesktop();
            if (desktop.isSupported(Action.BROWSE)) {
                desktop.browse(URI.create(url));
                return;
            }
        }
        String os = System.getProperty("os.name", "").toLowerCase();
        if (os.contains("win")) {
            new ProcessBuilder("rundll32", "url.dll,FileProtocolHandler", url).start();
            return;
        }
        if (os.contains("mac") || os.contains("darwin")) {
            new ProcessBuilder("open", url).start();
            return;
        }
        new ProcessBuilder("xdg-open", url).start();
    }
}

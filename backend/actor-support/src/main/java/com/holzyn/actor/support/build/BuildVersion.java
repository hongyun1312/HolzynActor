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

package com.holzyn.actor.support.build;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Properties;

/**
 * 运行构件的版本号读取（诊断/总览页展示用）。
 *
 * <p><b>为什么不写常量</b>：版本号的唯一事实在 {@code backend/pom.xml}。代码里再抄一份，
 * 升级时必然漏改一处——实跑里就出现过「jar 是 1.1.4、总览页写死 1.1.2」的排障误导。</p>
 *
 * <p><b>为什么先读 Maven 描述符再读清单</b>：应用以 Spring Boot 可执行 jar 运行时，
 * 业务类在 {@code BOOT-INF/lib} 的嵌套构件里，嵌套 jar 的清单不带 {@code Implementation-Version}
 * （只有主清单有）；而每个构件 jar 都带 {@code META-INF/maven/.../pom.properties}，
 * 从类路径能稳定读到。开发态（{@code target/classes}）两者都没有，返回 {@code dev} 是诚实的：
 * 它不是任何发行版本。</p>
 */
public final class BuildVersion {

    /** 读不到任何构件元数据时的占位值（开发态/未打包运行时）。 */
    public static final String UNKNOWN_VERSION = "dev";

    /** 依次尝试的构件描述符：应用主构件优先，其次本支撑构件（两者版本同源）。 */
    private static final List<String> POM_PROPERTIES = List.of(
            "/META-INF/maven/com.holzyn/actor-app/pom.properties",
            "/META-INF/maven/com.holzyn/actor-support/pom.properties");

    private static final String VERSION = resolve();

    private BuildVersion() {
    }

    /**
     * 当前运行构件的版本。
     *
     * @return 版本号（永不 {@code null}；未知时为 {@link #UNKNOWN_VERSION}）
     */
    public static String version() {
        return VERSION;
    }

    private static String resolve() {
        Package pkg = BuildVersion.class.getPackage();
        if (pkg != null) {
            String manifestVersion = pkg.getImplementationVersion();
            if (manifestVersion != null && !manifestVersion.isBlank()) {
                return manifestVersion.trim();
            }
        }
        for (String path : POM_PROPERTIES) {
            String version = readPomVersion(path);
            if (version != null) {
                return version;
            }
        }
        return UNKNOWN_VERSION;
    }

    private static String readPomVersion(String path) {
        try (InputStream in = BuildVersion.class.getResourceAsStream(path)) {
            if (in == null) {
                return null;
            }
            Properties properties = new Properties();
            properties.load(in);
            String version = properties.getProperty("version");
            return version == null || version.isBlank() ? null : version.trim();
        } catch (IOException ignored) {
            // 读不到就换下一个来源：版本只用于展示，不该因为它启动失败
            return null;
        }
    }
}

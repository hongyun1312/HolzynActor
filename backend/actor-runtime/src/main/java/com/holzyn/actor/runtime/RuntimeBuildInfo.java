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

package com.holzyn.actor.runtime;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

/**
 * harness 版本读取（R4a；用于 {@code /actuator/modules} 的 {@code container.version}）。
 *
 * <p><b>为什么不写一个常量</b>：版本号的唯一事实在 {@code backend/pom.xml}。代码里再写一份常量，
 * 升级时必然漏改一处——仓库里 {@code VersionConsistencyTest} 就是在治这种病（重构前
 * {@code VERSION} / pom / package.json / build.bat 四处不一致，打包脚本静默取到旧 jar）。
 * 所以这里只做「读」，不抄。</p>
 *
 * <p><b>三级回落</b>：jar 清单的 {@code Implementation-Version} → Maven 写进 jar 的
 * {@code META-INF/maven/.../pom.properties} → {@code dev}。开发态（{@code target/classes}）
 * 两者都没有，返回 {@code dev} 是<b>诚实</b>的：它不是任何发行版本，不该冒充。</p>
 */
public final class RuntimeBuildInfo {

    /** 读不到任何构件元数据时的占位值（开发态/未打包运行时）。 */
    public static final String UNKNOWN_VERSION = "dev";

    private static final String POM_PROPERTIES =
            "/META-INF/maven/com.holzyn/actor-runtime/pom.properties";

    private static final String VERSION = resolve();

    private RuntimeBuildInfo() {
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
        Package runtimePackage = RuntimeBuildInfo.class.getPackage();
        if (runtimePackage != null) {
            String manifestVersion = runtimePackage.getImplementationVersion();
            if (manifestVersion != null && !manifestVersion.isBlank()) {
                return manifestVersion.trim();
            }
        }
        try (InputStream in = RuntimeBuildInfo.class.getResourceAsStream(POM_PROPERTIES)) {
            if (in != null) {
                Properties properties = new Properties();
                properties.load(in);
                String version = properties.getProperty("version");
                if (version != null && !version.isBlank()) {
                    return version.trim();
                }
            }
        } catch (IOException ignored) {
            // 读不到就回落 dev：版本只用于展示，不该因为它启动失败。
        }
        return UNKNOWN_VERSION;
    }
}

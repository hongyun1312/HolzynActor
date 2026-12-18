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

package com.holzyn.actor.domain.debug.service;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Properties;

// Version of the running artifact, used by the diagnostics overview.
//
// The only source of truth is backend/pom.xml; a copy in code drifts, and a real incident showed a
// 1.1.4 jar reporting 1.1.2. Business classes live in nested jars of a Spring Boot executable, whose
// manifests carry no Implementation-Version (only the top-level manifest does), but every artifact jar
// ships META-INF/maven/.../pom.properties, which is readable from the class path. Dev mode has neither,
// so "dev" is the honest answer there rather than any release number.
public final class BuildVersion {

    // Placeholder when no artifact metadata is readable (dev mode or an unpackaged run).
    public static final String UNKNOWN_VERSION = "dev";

    // Application artifact first, then this module; both inherit the version from the parent POM.
    private static final List<String> POM_PROPERTIES = List.of(
            "/META-INF/maven/com.holzyn/actor-app/pom.properties",
            "/META-INF/maven/com.holzyn/actor-module-ops/pom.properties");

    private static final String VERSION = resolve();

    private BuildVersion() {
    }

    // Version of the running artifact; never null, UNKNOWN_VERSION when nothing could be read.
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
            // A missing version is a display problem only; it must never fail startup.
            return null;
        }
    }
}

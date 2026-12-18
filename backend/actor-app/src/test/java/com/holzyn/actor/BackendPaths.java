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

package com.holzyn.actor;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Repository path location on the test side, for the ledgers and baselines under backend/architecture/.
 *
 * It exists because the surefire working directory is the artifact directory, backend/actor-app, rather
 * than the repository root, while ledgers such as the architecture text files live by design in
 * backend/architecture. Walking up level by level from the current directory to find the architecture
 * directory is the only lookup that does not depend on the level the tests start from.
 *
 * It is one shared method rather than one copy per test because MappingsSnapshotTest, which owns the
 * routing baseline, and RandomSourceGuardTest, which owns the random source allow list, read the same
 * directory under the same fail-immediately-if-missing semantics. Two copies would eventually drift into
 * one looking for architecture and the other for backend/architecture, and the symptom would be a
 * baseline that looks updated while it was written somewhere else, a silent failure far harder to trace
 * than an error.
 */
public final class BackendPaths {

    /** Maximum number of levels searched upwards, from the artifact directory through backend to the repository root, with one level of headroom. */
    private static final int MAX_DEPTH = 4;

    private BackendPaths() {
    }

    /**
     * Locates a file under backend/architecture/.
     *
     * The caller passes the file name, for example mappings-baseline.txt. The returned absolute path may
     * not exist yet, since the caller decides whether it must. An IllegalStateException is thrown when no
     * architecture directory is found within four levels upwards.
     */
    public static Path architecture(String fileName) {
        return backendRoot().resolve("architecture").resolve(fileName);
    }

    /**
     * Locates the backend/ directory, which is also the root of the main source scan: the legacy
     * src/main/java tree and the directory of the same name under every actor-* artifact both sit below it.
     *
     * The absolute path of the backend directory is returned. An IllegalStateException is thrown when no
     * architecture directory is found within four levels upwards.
     */
    public static Path backendRoot() {
        Path dir = Path.of("").toAbsolutePath();
        for (int depth = 0; depth < MAX_DEPTH && dir != null; depth++) {
            if (isBackendRoot(dir)) {
                return dir;
            }
            dir = dir.getParent();
        }
        throw new IllegalStateException(
                "找不到 backend 目录（应包含 architecture/ 或 actor-app/pom.xml，见 BackendPaths 注释）");
    }

    /**
     * Decides whether a directory at one level is backend/.
     *
     * Either landmark is sufficient: architecture/, which a full checkout carrying the ledgers has, or
     * actor-app/pom.xml, which a source-only checkout has. The second landmark lets source-scanning guards
     * run in a trimmed checkout, while a guard that reads a ledger still fails clearly on the missing file
     * instead of passing silently.
     */
    private static boolean isBackendRoot(Path dir) {
        return Files.isDirectory(dir.resolve("architecture"))
                || Files.isRegularFile(dir.resolve("actor-app").resolve("pom.xml"));
    }
}

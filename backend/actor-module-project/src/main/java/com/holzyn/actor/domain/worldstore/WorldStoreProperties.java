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

package com.holzyn.actor.domain.worldstore;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Storage layout of world archives ({@code holzyn.actor.world-store.*}).
 *
 * It is a separate section from {@code holzyn.actor.world.*}: the latter configures simulation and time
 * scaling, while this one configures where data lives. Sharing one namespace would make "change the clock
 * rate" and "change the archive directory" indistinguishable during troubleshooting.
 *
 * {@code allow-multi-mount} is false by design: the safety of the split layout rests on exactly one world
 * database being open, so a lost routing key falls back to the mounted world and cannot hit a second writer.
 * Allowing parallel mounts would invalidate that premise and require explicit thread-level routing.
 *
 * Module: domain/worldstore (world archive storage).
 */
@Component
@ConfigurationProperties(prefix = "holzyn.actor.world-store")
@Getter
@Setter
public class WorldStoreProperties {

    /**
     * World root directory (empty means {@code <data-dir>/worlds}).
     *
     * Deriving the default instead of hard-coding it keeps the archive next to the data directory, so
     * copying the folder carries the worlds along.
     */
    private String rootDir = "";

    /** Catalog file name, relative to the data directory and without the {@code .mv.db} suffix. */
    private String registryFile = "holzyn-registry";

    /** Whether several worlds may be mounted at once; must stay false for the single-active-world model. */
    private boolean allowMultiMount = false;

    /** Rebuild the twelve global read-only mirror tables from the catalog on every open. */
    private boolean mirrorRefreshOnOpen = true;

    /**
     * Upper bound of a world pool.
     *
     * Raised from 4 to 12 because four connections are consumed by a single tick: at 240x tick rate the
     * engine reported {@code Could not open JPA EntityManager for transaction} and then
     * {@code Table "profile" not found}, i.e. a connection exhausted during the tick fell back to the catalog.
     * H2 files allow one writer and many readers, so readers are what needs headroom.
     */
    private int poolSize = 12;

    /** Run {@code SHUTDOWN COMPACT} on close; H2 otherwise compacts for only about 200 ms and keeps pages. */
    private boolean compactOnClose = true;

    /**
     * Archive root directory (empty means {@code <data-dir>/archive}).
     *
     * It holds archived world directories and pre-migration copies of the old single-file database. It has
     * to share the root with the data directory, otherwise a machine move would only carry half of the data.
     */
    private String archiveDir = "";
}

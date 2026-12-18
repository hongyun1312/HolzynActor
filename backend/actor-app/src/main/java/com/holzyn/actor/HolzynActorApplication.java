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

import com.holzyn.actor.app.common.H2LockGuard;
import com.holzyn.actor.shared.util.DataDirResolver;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Application entry point for HolzynActor, the AI-driven NPC roleplay module.
 *
 * Boots the standalone backend service that hosts projects and world settings, character
 * cards, dialogue, actions, standard NPCs, knowledge-base memory, and model provider
 * management, together with its own login and registration flow built on the shared
 * Casdoor OIDC configuration.
 */
@SpringBootApplication
@EnableScheduling
public class HolzynActorApplication {

    /**
     * Application entry point.
     *
     * H2LockGuard probes whether the local H2 file database is already held by another
     * instance before Hibernate initializes and, when it is, reports the conflict in plain
     * language instead of dumping the raw H2 stack trace. DataDirResolver.normalizeDefaults()
     * redirects the data and upload directories to data/ and uploads/ at the repository root
     * when IntelliJ starts with backend as the working directory, so a fresh clone reads the
     * same data (see DataDirResolver).
     */
    public static void main(String[] args) {
        // Normalize the data directories first: the system properties must be set before the
        // Spring context is created, otherwise the datasource URL placeholders resolve to the
        // original paths.
        DataDirResolver.normalizeDefaults();
        SpringApplication app = new SpringApplication(HolzynActorApplication.class);
        app.addListeners(new H2LockGuard());
        app.run(args);
    }
}
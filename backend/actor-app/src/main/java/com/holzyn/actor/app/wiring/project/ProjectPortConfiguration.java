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

package com.holzyn.actor.app.wiring.project;

import com.holzyn.actor.domain.project.plugin.WorldLifecyclePortAdapter;

import com.holzyn.actor.domain.project.service.WorldInitService;
import com.holzyn.actor.domain.worldstore.WorldIndexDao;
import com.holzyn.actor.shared.port.project.WorldLifecyclePort;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Transitional assembly of the project side ports.
 *
 * A separate configuration class exists because the read-only ProjectPort is assembled in transition.platform,
 * together with the three base ports of the platform batch, while the write side of the world lifecycle belongs to
 *. Putting the write port into the platform configuration class would hide which batch introduced it, so tracing
 * who added a bean would require reading the git history.
 */
@Configuration
public class ProjectPortConfiguration {

    /**
     * World lifecycle port that creates a world, runs the six initialization steps and records the
     * gallery classification snapshot, backed by the world initialization service and the index DAO.
     */
    @Bean
    @ConditionalOnMissingBean(WorldLifecyclePort.class)
    public WorldLifecyclePort worldLifecyclePort(WorldInitService worldInitService, WorldIndexDao indexDao) {
        return new WorldLifecyclePortAdapter(worldInitService, indexDao);
    }
}

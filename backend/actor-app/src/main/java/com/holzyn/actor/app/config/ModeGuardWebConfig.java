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

package com.holzyn.actor.app.config;

import com.holzyn.actor.app.web.ModeCapabilityInterceptor;
import com.holzyn.actor.shared.port.world.OperatingModePort;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Registers ModeCapabilityInterceptor, the guard for the capabilities of the current operating
 * mode.
 *
 * A separate WebMvcConfigurer exists because the existing WebMvcConfig takes @Value constructor
 * parameters and is instantiated directly by tests, so adding a dependency there would break those
 * construction sites, which AGENTS section 8.1.2 forbids. Spring allows several WebMvcConfigurer
 * beans side by side, each owning one concern.
 *
 * An ObjectProvider is used instead of a direct injection because the mode port is provided by the
 * world artifact and may be absent in slice tests and trimmed assemblies. A missing guard should
 * mean no interception rather than a failed start, and turning an optional dependency into a hard
 * one would make every context that assembles only part of the artifacts fail.
 *
 * The order is 10, after the global context interceptor, because historically only WorldContext
 * switched which database a request reads. The guard reads the mode row from the world database,
 * and if the guard were ever placed on a @GlobalContext interface, running earlier would read the
 * mounted world database and report the mode of another project, which is a silent misjudgement.
 * Running later fails outright because the catalog database has no such table, and that error is
 * unambiguous.
 *
 * Only /api/** is intercepted, leaving static resources and SSE heartbeats out. The requests
 * actually blocked are the methods explicitly annotated with @RequiresModeCapability, and every
 * other request pays only one annotation lookup.
 *
 * Owning module: app, the assembly layer.
 */
@Slf4j
@Configuration
public class ModeGuardWebConfig implements WebMvcConfigurer {

    /** Operating mode port, optional because trimmed assemblies and slice tests may not provide it. */
    private final ObjectProvider<OperatingModePort> operatingModePort;

    /**
     * Creates the configuration with the given operating mode port provider.
     */
    public ModeGuardWebConfig(ObjectProvider<OperatingModePort> operatingModePort) {
        this.operatingModePort = operatingModePort;
    }

    /**
     * Registers the capability guard, skipping registration and logging a WARN when the port is
     * absent.
     */
    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        OperatingModePort port = operatingModePort.getIfAvailable();
        if (port == null) {
            log.warn("[模式守卫] 未装配 OperatingModePort，运行模式接口守卫关闭（世界推进闸门仍生效）");
            return;
        }
        registry.addInterceptor(new ModeCapabilityInterceptor(port))
                .addPathPatterns("/api/**")
                .order(10);
    }
}

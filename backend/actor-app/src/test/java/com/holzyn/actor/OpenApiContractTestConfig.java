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

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.web.method.HandlerMethod;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Stabilisation settings for contract export, which apply in tests only.
 *
 * A custom operationId is mandatory because springdoc uses the Java method name by default and appends a
 * numeric suffix on a clash, and that suffix depends on scan order and can change between builds. Generated
 * client method names come straight from the operationId, so once it drifts the migration of 411 hand-written
 * functions works yesterday and no longer matches today. The format is fixed here as <controller>_<method>,
 * with the Controller suffix removed from the controller name and everything lowercased.
 *
 * A tag is mandatory because springdoc 3.x no longer tags a controller that has no @Tag annotation, so all 502
 * operations land in a single DefaultApi and the generated code becomes one giant class that cannot be
 * migrated domain by domain and breaks the one module one entry point rule. The tag is the controller name
 * with the suffix removed, and the generator produces XxxApi from it.
 *
 * The info version is hard-coded because v0 is a springdoc placeholder, and committing it would force the
 * contract to change on every version bump for pure noise. The current refactor version is pinned here and is
 * updated together with the release.
 */
@TestConfiguration
public class OpenApiContractTestConfig {

    /** API version carried in the contract, sourced from the project version of the POM and upgraded with the release. */
    private static final String API_VERSION = "1.1.5-beta.1";

    @Bean
    public OpenAPI contractOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("HolzynActor API")
                        .version(API_VERSION)
                        .description("由 OpenApiSpecExportTest 从控制器注解导出；禁止手改。"));
    }

    @Bean
    public OperationCustomizer stableOperationIds() {
        return (operation, handlerMethod) -> {
            String controller = controllerName(handlerMethod);
            operation.setOperationId(controller.toLowerCase(Locale.ROOT) + "_" + handlerMethod.getMethod().getName());
            // springdoc first inserts a kebab-case default tag such as action-controller, so the tag must be
            // overwritten rather than added only when absent, otherwise the generated API class is named
            // ActionControllerApi instead of the domain grouped ActionApi.
            operation.setTags(new ArrayList<>(List.of(controller)));
            return operation;
        };
    }

    private static String controllerName(HandlerMethod handlerMethod) {
        return handlerMethod.getBeanType().getSimpleName().replaceAll("Controller$", "");
    }
}

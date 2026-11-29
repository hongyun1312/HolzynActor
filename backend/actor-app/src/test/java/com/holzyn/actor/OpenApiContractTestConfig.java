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
 * 契约导出的稳定化配置（R6-A3；只在测试态生效）。
 *
 * <p><b>为什么必须自定义 operationId</b>：springdoc 默认把 Java 方法名当 operationId，
 * 重名时补 {@code _1}/{@code _6}——后缀取决于扫描顺序，换一次构建就可能变。生成客户端的方法名
 * 直接来自 operationId，一旦它漂移，411 个手写函数的迁移结果就会「昨天能跑、今天对不上」。
 * 这里固定为 {@code <controller>_<method>}（controller 去掉 Controller 后缀、全小写）。</p>
 *
 * <p><b>为什么必须加 tag</b>：springdoc 3.x 对没有 {@code @Tag} 的控制器不再自动打 tag，
 * 结果是 502 个操作全落进一个 {@code DefaultApi}——生成出来是一个巨型类，既无法按域迁移，
 * 也违背「一模块一出口」的读法。tag 取控制器名（去后缀），生成器据此产出 {@code XxxApi}。</p>
 *
 * <p><b>为什么 info.version 写死</b>：{@code v0} 是 springdoc 的占位值，进 git 后每次升级版本
 * 都要改契约，纯噪声；这里固定为当前重构版本，发版时随 R7 统一更新。</p>
 */
@TestConfiguration
public class OpenApiContractTestConfig {

    /** 契约里的 API 版本（与 pom 的 project.version 同源，R7 统一升级）。 */
    private static final String API_VERSION = "1.1.4-beta.1";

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
            // springdoc 会先塞一个 kebab-case 默认 tag（action-controller），必须覆盖而不是「为空才加」，
            // 否则生成器的 Api 类名会变成 ActionControllerApi，而不是按域分组的 ActionApi
            operation.setTags(new ArrayList<>(List.of(controller)));
            return operation;
        };
    }

    private static String controllerName(HandlerMethod handlerMethod) {
        return handlerMethod.getBeanType().getSimpleName().replaceAll("Controller$", "");
    }
}

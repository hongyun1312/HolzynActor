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

package com.holzyn.actor.runtime.endpoint;

import com.holzyn.actor.runtime.module.ModuleRegistry;
import com.holzyn.actor.runtime.module.ModuleReport;
import org.springframework.boot.actuate.endpoint.annotation.Endpoint;
import org.springframework.boot.actuate.endpoint.annotation.ReadOperation;
import org.springframework.stereotype.Component;

/**
 * {@code GET /actuator/modules}（R4a；施工图 §4.5 / §6.6）。
 *
 * <p><b>为什么用 Actuator 自定义端点而不是普通 {@code @RestController}</b>：
 * {@code /actuator/**} 是运维面的既定前缀，未来接 Prometheus / 健康探针不会与业务 API 抢路径；
 * {@code @Endpoint} 还能同时适配 HTTP 与 JMX（这里只用到 HTTP，但形状是对的）。</p>
 *
 * <p><b>为什么只暴露 {@code health,modules}</b>：{@code mappings} / {@code beans} / {@code env}
 * 会把整个应用的内部结构、Bean 名、配置值摊开在运维面上，信息面最小化是安全默认。
 * {@code mappings} 的回归基线改用上下文快照（施工图 D6），不靠暴露端点。</p>
 *
 * <p><b>失败语义：装配失败也返回 200</b>。端点返回 {@code state=FAILED + failures[]}，
 * 不抛 500——运维要能在「起不来」的时候看见诊断，而不是看到一个空白错误页。
 * 真正的 fail-fast 发生在启动阶段（{@code strict-bindings=true} 时上下文根本起不来），
 * 端点能返回 FAILED 的场景本来就是 {@code strict-bindings=false} 的降级模式。</p>
 *
 * <p><b>访问面</b>：端点自身不做地址判断（Boot 4.1 已移除 Boot 3 的请求级
 * {@code EndpointFilter}），回环限制由装配点的 servlet 过滤器承担，见
 * {@code actor-app} 的 {@code ActuatorAccessFilter}。</p>
 */
@Component
@Endpoint(id = "modules")
public class ModulesEndpoint {

    private final ModuleRegistry registry;

    /**
     * 构造器注入（R03：禁止字段注入）。
     *
     * @param registry 模块登记表
     */
    public ModulesEndpoint(ModuleRegistry registry) {
        this.registry = registry;
    }

    /**
     * 模块清单与端口绑定关系。
     *
     * @return 报告（永不 {@code null}；扫描前为 STARTING 空报告）
     */
    @ReadOperation
    public ModuleReport modules() {
        return registry.snapshot();
    }
}

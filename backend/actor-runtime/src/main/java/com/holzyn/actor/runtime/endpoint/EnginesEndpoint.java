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

import com.holzyn.actor.runtime.engine.EngineReport;
import com.holzyn.actor.runtime.engine.EngineReportService;
import org.springframework.boot.actuate.endpoint.annotation.Endpoint;
import org.springframework.boot.actuate.endpoint.annotation.ReadOperation;
import org.springframework.stereotype.Component;

/**
 * {@code GET /actuator/engines}（P1 引擎边界地基）。
 *
 * <p><b>它与 {@code /actuator/modules} 的分工</b>：{@code modules} 回答「装了哪些插件、
 * 端口绑给谁、有没有冲突」；{@code engines} 回答「这些插件在架构上属于世界引擎、角色
 * 引擎还是共享内核」。两者读同一份 {@code ModuleRegistry} 快照，不各自扫描。</p>
 *
 * <p><b>为什么用 Actuator 自定义端点</b>：与 {@code ModulesEndpoint} 同一条理由——
 * {@code /actuator/**} 是运维面既定前缀，不会与业务 API 抢路径；回环限制由装配点的
 * {@code ActuatorAccessFilter} 承担，容器不引入 Web 依赖。</p>
 *
 * <p><b>失败语义</b>：容器未扫描完成时返回三个空引擎，而不是 404/500；装配失败时仍返回
 * 200，模块状态由 {@code ModuleReport} 的 {@code DOWN} 表达。真正的 fail-fast 在启动阶段
 * （{@code strict-bindings=true}），端点只做诊断。</p>
 */
@Component
@Endpoint(id = "engines")
public class EnginesEndpoint {

    /** 引擎诊断服务。 */
    private final EngineReportService service;

    /**
     * 构造器注入（R03：禁止字段注入）。
     *
     * @param service 引擎诊断服务
     */
    public EnginesEndpoint(EngineReportService service) {
        this.service = service;
    }

    /**
     * 三个逻辑引擎的模块视图与汇总。
     *
     * @return 报告（永不 {@code null}）
     */
    @ReadOperation
    public EngineReport engines() {
        return service.report();
    }
}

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

package com.holzyn.actor.runtime.module;

import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.stereotype.Component;

/**
 * 容器健康指示器（R4a；施工图 §5.4 第 7 步）。
 *
 * <p><b>它回答「容器自己好不好」，不回答「世界好不好」</b>：世界是否推进、AI 是否可用分别是
 * 业务与网关的健康项。把三件事混进一个 indicator，会让 {@code /actuator/health} 变成
 * 「任何一处不对就 DOWN」，运维再也没法从状态码区分「进程残废」和「世界暂停」。</p>
 *
 * <p><b>为什么 DISABLED 报 {@code UNKNOWN} 而不是 {@code UP}</b>：容器被显式关掉时，
 * 「模块清单为空」不是健康问题，但也绝不是「一切正常」。UNKNOWN 是唯一不会骗人的状态
 * ——它会出现在 health 详情里，而不会把聚合状态拉成 DOWN（避免误触发自动重启）。</p>
 *
 * <p><b>Bean 名为什么要带 {@code HealthIndicator} 后缀</b>：Spring Boot 按「Bean 名去掉该后缀」
 * 生成 health 里的 key，所以 {@code modulesHealthIndicator} 会显示为 {@code modules}，
 * 与 {@code /actuator/health} 的既有条目命名风格一致。</p>
 */
@Component("modulesHealthIndicator")
public class ModuleHealthIndicator implements HealthIndicator {

    private final ModuleRegistry registry;

    /**
     * 构造器注入（R03：禁止字段注入）。
     *
     * @param registry 模块登记表
     */
    public ModuleHealthIndicator(ModuleRegistry registry) {
        this.registry = registry;
    }

    @Override
    public Health health() {
        ModuleReport report = registry.snapshot();
        ModuleReport.Container container = report.container();
        return switch (container.state()) {
            case READY -> Health.up()
                    .withDetail("modules", report.totals().modules())
                    .withDetail("ports", report.totals().ports())
                    .withDetail("boundPorts", report.totals().boundPorts())
                    .withDetail("unboundPorts", report.totals().unboundPorts())
                    .withDetail("journal", container.journalStatus())
                    .build();
            case FAILED -> Health.down()
                    .withDetail("state", container.state())
                    .withDetail("failures", container.failures())
                    .build();
            case DISABLED -> Health.unknown()
                    .withDetail("state", container.state())
                    .withDetail("reason", "holzyn.actor.runtime.enabled=false")
                    .build();
            default -> Health.unknown()
                    .withDetail("state", container.state())
                    .build();
        };
    }
}

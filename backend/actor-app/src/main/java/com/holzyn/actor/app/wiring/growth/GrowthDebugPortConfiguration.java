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

package com.holzyn.actor.app.wiring.growth;

import com.holzyn.actor.domain.growth.plugin.GrowthDebugPortAdapter;

import com.holzyn.actor.domain.growth.genetic.OffspringGenerator;
import com.holzyn.actor.domain.growth.legacy.LegacyService;
import com.holzyn.actor.domain.growth.romance.MarriageService;
import com.holzyn.actor.shared.port.GrowthDebugPort;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 成长域调试端口的过渡装配（入边批次 · P109）。
 *
 * <p><b>为什么单独一个配置类而不是塞进 {@code NpcPortConfiguration}</b>：那个类装的是
 * <b>npc</b> 构件提供的端口；本类装的是 <b>growth</b> 构件提供的端口。按提供方分文件，
 * R7 搬迁时整个文件跟着 growth 走，不用从别人的配置里把 {@code @Bean} 抠出来。</p>
 *
 * <p><b>为什么四个依赖都是普通构造注入</b>：三个成长门面无开关、无环（它们不在决策策略链上），
 * 角色仓储是启动期就有的 JPA 仓库。</p>
 */
@Configuration
public class GrowthDebugPortConfiguration {

    /**
     * 成长域调试触发端口（开发者控制台的三条测试操作入边收口）。
     *
     * @param marriageService 婚姻（婚礼全链路）服务
     *
     * @param legacyService 身故遗产转移服务
     *
     * @param offspringGenerator 新生儿生成器
     *
     * @param diagnosticsPort 角色档案投影（按引用寻人）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(GrowthDebugPort.class)
    public GrowthDebugPort growthDebugPort(MarriageService marriageService,
                                           LegacyService legacyService,
                                           OffspringGenerator offspringGenerator,
                                           com.holzyn.actor.shared.port.NpcDiagnosticsPort diagnosticsPort) {
        return new GrowthDebugPortAdapter(marriageService, legacyService, offspringGenerator,
                diagnosticsPort);
    }
}

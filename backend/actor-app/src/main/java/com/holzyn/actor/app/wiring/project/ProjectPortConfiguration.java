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
import com.holzyn.actor.shared.port.WorldLifecyclePort;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * project 侧端口的过渡装配。
 *
 * <p><b>为什么单独一个配置类</b>：project 的只读端口（{@code ProjectPort}）装配在
 * {@code transition.platform}（它由 platform 批次的三个基础端口一起落地），而世界生命周期的
 * 写侧属于 B4。把写端口塞进 platform 的配置类会让「哪个批次引入了它」在装配层看不出来——
 * 排查「这个 Bean 是谁加的」时只能翻 git。</p>
 */
@Configuration
public class ProjectPortConfiguration {

    /**
     * 世界生命周期端口（建世界/初始化 6 步）。
     *
     * @param worldInitService 世界初始化服务
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(WorldLifecyclePort.class)
    public WorldLifecyclePort worldLifecyclePort(WorldInitService worldInitService) {
        return new WorldLifecyclePortAdapter(worldInitService);
    }
}

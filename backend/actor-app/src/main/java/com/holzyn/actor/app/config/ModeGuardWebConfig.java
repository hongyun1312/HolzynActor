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
import com.holzyn.actor.shared.port.OperatingModePort;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 注册 {@link ModeCapabilityInterceptor}（运行模式能力守卫）。
 *
 * <p><b>为什么单独一个 {@code WebMvcConfigurer}</b>：既有 {@code WebMvcConfig} 的构造器带
 * {@code @Value} 参数并被测试直接 {@code new}，往里加依赖会打断那些构造点（AGENTS §8.1.2 禁止改
 * 既有构造器签名）。Spring 允许多个 {@code WebMvcConfigurer} 并存，各管一段。</p>
 *
 * <p><b>为什么用 {@link ObjectProvider} 而不是直接注入</b>：模式端口由 world 构件提供，切片测试
 * 与裁剪装配下可能不存在。守卫缺失时应该「不拦」而不是「起不来」——把可选依赖做成硬依赖，
 * 只会让任何一个只装配了部分构件的上下文全部失败。</p>
 *
 * <p><b>为什么排在全局上下文拦截器之后（order=10）</b>：历史上只有
 * {@code WorldContext} 会切换「这次请求读哪个库」。守卫读的是世界库里的模式行，若某天有人把模式
 * 守卫标注到 {@code @GlobalContext} 接口上，排在前面会读到挂载世界的库并给出「另一个项目的模式」——
 * 那是静默的错误判定。排在后面会因目录库没有该表而直接报错，错得清楚。</p>
 *
 * <p>只挂 {@code /api/**}：静态资源、SSE 心跳不参与。真正被拦的只有显式标注了
 * {@code @RequiresModeCapability} 的方法，其余请求只多一次注解查找。</p>
 *
 * <p>所属模块：app（装配层）</p>
 */
@Slf4j
@Configuration
public class ModeGuardWebConfig implements WebMvcConfigurer {

    /** 运行模式端口（可选：构件裁剪/切片测试时可能不存在） */
    private final ObjectProvider<OperatingModePort> operatingModePort;

    /**
     * 创建配置。
     *
     * @param operatingModePort 运行模式端口提供者
     */
    public ModeGuardWebConfig(ObjectProvider<OperatingModePort> operatingModePort) {
        this.operatingModePort = operatingModePort;
    }

    /**
     * 注册能力守卫（端口缺失时跳过并留一条 WARN）。
     *
     * @param registry 拦截器注册表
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

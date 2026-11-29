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

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

/**
 * 容器生命周期（R4a；施工图 §5.4）。
 *
 * <p><b>为什么用 {@link SmartLifecycle} 而不是 {@code ApplicationReadyEvent} 监听器</b>：
 * ① 事件监听器抛异常只会被记日志，<b>不会让启动失败</b>——而装配失败必须 fail-fast；
 * ② {@code SmartLifecycle} 的 {@code stop()} 有确定的关闭顺序，容器能在「业务 Bean 还没拆」时
 * 先把状态置为 STOPPED，避免关闭期还有人读一个半死的报告。</p>
 *
 * <p><b>为什么 phase 取 0（默认）</b>：Spring 把 {@code SmartLifecycle} 按 phase 升序启动，
 * 内嵌 Web 服务器的 phase 是 {@code Integer.MAX_VALUE - 1}。取 0 意味着「在 Web 端口开始接收请求
 * 之前完成扫描」——否则第一次 {@code /actuator/modules} 可能读到 STARTING，运维会误判成装配慢。</p>
 *
 * <p><b>为什么不给 16 个模块各自的钩子</b>：施工图 §5.4 注已定——16 个构件各加一套
 * {@code init/start/stop} 的收益远低于成本；将来真需要钩子的模块直接实现 Spring
 * {@code SmartLifecycle}，会被同一容器感知，不新增第二套生命周期词汇。</p>
 */
@Component
public class ModuleLifecycle implements SmartLifecycle {

    private static final Logger log = LoggerFactory.getLogger(ModuleLifecycle.class);

    private final ModuleRegistry registry;

    private volatile boolean running;

    /**
     * 构造器注入（R03：禁止字段注入）。
     *
     * @param registry 模块登记表
     */
    public ModuleLifecycle(ModuleRegistry registry) {
        this.registry = registry;
    }

    @Override
    public void start() {
        registry.scan();
        running = true;
        log.info("[container] 容器已启动（phase={}）", getPhase());
    }

    @Override
    public void stop() {
        registry.shutdown();
        running = false;
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    /**
     * 启动阶段：0（尽早）。
     *
     * <p><b>为什么必须显式覆盖</b>：{@code SmartLifecycle} 的默认 phase 是
     * {@link Integer#MAX_VALUE}（不是 {@code Lifecycle} 的 0），而内嵌 Web 服务器的 phase 是
     * {@code MAX_VALUE - 1}。照默认值走，容器会在<b>端口已开始接收请求之后</b>才扫描，
     * 第一次 {@code /actuator/modules} 会读到 STARTING——A1 首次实测就落在了那个分支上
     * （日志 {@code phase=2147483647}）。</p>
     */
    @Override
    public int getPhase() {
        return 0;
    }
}

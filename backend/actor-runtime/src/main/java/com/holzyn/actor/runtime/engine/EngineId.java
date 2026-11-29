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

package com.holzyn.actor.runtime.engine;

/**
 * 逻辑引擎标识（P1 引擎边界地基）。
 *
 * <p><b>它不是什么</b>：不是部署单元、不是 Maven 构件、不是 Spring 子上下文。项目仍是
 * 单进程单 jar（用户 2026-11-20 决策 D-1「逻辑引擎」），本枚举只回答「一个模块/端口在
 * 架构上属于哪一边」，供守卫、诊断与后续迁移排序使用。</p>
 *
 * <p><b>为什么只有三个值</b>：用户设想是「世界引擎 / 角色引擎」两边，但现有 16 个插件里
 * 有 5 个（project / decision / platform / ops / infra-ai）既不属于世界事实，也不属于角色
 * 心智——把任何一个硬塞进某一边都会制造新的跨边依赖。因此保留第三个
 * {@link #SHARED}「共享内核」，边界设计文档 §3.1 称其为 Shared Kernel。</p>
 *
 * <p><b>为什么 id 与枚举名分开</b>：id 是稳定对外词（出现在端点 JSON、基线文件、文档），
 * 枚举名是 Java 内部词；两者分开后，将来改枚举名不会改变对外契约。</p>
 */
public enum EngineId {

    /** 世界引擎：时间、空间、环境、事实、事件、宏观、物质、世界侧裁决。 */
    WORLD("world", "世界引擎"),

    /** 角色引擎：感知、认知、情绪、记忆、人格、关系、表达、身体状态。 */
    CHARACTER("character", "角色引擎"),

    /** 共享内核：契约、容器、AI 网关、存档壳、设置、观测、AI 质量层。 */
    SHARED("shared", "共享内核");

    private final String id;

    private final String displayName;

    /**
     * 构造。
     *
     * @param id          稳定对外标识（小写单词）
     *
     * @param displayName 中文展示名
     */
    EngineId(String id, String displayName) {
        this.id = id;
        this.displayName = displayName;
    }

    /**
     * 稳定对外标识。
     *
     * @return 如 {@code world}
     */
    public String id() {
        return id;
    }

    /**
     * 中文展示名。
     *
     * @return 如「世界引擎」
     */
    public String displayName() {
        return displayName;
    }

    /**
     * 按稳定标识反查引擎。
     *
     * <p><b>为什么未知返回 {@code null} 而不是抛异常</b>：调用方（报告/测试）需要把
     * 「未登记」作为可展示的一条诊断，而不是让整次扫描失败；需要 fail-fast 的场景用
     * {@link EngineCatalog#requireEngineOfModule(String)}。</p>
     *
     * @param id 稳定标识（大小写敏感，与 {@link #id()} 一致）
     *
     * @return 引擎；未知返回 {@code null}
     */
    public static EngineId fromId(String id) {
        if (id == null || id.isBlank()) {
            return null;
        }
        for (EngineId engine : values()) {
            if (engine.id.equals(id)) {
                return engine;
            }
        }
        return null;
    }
}

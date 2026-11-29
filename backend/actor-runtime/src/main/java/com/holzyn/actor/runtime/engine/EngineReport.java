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

import java.util.List;

/**
 * 引擎诊断报告（P1；{@code GET /actuator/engines} 的响应契约）。
 *
 * <p><b>为什么单独一个 record，而不是往 {@code ModuleReport} 里塞 engines 字段</b>：
 * {@code ModuleReport} 是两个既有端点的稳定契约，字段只增不改；引擎视图是「按另一个
 * 维度聚合同一份模块快照」，独立 record 可以不牵动既有构造点与测试。两者共享
 * {@code ModuleRegistry.snapshot()}，不存在第二份模块事实。</p>
 *
 * <p><b>为什么只放计数与模块清单</b>：引擎诊断回答的是「边界长什么样」，不是「业务跑得
 * 怎么样」。端口绑定明细、冲突、未归属 Bean 仍在 {@code /actuator/modules}；本报告只
 * 做引擎维度的汇总，避免两个端点各说一套。</p>
 *
 * @param engines 三个引擎（世界/角色/共享）的模块视图
 * @param totals  汇总
 */
public record EngineReport(List<Engine> engines, Totals totals) {

    /**
     * 归一化：null → 空列表，避免端点序列化出 {@code null}。
     */
    public EngineReport {
        engines = engines == null ? List.of() : List.copyOf(engines);
        totals = totals == null ? Totals.empty() : totals;
    }

    /**
     * 单个引擎的视图。
     *
     * @param id            引擎稳定标识（{@code world}/{@code character}/{@code shared}）
     * @param name          中文名
     * @param moduleCount   模块数
     * @param beanCount     模块声明侧统计的 Bean 数之和（粗粒度，只做量级观察）
     * @param portsProvided 模块声明侧统计的「提供端口」数之和（同一端口可能被多个模块提供，故是槽位数）
     * @param modules       模块清单（按 order、id 排序）
     */
    public record Engine(
            String id,
            String name,
            int moduleCount,
            int beanCount,
            int portsProvided,
            List<Module> modules) {

        /**
         * 归一化。
         */
        public Engine {
            id = id == null ? "" : id;
            name = name == null ? id : name;
            moduleCount = Math.max(0, moduleCount);
            beanCount = Math.max(0, beanCount);
            portsProvided = Math.max(0, portsProvided);
            modules = modules == null ? List.of() : List.copyOf(modules);
        }
    }

    /**
     * 模块视图（只保留引擎诊断需要的字段）。
     *
     * @param id            模块 id
     * @param name          模块名（模块清单里没有中文名，回落到 id）
     * @param status        {@code UP}/{@code DOWN}
     * @param order         声明顺序
     * @param beanCount     Bean 数
     * @param portsProvided 提供端口数（槽位）
     */
    public record Module(
            String id,
            String name,
            String status,
            int order,
            int beanCount,
            int portsProvided) {

        /**
         * 归一化。
         */
        public Module {
            id = id == null ? "" : id;
            name = name == null || name.isBlank() ? id : name;
            status = status == null ? "" : status;
            order = Math.max(0, order);
            beanCount = Math.max(0, beanCount);
            portsProvided = Math.max(0, portsProvided);
        }
    }

    /**
     * 汇总。
     *
     * @param modules            模块总数（应等于 15）
     * @param beans              Bean 总数
     * @param portsProvided      提供端口槽位总数
     * @param unassignedModules  未在 {@link EngineCatalog} 登记的模块 id（正常应为空）
     */
    public record Totals(
            int modules,
            int beans,
            int portsProvided,
            List<String> unassignedModules) {

        /**
         * 归一化。
         */
        public Totals {
            modules = Math.max(0, modules);
            beans = Math.max(0, beans);
            portsProvided = Math.max(0, portsProvided);
            unassignedModules = unassignedModules == null ? List.of() : List.copyOf(unassignedModules);
        }

        /**
         * 空汇总（容器未启动/无模块时）。
         *
         * @return 全零汇总
         */
        public static Totals empty() {
            return new Totals(0, 0, 0, List.of());
        }
    }
}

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

import java.util.List;
import java.util.Map;

/**
 * 容器诊断报告（R4a；施工图 §4.5 / §6.6 的响应契约）。
 *
 * <p><b>为什么它就是端点的返回类型</b>：快照与线上契约如果是两个类型，就会出现「内部加了字段、
 * 端点忘了映射」的漂移；而这份报告的唯一消费者就是端点与验收测试。一份数据一个类型，
 * 少一层映射就少一处能忘的地方。</p>
 *
 * <p><b>为什么每个计数都带"来源"字段</b>：{@code boundPorts} 只说「绑上了几个」，看不出
 * 「是插件自己实现的」还是「过渡适配器顶着的」。R4 的验收要证明的是后者在减少，
 * 所以 {@code transitionBeans} 单独计数——它从 110 降到 0 的那一天，就是 R7 可以开工的信号。</p>
 *
 * @param container 容器自身状态
 * @param modules 模块清单（按 order、id 排序）
 * @param bindings 端口全名 → 实际绑定的 Bean 名（只含唯一绑定的端口）
 * @param conflicts 端口冲突（≥2 实现且无唯一 {@code @Primary}）
 * @param totals 汇总（含未绑定端口与未归属 Bean，这两类是 WARN 不是 FAIL）
 */
public record ModuleReport(
        Container container,
        List<Module> modules,
        Map<String, List<String>> bindings,
        List<Conflict> conflicts,
        Totals totals) {

    /**
     * 容器自身视图。
     *
     * @param state 状态（枚举名）
     * @param startedAt 扫描开始时刻（ISO-8601 带时区）
     * @param uptimeSeconds 自扫描开始经过的秒数（每次读取重新计算）
     * @param version 容器版本（未知时 {@code dev}）
     * @param journalStatus 账本状态：{@code DISABLED} / {@code UNAVAILABLE}（A3 起为 OK/DEGRADED）
     * @param failures 装配失败明细（不含 WARN 级）
     */
    public record Container(
            ModuleState state,
            String startedAt,
            long uptimeSeconds,
            String version,
            String journalStatus,
            List<String> failures) {
    }

    /**
     * 单个模块视图。
     *
     * @param id 模块 ID
     * @param artifact Maven artifactId
     * @param status 模块状态：{@code UP} / {@code DOWN}（依赖缺失）
     * @param order 声明顺序（仅展示）
     * @param requires 依赖模块 ID
     * @param basePackages 拥有的包前缀
     * @param beanCount 包归属统计出的 Bean 数（粗粒度，只做量级观察）
     * @param transitionBeanCount 其中落在 {@code transition.*} 的过渡适配器数
     * @param portsProvided 本模块提供的端口（简单名）
     * @param eventsSubscribed 已观测到的订阅事件类型（A1 恒空，A4 起填充）
     */
    public record Module(
            String id,
            String artifact,
            String status,
            int order,
            List<String> requires,
            List<String> basePackages,
            int beanCount,
            int transitionBeanCount,
            List<String> portsProvided,
            List<String> eventsSubscribed) {
    }

    /**
     * 端口冲突。
     *
     * @param port 端口全名
     * @param candidates 候选 Bean 名
     * @param reason 冲突原因（中文）
     */
    public record Conflict(String port, List<String> candidates, String reason) {
    }

    /**
     * 汇总。
     *
     * @param modules 模块数
     * @param ports 参与校验的契约数（167 个 port + 提供方内核契约）
     * @param boundPorts 唯一绑定的端口数
     * @param transitionBeans 过渡适配器总数
     * @param unassignedBeans 未归属任何模块的 Bean 数
     * @param unboundPorts 零实现的端口（WARN：可选端口允许没有实现）
     * @param unassigned 未归属 Bean 明细（{@code beanName (类名)}）
     * @param eventsPublished 域事件发布次数（R4a-A4 起可观测：世界推进是否真的在发事件）
     * @param eventsDelivered 域事件成功投递次数（一个事件投给 N 个订阅方记 N 次）
     * @param eventsFailed 域事件投递失败次数（订阅方抛异常，已被总线隔离）
     */
    public record Totals(
            int modules,
            int ports,
            int boundPorts,
            int transitionBeans,
            int unassignedBeans,
            List<String> unboundPorts,
            List<String> unassigned,
            long eventsPublished,
            long eventsDelivered,
            long eventsFailed) {
    }

    /**
     * 容器未启用时的报告（{@code holzyn.actor.runtime.enabled=false}）。
     *
     * <p>端点仍要能回答「容器为什么是空的」，所以给一个明确的 {@link ModuleState#DISABLED}
     * 而不是 404——运维看到 404 会以为是路由坏了。</p>
     *
     * @param version 容器版本
     * @return 空报告
     */
    public static ModuleReport disabled(String version) {
        return new ModuleReport(
                new Container(ModuleState.DISABLED, "", 0L, version, "DISABLED", List.of()),
                List.of(),
                Map.of(),
                List.of(),
                new Totals(0, 0, 0, 0, 0, List.of(), List.of(), 0L, 0L, 0L));
    }

    /**
     * 容器启动前的占位报告（{@code /actuator/modules} 在扫描完成前被访问时使用）。
     *
     * @param version 容器版本
     * @return 状态为 {@link ModuleState#STARTING} 的空报告
     */
    public static ModuleReport starting(String version) {
        return new ModuleReport(
                new Container(ModuleState.STARTING, "", 0L, version, "DISABLED", List.of()),
                List.of(),
                Map.of(),
                List.of(),
                new Totals(0, 0, 0, 0, 0, List.of(), List.of(), 0L, 0L, 0L));
    }

    /**
     * 用新的状态与 uptime 生成副本（报告在扫描期生成、按读取时更新运行时长）。
     *
     * @param state 新状态（通常不变）
     * @param uptimeSeconds 自扫描开始的秒数
     * @return 新报告
     */
    public ModuleReport withUptime(ModuleState state, long uptimeSeconds) {
        Container current = container;
        return new ModuleReport(
                new Container(state, current.startedAt(), uptimeSeconds, current.version(),
                        current.journalStatus(), current.failures()),
                modules, bindings, conflicts, totals);
    }

    /**
     * 用新的账本状态生成副本（A3 起由账本服务回调；A1 恒为 DISABLED/UNAVAILABLE）。
     *
     * @param journalStatus 账本状态
     * @return 新报告
     */
    public ModuleReport withJournalStatus(String journalStatus) {
        Container current = container;
        return new ModuleReport(
                new Container(current.state(), current.startedAt(), current.uptimeSeconds(),
                        current.version(), journalStatus, current.failures()),
                modules, bindings, conflicts, totals);
    }

    /**
     * 替换模块清单（端点读取时刷新「已观测到的订阅事件」）。
     *
     * @param refreshedModules 新模块清单
     * @return 新报告
     */
    public ModuleReport withModules(List<Module> refreshedModules) {
        return new ModuleReport(container, refreshedModules, bindings, conflicts, totals);
    }

    /**
     * 替换汇总（端点读取时刷新域事件计数：扫描期是 0，之后才是真值）。
     *
     * <p>为什么计数要每次读取现取而不是扫描时定格：{@code ports}/{@code modules} 是装配事实，
     * 扫描后不会再变；事件计数是<b>运行事实</b>，定格在启动那一刻就等于永远显示 0——
     * 运维看它就是为了回答「现在事件还在流吗」。</p>
     *
     * @param refreshedTotals 新汇总
     * @return 新报告
     */
    public ModuleReport withTotals(Totals refreshedTotals) {
        return new ModuleReport(container, modules, bindings, conflicts, refreshedTotals);
    }
}

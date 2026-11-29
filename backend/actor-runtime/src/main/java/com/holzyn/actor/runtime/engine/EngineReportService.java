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

import com.holzyn.actor.runtime.module.ModuleRegistry;
import com.holzyn.actor.runtime.module.ModuleReport;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 引擎诊断服务（P1）——把 {@link ModuleRegistry} 的模块快照按引擎重新分组。
 *
 * <p><b>为什么不自己扫描 Spring</b>：模块清单的唯一来源是容器扫描（{@code @ActorModule}
 * → {@code PluginDescriptor} → {@code ModuleReport}）。再扫一遍 {@code getBeansWithAnnotation}
 * 会得到第二份「模块事实」，与容器报告在条件装配/代理场景下必然漂移。这里只做分组，
 * 不新增事实。</p>
 *
 * <p><b>为什么未登记模块不静默归入 Shared</b>：静默归类会让「新模块忘了登记」看起来
 * 一切正常，引擎边界统计却少了一个模块。未登记进入 {@code totals.unassignedModules}，
 * 端点可见、测试可断言。</p>
 *
 * <p><b>为什么不做缓存</b>：{@code ModuleReport} 自身的端点已有 1s TTL 的缓存策略，
 * 本服务只是内存分组，成本可忽略；再加一层缓存会出现「模块状态已变、引擎报告还是旧值」
 * 的第二时间源。</p>
 */
@Service
public class EngineReportService {

    /** 容器模块登记表（唯一模块事实来源）。 */
    private final ModuleRegistry registry;

    /**
     * 构造器注入（R03：禁止字段注入）。
     *
     * @param registry 容器模块登记表
     */
    public EngineReportService(ModuleRegistry registry) {
        this.registry = registry;
    }

    /**
     * 生成引擎诊断报告。
     *
     * <p>容器尚未扫描完成时，{@code snapshot.modules()} 为空，三个引擎仍会返回（模块列表
     * 为空），不会 404 或返回 {@code null}——运维要能区分「引擎不存在」与「还没装好」。</p>
     *
     * @return 报告（永不 {@code null}）
     */
    public EngineReport report() {
        ModuleReport snapshot = registry.snapshot();
        List<EngineReport.Engine> engines = new ArrayList<>(EngineId.values().length);
        Set<String> assigned = new HashSet<>();
        int totalBeans = 0;
        int totalPorts = 0;

        for (EngineId engine : EngineId.values()) {
            List<EngineReport.Module> modules = new ArrayList<>();
            int beanCount = 0;
            int portsProvided = 0;
            for (ModuleReport.Module module : snapshot.modules()) {
                if (EngineCatalog.engineOfModule(module.id()) != engine) {
                    continue;
                }
                assigned.add(module.id());
                int ports = module.portsProvided().size();
                modules.add(new EngineReport.Module(
                        module.id(),
                        module.id(),
                        module.status(),
                        module.order(),
                        module.beanCount(),
                        ports));
                beanCount += module.beanCount();
                portsProvided += ports;
            }
            modules.sort(Comparator.comparingInt(EngineReport.Module::order)
                    .thenComparing(EngineReport.Module::id));
            engines.add(new EngineReport.Engine(
                    engine.id(),
                    engine.displayName(),
                    modules.size(),
                    beanCount,
                    portsProvided,
                    modules));
            totalBeans += beanCount;
            totalPorts += portsProvided;
        }

        List<String> unassigned = new ArrayList<>();
        for (ModuleReport.Module module : snapshot.modules()) {
            if (!assigned.contains(module.id())) {
                unassigned.add(module.id());
                // 未登记模块的 beans/ports 也要进 totals：totals 是“容器里实际有多少”，
                // 不是“已归属的引擎里有多少”；否则新增模块漏登记时总数会莫名少一截。
                totalBeans += module.beanCount();
                totalPorts += module.portsProvided().size();
            }
        }
        unassigned.sort(String::compareTo);

        return new EngineReport(
                engines,
                new EngineReport.Totals(snapshot.modules().size(), totalBeans, totalPorts, unassigned));
    }
}

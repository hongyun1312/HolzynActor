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

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 引擎归属表（P1 引擎边界地基）——模块与端口 owner 到逻辑引擎的<b>唯一代码真值</b>。
 *
 * <p><b>它解决什么问题</b>：R3–R8 之后，业务模块之间的编译期边已经是 0 条
 * （{@code module-coupling-baseline.txt}），但「世界推进写在 agent 里」这类<b>行为所有权</b>
 * 问题，import 守卫完全看不见——因为 agent 只依赖 {@code shared}，编译期合法。本表把
 * 「谁属于哪个引擎」变成可测试、可诊断的事实，后续 {@code EngineBoundaryTest} 才能按
 * 「端口 owner 引擎 = 实现模块引擎」去抓倒置。</p>
 *
 * <p><b>为什么是集中表，而不是先给 {@code @ActorModule} 加字段</b>：{@code ActorModule}
 * 是 {@code @FrozenApi} 契约，加字段会牵动 {@code PluginDescriptor}/{@code ModuleReport}
 * 两个 record 的构造点与一批测试；P1 的目标是低风险立账（用户决策 D-2/D-5），等 P2 把
 * {@code WorldEngine} 迁完、归属稳定后，再把 engine 提升为模块自述字段。</p>
 *
 * <p><b>为什么是 5/6/5</b>：16 个 {@code @ActorModule} 按「世界事实 vs 角色心智」划分：
 * 世界 5（world/map/item/worldgen/unity）、角色 6（npc/agent/growth/memory/dialogue/companion）、
 * 共享 5（project/decision/platform/ops/infra-ai）。这不是凑数，而是当前 16 个插件的
 * 职责正好落在三边；新增模块必须在本表登记并同步测试，否则引擎守卫会红。
 * 角色引擎多出的那个是陪伴：它和 npc/agent/growth/memory/dialogue 同属「一个角色的身体、心智、
 * 记忆、人格、表达」，区别只在时间口径（真实时间 vs 世界时间），不是另一个引擎。</p>
 *
 * <p><b>为什么不把 {@code shared/support/runtime/app} 放进模块表</b>：它们不是
 * {@code @ActorModule} 插件，是共享内核的构件层；把它们塞进 16 个模块会让「插件清单」
 * 与「构件清单」再次混淆。{@link #OWNER_ENGINES} 仍覆盖它们可能出现的 owner 词
 * （如 {@code runtime}）。</p>
 *
 * <p><b>维护规则</b>：① 新模块先在本表登记，再写 {@code @ActorModule}；② 新端口 owner
 * 必须是本表已有词，或先在本表新增并解释归属；③ 每次改动都要让
 * {@code EngineCatalogTest} / {@code EngineBoundaryTest} 继续绿。</p>
 */
public final class EngineCatalog {

    /**
     * 16 个 {@code @ActorModule} 的引擎归属（5/6/5）。
     *
     * <p>键是模块 id（与 {@code @ActorModule.id()} 完全一致），不是 Maven artifactId，
     * 也不是包名——包名会随 R8 分层调整，模块 id 是插件自述的稳定词。</p>
     */
    private static final Map<String, EngineId> MODULE_ENGINES = buildModuleEngines();

    /**
     * 19 个 {@code @FrozenApi.owner} 取值的引擎归属。
     *
     * <p>owner 是端口台账里的「谁拥有这个契约」，历史上按域书写（world/map/agent…），
     * 不是模块 id 的子集：{@code sandbox} 归 map（世界空间）、{@code knowledge} 归 agent
     * （知识桥在智体构件）、{@code runtime} 是容器。它们是合法 owner 词，必须显式映射，
     * 否则引擎守卫会把「未知 owner」误报成违规。</p>
     */
    private static final Map<String, EngineId> OWNER_ENGINES = buildOwnerEngines();

    private EngineCatalog() {
        // 纯静态表，不实例化
    }

    private static Map<String, EngineId> buildModuleEngines() {
        Map<String, EngineId> map = new LinkedHashMap<>();
        // 世界引擎：世界事实、空间、物质、世界出生、外部世界引擎适配
        map.put("world", EngineId.WORLD);
        map.put("map", EngineId.WORLD);
        map.put("item", EngineId.WORLD);
        map.put("worldgen", EngineId.WORLD);
        map.put("unity", EngineId.WORLD);
        // 角色引擎：身体、心智、记忆、人格、表达
        map.put("npc", EngineId.CHARACTER);
        map.put("agent", EngineId.CHARACTER);
        map.put("growth", EngineId.CHARACTER);
        map.put("memory", EngineId.CHARACTER);
        map.put("dialogue", EngineId.CHARACTER);
        // 陪伴：同一套「身体、心智、记忆、人格、表达」，区别只在时间口径（真实时间而非世界时间）
        map.put("companion", EngineId.CHARACTER);
        // 共享内核：世界壳、AI 质量、平台、观测、AI 网关
        map.put("project", EngineId.SHARED);
        map.put("decision", EngineId.SHARED);
        map.put("platform", EngineId.SHARED);
        map.put("ops", EngineId.SHARED);
        map.put("infra-ai", EngineId.SHARED);
        return Collections.unmodifiableMap(map);
    }

    private static Map<String, EngineId> buildOwnerEngines() {
        Map<String, EngineId> map = new LinkedHashMap<>();
        map.put("world", EngineId.WORLD);
        map.put("map", EngineId.WORLD);
        map.put("item", EngineId.WORLD);
        map.put("worldgen", EngineId.WORLD);
        map.put("unity", EngineId.WORLD);
        map.put("sandbox", EngineId.WORLD);
        map.put("npc", EngineId.CHARACTER);
        map.put("agent", EngineId.CHARACTER);
        map.put("growth", EngineId.CHARACTER);
        map.put("memory", EngineId.CHARACTER);
        map.put("dialogue", EngineId.CHARACTER);
        map.put("knowledge", EngineId.CHARACTER);
        map.put("companion", EngineId.CHARACTER);
        map.put("project", EngineId.SHARED);
        map.put("decision", EngineId.SHARED);
        map.put("platform", EngineId.SHARED);
        map.put("ops", EngineId.SHARED);
        map.put("infra-ai", EngineId.SHARED);
        map.put("runtime", EngineId.SHARED);
        return Collections.unmodifiableMap(map);
    }

    /**
     * 模块的引擎归属。
     *
     * @param moduleId 模块 id（{@code @ActorModule.id()}）
     *
     * @return 引擎；未登记返回 {@code null}
     */
    public static EngineId engineOfModule(String moduleId) {
        if (moduleId == null || moduleId.isBlank()) {
            return null;
        }
        return MODULE_ENGINES.get(moduleId);
    }

    /**
     * 模块的引擎归属（fail-fast 版本）。
     *
     * <p>用于「新模块必须登记」的装配/测试场景；未知模块直接抛出，避免它被静默归入
     * 某个引擎后让边界统计失真。</p>
     *
     * @param moduleId 模块 id
     *
     * @return 引擎（非空）
     *
     * @throws IllegalArgumentException 模块未登记
     */
    public static EngineId requireEngineOfModule(String moduleId) {
        EngineId engine = engineOfModule(moduleId);
        if (engine == null) {
            throw new IllegalArgumentException("未登记的模块引擎归属：" + moduleId
                    + "（请在 EngineCatalog.MODULE_ENGINES 登记，并同步 EngineCatalogTest）");
        }
        return engine;
    }

    /**
     * 端口 owner 的引擎归属。
     *
     * @param owner {@code @FrozenApi.owner} 的取值
     *
     * @return 引擎；未知返回 {@code null}
     */
    public static EngineId engineOfOwner(String owner) {
        if (owner == null || owner.isBlank()) {
            return null;
        }
        return OWNER_ENGINES.get(owner);
    }

    /**
     * 某引擎下的模块 id（按登记顺序）。
     *
     * @param engine 引擎
     *
     * @return 不可变列表；未知引擎返回空列表
     */
    public static List<String> modulesOf(EngineId engine) {
        if (engine == null) {
            return List.of();
        }
        List<String> modules = new ArrayList<>();
        MODULE_ENGINES.forEach((moduleId, assigned) -> {
            if (assigned == engine) {
                modules.add(moduleId);
            }
        });
        return List.copyOf(modules);
    }

    /**
     * 模块归属表的只读视图（诊断/测试用）。
     *
     * @return 不可变映射
     */
    public static Map<String, EngineId> moduleEngines() {
        return MODULE_ENGINES;
    }

    /**
     * owner 归属表的只读视图（诊断/测试用）。
     *
     * @return 不可变映射
     */
    public static Map<String, EngineId> ownerEngines() {
        return OWNER_ENGINES;
    }

    /**
     * 已登记的模块数。
     *
     * @return 模块数
     */
    public static int moduleCount() {
        return MODULE_ENGINES.size();
    }

    /**
     * 已登记的 owner 数。
     *
     * @return owner 数
     */
    public static int ownerCount() {
        return OWNER_ENGINES.size();
    }
}

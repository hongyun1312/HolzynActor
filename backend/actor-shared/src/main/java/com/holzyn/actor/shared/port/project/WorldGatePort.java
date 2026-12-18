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

package com.holzyn.actor.shared.port.project;

import com.holzyn.actor.shared.contract.FrozenApi;


/**
 * 世界挂载闸门契约（P26；P17 的配套）。
 *
 * <p><b>谁提供</b>：{@code project} 插件（{@code domain.worldstore.WorldGate}）。
 * <b>谁消费</b>：17 个 {@code @Scheduled} 维护任务所在的模块——记忆（分层迁移 / 超龄归档 /
 * 批量巩固 / L1 清理）、后续 world/agent 的同类任务。</p>
 *
 * <p><b>为什么这道闸门必须进契约</b>：它挡的不是「性能」，是<b>写错库</b>。未挂载世界时默认路由回落到
 * 目录库，而维护任务干的是「扫描 findAll() 然后改状态」——任务以为是世界数据，实际扫到的是目录库里的
 * 16 张索引/配置表；对两库同构的表（如 {@code actor_ai_call_log}）还会把目录库的全局行当成世界行删除。
 * 所以「没有世界就跳过」是正确性要求，不能靠每个模块自己 `if (sessionOpen)` 猜。</p>
 *
 * <p><b>为什么返回 {@code boolean} 而不是 void</b>：调用方需要区分「跑完了」与「因为没世界没跑」，
 * 用于日志与（迁移器那种）补偿路径；把结果吞掉会让「每天跳过」看起来像「每天成功」。</p>
 *
 * <p><b>为什么只有这一个方法</b>：{@code WorldGate} 另有 {@code tryMaintenanceWithResult}（带返回值）与
 * {@code tryGlobalMaintenance}（强制走目录库），记忆侧没有调用方——契约按真实调用方推进（S4），
 * 等 world/ops 搬出来时按其形状补。</p>
 */
@FrozenApi(since = "1.2.0", owner = "project", status = FrozenApi.Status.DRAFT,
        note = "P26；实现仍是 worldstore.WorldGate，B5 随 project 构件落地真实实现")
public interface WorldGatePort {

    /**
     * 世界已挂载时执行维护体，否则跳过。
     *
     * @param name 任务名（日志用，建议与 {@code @Scheduled} 方法同名）
     * @param body 维护体
     *
     * @return true=已执行；false=世界未挂载而跳过
     */
    boolean tryMaintenance(String name, Runnable body);

    /**
     * 世界已挂载时执行维护体并返回结果，否则返回 {@code false}。
     *
 * <p><b> 加宽</b>：ops 的 AI 调用日志留存任务要区分「跑完了」与「因无世界跳过」，
     * 且维护体自带布尔结果；原来直连 {@code WorldGate.tryMaintenanceWithResult} 返回
     * {@code Optional<T>}，契约只保留布尔那一面（调用方只做 true/false 判定与计数）。</p>
     *
     * @param name 任务名
     * @param body 维护体（true=有产出）
     *
     * @return true=已执行且维护体返回 true；false=未执行或维护体返回 false
     */
    boolean tryMaintenanceWithResult(String name, java.util.function.Supplier<Boolean> body);
}

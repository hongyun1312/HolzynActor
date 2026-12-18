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

package com.holzyn.actor.domain.project.plugin;

import com.holzyn.actor.domain.worldstore.WorldGate;
import com.holzyn.actor.shared.port.project.WorldGatePort;

/**
 * {@link WorldGatePort} 的遗留实现桥接（P26）。
 *
 * <p><b>为什么它住在 legacy</b>：{@code WorldGate} 属 {@code project} 构件（{@code domain.worldstore}），
 * 它自己依赖 {@code WorldSessionService} 与目录库/世界库的路由判定。插件不允许依赖 legacy，
 * 这段胶水只能放这边，随 project 构件落地真实实现后删除。</p>
 *
 * <p><b>行为等价性</b>：1:1 直调，返回它的布尔结果（「因无世界而跳过」必须能让调用方看见）。</p>
 */
public class WorldGatePortAdapter implements WorldGatePort {

    private final WorldGate worldGate;

    /**
     * 构造适配器。
     *
     * @param worldGate 遗留闸门实现
     */
    public WorldGatePortAdapter(WorldGate worldGate) {
        this.worldGate = worldGate;
    }

    /**
     * 世界已挂载时执行维护体，否则跳过。
     *
     * @param name 任务名
     * @param body 维护体
     *
     * @return true=已执行
     */
    @Override
    public boolean tryMaintenance(String name, Runnable body) {
        return worldGate.tryMaintenance(name, body);
    }

    @Override
    public boolean tryMaintenanceWithResult(String name, java.util.function.Supplier<Boolean> body) {
        return worldGate.tryMaintenanceWithResult(name, body).orElse(false);
    }
}

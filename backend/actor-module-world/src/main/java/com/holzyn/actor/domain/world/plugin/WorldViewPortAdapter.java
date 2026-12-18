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

package com.holzyn.actor.domain.world.plugin;

import com.holzyn.actor.domain.world.view.WorldViewService;
import com.holzyn.actor.shared.port.world.WorldViewPort;
import com.holzyn.actor.shared.view.WorldViewSnapshot;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * {@link WorldViewPort} 的实现（P3 / P164）。
 *
 * <p><b>为什么要适配器而不是让 {@link WorldViewService} 直接实现端口</b>：与 world 其余 22 个端口
 * 同口径——服务是领域对象，端口实现是「跨模块的失败边界」。异常收敛必须发生在这一层：
 * 契约不声明受检异常，调用方（CE 的感知）也不该为了一个可选增强而写 try/catch。</p>
 *
 * <p><b>失败语义</b>：组装异常 → 返回 {@code null}。这是刻意的「退回旧路径」信号：
 * {@code PerceptionService} 收到 null 就逐端口取数（P2b 行为），感知不会因为世界视图出错而变空白。</p>
 *
 * <p><b>服务可空</b>：裁剪上下文/纯数据单测里 {@link WorldViewService} 可能缺席，
 * 缺席时端口退化为「不可用」（{@code null}），而不是让整个 agent 装配失败。</p>
 *
 * <p><b>事务</b>：只读，本类不开事务（AGENTS §8.1.9）。</p>
 */
public class WorldViewPortAdapter implements WorldViewPort {

    private static final Logger log = LoggerFactory.getLogger(WorldViewPortAdapter.class);

    /** 视图组装服务（可空=未装配） */
    private final WorldViewService worldViewService;

    /**
     * 构造适配器。
     *
     * @param worldViewService 视图组装服务（可空）
     */
    public WorldViewPortAdapter(WorldViewService worldViewService) {
        this.worldViewService = worldViewService;
    }

    @Override
    public WorldViewSnapshot snapshot(long projectId, Long gameSecond) {
        if (worldViewService == null) {
            return null;
        }
        try {
            return worldViewService.snapshot(projectId, gameSecond);
        } catch (Exception e) {
            log.warn("[世界视图] 组装失败（调用方退回逐端口路径）: project={} gs={} : {}",
                    projectId, gameSecond, e.getMessage());
            return null;
        }
    }
}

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

import com.holzyn.actor.domain.world.service.WorldMemoryService;
import com.holzyn.actor.shared.dto.world.WorldMemoryRouteCandidate;
import com.holzyn.actor.shared.port.world.WorldMemoryPort;

import java.util.ArrayList;
import java.util.List;

/**
 * {@link WorldMemoryPort} 的过渡实现：转发到 legacy 的 {@code WorldMemoryService}。
 *
 * <p><b>为什么不做任何加工</b>：段渲染的措辞、裁剪、去重规则全部属于世界记忆域，
 * 适配器一旦开始「顺手截断」，同一段文本在两个模块里就会有两种口径。</p>
 *
 * <p><b>可空注入</b>：{@code WorldMemoryService} 在部分装配（纯记忆单测、世界未挂载）下可能不存在，
 * 段方法返回空串、巩固方法静默跳过——与 legacy 调用点的 try/catch 口径一致。</p>
 */
public class WorldMemoryPortAdapter implements WorldMemoryPort {

    private final WorldMemoryService worldMemoryService;

    /**
     * 构造。
     *
     * @param worldMemoryService 世界记忆服务（可空）
     */
    public WorldMemoryPortAdapter(WorldMemoryService worldMemoryService) {
        this.worldMemoryService = worldMemoryService;
    }

    @Override
    public String recentChronicleSegment(long projectId, int budgetTokens) {
        if (worldMemoryService == null) {
            return "";
        }
        String text = worldMemoryService.recentChronicleSegment(projectId, Math.max(0, budgetTokens));
        return text == null ? "" : text;
    }

    @Override
    public String entityDynamicsSegment(long projectId, String characterRef, int budgetTokens) {
        if (worldMemoryService == null) {
            return "";
        }
        String text = worldMemoryService.entityDynamicsSegment(projectId, characterRef, Math.max(0, budgetTokens));
        return text == null ? "" : text;
    }

    @Override
    public void consolidateWorldMemory(long projectId, long gameDay, long gameSecond) {
        if (worldMemoryService == null) {
            return;
        }
        worldMemoryService.consolidateWorldMemory(projectId, gameDay, gameSecond);
    }

    @Override
    public boolean recordWorldGenChronicle(long projectId, String title, String content) {
        if (worldMemoryService == null) {
            // 世界未挂载：编年史无处可写。返回 false 而不是抛——它是「可降级的收尾动作」，
            // 与 legacy 调用点「记录失败不阻断收尾」的口径一致。
            return false;
        }
        return worldMemoryService.recordWorldGenChronicle(projectId, title, content);
    }

    @Override
    public void routeFromExtraction(Long userId, Long projectId, Long gameDay,
                                    List<WorldMemoryRouteCandidate> candidates) {
        if (worldMemoryService == null || candidates == null || candidates.isEmpty()) {
            return;
        }
        List<WorldMemoryService.RouteCandidate> legacy = new ArrayList<>(candidates.size());
        for (WorldMemoryRouteCandidate c : candidates) {
            if (c == null) {
                continue;
            }
            legacy.add(new WorldMemoryService.RouteCandidate(c.kind(), c.content(), c.importance()));
        }
        if (legacy.isEmpty()) {
            return;
        }
        worldMemoryService.routeFromExtraction(userId, projectId, gameDay, legacy);
    }
}

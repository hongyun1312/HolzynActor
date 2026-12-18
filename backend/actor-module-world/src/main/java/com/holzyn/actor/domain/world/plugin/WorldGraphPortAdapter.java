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

import com.holzyn.actor.domain.world.service.WorldGraphQueryService;
import com.holzyn.actor.shared.port.world.WorldGraphPort;
import com.holzyn.actor.shared.view.WorldGraphVO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/**
 * {@link WorldGraphPort} 的世界域实现（剩余次批）。
 *
 * <p><b>为什么是薄委托而不是把读法搬进来</b>：{@code WorldGraphQueryService} 已经在 world 构件内，
 * 它同时服务 world 自己的 {@code WorldGraphController}（前端图谱页）。端口只是给跨模块消费者
 * 一条窄入口——把实现复制一份才是真正的重复。</p>
 *
 * <p><b>为什么每个方法都 try/catch</b>：图谱是<b>只读增强</b>（assistant 的上下文段落 /
 * 只读工具）。迁移前 assistant 侧对每个调用点各自兜异常；收敛到适配器后，契约层不必声明异常，
 * 未来新增消费方也不会因为漏了 try/catch 让整轮对话失败。</p>
 *
 * <p><b>事务</b>：只读，本类不开事务（§5.4 T2）。</p>
 */
public class WorldGraphPortAdapter implements WorldGraphPort {

    private static final Logger log = LoggerFactory.getLogger(WorldGraphPortAdapter.class);

    /** 图谱只读服务（可空：纯单测上下文里可能缺席） */
    private final WorldGraphQueryService graphQueryService;

    /**
     * 构造。
     *
     * @param graphQueryService 图谱只读服务（可空）
     */
    public WorldGraphPortAdapter(WorldGraphQueryService graphQueryService) {
        this.graphQueryService = graphQueryService;
    }

    @Override
    public List<WorldGraphVO.LocationNode> locations(long projectId) {
        if (graphQueryService == null) {
            return List.of();
        }
        try {
            List<WorldGraphVO.LocationNode> out = graphQueryService.locations(projectId);
            return out == null ? List.of() : out;
        } catch (Exception e) {
            log.debug("[世界图谱] 地点清单失败（降级空列表）: project={} : {}", projectId, e.getMessage());
            return List.of();
        }
    }

    @Override
    public WorldGraphVO.TimeNode time(long projectId) {
        if (graphQueryService == null) {
            return null;
        }
        try {
            return graphQueryService.time(projectId);
        } catch (Exception e) {
            log.debug("[世界图谱] 时间轴失败（降级 null）: project={} : {}", projectId, e.getMessage());
            return null;
        }
    }

    @Override
    public List<WorldGraphVO.CharacterNode> characters(long projectId, String type, Long locationId) {
        if (graphQueryService == null) {
            return List.of();
        }
        try {
            List<WorldGraphVO.CharacterNode> out = graphQueryService.characters(projectId, type, locationId);
            return out == null ? List.of() : out;
        } catch (Exception e) {
            log.debug("[世界图谱] 角色清单失败（降级空列表）: project={} : {}", projectId, e.getMessage());
            return List.of();
        }
    }

    @Override
    public List<WorldGraphVO.EventNode> events(long projectId, String kind, Long characterId, Integer limit) {
        if (graphQueryService == null) {
            return List.of();
        }
        try {
            List<WorldGraphVO.EventNode> out = graphQueryService.events(projectId, kind, characterId, limit);
            return out == null ? List.of() : out;
        } catch (Exception e) {
            log.debug("[世界图谱] 事件清单失败（降级空列表）: project={} : {}", projectId, e.getMessage());
            return List.of();
        }
    }

    @Override
    public WorldGraphVO.MacroNode macro(long projectId) {
        if (graphQueryService == null) {
            return null;
        }
        try {
            return graphQueryService.macro(projectId);
        } catch (Exception e) {
            log.debug("[世界图谱] 宏观节点失败（降级 null）: project={} : {}", projectId, e.getMessage());
            return null;
        }
    }

    @Override
    public WorldGraphVO.CharacterView characterView(long projectId, long characterId) {
        if (graphQueryService == null) {
            return null;
        }
        try {
            return graphQueryService.characterView(projectId, characterId);
        } catch (Exception e) {
            log.debug("[世界图谱] 角色视角失败（降级 null）: project={} id={} : {}", projectId, characterId,
                    e.getMessage());
            return null;
        }
    }

    @Override
    public WorldGraphVO.LocationView locationView(long projectId, long locationId) {
        if (graphQueryService == null) {
            return null;
        }
        try {
            return graphQueryService.locationView(projectId, locationId);
        } catch (Exception e) {
            log.debug("[世界图谱] 地点视角失败（降级 null）: project={} id={} : {}", projectId, locationId,
                    e.getMessage());
            return null;
        }
    }

    @Override
    public WorldGraphVO.Overview overview(long projectId) {
        if (graphQueryService == null) {
            return null;
        }
        try {
            return graphQueryService.overview(projectId);
        } catch (Exception e) {
            log.debug("[世界图谱] 全局概览失败（降级 null）: project={} : {}", projectId, e.getMessage());
            return null;
        }
    }
}

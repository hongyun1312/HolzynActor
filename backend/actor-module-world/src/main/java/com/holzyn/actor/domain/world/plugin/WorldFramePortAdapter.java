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

import com.holzyn.actor.domain.world.entity.ActorWorldFrame;
import com.holzyn.actor.domain.world.repository.ActorWorldFrameRepository;
import com.holzyn.actor.domain.world.service.WorldFrameParse;
import com.holzyn.actor.shared.dto.world.WorldFrameSnapshot;
import com.holzyn.actor.shared.port.world.WorldFramePort;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * {@link WorldFramePort} 的世界域实现（剩余次批）。
 *
 * <p><b>为什么「四段 JSON 列合并」放在这里</b>：帧实体把 weather / macro_events /
 * info_packages / environment_changes 拆成四个列存（便于单段覆盖与 SQL 侧筛选），
 * 而消费方要的是<b>一帧</b>。合并规则（缺列补 MissingNode、非法列按空段降级）属于存储表示，
 * 存储表示只在本构件内成立——把它暴露给刺激侧等于让消费方也认识四个列名。</p>
 *
 * <p><b>为什么两个方法都不开事务</b>：都是纯读（一次仓储查询 + 内存解析）。帧的写入口仍是
 * {@code WorldFrameService}，本类不持有任何写路径。</p>
 */
public class WorldFramePortAdapter implements WorldFramePort {

    /** 世界帧仓储（active 帧查询） */
    private final ActorWorldFrameRepository frameRepository;

    /** JSON 映射器（四段列合并写出 + 单段列读入） */
    private final ObjectMapper objectMapper;

    /**
     * 构造。
     *
     * @param frameRepository 世界帧仓储
     *
     * @param objectMapper JSON 映射器
     */
    public WorldFramePortAdapter(ActorWorldFrameRepository frameRepository, ObjectMapper objectMapper) {
        this.frameRepository = frameRepository;
        this.objectMapper = objectMapper;
    }

    @Override
    public WorldFrameSnapshot activeFrame(long projectId) {
        if (frameRepository == null) {
            return null;
        }
        ActorWorldFrame active = frameRepository.findByProjectIdAndStatus(projectId, "active").stream()
                .findFirst().orElse(null);
        return active == null ? null : toSnapshot(active);
    }

    @Override
    public WorldFrameSnapshot parseFrame(String frameJson, Long gameDay) {
        if (frameJson == null || frameJson.isBlank()) {
            return WorldFrameSnapshot.empty(gameDay);
        }
        return WorldFrameParse.parse(frameJson, gameDay);
    }

    /**
     * 帧实体 → 快照（四段 JSON 列合并后解析；失败回退空帧）。
     *
     * @param frame 帧实体
     *
     * @return 帧快照（永不 {@code null}）
     */
    private WorldFrameSnapshot toSnapshot(ActorWorldFrame frame) {
        try {
            ObjectNode root = objectMapper.createObjectNode();
            root.set("weather", nodeOf(frame.getWeatherJson()));
            root.set("macro_events", nodeOf(frame.getMacroEventsJson()));
            root.set("info_packages", nodeOf(frame.getInfoPacketsJson()));
            root.set("environment_changes", nodeOf(frame.getEnvironmentChangesJson()));
            return WorldFrameParse.parse(objectMapper.writeValueAsString(root), frame.getGameDay());
        } catch (Exception e) {
            return WorldFrameSnapshot.empty(frame.getGameDay());
        }
    }

    /**
     * 单段 JSON 列解析（null/非法返回 MissingNode，解析器侧容错为空段）。
     *
     * @param json 列内容
     *
     * @return JSON 节点（永不 {@code null}）
     */
    private JsonNode nodeOf(String json) {
        if (json == null || json.isBlank()) {
            return objectMapper.missingNode();
        }
        try {
            return objectMapper.readTree(json);
        } catch (Exception e) {
            return objectMapper.missingNode();
        }
    }
}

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

package com.holzyn.actor.domain.mapgen.plugin;

import com.holzyn.actor.domain.sandbox.entity.ActorSandboxScene;
import com.holzyn.actor.domain.sandbox.entity.ActorSandboxState;
import com.holzyn.actor.domain.sandbox.repository.ActorSandboxSceneRepository;
import com.holzyn.actor.domain.sandbox.repository.ActorSandboxStateRepository;
import com.holzyn.actor.domain.sandbox.service.ScenePlacementService;
import com.holzyn.actor.domain.sandbox.service.WorldSandboxStateService;
import com.holzyn.actor.shared.dto.map.SandboxNpcPosition;
import com.holzyn.actor.shared.port.map.SandboxQueryPort;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;

/**
 * 沙盘查询端口的过渡实现（随 sandbox 收口）。
 *
 * <p><b>为什么在适配器里直接序列化 VO</b>：{@code SandboxOverviewVO} / {@code ScenePlacementVO}
 * 是 Unity 客户端的既有 JSON 契约（字段名已被客户端解析）。适配器直接让 Jackson 按 VO 的
 * getter 序列化，得到的 JSON 与 HTTP 接口<b>逐字节同构</b>——这是「搬包不改行为」的唯一可靠做法。
 * 在适配器里做字段挑选就等于重新实现一遍序列化，迟早与 VO 漂移。</p>
 *
 * <p><b>失败口径</b>：序列化失败抛 {@code IllegalStateException}（不是返回 {@code "{}"}）——
 * 空对象会让 Unity 客户端把「世界有场景」读成「零场景」，比直接报错更难查。</p>
 */
public class SandboxQueryPortAdapter implements SandboxQueryPort {

    /** 沙盘状态服务（overview） */
    private final WorldSandboxStateService sandboxStateService;

    /** 场景摆放服务（placements） */
    private final ScenePlacementService scenePlacementService;

    /** JSON 编解码器 */
    private final ObjectMapper objectMapper;

    /** 沙盘状态仓储（坐标投影；可空） */
    private final ActorSandboxStateRepository stateRepository;

    /** 沙盘场景仓储（场景边长；可空） */
    private final ActorSandboxSceneRepository sceneRepository;

    /**
     * 构造器。
     *
     * @param sandboxStateService 沙盘状态服务
     *
     * @param scenePlacementService 场景摆放服务
     *
     * @param objectMapper JSON 编解码器
     *
     * @param stateRepository 沙盘状态仓储（可空）
     *
     * @param sceneRepository 沙盘场景仓储（可空）
     */
    public SandboxQueryPortAdapter(WorldSandboxStateService sandboxStateService,
                                   ScenePlacementService scenePlacementService,
                                   ObjectMapper objectMapper,
                                   ActorSandboxStateRepository stateRepository,
                                   ActorSandboxSceneRepository sceneRepository) {
        this.sandboxStateService = sandboxStateService;
        this.scenePlacementService = scenePlacementService;
        this.objectMapper = objectMapper;
        this.stateRepository = stateRepository;
        this.sceneRepository = sceneRepository;
    }

    @Override
    public String overviewJson(long projectId) {
        return write(sandboxStateService.overview(projectId));
    }

    @Override
    public String placementsJson(long projectId, long sceneId) {
        return write(scenePlacementService.list(projectId, sceneId));
    }

    @Override
    public List<SandboxNpcPosition> npcPositionsOf(long projectId) {
        if (stateRepository == null) {
            return List.of();
        }
        List<ActorSandboxState> rows = stateRepository.findByProjectIdOrderByIdAsc(projectId);
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        List<SandboxNpcPosition> out = new ArrayList<>(rows.size());
        for (ActorSandboxState st : rows) {
            if (st == null || st.getNpcRef() == null || st.getNpcRef().isBlank()) {
                continue;
            }
            out.add(new SandboxNpcPosition(st.getNpcRef(), st.getPosX(), st.getPosZ()));
        }
        return out;
    }

    @Override
    public int sceneSizeOf(long projectId) {
        if (sceneRepository == null) {
            return 0;
        }
        List<ActorSandboxScene> scenes = sceneRepository.findByProjectIdOrderByCreatedAtAsc(projectId);
        if (scenes == null || scenes.isEmpty() || scenes.get(0) == null
                || scenes.get(0).getSceneSize() == null) {
            return 0;
        }
        return scenes.get(0).getSceneSize();
    }

    /**
     * 对象 → JSON。
     *
     * @param value 任意 VO/列表
     *
     * @return JSON 字符串（非 null）
     */
    private String write(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            throw new IllegalStateException("沙盘查询结果序列化失败：" + e.getMessage(), e);
        }
    }
}

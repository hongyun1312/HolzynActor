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

import com.holzyn.actor.domain.sandbox.entity.ActorSandboxState;
import com.holzyn.actor.domain.sandbox.repository.ActorSandboxStateRepository;
import com.holzyn.actor.domain.worldmap.service.WorldMapQueryService;
import com.holzyn.actor.domain.worldmap.vo.WorldMapVO;
import com.holzyn.actor.shared.dto.map.MapHome;
import com.holzyn.actor.shared.dto.map.MapPosition;
import com.holzyn.actor.shared.dto.map.SandboxStateView;
import com.holzyn.actor.shared.port.map.MapQueryPort;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * {@link MapQueryPort} 的实现（P11）。
 *
 * <p><b>为什么是「仓储 + 查询服务」两个来源</b>：位置与状态行是{@code actor_sandbox_state} 的直接投影
 * （仓储一次查全，避免 N+1）；住所与区域判定要拼 {@code actor_npc_home}/{@code actor_home_member}/
 * {@code actor_world_location} 三张表并做半径判定，那是 {@code WorldMapQueryService} 的既有能力。
 * 让适配器自己再拼一遍，就等于把「区域是圆还是多边形」的判定复制到第二处。</p>
 *
 * <p><b>坐标口径</b>：全部是沙盘格（{@code actor_sandbox_state.pos_x/pos_z}），与端口 Javadoc 一致；
 * 米制读走 P55/P70，本类不做任何换算。</p>
 *
 * <p><b>空值口径</b>：没有行 → {@code Optional.empty()} / 空列表；行上有空列（如 {@code pos_y}）
 * 按 0 降级（写入默认值同口径）。只有仓储不可用才返回空集合，不抛异常——「没有沙盘行」是
 * 新世界的正常状态。</p>
 */
public class MapQueryPortAdapter implements MapQueryPort {

    /** 沙盘状态仓储（位置 / 场景 / 时刻的来源） */
    private final ActorSandboxStateRepository stateRepository;

    /** 世界地图查询服务（住所 / 区域 / 附近角色） */
    private final WorldMapQueryService worldMapQueryService;

    /**
     * 构造器。
     *
     * @param stateRepository 沙盘状态仓储（可空：纯地图生成上下文）
     *
     * @param worldMapQueryService 世界地图查询服务（可空）
     */
    public MapQueryPortAdapter(ActorSandboxStateRepository stateRepository,
                               WorldMapQueryService worldMapQueryService) {
        this.stateRepository = stateRepository;
        this.worldMapQueryService = worldMapQueryService;
    }

    @Override
    public Optional<MapPosition> positionOf(long projectId, String characterRef) {
        if (stateRepository == null || characterRef == null || characterRef.isBlank()) {
            return Optional.empty();
        }
        return stateRepository.findByProjectIdAndNpcRef(projectId, characterRef)
                .map(MapQueryPortAdapter::toPosition);
    }

    @Override
    public List<MapPosition> positionsOf(long projectId) {
        List<MapPosition> out = new ArrayList<>();
        for (ActorSandboxState row : rowsOf(projectId)) {
            if (row != null && row.getNpcRef() != null && !row.getNpcRef().isBlank()) {
                out.add(toPosition(row));
            }
        }
        return out;
    }

    @Override
    public Optional<MapHome> homeOf(long projectId, String characterRef) {
        if (worldMapQueryService == null || characterRef == null || characterRef.isBlank()) {
            return Optional.empty();
        }
        WorldMapVO.HomeVO home = worldMapQueryService.npcHome(projectId, characterRef);
        if (home == null) {
            return Optional.empty();
        }
        List<String> memberRefs = new ArrayList<>();
        boolean owner = false;
        String roomLabel = null;
        for (WorldMapVO.MemberVO m : home.getMembers()) {
            if (m == null) {
                continue;
            }
            memberRefs.add(m.getCharacterRef());
            if (Objects.equals(m.getCharacterRef(), characterRef)) {
                owner = Integer.valueOf(1).equals(m.getIsOwner());
                roomLabel = m.getRoomLabel();
            }
        }
        return Optional.of(new MapHome(home.getId() == null ? 0L : home.getId(), home.getName(),
                home.getLocationId(), home.getLocationName(), home.getPosX(), home.getPosZ(),
                home.getRegion(), roomLabel, owner, memberRefs));
    }

    @Override
    public List<String> characterRefsNear(long projectId, double x, double z, double radiusGrids,
                                          String excludeRef) {
        if (worldMapQueryService == null) {
            return List.of();
        }
        List<String> refs = worldMapQueryService.nearbyRefs(projectId, x, z, excludeRef, radiusGrids);
        return refs == null ? List.of() : refs;
    }

    @Override
    public Optional<String> regionNameAt(long projectId, double x, double z) {
        if (worldMapQueryService == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(worldMapQueryService.regionAt(projectId, x, z));
    }

    @Override
    public Optional<SandboxStateView> sandboxStateOf(long projectId, String characterRef) {
        if (stateRepository == null || characterRef == null || characterRef.isBlank()) {
            return Optional.empty();
        }
        return stateRepository.findByProjectIdAndNpcRef(projectId, characterRef)
                .map(MapQueryPortAdapter::toStateView);
    }

    @Override
    public List<SandboxStateView> sandboxStatesOf(long projectId) {
        List<SandboxStateView> out = new ArrayList<>();
        for (ActorSandboxState row : rowsOf(projectId)) {
            if (row != null && row.getNpcRef() != null && !row.getNpcRef().isBlank()) {
                out.add(toStateView(row));
            }
        }
        return out;
    }

    /**
     * 项目全部状态行（按行 ID 升序，与端口「稳定顺序」要求一致）。
     *
     * @param projectId 项目 ID
     *
     * @return 状态行（仓储缺席时为空列表）
     */
    private List<ActorSandboxState> rowsOf(long projectId) {
        if (stateRepository == null) {
            return List.of();
        }
        List<ActorSandboxState> rows = stateRepository.findByProjectIdOrderByIdAsc(projectId);
        return rows == null ? List.of() : rows;
    }

    /**
     * 状态行 → 位置投影。
     *
     * @param row 状态行（非空）
     *
     * @return 位置
     */
    private static MapPosition toPosition(ActorSandboxState row) {
        return new MapPosition(row.getNpcRef(),
                row.getPosX() == null ? 0d : row.getPosX(),
                row.getPosY() == null ? 0d : row.getPosY(),
                row.getPosZ() == null ? 0d : row.getPosZ(),
                row.getHeading() == null ? 0d : row.getHeading(),
                row.getMoveState() == null ? "idle" : row.getMoveState(),
                row.getActionText(),
                row.getGameSecond() == null ? 0L : row.getGameSecond());
    }

    /**
     * 状态行 → 契约投影（只取六列）。
     *
     * @param row 状态行（非空）
     *
     * @return 契约投影
     */
    private static SandboxStateView toStateView(ActorSandboxState row) {
        return new SandboxStateView(row.getNpcRef(), row.getSceneId(), row.getPosX(), row.getPosZ(),
                row.getGameSecond(), row.getMoveState());
    }
}

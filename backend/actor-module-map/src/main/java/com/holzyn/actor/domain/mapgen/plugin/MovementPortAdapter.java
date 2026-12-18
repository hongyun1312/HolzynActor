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

import com.holzyn.actor.domain.worldmap.entity.ActorMovement;
import com.holzyn.actor.domain.worldmap.service.MovementService;
import com.holzyn.actor.shared.dto.map.MapMovementView;
import com.holzyn.actor.shared.port.map.MovementPort;

/**
 * {@link MovementPort} 的实现（P69）。
 *
 * <p><b>为什么是纯委托</b>：沙盘移动的全部规则（起终点钳制、速度、到达时刻、途经事件、
 * 沙盘行对齐）都在 {@code MovementService} 里，且它已经是 {@code actor_movement} 的唯一写入口
 * （§8.1 第 4 条）。适配器只做「实体 → 契约」一段投影，任何额外判断都会与既有调用点分叉。</p>
 *
 * <p><b>为什么 {@code startMove} 可能返回 {@code null}</b>：移动被配置关闭（{@code mapnav.enabled=false}）
 * 或目标无法解析时，legacy 返回 {@code null} 表示「没有发起」。契约保留这一口径——把 {@code null}
 * 改成空视图会让调用方以为「已经在路上了」。</p>
 */
public class MovementPortAdapter implements MovementPort {

    /** 沙盘移动服务（可空） */
    private final MovementService movementService;

    /**
     * 构造器。
     *
     * @param movementService 沙盘移动服务（可空）
     */
    public MovementPortAdapter(MovementService movementService) {
        this.movementService = movementService;
    }

    @Override
    public MapMovementView startMove(long projectId, String npcRef, String npcType, String reason,
                                     Long targetLocationId, String targetLocationName, Long gameSecond) {
        if (movementService == null) {
            return null;
        }
        ActorMovement row = movementService.startMove(projectId, npcRef, npcType, reason,
                targetLocationId, targetLocationName, gameSecond);
        return toView(row);
    }

    @Override
    public void tick(long projectId, Long gameSecond) {
        if (movementService != null) {
            movementService.tick(projectId, gameSecond);
        }
    }

    @Override
    public void cancelMove(long projectId, String npcRef, Long gameSecond) {
        if (movementService != null) {
            movementService.cancelMove(projectId, npcRef, gameSecond);
        }
    }

    @Override
    public void goHome(long projectId, String npcRef, String npcType, Long gameSecond) {
        if (movementService != null) {
            movementService.goHome(projectId, npcRef, npcType, gameSecond);
        }
    }

    @Override
    public boolean isInTransit(long projectId, String npcRef) {
        return movementService != null && movementService.isInTransit(projectId, npcRef);
    }

    @Override
    public MapMovementView inTransitMove(long projectId, String npcRef) {
        return movementService == null ? null : toView(movementService.inTransitMove(projectId, npcRef));
    }

    /**
     * 移动行 → 契约投影。
     *
     * @param row 移动行（可空）
     *
     * @return 契约投影；{@code row} 为空时返回 {@code null}
     */
    private static MapMovementView toView(ActorMovement row) {
        if (row == null) {
            return null;
        }
        return new MapMovementView(row.getId(), row.getProjectId(), row.getCharacterRef(),
                row.getFromX(), row.getFromZ(), row.getToX(), row.getToZ(), row.getFromGameSecond(),
                row.getArriveGameSecond(), row.getSpeed(), row.getStatus(), row.getReason(),
                row.getTargetLocationId(), row.getTargetLocationName());
    }
}

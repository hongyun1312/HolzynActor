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

import com.holzyn.actor.domain.mapnav.entity.ActorNpcPath;
import com.holzyn.actor.domain.mapnav.service.NpcIntentLock;
import com.holzyn.actor.domain.mapnav.service.NpcMovementService;
import com.holzyn.actor.shared.dto.map.MapPathView;
import com.holzyn.actor.shared.port.map.NpcMovementPort;

import java.util.Optional;

/**
 * {@link NpcMovementPort} 的实现（P78）。
 *
 * <p><b>为什么驻留锁单独一个服务</b>：{@code NpcIntentLock} 是纯内存窗口表（AI 让人去哪，
 * 日程在窗口内不抢人），与路径落库无关；把 {@code hold} 塞进 {@code NpcMovementService}
 * 会让「路径推进」这条热路径多一次与锁表的耦合。端口把两者并在一起是因为它们回答同一个问题：
 * 「这个人接下来去哪、到站后多久不被抢走」。</p>
 *
 * <p><b>为什么 {@code startMove} 可能返回 {@code null}</b>：配置关闭（{@code mapnav.enabled=false}）、
 * 路网建不起来或目标不可达时，legacy 返回 {@code null}。契约保留「没有发起」这个语义——
 * 返回空视图会让调用方以为已经在路上。</p>
 */
public class NpcMovementPortAdapter implements NpcMovementPort {

    /** 权威移动服务（米制路径；可空） */
    private final NpcMovementService npcMovementService;

    /** 意图驻留锁（可空） */
    private final NpcIntentLock intentLock;

    /**
     * 构造器。
     *
     * @param npcMovementService 权威移动服务（可空）
     *
     * @param intentLock 意图驻留锁（可空）
     */
    public NpcMovementPortAdapter(NpcMovementService npcMovementService, NpcIntentLock intentLock) {
        this.npcMovementService = npcMovementService;
        this.intentLock = intentLock;
    }

    @Override
    public MapPathView startMove(long projectId, String npcRef, double targetX, double targetZ,
                                 String featureCode, String reason, long gameSecond) {
        if (npcMovementService == null) {
            return null;
        }
        ActorNpcPath row = npcMovementService.startMove(projectId, npcRef, targetX, targetZ,
                featureCode, reason, gameSecond);
        return MapViews.pathView(row);
    }

    @Override
    public void tick(long projectId, long gameSecond) {
        if (npcMovementService != null) {
            npcMovementService.tick(projectId, gameSecond);
        }
    }

    @Override
    public Optional<MapPathView> currentPath(long projectId, String npcRef) {
        if (npcMovementService == null || npcRef == null || npcRef.isBlank()) {
            return Optional.empty();
        }
        Optional<ActorNpcPath> row = npcMovementService.currentPath(projectId, npcRef);
        if (row == null || row.isEmpty()) {
            return Optional.empty();
        }
        return Optional.ofNullable(MapViews.pathView(row.get()));
    }

    @Override
    public void hold(long projectId, String npcRef, long untilGameSecond, String featureCode,
                     String action, String npcType) {
        if (intentLock != null) {
            intentLock.hold(projectId, npcRef, untilGameSecond, featureCode, action, npcType);
        }
    }

    @Override
    public long intentDwellGameMinutes() {
        return npcMovementService == null ? 0L : npcMovementService.intentDwellGameMinutes();
    }

    @Override
    public Optional<String> scheduledActivityAt(long projectId, String npcRef, long gameSecond) {
        if (npcMovementService == null) {
            return Optional.empty();
        }
        return npcMovementService.scheduledActivityAt(projectId, npcRef, gameSecond);
    }
}

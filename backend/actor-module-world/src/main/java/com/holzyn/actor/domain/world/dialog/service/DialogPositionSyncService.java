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

package com.holzyn.actor.domain.world.dialog.service;

import com.holzyn.actor.shared.dto.MapNpcPosition;
import com.holzyn.actor.shared.dto.CharacterProfileView;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.port.MapRuntimePort;
import com.holzyn.actor.shared.util.NpcRefs;
import com.holzyn.actor.domain.world.entity.ActorWorldLocation;
import com.holzyn.actor.domain.world.repository.WorldLocationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 对话位置同步（V1.2 M1 R3 / A4）。
 * <p>会话地点与参与者坐标不一致时，把参与者对齐到会话地点中心。写坐标只走
 * {@code MapRuntimePort}（地图域坐标的单一写入口， 后不再直接注入 mapnav 的写服务），
 * 本服务不直接写仓储。</p>
 * <p><b>失败不阻断对话</b>：地点中心缺失（地图未生成）/写库失败只 WARN，事件照常落。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DialogPositionSyncService {

    @Autowired(required = false)
    private WorldLocationRepository locationRepository;

    @Autowired(required = false)
    private MapRuntimePort mapRuntimePort;

    /**
     * 角色档案端口（构造器注入：npc 插件必然提供；字段注入会被 R03 记成冻结违规，
     * 改构造器注入后该违规从台账消失）。
     */
    private final CharacterQueryPort characterQueryPort;

    /**
     * 把参与者同步到会话地点。
     *
     * @param projectId    项目 ID
     * @param locationId   地点 ID（可空）
     * @param locationName 地点名（可空；id 为空时按名字匹配）
     * @param refs         参与者引用（npc:{id}）
     * @param gameSecond   当前游戏秒
     *
     * @return 实际写入人数（0=无可同步地点/服务未就绪）
     */
    public int sync(Long projectId, Long locationId, String locationName, List<String> refs, long gameSecond) {
        if (projectId == null || refs == null || refs.isEmpty() || mapRuntimePort == null
                || locationRepository == null) {
            return 0;
        }
        ActorWorldLocation location = resolve(projectId, locationId, locationName);
        if (location == null) {
            log.debug("[对话位置] 地点未解析，跳过同步: project={} locId={} locName={}",
                    projectId, locationId, locationName);
            return 0;
        }
        if (location.getCenterX() == null || location.getCenterZ() == null) {
            // 地点存在但中心坐标还没回填（旧世界/地图未生成）：保留参与者原坐标，绝不写 0,0/0.5,0.5
            log.warn("[对话位置] 地点「{}」缺少中心坐标，保留参与者原坐标: project={}",
                    location.getName(), projectId);
            return 0;
        }
        double x = location.getCenterX();
        double z = location.getCenterZ();
        int count = 0;
        for (String ref : refs) {
            if (ref == null || ref.isBlank()) {
                continue;
            }
            try {
                MapNpcPosition old = mapRuntimePort.npcPositionOf(projectId, ref).orElse(null);
                Long mapId = old == null || old.mapId() == null ? null : old.mapId();
                double heading = old == null ? 0d : old.heading();
                boolean indoor = old != null && old.indoor();
                String activity = old == null || old.activity() == null ? "交谈" : old.activity();
                String featureCode = old == null ? null : old.featureCode();
                mapRuntimePort.putNpcPosition(new MapNpcPosition(projectId, mapId, ref, nameOf(ref),
                        x, z, heading, indoor, activity, featureCode, "static", gameSecond));
                count++;
            } catch (Exception e) {
                log.warn("[对话位置] 参与者位置同步失败（跳过该人）: project={} ref={} : {}",
                        projectId, ref, e.getMessage());
            }
        }
        if (count > 0) {
            log.info("[对话位置] 已对齐 {} 人到地点「{}」: project={}", count, location.getName(), projectId);
        }
        return count;
    }

    /** 地点解析：id 优先，缺失按 name 精确匹配。 */
    private ActorWorldLocation resolve(Long projectId, Long locationId, String locationName) {
        try {
            if (locationId != null) {
                ActorWorldLocation byId = locationRepository.findById(locationId).orElse(null);
                if (byId != null && projectId.equals(byId.getProjectId())) {
                    return byId;
                }
            }
            if (locationName == null || locationName.isBlank()) {
                return null;
            }
            String want = locationName.trim();
            return locationRepository.findByProjectId(projectId).stream()
                    .filter(l -> l.getName() != null && l.getName().trim().equals(want))
                    .findFirst().orElse(null);
        } catch (Exception e) {
            log.debug("[对话位置] 地点解析失败（跳过同步）: {}", e.getMessage());
            return null;
        }
    }

    /** 角色名（解析失败返回 null，沿用旧值）。 */
    private String nameOf(String ref) {
        if (characterQueryPort == null) {
            return null;
        }
        Long id = NpcRefs.idOf(ref);
        if (id == null) {
            return null;
        }
        CharacterProfileView p = characterQueryPort.profileOf(id);
        return p == null ? null : p.name();
    }
}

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

package com.holzyn.actor.domain.unity.service;

import com.holzyn.actor.shared.dto.world.ClockView;
import com.holzyn.actor.shared.dto.world.WorldLocationView;
import com.holzyn.actor.shared.port.map.SandboxQueryPort;
import com.holzyn.actor.shared.port.world.WorldRuntimePort;
import com.holzyn.actor.shared.port.worldgen.WorldSeedPort;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.JsonNodeFactory;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Unity 全量初始化服务（U 轨道 U1 服务端对接层）——REST GET /init 载荷组装。
 *
 * <p>用途：Unity 客户端连接后拉取世界全量基线用于场景构建——时钟基准（引擎推进位置/速率/
 * 暂停态）、坐标换算基准（1 格=N 米+原点）、场景（含布局 layout_json）、资产摆放（含
 * 资产名/GLB 路径）、全部 NPC 沙盘状态（HA 网格坐标 + 已换算 Unity 世界坐标）、地点清单。</p>
 *
 * <p><b> 的解耦</b>：本类此前直接读沙盘服务（{@code WorldSandboxStateService} /
 * {@code ScenePlacementService}）、世界时钟服务、地点仓储——一处初始化把 map/world 两个域
 * 的读面全连进来了。现在只经三个契约取数：</p>
 * <ul>
 * <li>{@link SandboxQueryPort}：场景/摆放/NPC 状态（JSON 透传，形状由沙盘定义）；</li>
 * <li>{@link WorldRuntimePort#clockView}：时钟全貌；</li>
 * <li>{@link WorldSeedPort#locationsOf}：地点清单。</li>
 * </ul>
 *
 * <p><b>为什么这里要解析 JSON 再重新组装</b>：init 载荷不是把沙盘 VO 原样拼起来——它把摆放与
 * NPC 状态<b>改写为客户端要的形状</b>（{@code pos} 三元组、{@code unityPos} 换算、字段改名）。
 * 这层改写必须留在本类（它是 Unity 协议的适配，不是沙盘的职责），所以取到 JSON 后按字段读取，
 * 而不是把 VO 塞进响应。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UnityInitService {

    /** 沙盘查询契约 */
    private final SandboxQueryPort sandboxQueryPort;

    /** 世界时钟契约（clock 段） */
    private final WorldRuntimePort worldRuntimePort;

    /** 世界种子数据契约（地点清单） */
    private final WorldSeedPort worldSeedPort;

    /** 坐标换算 */
    private final CoordinateTransformer coordinateTransformer;

    /** JSON 解析（沙盘查询契约以字符串承载，形状由沙盘定义） */
    private final ObjectMapper objectMapper;

    /**
     * 组装全量初始化载荷。
     *
     * @param projectId 项目 ID
     */
    public Map<String, Object> init(Long projectId) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("projectId", projectId);
        out.put("protocol", "v1");
        out.put("serverTime", System.currentTimeMillis());

        // ① 时钟基准（引擎推进位置=世界实际时间口径）
        out.put("clock", clockMap(projectId));

        // ② 坐标换算基准（U2 端换算参考）
        Map<String, Object> coord = new LinkedHashMap<>();
        coord.put("meterPerCell", coordinateTransformer.meterPerCell());
        coord.put("originOffsetX", coordinateTransformer.originOffsetX());
        coord.put("originOffsetZ", coordinateTransformer.originOffsetZ());
        coord.put("summary", coordinateTransformer.configSummary());
        out.put("coordinate", coord);

        // ③ 场景 + ④ 摆放（overview 场景列表 + 每场景摆放）
        JsonNode overview = readTree(sandboxQueryPort.overviewJson(projectId));
        JsonNode scenes = overview.path("scenes");
        out.put("scenes", scenes.isArray() ? scenes : JsonNodeFactory.instance.arrayNode());
        List<Map<String, Object>> placements = new ArrayList<>();
        if (scenes.isArray()) {
            for (JsonNode scene : scenes) {
                long sceneId = scene.path("id").asLong(0L);
                try {
                    JsonNode list = readTree(sandboxQueryPort.placementsJson(projectId, sceneId));
                    if (list.isArray()) {
                        for (JsonNode p : list) {
                            placements.add(placementMap(p));
                        }
                    }
                } catch (Exception e) {
                    log.warn("[Unity init] 场景摆放读取失败（隔离继续）: scene={} : {}", sceneId, e.getMessage());
                }
            }
        }
        out.put("placements", placements);

        // ⑤ NPC 沙盘状态（HA 网格坐标 + Unity 世界坐标）
        List<Map<String, Object>> npcs = new ArrayList<>();
        JsonNode states = overview.path("states");
        if (states.isArray()) {
            for (JsonNode s : states) {
                npcs.add(npcMap(s));
            }
        }
        out.put("npcs", npcs);

        // ⑥ 地点清单
        List<Map<String, Object>> locations = new ArrayList<>();
        try {
            for (WorldLocationView location : worldSeedPort.locationsOf(projectId)) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("id", location.id());
                m.put("name", location.name());
                m.put("type", location.type());
                m.put("importance", location.importance());
                locations.add(m);
            }
        } catch (Exception e) {
            log.warn("[Unity init] 地点读取失败（隔离继续）: {}", e.getMessage());
        }
        out.put("locations", locations);

        out.put("counts", Map.of(
                "scenes", overview.path("sceneCount").asInt(0),
                "placements", placements.size(),
                "npcs", npcs.size(),
                "locations", locations.size()));
        return out;
    }

    /** 时钟基准 Map（引擎推进位置口径，同沙盘 clock 载荷）。 */
    private Map<String, Object> clockMap(Long projectId) {
        Map<String, Object> m = new LinkedHashMap<>();
        try {
            ClockView clock = worldRuntimePort.clockView(projectId);
            m.put("rate", clock.rate());
            m.put("paused", clock.paused());
            m.put("worldRunning", clock.worldRunning());
            m.put("lastGameSecond", clock.lastGameSecond());
            m.put("engineGameSecond", clock.engineGameSecond());
            m.put("gameDay", clock.gameDay());
            m.put("gameHour", clock.gameHour());
            m.put("gameTimeText", clock.gameTimeText());
        } catch (Exception e) {
            log.warn("[Unity init] 时钟读取失败: {}", e.getMessage());
        }
        return m;
    }

    /** 摆放 Map（含资产名/GLB 路径供 Unity 加载）。 */
    private Map<String, Object> placementMap(JsonNode p) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", longOrNull(p, "id"));
        m.put("sceneId", longOrNull(p, "sceneId"));
        m.put("assetId", textOrNull(p, "assetId"));
        m.put("assetName", textOrNull(p, "assetName"));
        m.put("name", textOrNull(p, "name"));
        m.put("category", textOrNull(p, "category"));
        m.put("filePath", textOrNull(p, "filePath"));
        m.put("pos", List.of(doubleOf(p, "posX"), doubleOf(p, "posY"), doubleOf(p, "posZ")));
        m.put("scale", List.of(doubleOf(p, "scaleX"), doubleOf(p, "scaleY"), doubleOf(p, "scaleZ")));
        m.put("rot", List.of(doubleOf(p, "rotX"), doubleOf(p, "rotY"), doubleOf(p, "rotZ")));
        m.put("sortOrder", p.path("sortOrder").isNumber() ? p.path("sortOrder").asInt() : null);
        return m;
    }

    /** NPC 状态 Map（HA 网格坐标 + Unity 世界坐标）。 */
    private Map<String, Object> npcMap(JsonNode s) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("ref", textOrNull(s, "npcRef"));
        m.put("name", textOrNull(s, "npcName"));
        m.put("npcType", textOrNull(s, "npcType"));
        m.put("moveState", textOrNull(s, "moveState"));
        m.put("actionText", textOrNull(s, "actionText"));
        m.put("statusText", textOrNull(s, "statusText"));
        m.put("thoughtText", textOrNull(s, "thoughtText"));
        double px = doubleOf(s, "posX");
        double py = doubleOf(s, "posY");
        double pz = doubleOf(s, "posZ");
        m.put("pos", List.of(px, py, pz));
        double[] unity = coordinateTransformer.toUnity(new double[]{px, py, pz});
        m.put("unityPos", List.of(unity[0], unity[1], unity[2]));
        m.put("heading", s.path("heading").isNumber() ? s.path("heading").asDouble() : null);
        m.put("gameSecond", longOrNull(s, "gameSecond"));
        return m;
    }

    /**
     * 解析 JSON（空/非法返回空对象，绝不抛）。
     *
     * @param json JSON 文本
     *
     * @return 树（非 null）
     */
    private JsonNode readTree(String json) {
        if (json == null || json.isBlank()) {
            return JsonNodeFactory.instance.objectNode();
        }
        try {
            JsonNode node = objectMapper.readTree(json);
            return node == null ? JsonNodeFactory.instance.objectNode() : node;
        } catch (Exception e) {
            log.warn("[Unity init] 沙盘查询结果解析失败（按空处理）: {}", e.getMessage());
            return JsonNodeFactory.instance.objectNode();
        }
    }

    /** 取数值字段（缺失/null 返回 {@code null}）。 */
    private static Long longOrNull(JsonNode node, String field) {
        JsonNode v = node.path(field);
        return v.isNumber() ? v.asLong() : null;
    }

    /** 取数值字段（缺失/null 返回 0）。 */
    private static double doubleOf(JsonNode node, String field) {
        JsonNode v = node.path(field);
        return v.isNumber() ? v.asDouble() : 0d;
    }

    /** 取文本字段（缺失/null/空白返回 {@code null}）。 */
    private static String textOrNull(JsonNode node, String field) {
        JsonNode v = node.path(field);
        if (v.isNull() || !v.isTextual()) {
            return null;
        }
        String text = v.asText();
        return text == null || text.isBlank() ? null : text;
    }
}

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

package com.holzyn.actor.domain.unity.api;

import com.holzyn.actor.domain.unity.config.UnityProperties;
import com.holzyn.actor.domain.unity.service.CoordinateTransformer;
import com.holzyn.actor.domain.unity.service.ExternalClockService;
import com.holzyn.actor.domain.unity.service.UnityInitService;
import com.holzyn.actor.domain.unity.service.UnitySessionRegistry;
import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.error.R;
import com.holzyn.actor.shared.port.decision.DecisionActivationPort;
import com.holzyn.actor.shared.port.project.ProjectPort;
import com.holzyn.actor.shared.port.map.SandboxInterventionPort;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Unity 对接 REST 门面（U 轨道 U1 服务端对接层）——/api/worlds/{id}/unity/*（查询/初始化/干预）。
 *
 * <p><b>端点</b>：</p>
 * <ul>
 * <li>GET /init —— 全量初始化（场景布局/摆放/NPC/地点/时钟/坐标基准）；</li>
 * <li>GET /status —— 通道状态（连接数/seq/坐标配置/外部时钟激活/时钟源，调试页）；</li>
 * <li>POST /intervene/{talk|action|event|clock} + /weather —— 干预<b>薄代理</b>：经
 * {@link SandboxInterventionPort} 转交沙盘干预编排服务，行为与沙盘干预端点完全一致；</li>
 * </ul>
 *
 * <p><b> 的两处解耦</b>：</p>
 * <ol>
 * <li>不再持有 {@code SandboxController}——<b>控制器调控制器</b>的形态被消灭，改为经契约调用
 * 沙盘干预服务；响应仍是原 JSON（契约以字符串透传），客户端零感知。</li>
 * <li>不再持有 {@code RealtimeDecisionActivationService}——连接标记与激活判定都走
 * {@link DecisionActivationPort}，agent 构件 收口时只换实现。</li>
 * </ol>
 */
@Slf4j
@RestController
@RequestMapping("/api/worlds/{projectId}/unity")
@RequiredArgsConstructor
public class UnityBridgeController {

    /** 全量初始化载荷组装 */
    private final UnityInitService unityInitService;

    /** WS 会话注册表（通道自用） */
    private final UnitySessionRegistry sessionRegistry;

    /** 外部时钟（通道自用） */
    private final ExternalClockService externalClockService;

    /** 坐标换算 */
    private final CoordinateTransformer coordinateTransformer;

    /** 世界运行时激活契约（连接标记 / 激活判定） */
    private final DecisionActivationPort activationPort;

    /** 通道配置 */
    private final UnityProperties props;

    /** 项目只读契约 */
    private final ProjectPort projectPort;

    /** 沙盘干预契约（替代原 {@code SandboxController} 直连） */
    private final SandboxInterventionPort interventionPort;

    /** JSON 编解码（干预载荷 ↔ 字符串、结果字符串 ↔ 树） */
    private final ObjectMapper objectMapper;

    /**
     * 全量初始化（U2 场景构建入口）。
     *
     * @param projectId 项目 ID
     *
     * @return init 载荷（clock/coordinate/scenes/placements/npcs/locations/counts）
     */
    @GetMapping("/init")
    public R<Map<String, Object>> init(@PathVariable Long projectId) {
        requireProject(projectId);
        return R.ok(unityInitService.init(projectId));
    }

    /**
     * 通道状态（调试页/联调自检）。
     *
     * @param projectId 项目 ID
     *
     * @return 状态 Map（enabled/wsPath/连接数/seq/坐标配置/外部时钟激活/激活源）
     */
    @GetMapping("/status")
    public R<Map<String, Object>> status(@PathVariable Long projectId) {
        requireProject(projectId);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("enabled", props.isEnabled());
        m.put("wsPath", props.getWsPath() + "/" + projectId);
        m.put("connected", sessionRegistry.isConnected(projectId));
        m.put("sessionCount", sessionRegistry.sessionCount(projectId));
        m.put("lastSeq", sessionRegistry.lastSeqOf(projectId));
        m.put("externalClockActive", externalClockService.isExternalClockActive(projectId));
        m.put("clockSource", externalClockService.isExternalClockActive(projectId) ? "unity" : "internal");
        m.put("coordinate", Map.of(
                "meterPerCell", coordinateTransformer.meterPerCell(),
                "originOffsetX", coordinateTransformer.originOffsetX(),
                "originOffsetZ", coordinateTransformer.originOffsetZ()));
        m.put("unityActive", activationPort.isUnityConnected(projectId));
        m.put("worldActive", activationPort.isActive(projectId));
        m.put("connectedProjectCount", sessionRegistry.connectedProjectCount());
        m.put("totalSessionCount", sessionRegistry.totalSessionCount());
        return R.ok(m);
    }

    // ==================== 干预薄代理（经契约转交沙盘干预服务） ====================

    /**
     * 干预-插话。
     *
     * @param projectId 项目 ID
     *
     * @param body {npcRef, content 必填}
     */
    @PostMapping("/intervene/talk")
    public R<JsonNode> interveneTalk(@PathVariable Long projectId,
                                     @RequestBody(required = false) Map<String, Object> body) {
        requireProject(projectId);
        return R.ok(intervene(projectId, SandboxInterventionPort.TALK, body));
    }

    /**
     * 干预-触发行动（仅特殊角色）。
     *
     * @param projectId 项目 ID
     *
     * @param body {npcRef, reason?}
     */
    @PostMapping("/intervene/action")
    public R<JsonNode> interveneAction(@PathVariable Long projectId,
                                       @RequestBody(required = false) Map<String, Object> body) {
        requireProject(projectId);
        return R.ok(intervene(projectId, SandboxInterventionPort.ACTION, body));
    }

    /**
     * 干预-手动事件。
     *
     * @param projectId 项目 ID
     *
     * @param body {title?, content 必填, kind?}
     */
    @PostMapping("/intervene/event")
    public R<JsonNode> interveneEvent(@PathVariable Long projectId,
                                      @RequestBody(required = false) Map<String, Object> body) {
        requireProject(projectId);
        return R.ok(intervene(projectId, SandboxInterventionPort.EVENT, body));
    }

    /**
     * 干预-时间控制（速率/暂停/常驻运行/手动补推）。
     *
     * @param projectId 项目 ID
     *
     * @param body {rate?, paused?, worldRunning?, advance?}
     */
    @PostMapping("/intervene/clock")
    public R<JsonNode> interveneClock(@PathVariable Long projectId,
                                      @RequestBody(required = false) Map<String, Object> body) {
        requireProject(projectId);
        return R.ok(intervene(projectId, SandboxInterventionPort.CLOCK, body));
    }

    /**
     * 干预-天气切换（晴/雨/雪/阴）。
     *
     * @param projectId 项目 ID
     *
     * @param body {condition 必填}
     */
    @PostMapping("/weather")
    public R<JsonNode> switchWeather(@PathVariable Long projectId,
                                     @RequestBody(required = false) Map<String, Object> body) {
        requireProject(projectId);
        return R.ok(intervene(projectId, SandboxInterventionPort.WEATHER, body));
    }

    /**
     * 统一干预出口：载荷序列化 → 契约调用 → 结果解析为树。
     *
     * <p><b>为什么结果要解析成树而不是原样当字符串返回</b>：REST 响应体必须保持
     * {@code data} 是对象/数组的既有形状；直接把 JSON 文本塞进去会让客户端收到<b>被转义的字符串</b>
     * （{@code "data": "{\"planId\":1}"}），Unity 的 JsonUtility 解析直接失败。</p>
     *
     * @param projectId 项目 ID
     *
     * @param kind 干预类型
     *
     * @param body 载荷（可空）
     *
     * @return 结果树（解析失败视为服务端错误）
     */
    private JsonNode intervene(Long projectId, String kind, Map<String, Object> body) {
        String payload;
        try {
            payload = body == null ? "{}" : objectMapper.writeValueAsString(body);
        } catch (Exception e) {
            throw new BizException(400, "干预载荷序列化失败：" + e.getMessage());
        }
        String resultJson = interventionPort.intervene(projectId, kind, payload);
        try {
            return objectMapper.readTree(resultJson == null || resultJson.isBlank() ? "{}" : resultJson);
        } catch (Exception e) {
            throw new BizException(500, "干预结果解析失败：" + e.getMessage());
        }
    }

    /** 项目校验（不存在/已删除 → 404；P17 起走契约）。 */
    private void requireProject(Long projectId) {
        if (!projectPort.exists(projectId)) {
            throw new BizException(404, "项目不存在或已删除");
        }
    }
}

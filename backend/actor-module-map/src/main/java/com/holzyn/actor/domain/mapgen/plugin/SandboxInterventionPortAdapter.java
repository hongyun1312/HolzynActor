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

import com.holzyn.actor.domain.sandbox.service.SandboxInterventionService;
import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.port.map.SandboxInterventionPort;
import tools.jackson.databind.ObjectMapper;

import java.util.Map;

/**
 * 沙盘干预端口的过渡实现（随 sandbox 收口）。
 *
 * <p><b>为什么这里做 JSON ↔ Map 的来回</b>：契约禁 {@code Map}，而沙盘的干预编排服务吃的是
 * HTTP body 形状的 {@code Map}（它要兼容三端既有字段名）。这层转换是「两种形状的交界」，
 * 只能待在适配器里；把它下推到服务等于让领域层认识 {@code String} 载荷。</p>
 *
 * <p><b>为什么载荷解析失败抛 400 而不是降级空 Map</b>：插话/行动/事件的参数是<b>必填</b>，
 * 空载荷进去必然被服务的参数校验打成 400，但那时错误文案会变成「npcRef 不能为空」——
 * 把「JSON 写坏了」误报成「业务参数没填」，排查会走错方向。这里先拦，文案指向真正的错因。</p>
 *
 * <p><b>为什么结果序列化失败不吞</b>：结果为空意味着客户端拿不到会话 ID/计划 ID，
 * 属于必须暴露的故障；吞掉会让前端以为「操作成功但无返回」。</p>
 */
public class SandboxInterventionPortAdapter implements SandboxInterventionPort {

    /** 沙盘干预编排服务 */
    private final SandboxInterventionService interventionService;

    /** JSON 编解码（载荷字符串 ↔ Map、结果 Map/VO → 字符串） */
    private final ObjectMapper objectMapper;

    /**
     * 构造器。
     *
     * @param interventionService 沙盘干预编排服务
     *
     * @param objectMapper JSON 编解码器
     */
    public SandboxInterventionPortAdapter(SandboxInterventionService interventionService,
                                          ObjectMapper objectMapper) {
        this.interventionService = interventionService;
        this.objectMapper = objectMapper;
    }

    @Override
    public String intervene(long projectId, String kind, String payloadJson) {
        Map<String, Object> body = parseBody(payloadJson);
        Object result = switch (kind == null ? "" : kind) {
            case TALK -> interventionService.talk(projectId, body);
            case ACTION -> interventionService.action(projectId, body);
            case EVENT -> interventionService.event(projectId, body);
            case CLOCK -> interventionService.clock(projectId, body);
            case WEATHER -> interventionService.weather(projectId, body);
            default -> throw new BizException(400, "未知干预类型：" + kind);
        };
        return toJson(result);
    }

    /**
     * 载荷 JSON → Map（空/null 返回空 Map，非法 JSON 抛 400）。
     *
     * @param json 载荷 JSON
     *
     * @return 载荷映射（非 null）
     */
    @SuppressWarnings("unchecked")
    private Map<String, Object> parseBody(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            Map<String, Object> m = objectMapper.readValue(json, Map.class);
            return m == null ? Map.of() : m;
        } catch (Exception e) {
            throw new BizException(400, "干预载荷不是合法 JSON：" + e.getMessage());
        }
    }

    /**
     * 结果 → JSON（{@code null} 结果返回 {@code "{}"}）。
     *
     * @param result 结果对象
     *
     * @return JSON 字符串（非 null）
     */
    private String toJson(Object result) {
        if (result == null) {
            return "{}";
        }
        try {
            return objectMapper.writeValueAsString(result);
        } catch (Exception e) {
            throw new BizException(500, "干预结果序列化失败：" + e.getMessage());
        }
    }
}

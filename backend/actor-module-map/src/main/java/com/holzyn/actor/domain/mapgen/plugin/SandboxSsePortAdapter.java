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

import com.holzyn.actor.domain.sandbox.service.WorldSandboxSseHub;
import com.holzyn.actor.shared.dto.character.NpcInnerStateView;
import com.holzyn.actor.shared.port.map.SandboxSsePort;
import tools.jackson.databind.ObjectMapper;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 沙盘广播端口的过渡实现（随 sandbox 收口）。
 *
 * <p><b>为什么在适配器里做 JSON ↔ Map 的来回</b>：契约的载荷是字符串（禁 Map），而沙盘的总线
 * 是 {@code Map}。这一层转换只能待在适配器——它是「两种形状的交界」，不是业务判断。
 * 转换失败一律降级为空载荷而不是抛：旁路推送丢一条不该影响沙盘主通道（SSE 前端仍照常收到）。</p>
 *
 * <p><b>{@code publish} 的失败口径</b>：载荷解析失败时用空 {@code Map} 发布，事件仍然下行——
 * 「有一条事件发生了」这件事本身是有信息的（Unity 端按事件名做表现切换），丢掉载荷比丢掉事件
 * 更好。这一点与 legacy 的 {@code publish(projectId, name, Map)} 调用方行为一致。</p>
 */
public class SandboxSsePortAdapter implements SandboxSsePort {

    /** 沙盘 SSE 中心（发布 + 旁路监听注册） */
    private final WorldSandboxSseHub sandboxSseHub;

    /** JSON 编解码（载荷字符串 ↔ Map） */
    private final ObjectMapper objectMapper;

    /**
     * 构造器。
     *
     * @param sandboxSseHub 沙盘 SSE 中心
     *
     * @param objectMapper JSON 编解码器
     */
    public SandboxSsePortAdapter(WorldSandboxSseHub sandboxSseHub, ObjectMapper objectMapper) {
        this.sandboxSseHub = sandboxSseHub;
        this.objectMapper = objectMapper;
    }

    @Override
    public void publish(long projectId, String event, String payloadJson) {
        if (sandboxSseHub == null || event == null) {
            return;
        }
        sandboxSseHub.publish(projectId, event, toMap(payloadJson));
    }

    @Override
    public void publishClock(long projectId, Integer paused) {
        if (sandboxSseHub == null) {
            return;
        }
        sandboxSseHub.publishClock(projectId, paused);
    }

    @Override
    public void publishNpcState(long projectId, String npcRef, String moveState, String actionText,
                                String statusText, Long gameSecond, NpcInnerStateView state) {
        if (sandboxSseHub == null) {
            return;
        }
        sandboxSseHub.publishNpcState(projectId, npcRef, moveState, actionText, statusText, gameSecond, state);
    }

    @Override
    public void subscribe(SandboxEventListener listener) {
        if (sandboxSseHub == null || listener == null) {
            return;
        }
        sandboxSseHub.addListener(e -> {
            if (e == null || e.projectId() == null) {
                return;
            }
            listener.onEvent(e.projectId(), e.name(), toJson(e.data()));
        });
    }

    @Override
    public int subscriberCount() {
        return sandboxSseHub == null ? 0 : sandboxSseHub.size();
    }

    /**
     * 载荷 JSON → Map（非法/空返回空 Map）。
     *
     * @param json 载荷 JSON
     *
     * @return 载荷映射（永不为 {@code null}）
     */
    private Map<String, Object> toMap(String json) {
        if (json == null || json.isBlank()) {
            return new LinkedHashMap<>();
        }
        try {
            Map<String, Object> m = objectMapper.readValue(json, Map.class);
            return m == null ? new LinkedHashMap<>() : m;
        } catch (Exception e) {
            return new LinkedHashMap<>();
        }
    }

    /**
     * Map → 载荷 JSON（空 Map 返回 {@code "{}"}）。
     *
     * @param data 载荷映射（可空）
     *
     * @return JSON 字符串（永不为 {@code null}）
     */
    private String toJson(Map<String, Object> data) {
        if (data == null || data.isEmpty()) {
            return "{}";
        }
        try {
            return objectMapper.writeValueAsString(data);
        } catch (Exception e) {
            return "{}";
        }
    }
}

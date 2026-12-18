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

package com.holzyn.actor.ai.plugin;

import com.holzyn.actor.ai.spring.ChatModelProbe;
import com.holzyn.actor.ai.spring.ModelCatalogClient;
import com.holzyn.actor.shared.dto.ai.AiProviderConfig;
import com.holzyn.actor.shared.dto.platform.ModelProbeResult;
import com.holzyn.actor.shared.port.platform.ModelProbePort;

import java.util.List;
import java.util.Map;

/**
 * {@link ModelProbePort} 的过渡实现：设置页的「测试连接 / 拉取模型目录」。
 *
 * <p><b>为什么参数与返回值要在这里翻译</b>：{@code ChatModelProbe} 返回的是 UI 形状的 Map
 * （connected/method/status/message/latencyMs），契约是 record。翻译只做字段拷贝，
 * 不改语义（失败仍是 connected=false + 可读 message，不抛异常）；{@code ModelCatalogClient}
 * 缺失时抛 {@link IllegalStateException}，由调用方转成 503（与迁移前同一口径）。</p>
 */
public class ModelProbeAdapter implements ModelProbePort {

    private final ChatModelProbe chatModelProbe;

    private final ModelCatalogClient modelCatalogClient;

    /**
     * 构造。
     *
     * @param chatModelProbe 连通性探测
     *
     * @param modelCatalogClient 模型目录客户端（可空=未装配）
     */
    public ModelProbeAdapter(ChatModelProbe chatModelProbe, ModelCatalogClient modelCatalogClient) {
        this.chatModelProbe = chatModelProbe;
        this.modelCatalogClient = modelCatalogClient;
    }

    @Override
    public ModelProbeResult probe(AiProviderConfig config) {
        if (chatModelProbe == null) {
            return new ModelProbeResult(false, "chat", 0, "连接失败：AI 探测组件未装配", 0L);
        }
        Map<String, Object> raw = chatModelProbe.testConnection(config);
        boolean connected = Boolean.TRUE.equals(raw.get("connected"));
        String method = raw.get("method") == null ? "chat" : String.valueOf(raw.get("method"));
        int status = raw.get("status") instanceof Number n ? n.intValue() : 0;
        String message = raw.get("message") == null ? "" : String.valueOf(raw.get("message"));
        long latency = raw.get("latencyMs") instanceof Number n ? n.longValue() : 0L;
        return new ModelProbeResult(connected, method, status, message, latency);
    }

    @Override
    public List<String> models(String baseUrl, String apiKey) {
        if (modelCatalogClient == null) {
            throw new IllegalStateException("模型目录客户端未就绪（ModelCatalogClient 未注入）");
        }
        return modelCatalogClient.listModels(baseUrl, apiKey);
    }
}

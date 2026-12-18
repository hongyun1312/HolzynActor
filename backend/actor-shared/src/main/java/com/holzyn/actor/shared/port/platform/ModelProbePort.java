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

package com.holzyn.actor.shared.port.platform;

import com.holzyn.actor.shared.dto.ai.AiProviderConfig;
import com.holzyn.actor.shared.dto.platform.ModelProbeResult;

import java.util.List;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 模型连通性与目录探测契约（P134）。
 *
 * <p><b>谁提供</b>：{@code infra-ai}（{@code ChatModelProbe} / {@code ModelCatalogClient}）。
 * <b>谁消费</b>：{@code platform} 的设置页（「测试连接」按钮与「拉取远端模型清单」）。</p>
 *
 * <p><b>为什么这是允许的例外被收口而不是被消灭</b>：设置页确实需要“用这个 baseUrl+key 发一次
 * 最小对话”和“列出该端点支持的模型名”——这两件事只有 AI 基础设施会做。契约把「怎么做」
 * （Spring AI / HTTP / 重试）留在 infra-ai，只把「连通/失败、模型清单」两个结果交出来。</p>
 *
 * <p><b>为什么结果不是 Map</b>：探测结果的五个字段是设置页契约（connected/method/status/message/latencyMs），
 * 用 record 固定下来后，前端字段名与后端一致这件事由编译器守；Map 在契约层被禁。</p>
 */
@FrozenApi(since = "1.2.0", owner = "infra-ai", status = FrozenApi.Status.DRAFT,
        note = "P134；{@code ModelApiService} 不再 import ai.spring.*（AGENTS §8.1.11 的最后一处设置页例外）")
public interface ModelProbePort {

    /**
     * 用给定供应商配置做一次最小对话校验（maxTokens=1）。
     *
     * @param config 供应商运行时配置（含已解密 Key；{@code id} 可空=未保存配置）
     *
     * @return 探测结果（连接失败时 {@code connected=false} 且带可读 message；不抛异常）
     */
    ModelProbeResult probe(AiProviderConfig config);

    /**
     * 拉取远端模型清单（{@code GET {baseUrl}/models}）。
     *
     * @param baseUrl 接入地址
     *
     * @param apiKey 明文 Key
     *
     * @return 模型名列表
     *
     * @throws RuntimeException 目录客户端不可用或请求失败（设置页要给出可读提示）
     */
    List<String> models(String baseUrl, String apiKey);
}

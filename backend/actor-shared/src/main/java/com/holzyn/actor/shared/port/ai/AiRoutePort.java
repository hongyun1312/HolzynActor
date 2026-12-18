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

package com.holzyn.actor.shared.port.ai;

import com.holzyn.actor.shared.dto.ai.AiChatRequest;
import com.holzyn.actor.shared.contract.FrozenApi;
import com.holzyn.actor.shared.port.PromptCatalog;

/**
 * 场景路由契约（P77）。
 *
 * <p><b>谁提供</b>：{@code infra-ai} 插件（{@code SceneRouter}，按场景选模型/温度/供应商）。
 * <b>谁消费</b>：map 的途中交互（{@code move_encounter} 场景走轻量模型，不占主线模型配额）。</p>
 *
 * <p><b>为什么只开一个方法</b>：{@code SceneRouter} 有 10 个公开方法（解析/应用/覆盖表/生效表），
 * 但跨模块真正需要的只有一步——「把这个请求按场景改写成实际要发的请求」。
 * {@code resolve} + {@code applyToRequest} 是同一件事的两半，拆开暴露会让调用方先拿 {@code Route}
 * 再传回来，中间还能改温度——那等于把路由策略的编辑权交出去（S4：按真实调用方开面）。</p>
 *
 * <p><b>为什么 {@code scene} 是字符串</b>：场景码是模板目录主键（与 {@code PromptCatalog} 同一套），
 * 枚举化会让每次新增场景都改冻结面。</p>
 */
@FrozenApi(since = "1.2.0", owner = "infra-ai", status = FrozenApi.Status.DRAFT,
        note = "R3-B6；场景路由的唯一入口（改写请求的模型/温度/供应商）")
public interface AiRoutePort {

    /**
     * 按场景改写 AI 请求（模型/温度/最大 token/供应商）。
     *
     * @param request 原始请求
     *
     * @param scene 场景码
     *
     * @return 改写后的请求（未启用路由时原样返回）
     */
    AiChatRequest applySceneRoute(AiChatRequest request, String scene);
}

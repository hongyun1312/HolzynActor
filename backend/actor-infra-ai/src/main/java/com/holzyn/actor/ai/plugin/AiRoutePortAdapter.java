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

import com.holzyn.actor.ai.route.SceneRouter;
import com.holzyn.actor.shared.dto.ai.AiChatRequest;
import com.holzyn.actor.shared.port.ai.AiRoutePort;
import org.springframework.beans.factory.ObjectProvider;

/**
 * 场景路由端口的过渡实现（写入； 随 infra-ai 构件收口）。
 *
 * <p><b>为什么把 {@code resolve} + {@code applyToRequest} 合成一步</b>：契约只开一个方法——
 * 「把这个请求按场景改写成实际要发的请求」。拆开暴露会让调用方先拿 {@code Route} 再传回来，
 * 中间还能改温度，等于把路由策略的编辑权交给每个调用方（S4：按真实调用方开面）。
 * 适配器内部先 {@code resolve(scene)} 再 {@code applyToRequest(request, route)}，
 * 顺序与网关自己的调用完全一致。</p>
 *
 * <p><b>为什么关掉路由时原样返回</b>：{@code enabled=false} 是「按调用方原参调用」的显式语义
 * （调试页可关），不是「路由失败」。此处原样返回 {@code request}，与 {@code SceneRouter}
 * 未被调用时网关的行为一致——不在适配器里替调用方补默认档位。</p>
 *
 * <p><b>为什么走 {@code ObjectProvider}</b>：{@code SceneRouter} 依赖路由配置与供应商端口，
 * 纯本地确定性上下文（{@code mapgen.ai-enabled=false} 的离线生成）不该被它拖住；
 * 缺席时退化为「无路由」，与关开关同一条路径。</p>
 *
 * <p><b>事务语义</b>：纯参数改写，无 IO、无事务（§5.4 T2）。</p>
 */
public class AiRoutePortAdapter implements AiRoutePort {

    /** 场景路由器（infra-ai；可空——裁剪装配下没有它，请求原样返回） */
    private final ObjectProvider<SceneRouter> sceneRouterProvider;

    /**
     * 构造器。
     *
     * @param sceneRouterProvider 场景路由器提供者（装配期不解析）
     */
    public AiRoutePortAdapter(ObjectProvider<SceneRouter> sceneRouterProvider) {
        this.sceneRouterProvider = sceneRouterProvider;
    }

    @Override
    public AiChatRequest applySceneRoute(AiChatRequest request, String scene) {
        if (request == null) {
            return null;
        }
        SceneRouter router = sceneRouterProvider == null ? null : sceneRouterProvider.getIfAvailable();
        if (router == null || !router.enabled()) {
            return request;
        }
        return router.applyToRequest(request, router.resolve(scene));
    }
}

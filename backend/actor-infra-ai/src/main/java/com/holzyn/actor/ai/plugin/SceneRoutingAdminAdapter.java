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
import com.holzyn.actor.ai.route.SceneRoutingProperties;
import com.holzyn.actor.shared.port.ai.SceneRoutingAdminPort;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * {@link SceneRoutingAdminPort}（P144）的过渡实现：转调 infra-ai 的场景路由器。
 *
 * <p><b>为什么覆盖表原样序列化</b>：{@code SceneRouteOverride} 的「三字段可空」语义
 * 就是调试页的编辑表单（不填＝沿用类别/默认），钉成 record 只会让空值语义多一层翻译。</p>
 */
@Component
@RequiredArgsConstructor
public class SceneRoutingAdminAdapter implements SceneRoutingAdminPort {

    private final SceneRouter sceneRouter;
    private final ObjectMapper objectMapper;

    @Override
    public String effectiveJson() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("enabled", sceneRouter.enabled());
        out.put("rows", sceneRouter.effectiveTable());
        return objectMapper.writeValueAsString(out);
    }

    @Override
    public String overridesJson() {
        return objectMapper.writeValueAsString(sceneRouter.overrides());
    }

    @Override
    public String putOverrideJson(String scene, Double temperature, Integer maxTokens, Long providerId) {
        if (scene == null || scene.isBlank()) {
            throw new IllegalArgumentException("scene 不能为空");
        }
        sceneRouter.putOverride(scene.trim(),
                new SceneRoutingProperties.SceneRouteOverride(temperature, maxTokens, providerId));
        return overridesJson();
    }

    @Override
    public String removeOverrideJson(String scene) {
        sceneRouter.removeOverride(scene);
        return overridesJson();
    }
}

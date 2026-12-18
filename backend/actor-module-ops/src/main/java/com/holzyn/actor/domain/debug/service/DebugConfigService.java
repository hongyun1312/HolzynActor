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

package com.holzyn.actor.domain.debug.service;

import com.holzyn.actor.shared.dto.platform.ProviderConfigView;
import com.holzyn.actor.shared.dto.platform.PromptTemplateView;
import com.holzyn.actor.shared.port.platform.ConfigInspectPort;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 调试配置查看服务（调试前端配置查看页）。
 * <p>职责：以<b>只读 + 脱敏</b>方式提供模型 API 配置列表（baseUrl/model/purpose，
 * key 一律打码为 ******，明文/密文永不下发）与 Prompt 模板列表
 * （code/名称/system_message 是否存在/启用/是否项目或用户覆盖），不提供任何编辑能力
 * （编辑仍走主前端设置页）。</p>
 * <p>：模型配置与模板清单改由 {@link ConfigInspectPort} 提供（契约视图本身即脱敏形态，
 * 不含密钥字段），调试台不再直连 settings 仓储。</p>
 */
@Service
public class DebugConfigService {

    /** API Key 脱敏占位（绝不下发明文/密文） */
    private static final String KEY_MASK = "******";

    private final ConfigInspectPort configInspectPort;

    public DebugConfigService(ConfigInspectPort configInspectPort) {
        this.configInspectPort = configInspectPort;
    }

    /**
     * 配置查看数据（API 脱敏列表 + Prompt 模板列表）。
     */
    public Map<String, Object> get() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("providers", providers());
        out.put("promptTemplates", promptTemplates());
        return out;
    }

    /**
     * 模型 API 配置脱敏列表（key 打码，不含 apiKeyCipher 密文）。
     *
     * @return 脱敏后的配置列表
     */
    private List<Map<String, Object>> providers() {
        List<Map<String, Object>> list = new ArrayList<>();
        for (ProviderConfigView p : configInspectPort.providers()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", p.id());
            m.put("name", p.name());
            m.put("baseUrl", p.baseUrl());
            m.put("model", p.model());
            m.put("purpose", p.purpose());
            m.put("embeddingModel", p.embeddingModel());
            m.put("isDefault", p.isDefault());
            m.put("enabled", p.enabled());
            m.put("supportsStream", p.supportsStream());
            m.put("projectId", p.projectId());
            m.put("userId", p.userId());
            m.put("apiKeyMasked", KEY_MASK);
            list.add(m);
        }
        return list;
    }

    /**
     * Prompt 模板列表（code/名称/system_message 是否存在/启用/覆盖情况；不含模板正文避免刷屏）。
     *
     * @return 模板列表
     */
    private List<Map<String, Object>> promptTemplates() {
        List<Map<String, Object>> list = new ArrayList<>();
        for (PromptTemplateView t : configInspectPort.templates()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", t.id());
            m.put("code", t.code());
            m.put("name", t.name());
            m.put("version", t.version());
            m.put("enabled", t.enabled());
            m.put("hasSystemMessage", t.hasSystemMessage());
            // 覆盖情况：projectId 非空=项目级覆盖；userId>0=用户覆盖；否则内置（由端口约定计算）
            m.put("scope", t.scope());
            m.put("projectId", t.projectId());
            m.put("userId", t.userId());
            m.put("templateLength", t.templateLength());
            list.add(m);
        }
        return list;
    }
}

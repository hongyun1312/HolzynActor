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

package com.holzyn.actor.domain.platform.plugin;

import com.holzyn.actor.domain.settings.entity.ActorPromptTemplate;
import com.holzyn.actor.domain.settings.entity.ModelProvider;
import com.holzyn.actor.domain.settings.repository.ActorPromptTemplateRepository;
import com.holzyn.actor.domain.settings.repository.ModelProviderRepository;
import com.holzyn.actor.shared.dto.platform.PromptTemplateView;
import com.holzyn.actor.shared.dto.platform.ProviderConfigView;
import com.holzyn.actor.shared.port.platform.ConfigInspectPort;

import java.util.ArrayList;
import java.util.List;

/**
 * {@link ConfigInspectPort} 的过渡实现：ops 调试台配置页的只读投影。
 *
 * <p><b>脱敏在这里完成，而不是在消费方</b>：{@link ProviderConfigView} 根本没有 Key 字段，
 * 本类也不读 {@code apiKeyCipher}——「不下发密文」由类型保证，而不是靠每个消费方记得打码。</p>
 */
public class ConfigInspectAdapter implements ConfigInspectPort {

    private final ModelProviderRepository providerRepository;

    private final ActorPromptTemplateRepository templateRepository;

    /**
     * 构造。
     *
     * @param providerRepository 模型配置仓库
     *
     * @param templateRepository 模板仓库
     */
    public ConfigInspectAdapter(ModelProviderRepository providerRepository,
                                ActorPromptTemplateRepository templateRepository) {
        this.providerRepository = providerRepository;
        this.templateRepository = templateRepository;
    }

    @Override
    public List<ProviderConfigView> providers() {
        List<ProviderConfigView> list = new ArrayList<>();
        for (ModelProvider p : providerRepository.findAll()) {
            list.add(new ProviderConfigView(p.getId(), p.getName(), p.getBaseUrl(), p.getModel(), p.getPurpose(),
                    p.getEmbeddingModel(), p.getIsDefault(), p.getEnabled(), p.getSupportsStream(),
                    p.getProjectId(), p.getUserId()));
        }
        return list;
    }

    @Override
    public List<PromptTemplateView> templates() {
        List<PromptTemplateView> list = new ArrayList<>();
        for (ActorPromptTemplate t : templateRepository.findAll()) {
            String scope = t.getProjectId() != null ? "project"
                    : (t.getUserId() != null && t.getUserId() > 0L ? "user" : "builtin");
            boolean hasSystem = t.getSystemMessage() != null && !t.getSystemMessage().isBlank();
            int length = t.getTemplate() == null ? 0 : t.getTemplate().length();
            list.add(new PromptTemplateView(t.getId(), t.getCode(), t.getName(), t.getVersion(), t.getEnabled(),
                    hasSystem, scope, t.getProjectId(), t.getUserId(), length));
        }
        return list;
    }
}

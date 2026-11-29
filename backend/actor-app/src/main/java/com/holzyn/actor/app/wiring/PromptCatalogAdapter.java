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

package com.holzyn.actor.app.wiring;

import com.holzyn.actor.domain.agent.prompt.PromptSpecRegistry;
import com.holzyn.actor.domain.settings.service.PromptTemplateService;
import com.holzyn.actor.shared.dto.PromptVar;
import com.holzyn.actor.shared.dto.PromptVars;
import com.holzyn.actor.shared.port.PromptCatalog;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * {@link PromptCatalog} 的过渡实现：转发到 legacy 的 {@code PromptTemplateService}。
 *
 * <p><b>{@code null} 变量必须保持 {@code null}</b>：legacy 的 {@code systemMessage(..., null)}
 * 语义是「不替换任何占位符」，而空 Map 会走另一条分支（逐键替换一遍、一个都不命中）。
 * 结果通常一样，但「通常」不是契约——这里按原样透传，行为零变化是迁移的第一要求。</p>
 *
 * <p><b>为什么不在这里做模板渲染</b>：三层回退（用户级 → 项目级 → 内置）依赖设置域的表与缓存，
 * 把它抄到适配器里就是第二份实现。适配器只翻译类型，不翻译语义。</p>
 */
public class PromptCatalogAdapter implements PromptCatalog {

    private final PromptTemplateService promptTemplateService;

    /**
     * 构造。
     *
     * @param promptTemplateService 提示词模板服务
     */
    public PromptCatalogAdapter(PromptTemplateService promptTemplateService) {
        this.promptTemplateService = promptTemplateService;
    }

    @Override
    public String render(Long userId, Long projectId, String code, PromptVars vars) {
        return promptTemplateService.render(userId, projectId, code, toMap(vars));
    }

    @Override
    public String systemMessage(Long userId, Long projectId, String code, PromptVars vars) {
        return promptTemplateService.systemMessage(userId, projectId, code, toMap(vars));
    }

    @Override
    public double temperatureOf(String code) {
        return PromptSpecRegistry.temperatureOf(code);
    }

    @Override
    public int maxOutputTokensOf(String code) {
        return PromptSpecRegistry.maxOutputTokensOf(code);
    }

    @Override
    public java.util.Set<String> builtinCodes() {
        return PromptTemplateService.builtinCodes();
    }

    @Override
    public String builtinName(String code) {
        return PromptTemplateService.builtinName(code);
    }

    @Override
    public String categoryOf(String code) {
        return PromptTemplateService.categoryOf(code);
    }

    /**
     * 有序键值对 → legacy 的 {@code Map<String,Object>}；{@code null} 原样返回 {@code null}。
     *
     * @param vars 变量集合（可空）
     *
     * @return 映射（可空）
     */
    private static Map<String, Object> toMap(PromptVars vars) {
        if (vars == null) {
            return null;
        }
        Map<String, Object> map = new LinkedHashMap<>();
        for (PromptVar item : vars.items()) {
            map.put(item.key(), item.value());
        }
        return map;
    }
}

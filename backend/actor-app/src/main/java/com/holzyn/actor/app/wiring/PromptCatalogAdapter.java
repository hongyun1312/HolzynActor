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
import com.holzyn.actor.shared.dto.platform.PromptVar;
import com.holzyn.actor.shared.dto.platform.PromptVars;
import com.holzyn.actor.shared.port.PromptCatalog;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Transitional implementation of PromptCatalog that forwards to the legacy PromptTemplateService.
 *
 * A null variable set must stay null. The legacy systemMessage(..., null) means "replace no placeholder",
 * while an empty map takes another branch that walks every key and matches none. The result is usually the
 * same, but "usually" is not a contract, so the value is passed through unchanged; zero behavioural change is
 * the first requirement of a migration.
 *
 * Template rendering is deliberately not implemented here. The three-level fallback from user to project to
 * built-in depends on the tables and caches of the settings domain, and copying it into the adapter would
 * create a second implementation. The adapter translates types, not semantics.
 */
public class PromptCatalogAdapter implements PromptCatalog {

    private final PromptTemplateService promptTemplateService;

    /**
     * Creates the adapter with the prompt template service.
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
     * Converts the ordered key-value pairs into the legacy Map<String, Object>, passing null through
     * unchanged.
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

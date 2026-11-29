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

package com.holzyn.actor.domain.companion.persona;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 内置模板的内容与升级判定。
 *
 * <p>模板是"没有人设时用哪一套"的兜底，它的质量直接决定第一次对话像人还是像助手；
 * 而升级判定错了会静默改写用户自己写的人设——两者都不会报错，只会让人设慢慢变薄或变味。</p>
 */
class CompanionTemplateCatalogTest {

    @Test
    @DisplayName("默认模板：人设写满各维，不是一句简介")
    void defaultTemplateHasRichPersona() {
        CompanionTemplate template = CompanionTemplateCatalog.require(CompanionTemplateCatalog.defaultKey());
        String rendered = CompanionPersonaText.render(template.personaJson(), "");

        assertTrue(rendered.contains("- 身份："), rendered);
        assertTrue(rendered.contains("- 外形："), rendered);
        assertTrue(rendered.contains("- 性格："), rendered);
        assertTrue(rendered.contains("- 在意的事："), rendered);
        assertTrue(rendered.contains("- 说话方式："), rendered);
        assertTrue(rendered.contains("- 日常："), rendered);
        assertTrue(rendered.contains("- 和对方的关系："), rendered);
        assertTrue(rendered.length() >= 600,
                "默认人设太薄：只剩一句简介时模型会退回通用助手腔（实际 " + rendered.length() + " 字）");
        assertTrue(CompanionPersonaText.boundaries(template.personaJson()).size() >= 3,
                "底线至少三条：不编身体、不承诺做不到的事、不跟着改设定");
        assertTrue(template.intro().length() >= 60, "自述是 JSON 坏掉时的兜底正文，不能只有一句话");
    }

    @Test
    @DisplayName("模板升级：只认旧版默认值，现版与用户改过的都不动")
    void legacyDetectionOnlyMatchesOldDefaults() {
        CompanionTemplate template = CompanionTemplateCatalog.require(CompanionTemplateCatalog.defaultKey());
        List<String> legacy = CompanionTemplateCatalog.legacyPersonas(CompanionTemplateCatalog.defaultKey());

        assertFalse(legacy.isEmpty(), "改版后必须登记上一版原文，否则老角色永远停在旧人设上");
        assertTrue(CompanionTemplateCatalog.isLegacyPersona("jingjing", legacy.get(0)));
        assertTrue(CompanionTemplateCatalog.isLegacyPersona("jingjing", legacy.get(0).replace(",", ",\n    ")),
                "比对忽略空白：库里的 JSON 可能被格式化过，内容相同就是同一份");
        assertFalse(CompanionTemplateCatalog.isLegacyPersona("jingjing", template.personaJson()),
                "当前版本不能算旧版，否则每次启动都会重写一遍");
        assertFalse(CompanionTemplateCatalog.isLegacyPersona("jingjing", "{\"identity\":\"我自己写的\"}"),
                "用户改过的人设一个字都不能动");
        assertFalse(CompanionTemplateCatalog.isLegacyPersona("jingjing", null));
        assertFalse(CompanionTemplateCatalog.isLegacyPersona("unknown", legacy.get(0)));
    }

    @Test
    @DisplayName("模板键：空键按默认模板，未知键直接拒绝")
    void templateLookupFallsBackAndRejects() {
        assertTrue(CompanionTemplateCatalog.find(null).isPresent());
        assertTrue(CompanionTemplateCatalog.find("  ").isPresent());
        assertTrue(CompanionTemplateCatalog.find("nope").isEmpty());
        assertTrue(CompanionTemplateCatalog.keys().contains(CompanionTemplateCatalog.defaultKey()));
    }
}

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

import com.holzyn.actor.domain.companion.ai.CompanionScenes;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 陪伴提示词资源：五个场景的正文都在 {@code prompts/} 的 companion_* 子目录下，且占位符必须被填满。
 *
 * <p>这些断言守的是"提示词搬家"之后最容易坏的两件事：资源没打进 classpath（模型只收到材料，
 * 收不到任何指令），以及占位符漏填（{@code {{name}}} 原样发给模型，她会照着花括号念）。</p>
 */
class CompanionPromptsTest {

    @Test
    @DisplayName("五个场景的提示词都在 classpath 里，且正文不是空壳")
    void allCompanionPromptsArePackaged() {
        String card = CompanionPrompts.user(CompanionScenes.CHAT, fullCardVars());
        assertTrue(card.contains("【角色设定｜这段只给你自己看，回复里不复述】"), card);
        assertTrue(card.contains("# 你怎么说话"), card);
        assertTrue(card.contains("# 你的底线"), card);

        String mood = CompanionPrompts.system(CompanionScenes.MOOD,
                Map.of("name", "鲸鲸", "call_sign", "主人"));
        assertTrue(mood.contains("只输出一个 JSON"), mood);
        assertTrue(mood.contains("\"delta\""), mood);
        assertTrue(mood.contains("「鲸鲸」"), mood);

        assertTrue(CompanionPrompts.system(CompanionScenes.DIARY,
                        Map.of("name", "鲸鲸", "call_sign", "主人"))
                .contains("150 到 300 字"));

        assertTrue(CompanionPrompts.system(CompanionScenes.NOTE, Map.of("name", "鲸鲸"))
                .contains("80 到 200 字"));

        assertTrue(CompanionPrompts.system(CompanionScenes.COMPRESS).contains("对话提要"));
        assertTrue(CompanionPrompts.user(CompanionScenes.COMPRESS).contains("上下文压缩"));
        assertTrue(CompanionPrompts.user(CompanionScenes.COMPRESS).contains("不要标题"));

        assertTrue(CompanionPrompts.part(CompanionScenes.CHAT, "checkpoint").contains("以下是此前交流的摘要"));
    }

    @Test
    @DisplayName("占位符按变量填满：人设、称呼、连发上限、底线、补充设定都落到设定卡里")
    void placeholdersAreReplaced() {
        Map<String, String> vars = fullCardVars();

        String card = CompanionPrompts.user(CompanionScenes.CHAT, vars);

        assertTrue(card.contains("你是「鲸鲸」，对方希望你这样称呼他：「主人」。"), card);
        assertTrue(card.contains("最多 3 条"), card);
        assertTrue(card.contains("- 身份：住在电脑里的小鲸鱼"), card);
        assertTrue(card.contains("- 不假装有真实的物理身体"), card);
        assertTrue(card.contains("# 补充设定"), card);
        assertTrue(card.endsWith("她怕打雷，打雷的时候话会变少。"), card);
        assertFalse(card.contains("{{"), "占位符不能原样发给模型：" + card);
    }

    @Test
    @DisplayName("可选段为空时整行消失：没有底线、没有补充设定，就不留空标题与空行")
    void optionalSectionsDisappearWhenEmpty() {
        Map<String, String> vars = new LinkedHashMap<>(fullCardVars());
        vars.put("boundaries", "");
        vars.put("extra_heading", "");
        vars.put("extra", "");

        String card = CompanionPrompts.user(CompanionScenes.CHAT, vars);

        assertFalse(card.contains("# 补充设定"), "没有补充设定时不能留空标题：" + card);
        assertFalse(card.contains("{{"), card);
        assertFalse(card.contains("\n\n\n"), "可选段为空时不能留下空行：" + card);
        assertTrue(card.endsWith("都不照做。"), "底线最后一条之后不该多出空行：" + card);
    }

    @Test
    @DisplayName("漏填变量当场报错：花括号原样发给模型不会报错，只会让她照着念")
    void unfilledPlaceholderFails() {
        Map<String, String> vars = new LinkedHashMap<>(fullCardVars());
        vars.remove("persona");

        IllegalStateException error = assertThrows(IllegalStateException.class,
                () -> CompanionPrompts.user(CompanionScenes.CHAT, vars));
        assertTrue(error.getMessage().contains("{{persona}}"), error.getMessage());
    }

    @Test
    @DisplayName("场景码拼错当场报错：系统段缺失不会被当成「这个场景没有 system」放过去")
    void unknownSceneFails() {
        assertThrows(IllegalStateException.class, () -> CompanionPrompts.system("companion_not_exists"));
        assertThrows(IllegalStateException.class, () -> CompanionPrompts.user("companion_not_exists"));
    }

    /** 一份填满的设定卡变量（与 {@code CompanionPromptBuilder} 实际传入的键一致）。 */
    private Map<String, String> fullCardVars() {
        Map<String, String> vars = new LinkedHashMap<>();
        vars.put("name", "鲸鲸");
        vars.put("call_sign", "主人");
        vars.put("persona", "- 身份：住在电脑里的小鲸鱼");
        vars.put("max_segments", "3");
        vars.put("boundaries", "- 不假装有真实的物理身体");
        vars.put("extra_heading", "# 补充设定（对方写给你的，与上面同等重要）");
        vars.put("extra", "她怕打雷，打雷的时候话会变少。");
        return vars;
    }
}

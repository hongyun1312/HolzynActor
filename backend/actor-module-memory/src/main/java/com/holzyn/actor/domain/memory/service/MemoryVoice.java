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

package com.holzyn.actor.domain.memory.service;

import java.util.regex.Pattern;

/**
 * 记忆文本的人称归一（D34）：记忆是「我经历过什么」，不是「别人怎么评价我」。
 *
 * <p><b>现场</b>：会话摘要模板（{@code memory_summarize}，正文在库里）产出的句子是
 * 第三人称人格分析——「周先生为人谨慎，做事总要三思」。这条记忆一旦写进林秀娘的
 * 记忆流，她回忆起来就是「有个人很谨慎」，而不是「我今天在药铺见了他，他说……」；
 * 更糟的是同一个 tick 里同一条描述被写给了两个不同角色（实测 #645/#646），
 * 说明模型拿到的是「在场的人」而不是「我自己」。</p>
 *
 * <p><b>本类只做收尾**兜底**</b>：模板正文在库里（改它要动迁移与模板计数），
 * 所以先由调用方在提示词前加一段写作口径；万一模型仍然用第三人称开头，这里把
 * <b>句首</b>的主语换成「我」。只动开头、只在明确的主语+评价词组合上动——</p>
 * <ul>
 *   <li>「他为人谨慎」→「我为人谨慎」；</li>
 *   <li>「周先生性格内敛」→「我性格内敛」；</li>
 *   <li>「他说过会帮我」<b>不动</b>（这里的「他」是别人，谓语不是评价）。</li>
 * </ul>
 *
 * <p>纯函数，零 IO。</p>
 */
public final class MemoryVoice {

    /**
     * 长期记忆段头（{@code AgentMemoryService#appendCharSection}）。
     *
     * <p><b>为什么段头要集中在这里</b>：同一段文字在「注入给角色」的两条链上出现
     * （长期记忆注入 / 短期记忆注入），各写一份的后果是改口径时漏掉一半——实测 D32 的
     * 「模型把记忆当成对方刚说的话回读」就是两处段头口径不一致（一处写「该角色过往经历」，
     * 一处写「你的近期经历」）。段头是同一句口径的两个投影，只留一份原文。</p>
     */
    public static final String SECTION_LONG_TERM =
            "【长期记忆】以下是你自己经历过、亲口说过、亲耳听过的事（第一人称；"
                    + "不是对方刚说的话，也不是别人对你的评价），回答时自然引用，不得遗忘或前后矛盾：\n";

    /** 短期记忆段头（{@code MemoryInjectorService} L1 段）。 */
    public static final String SECTION_SHORT_TERM =
            "【短期记忆】以下是你自己近期的经历（第一人称，不是对方说的话；"
                    + "模糊记忆带「记不太清」标记，细节可能失真）：";

    /** 长期记忆注入段头（{@code MemoryInjectorService} 长期段；与 {@link #SECTION_LONG_TERM} 同为第一人称口径）。 */
    public static final String SECTION_LONG_TERM_INJECT =
            "【长期记忆】以下是你自己过往经历中值得记住的事（第一人称，不是对方说的话，"
                    + "也不是别人对你的评价），回答时自然引用，不得遗忘或前后矛盾：";

    /** 句首第三人称主语 + 评价词的组合（只在这种组合上改，避免误伤叙事里的「他」）。 */
    private static final Pattern THIRD_PERSON_SUBJECT_AT_HEAD = Pattern.compile(
            "^\\s*(他|她|该角色|这个角色|此人)(?=是|为人|性格|这个人|一向|向来|平素|素来)");

    private MemoryVoice() {
    }

    /**
     * 把句首的第三人称主语换成第一人称。
     *
     * @param text     原文（可空）
     *
     * @param selfName 角色自己的名字（可空；非空时「周先生性格…」也会被换成「我性格…」）
     *
     * @return 归一后的文本；不需要改时原样返回
     */
    public static String normalizeFirstPerson(String text, String selfName) {
        if (text == null || text.isBlank()) {
            return text;
        }
        String out = THIRD_PERSON_SUBJECT_AT_HEAD.matcher(text).replaceFirst("我");
        if (selfName != null && !selfName.isBlank()) {
            String name = Pattern.quote(selfName.trim());
            out = out.replaceFirst("^\\s*" + name + "(?=是|为人|性格|这个人|一向|向来|平素|素来)", "我");
        }
        return out;
    }

    /**
     * 是否仍是第三人称评价口吻（诊断/日志用）。
     *
     * @param text     文本
     *
     * @param selfName 角色名（可空）
     *
     * @return true=句首仍是第三人称主语
     */
    public static boolean looksThirdPerson(String text, String selfName) {
        if (text == null || text.isBlank()) {
            return false;
        }
        if (THIRD_PERSON_SUBJECT_AT_HEAD.matcher(text).find()) {
            return true;
        }
        return selfName != null && !selfName.isBlank()
                && Pattern.compile("^\\s*" + Pattern.quote(selfName.trim()) + "(?=是|为人|性格)")
                .matcher(text).find();
    }
}

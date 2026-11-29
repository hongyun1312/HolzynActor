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

import com.holzyn.actor.shared.util.PromptResources;

import java.util.Map;

/**
 * 陪伴提示词的资源加载与占位符替换。
 *
 * <p><b>为什么不再写成 Java 文本块</b>：提示词是"会反复调的一门稿子"——改一句话、比两个版本、
 * 回滚某一段，都是日常动作。写成文本块时，diff 里全是 Java 语法的噪声，改一个词要在人设装配逻辑里
 * 翻半天；落到资源文件后，一个场景一个目录，改正文就是改文件，代码只负责往里填占位符。</p>
 *
 * <p><b>为什么正本和其余模板放在一起</b>：提示词库是 platform 的资产（{@code prompts/} 下 101 个模板
 * 与 {@code _shared} 三个共享段），陪伴这套只是"不经过模板注册表、由人设现场装配"的一类，目录约定
 * 与其余模板完全相同。运行期整个应用是同一个 classpath，插件按 {@link PromptResources} 读取即可，
 * 不需要依赖 platform 构件（插件铁律：只依赖 {@code actor-shared} / {@code actor-support}）。</p>
 *
 * <p><b>目录约定</b>（classpath 根）：</p>
 * <pre>
 * prompts/&lt;code&gt;/system.md   系统提示词（可以缺省，缺省表示该场景没有系统段）
 * prompts/&lt;code&gt;/user.md     提示词正文（支持 {{占位符}}）
 * </pre>
 * <p>{@code code} 就是场景码（{@code CompanionScenes}），与 {@code PromptSpecRegistry} 的温度/额度登记
 * 同名——同一件事只留一个标识，拼错时才有机会被测试抓到。</p>
 *
 * <p><b>失败口径</b>：正文缺失、系统段缺失、占位符没有替换，一律抛 {@link IllegalStateException}。
 * 陪伴提示词空掉不会报错：模型会退化成通用助手，对话照常继续，只是人物不再是她。这种坏法必须当场炸，
 * 而不是悄悄发出去。</p>
 */
public final class CompanionPrompts {

    private CompanionPrompts() {
    }

    /**
     * 读系统提示词（不带占位符变量）。
     *
     * @param code 场景码（= 资源目录名）
     *
     * @return 系统提示词（非空）
     */
    public static String system(String code) {
        return system(code, Map.of());
    }

    /**
     * 读系统提示词并替换占位符。
     *
     * @param code 场景码（= 资源目录名）
     *
     * @param vars 占位符变量（可空；键不带花括号）
     *
     * @return 系统提示词（非空）
     */
    public static String system(String code, Map<String, String> vars) {
        return render(code, "system", require(PromptResources.system(code), code, "system"), vars);
    }

    /**
     * 读提示词正文（不带占位符变量）。
     *
     * @param code 场景码（= 资源目录名）
     *
     * @return 正文（非空）
     */
    public static String user(String code) {
        return user(code, Map.of());
    }

    /**
     * 读提示词正文并替换占位符。
     *
     * @param code 场景码（= 资源目录名）
     *
     * @param vars 占位符变量（可空；键不带花括号）
     *
     * @return 正文（非空）
     */
    public static String user(String code, Map<String, String> vars) {
        return render(code, "user", PromptResources.user(code), vars);
    }

    /**
     * 读目录下的附加段落（如 {@code companion_chat/checkpoint.md}）。
     *
     * <p>一个场景除了"正文 + 系统提示词"，偶尔还有第三段固定文本（压缩摘要的引导语）。它同样属于
     * 会改的稿子，所以也落成文件，而不是在代码里拼一句话。</p>
     *
     * @param code 场景码（= 资源目录名）
     *
     * @param part 段落名（不含 {@code .md}）
     *
     * @return 文本（非空）
     */
    public static String part(String code, String part) {
        return render(code, part, require(PromptResources.part(code, part), code, part), Map.of());
    }

    /**
     * 按行替换占位符。
     *
     * <p><b>为什么按行做</b>：可选段（没有底线、没有补充设定）在模板里占一整行，替换为空时要把那一行
     * 一起去掉——否则文案里会多出空行，而空行会改变拼接后的段间距，也改变前缀字节。</p>
     *
     * @param code 场景码
     *
     * @param part 段落名（user / system）
     *
     * @param template 模板原文
     *
     * @param vars 占位符变量（可空）
     *
     * @return 替换后的文本（首尾空白已去掉）
     */
    private static String render(String code, String part, String template, Map<String, String> vars) {
        Map<String, String> values = vars == null ? Map.of() : vars;
        StringBuilder out = new StringBuilder(template.length() + 256);
        for (String line : template.split("\n", -1)) {
            String rendered = line;
            for (Map.Entry<String, String> value : values.entrySet()) {
                rendered = rendered.replace("{{" + value.getKey() + "}}",
                        value.getValue() == null ? "" : value.getValue());
            }
            if (rendered.isEmpty() && line.contains("{{")) {
                continue;
            }
            out.append(rendered).append('\n');
        }
        String text = out.toString().stripTrailing();
        int dangling = text.indexOf("{{");
        if (dangling >= 0) {
            throw new IllegalStateException("陪伴提示词占位符未替换：prompts/" + code + "/" + part + ".md → "
                    + text.substring(dangling, Math.min(text.length(), dangling + 24)));
        }
        return text;
    }

    /**
     * 系统段必须存在：{@link PromptResources#system(String)} 缺文件时返回 {@code null}。
     *
     * @param text 读到的文本（可空）
     *
     * @param code 场景码
     *
     * @param part 段落名
     *
     * @return 非空文本
     */
    private static String require(String text, String code, String part) {
        if (text == null || text.isBlank()) {
            throw new IllegalStateException("陪伴提示词缺失：prompts/" + code + "/" + part + ".md"
                    + "（必须随 jar 打包进 classpath；缺失即视为部署错误，不允许空提示词静默发出）");
        }
        return text;
    }
}

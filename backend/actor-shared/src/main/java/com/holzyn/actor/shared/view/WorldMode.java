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

package com.holzyn.actor.shared.view;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * 世界模式：这个世界按「生活」还是按「世界」来运转。
 *
 * <p>要解决的问题：同一个引擎既被用来跑「度假小岛、田园小镇」这类只想把日子过好的世界，
 * 也被用来跑「宗门、王朝、战争」这类需要宏观推演的世界。此前只有一个尺度可调的四档
 * 世界程度（休闲/轻度/标准/硬核），用户既分不清档位之间差在哪，也不能让“日常世界”
 * 从创意发散、初始化到页面都真正换一套。</p>
 *
 * <p>两档与边界：</p>
 * <ul>
 *   <li><b>日常</b>：只关心自己的一亩三分地——人际关系、交谈、营生、日常琐事。不生成、
 *       不调度、不展示势力与宏观社会演化，不出现战争、政治倾轧、政权更替；NPC 不设宏观目标；</li>
 *   <li><b>正常</b>：全量状态，宏观社会演化、势力与冲突链路、世界帧宏观板块全部按既有规则运行。</li>
 * </ul>
 *
 * <p><b>为什么是创建时确定且不可更改</b>：模式决定创意发散用哪套工作流、初始化有哪些步骤、
 * 页面是哪一套、引擎开哪些子系统——这些在创建时就已经固化成型。允许中途切换等于要求
 * 「补跑宏观初始化」「把已有宏观数据重新注入」这类脏路径，而世界也会变成另一个世界。
 * 因此它是一次性选择，由 {@code WorldSeedPortAdapter.saveSetting} 单点保证不可变。</p>
 *
 * <p><b>为什么放在 shared.view</b>：它同时被世界（初始化/宏观调度）、智体（提示词边界）、
 * 项目（初始化状态）、worldgen（工作流选择）消费，任何一侧拥有它都会制造跨模块依赖。</p>
 *
 * <p>所属模块：shared（跨模块设定词表）</p>
 */
public enum WorldMode {

    /** 日常：生活模拟，不涉势力与宏观社会演化 */
    DAILY("daily", "日常", true, true, true),

    /** 正常：全量世界，宏观与势力链路按既有规则运行 */
    NORMAL("normal", "正常", false, false, false);

    private final String code;

    private final String label;

    /** 是否完全不跑宏观层（真·不调度，而不是「跑了但少说点」） */
    private final boolean macroDisabled;

    /** 是否跳过「势力/战争」这条链 */
    private final boolean factionDisabled;

    /** 初始化时是否跳过「宏观社会模板」这一步（日常 → 该步不出现，而不是显示“已跳过”） */
    private final boolean skipsMacroTemplate;

    WorldMode(String code, String label, boolean macroDisabled, boolean factionDisabled,
              boolean skipsMacroTemplate) {
        this.code = code;
        this.label = label;
        this.macroDisabled = macroDisabled;
        this.factionDisabled = factionDisabled;
        this.skipsMacroTemplate = skipsMacroTemplate;
    }

    /**
     * 稳定编码（落库与接口契约，不随文案变化）。
     *
     * @return {@code daily} / {@code normal}
     */
    public String code() {
        return code;
    }

    /**
     * 中文展示名（卡片标题、徽标、日志）。
     *
     * @return {@code 日常} / {@code 正常}
     */
    public String label() {
        return label;
    }

    /**
     * 宏观层是否完全不调度（日常为 {@code true}）。
     *
     * @return true=整个宏观引擎不跑
     */
    public boolean macroDisabled() {
        return macroDisabled;
    }

    /**
     * 势力/战争链是否跳过（日常为 {@code true}）。
     *
     * @return true=不跑势力引擎
     */
    public boolean factionDisabled() {
        return factionDisabled;
    }

    /**
     * 初始化是否跳过宏观社会模板。
     *
     * @return true=该步骤不出现
     */
    public boolean skipsMacroTemplate() {
        return skipsMacroTemplate;
    }

    /**
     * 宏观上下文是否允许注入提示词（日常连宏观快照都不该出现在提示词里）。
     *
     * @return true=可以注入宏观摘要
     */
    public boolean macroContextVisible() {
        return !macroDisabled;
    }

    /**
     * 该模式下的创意发散工作流编码（服务端强制，前端不可改）。
     *
     * @return 工作流编码
     */
    public String workflowCode() {
        return this == DAILY ? "worldgen_build_daily_v1" : "worldgen_build_v1";
    }

    /**
     * 一句话说明（创建卡片副标题 / 帮助文本）。
     *
     * @return 中文短说明
     */
    public String summary() {
        return this == DAILY
                ? "只过自己的日子：人际关系、交谈、营生与日常琐事，不出现势力与宏观演化"
                : "整个世界都在运行：势力、冲突与宏观社会演化按既定规则推进";
    }

    /**
     * 注入提示词的「世界模式边界」段。
     *
     * <p>写法要点：说清「不要写什么」而不是只写「轻松一点」——模型对否定式边界更敏感；
     * 同时保留「用户显式要求时可例外」之外的硬边界（势力/战争不在可例外范围内）。</p>
     *
     * <p><b>正常模式返回空串</b>：正常 = 改造前的行为，提示词必须逐字节不变，否则等于给
     * 所有历史世界的判定与叙事偷偷换了输入。</p>
     *
     * @return 中文边界段落（正常模式为空串）
     */
    public String boundary() {
        if (this != DAILY) {
            return "";
        }
        return "世界模式：日常。这个世界是生活向的，尺度停在个人、家庭、街坊与营生这一层；"
                + "不要写势力斗争、战争、暗杀、背叛、政治倾轧、政权更替，也不要做人口、经济、科技、文化的宏观推演；"
                + "NPC 不设争夺权力、扩张势力、统一天下这类宏观目标，冲突只停留在误会、口味、面子、钱财与情感摩擦上；"
                + "日常的重心是关系、谈话、干活与过日子，而不是权谋与灾难。"
                + "街谈巷议只是背景：可以写谁家在议论价钱、谁在传闲话，但不要给出可据以投机的具体数字或买卖判断，"
                + "也不要把传闻写成行动的根据。";
    }

    /**
     * 全部模式的编码（前端创建卡片与接口选项共用，顺序即展示顺序）。
     *
     * @return 不可变列表
     */
    public static List<String> codes() {
        List<String> out = new ArrayList<>(values().length);
        for (WorldMode m : values()) {
            out.add(m.code);
        }
        return List.copyOf(out);
    }

    /**
     * 按编码查找，兼容历史四档与中文标签。
     *
     * <p>历史映射：{@code casual/light/休闲/轻度 → 日常}；{@code standard/hard/标准/硬核 → 正常}。
     * 迁移脚本会把库里的旧值改写，但“迁移还没跑的世界”“旧导出包”仍会读到旧值，
     * 读取侧必须能识别，否则一个旧世界会被静默当成日常（或正常）而改变行为。</p>
     *
     * @param code 编码或中文标签（可空）
     *
     * @return 命中的模式；空/未知一律 {@link #NORMAL}（历史世界零回归）
     */
    public static WorldMode ofCode(String code) {
        return find(code).orElse(NORMAL);
    }

    /**
     * 同 {@link #ofCode}，但返回 Optional 供「是否显式设置过」判断。
     *
     * @param code 编码或中文标签（可空）
     *
     * @return 命中的模式（空/未知返回空）
     */
    public static Optional<WorldMode> find(String code) {
        if (code == null || code.isBlank()) {
            return Optional.empty();
        }
        String token = code.trim();
        for (WorldMode m : values()) {
            if (m.code.equalsIgnoreCase(token) || m.label.equals(token)) {
                return Optional.of(m);
            }
        }
        if ("casual".equalsIgnoreCase(token) || "light".equalsIgnoreCase(token)
                || "休闲".equals(token) || "轻度".equals(token)) {
            return Optional.of(DAILY);
        }
        if ("standard".equalsIgnoreCase(token) || "hard".equalsIgnoreCase(token)
                || "标准".equals(token) || "硬核".equals(token)) {
            return Optional.of(NORMAL);
        }
        return Optional.empty();
    }
}

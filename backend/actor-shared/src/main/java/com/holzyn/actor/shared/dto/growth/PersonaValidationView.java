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

package com.holzyn.actor.shared.dto.growth;

import java.util.List;

/**
 * 11 维档案校验结果（{@link com.holzyn.actor.shared.port.growth.PersonaPort#validate}）。
 *
 * <p><b>为什么把「能否解析」与「是否合法」分成两个布尔</b>：{@code editCard} 对这两种失败给的
 * HTTP 语义不同——解析失败是「JSON 格式不正确」（400），校验失败是「缺 OCEAN / 维度越界」（400
 * 但错误文案要逐条列出）。合成一个 {@code valid} 会让调用方无法区分该提示用户检查 JSON，
 * 还是该提示补维度。</p>
 *
 * @param parseable 原文能否解析为 11 维档案
 *
 * @param valid 是否通过结构化校验（11 维齐全度 / OCEAN 取值范围）
 *
 * @param errors 阻断性错误（空列表=无）
 *
 * @param warnings 非阻断告警（空列表=无）
 *
 * @param coveredDimCount 已覆盖维度数
 *
 * @param coverageRatio 覆盖率 0–1
 *
 * @param summary 一行摘要（供日志/前端直接展示）
 */
public record PersonaValidationView(
        boolean parseable,
        boolean valid,
        List<String> errors,
        List<String> warnings,
        int coveredDimCount,
        double coverageRatio,
        String summary) {

    /** 解析失败的统一构造（错误文案与 legacy 的 400 响应同口径）。 */
    public static PersonaValidationView unparseable() {
        return new PersonaValidationView(false, false,
                List.of("角色档案 JSON 格式不正确，请检查后重试"), List.of(), 0, 0.0, "JSON 无法解析");
    }
}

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

package com.holzyn.actor.shared.dto.decision;

/**
 * 一次 choice 判定的结果（{@link com.holzyn.actor.shared.port.decision.DecisionGatePort}）。
 *
 * <p><b>为什么保留 {@code adopted} 而不是只回 selected</b>：判定层的语义是「采纳 / 升级回退 /
 * 拒绝」，三者对调用方是不同分支——未采纳要回退到程序化候选集，而「采纳了空串」属于脏输出，
 * 同样要回退。把这两种失败压成一个 {@code null} 会让回退原因在日志里消失。</p>
 *
 * @param adopted 是否采纳本次判定
 *
 * @param chosen 选中的选项键（未采纳或空输出时为 {@code null}）
 */
public record DecisionChoiceView(
        boolean adopted,
        String chosen) {

    /** 未采纳（升级/拒绝/空输出）的统一返回值。 */
    public static DecisionChoiceView rejected() {
        return new DecisionChoiceView(false, null);
    }
}

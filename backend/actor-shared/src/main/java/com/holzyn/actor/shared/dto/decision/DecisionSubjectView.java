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
 * 批量判定的一个主体（P116）。
 *
 * <p><b>为什么把「主体键」与「情境文本」绑在一起</b>：判定层的一次批量是「同一道题、多个主体」，
 * 结果按主体键回填（{@code npc:12} / 前置条件键）。如果把文本与键拆成两个等长列表，
 * 顺序一错就是「把甲的情境判给乙」——这种错在测试里几乎看不出来（判定结果都是布尔值）。
 * 绑成一个 record，顺序错误在构造时就消失了。</p>
 *
 * <p><b>{@code text} 必须自包含</b>：判定层看不到实体，也不会回查数据库。调用方要么把
 * 「名字/当前行动/地点/状态/事件」写进这一段，要么就接受模型只能瞎猜。</p>
 *
 * @param subject 主体键（角色 ref 或调用方自定的问题键；非空）
 *
 * @param text 该主体此刻的自包含情境文本
 */
public record DecisionSubjectView(String subject, String text) {
}

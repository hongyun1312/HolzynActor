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

package com.holzyn.actor.shared.port.agent;

import com.holzyn.actor.shared.contract.FrozenApi;


/**
 * 记忆链上下文段位契约。
 *
 * <p><b>要解决什么</b>：记忆侧的每一次 AI 调用（模糊 / 合并 / 蒸馏 / 档位判定）都需要在提示词前面
 * 垫一段「世界观 + 角色核心卡 + 当前世界动态 + 当前状态」，否则模型不知道「这是谁的记忆、此刻在哪」。
 * 这段文本由 agent 的上下文装配器产出——记忆模块不能自己拼（拼法就是第二份实现）。</p>
 *
 * <p><b>为什么返回一整段文本而不是结构化对象</b>：段位排版（标题、顺序、裁剪）属于装配器的知识；
 * 结构化它需要把「四段各自的格式」固化进契约，而段位集合还在演进（V2.0 会改动段序）。
 * 一个字符串是此刻唯一稳定的形状。</p>
 *
 * <p><b>为什么 {@code gameSecond} 可空</b>：调用方有时只想要「世界与身份」而不带时刻（例如档位判定
 * 发生在时间基准解析之前）。空值语义由实现保留：不渲染「当前状态」段。</p>
 */
@FrozenApi(since = "1.2.0", owner = "agent", status = FrozenApi.Status.DRAFT,
        note = "R3-B2b；记忆链段位上下文（memoryChainContext）的调用面")
public interface ContextSegmentPort {

    /**
     * 渲染记忆链上下文段位。
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用（{@code npc:{id}} / {@code special:{id}}；可空=只渲染世界观）
     *
     * @param gameSecond 当前游戏秒（可空）
     *
     * @return 段位文本；无内容返回空串（永不 {@code null}）
     */
    String memoryChainContext(Long projectId, String characterRef, Long gameSecond);
}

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

package com.holzyn.actor.domain.companion.chat;

/**
 * 陪伴对话的「等待与随机」（节奏器唯一的外部输入）。
 *
 * <p><b>为什么单独抽出来</b>：节奏器是纯函数，但真正把消息发出去的那一层必须"真的等"。测试若也真的等，
 * 一次套件就要多花几十秒，而且时长断言会变成"跑得快就过、跑得慢就挂"。把等待与随机抽成接口后，
 * 生产用线程等待 + 随机数，测试用"记录等待时长但不睡"的实现——断言的是"算了多久"，
 * 不是"真的等了多久"。</p>
 *
 * <p><b>为什么不直接用 {@code Thread.sleep} 与 {@code Math.random}</b>：那样一来，任何关于节奏的测试
 * 都只能通过修改全局状态来提速，测试之间会互相影响。</p>
 */
public interface CompanionChatTimer {

    /**
     * 下一个 0–1 的随机数（用于抖动与停顿）。
     *
     * @return 随机数
     */
    double nextDouble();

    /**
     * 等待一段时间。
     *
     * @param millis 毫秒（&le;0 立即返回）
     */
    void sleep(long millis);
}

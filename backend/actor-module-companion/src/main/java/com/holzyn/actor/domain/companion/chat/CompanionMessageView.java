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

import java.util.List;

/**
 * 陪伴消息的接口视图（模块内部类型）。
 *
 * <p><b>为什么把分段一起给出</b>：界面上"她连发三条"与"她说了一大段"是两种观感，历史消息
 * 必须能按原来的分段回放，否则刷新一次，之前的连发就合并成一堵墙。分段同时带着每段的发出时刻，
 * 用于把"正在输入"的节奏还原到历史里。</p>
 *
 * @param messageId 消息 ID
 *
 * @param threadId 线程 ID
 *
 * @param role 方向：user / companion
 *
 * @param content 完整正文
 *
 * @param segments 分段（按发出顺序；历史里没有分段记录时为空）
 *
 * @param proactive 是否她主动发出
 *
 * @param readAtEpochMilli 已读时刻（未读为 0）
 *
 * @param moodSnapshot 发送时刻的心情快照（可空）
 *
 * @param createdAtEpochMilli 创建时刻（Unix 毫秒）
 */
public record CompanionMessageView(long messageId, long threadId, String role, String content,
                                   List<Segment> segments, boolean proactive, long readAtEpochMilli,
                                   String moodSnapshot, long createdAtEpochMilli) {

    /**
     * 一条分段。
     *
     * @param text 文本
     *
     * @param atEpochMilli 发出时刻（Unix 毫秒）
     */
    public record Segment(String text, long atEpochMilli) {
    }
}

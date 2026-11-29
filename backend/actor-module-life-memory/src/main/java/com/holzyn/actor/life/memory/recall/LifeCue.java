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

package com.holzyn.actor.life.memory.recall;

import java.util.Set;

/**
 * 线索包：这一次回忆"由什么勾起来"。
 *
 * <p><b>为什么不是一个字符串</b>：人不是按关键词检索记忆的，而是被"一个人、一个地方、一句话、
 * 一个还没了结的念头"同时勾起来。把这几路线索拆成字段，召回才能分别加权，
 * 也才能在调试时回答"她为什么突然提起这件事"。</p>
 *
 * @param text       情境文本（最近一句话/当前行动，可空）
 *
 * @param entityIds  文本命中的实体 ID
 *
 * @param entityNames 文本命中的实体名字（渲染"你提到的X"用）
 *
 * @param placeName  当前所在地点（可空）
 *
 * @param gameSecond 当前游戏秒
 */
public record LifeCue(
        String text,
        Set<Long> entityIds,
        Set<String> entityNames,
        String placeName,
        long gameSecond) {

    /**
     * 空线索：没有情境文本时使用，召回退化为"最近+重要"。
     *
     * @param gameSecond 当前游戏秒
     *
     * @return 空线索
     */
    public static LifeCue empty(long gameSecond) {
        return new LifeCue(null, Set.of(), Set.of(), null, gameSecond);
    }

    /**
     * 是否有可用于匹配的文本线索。
     *
     * @return true=有
     */
    public boolean hasText() {
        return text != null && !text.isBlank();
    }

    /**
     * 是否命中了具体的人/地/物。
     *
     * @return true=命中
     */
    public boolean hasEntities() {
        return !entityIds.isEmpty();
    }
}

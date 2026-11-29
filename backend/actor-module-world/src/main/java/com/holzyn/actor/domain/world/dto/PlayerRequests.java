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

package com.holzyn.actor.domain.world.dto;

/**
 * 玩家化身相关接口的请求体。
 *
 * <p><b>为什么不复用实体或 Map</b>：请求体是外部形状，实体是落库形状，两者一旦共用，
 * 加一个内部字段就等于对外开一个可写口子。这里每个 record 只带界面真的会传的那几项，
 * 缺项一律按「不改」处理。</p>
 */
public final class PlayerRequests {

    private PlayerRequests() {
    }

    /**
     * 走到某个地点。
     *
     * @param locationKey 目标地点（地点名，或地点 ID 的数字串）
     */
    public record Move(String locationKey) {
    }

    /**
     * 在世界里说一句话。
     *
     * @param text 说的话
     *
     * @param targetRef 想跟谁说（可空；只用于事件正文与「听见的人」排序）
     */
    public record Say(String text, String targetRef) {
    }

    /**
     * 背包增减。
     *
     * @param defKey 物品定义键
     *
     * @param delta 变化量（正=得到，负=失去）
     *
     * @param note 备注（可空，只在得到时写入）
     */
    public record Items(String defKey, Integer delta, String note) {
    }
}

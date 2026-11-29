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

package com.holzyn.actor.domain.world.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 玩家化身配置。
 *
 * <p>职责：承载「他还在不在这个世界里」的判定参数，即心跳超时。只放这一个数：
 * 坐标来源、地点解析、感知范围都由地图与地点数据决定，复制一份到这里只会让同一件事有两个默认值；
 * 说话的时间代价由会话语义统一承担（{@code ConversationTimeCostService}），不在化身里另开一个旋钮。</p>
 *
 * <p><b>为什么心跳超时是真实时间而不是游戏时间</b>：它回答的是「这个人还连着吗」，
 * 与世界里过了多少天无关。用游戏时间判定，世界一暂停就永远判不离场，用户关掉界面后
 * NPC 会一直遇到一个站着不动的他；用真实时间判定，世界跑多快都不影响在线判断。</p>
 */
@Data
@Component
@ConfigurationProperties(prefix = "holzyn.actor.world.avatar")
public class PlayerAvatarProperties {

    /** 心跳超时（毫秒，默认 300000 = 5 分钟）：超过这个时长没有心跳即视为离线 */
    private long heartbeatTimeoutMs = 300_000L;

    /**
     * 取心跳超时，并把越界值夹回合法区间。
     *
     * <p>夹取而不是抛：这是节拍之外的一个门限，配错了最多让「离线」晚几分钟或早几分钟生效，
     * 不值得让整个世界起不来。上限一小时，是因为再长就等于没有离场；下限 30 秒，
     * 是因为低于前端心跳间隔（30 秒）会让每次抖动都触发一次离场。</p>
     *
     * @return 心跳超时（毫秒，30,000–3,600,000）
     */
    public long effectiveHeartbeatTimeoutMs() {
        return Math.max(30_000L, Math.min(3_600_000L, heartbeatTimeoutMs));
    }
}

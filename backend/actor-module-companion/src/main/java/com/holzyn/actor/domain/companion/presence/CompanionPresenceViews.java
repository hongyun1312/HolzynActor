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

package com.holzyn.actor.domain.companion.presence;

/**
 * 陪伴入场的视图对象（目录库侧的索引条目）。
 *
 * <p>为什么不复用世界侧的影子视图：那份带坐标与跟随开关，是「她在世界里站在哪」；
 * 这份只回答「她现在在不在某个世界」，不需要位置——两侧各自回答自己的问题，
 * 合并成一个 record 就会出现一半字段永远为空。</p>
 */
public final class CompanionPresenceViews {

    private CompanionPresenceViews() {
    }

    /**
     * 一条入场索引。
     *
     * @param companionId 陪伴角色 ID
     *
     * @param name 角色名（主档已不存在时为空；界面自己回退成「她」）
     *
     * @param projectId 所在项目（世界）ID
     *
     * @param enteredAtEpochMilli 最近一次入场的时刻（Unix 毫秒）
     *
     * @param status 状态（{@code present} / {@code left}）
     */
    public record IndexEntry(
            long companionId,
            String name,
            long projectId,
            long enteredAtEpochMilli,
            String status
    ) {
    }
}

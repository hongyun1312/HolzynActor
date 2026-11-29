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

package com.holzyn.actor.archfixture.companion;

import com.holzyn.actor.shared.kernel.SimClock;

/**
 * 反例：陪伴域用世界时钟算"过了多久"。
 *
 * <p>这个类<b>不应该存在</b>，它在这里的唯一用途是证明 C01 规则真的会失败——否则一条永远绿的
 * 规则等于没有规则（包名写错、类名改掉、规则被禁用的三种失效都不会有人发现）。</p>
 */
public class FakeCompanionWorldClockUser {

    private final SimClock simClock;

    /**
     * 构造。
     *
     * @param simClock 世界时钟（反例依赖）
     */
    public FakeCompanionWorldClockUser(SimClock simClock) {
        this.simClock = simClock;
    }

    /**
     * 错误示范：用世界秒当真实时间。
     *
     * @param projectId 项目 ID
     *
     * @return 世界秒
     */
    public long wrongElapsedTime(long projectId) {
        return simClock.gameSecond(projectId);
    }
}

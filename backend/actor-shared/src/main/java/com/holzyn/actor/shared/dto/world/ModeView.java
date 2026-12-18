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

package com.holzyn.actor.shared.dto.world;

import com.holzyn.actor.shared.util.ModeCapabilityState;
import com.holzyn.actor.shared.util.ModeCapabilities;
import com.holzyn.actor.shared.util.OperatingMode;

import java.util.List;

/**
 * 模式视图：当前模式 + 是否被手动改过 + 可用能力 + 偏离了哪几项。
 *
 * <p><b>为什么没有「预设名」字段</b>：预设名永远等于 {@link #mode()}（切到某个模式就套该模式的预设），
 * 两个字段装同一个事实，读的人迟早分不清该信哪一个。真正有信息量的是
 * {@link #deviations()}——它回答「用户把哪个开关掰到了预设之外」，也就是界面角标与 tooltip 要展示的
 * 那件事。</p>
 *
 * <p><b>为什么能力只给「当前可用的那些」</b>：视图是给「这一层现在能做什么」用的，
 * 所以 {@link #capabilities()} 只含 {@link ModeCapabilityState#AVAILABLE} 的项。
 * 需要看「切一下就能用」的那部分，走
 * {@link com.holzyn.actor.shared.port.world.OperatingModePort#capabilityOf(long, String)} 逐项查，
 * 一次拿全三态。</p>
 *
 * @param mode 当前运行模式（非空）
 *
 * @param customized 底层开关是否已偏离该模式的预设；{@code run_mode} / {@code ai_intensity} 的变化
 *        不计入（它们与模式正交）
 *
 * @param capabilities 当前模式直接可用的能力标识，顺序同 {@link ModeCapabilities#ALL}
 *
 * @param deviations 偏离的开关标识（{@code paused} / {@code world-running} / {@code realtime-decision}），
 *        空列表表示未偏离；用于界面 tooltip 说明「哪一项不是预设值」
 */
public record ModeView(
        OperatingMode mode,
        boolean customized,
        List<String> capabilities,
        List<String> deviations
) {
}

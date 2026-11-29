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

package com.holzyn.actor.domain.world.mode;

import com.holzyn.actor.shared.util.OperatingMode;

import java.util.ArrayList;
import java.util.List;

/**
 * 模式预设：切到某个模式时，三个底层开关应当落到的值。
 *
 * <p><b>预设不是「模式的理想值」，而是「这次切换实际写下去的值」</b>。差别在 {@link OperatingMode#WORLD}：
 * 世界模式不强制某个暂停状态（用户上一次是停的就保持停），所以它的预设必须由当前值参与决定；
 * 若把预设写成一张固定常量表，世界模式就会在每次切换时把用户手动暂停的世界悄悄跑起来。</p>
 *
 * <p>由此也决定了「自定义」的判据：把当前开关与<b>本次写入的预设</b>逐项比较。预设里没有的项目
 * （界面上的页面激活等）不参与——它们是能力，不是开关。</p>
 *
 * <p><b>{@code run_mode} 与 {@code ai_intensity} 永远不在这里</b>：它们与模式正交。把节奏档
 * 塞进预设，等于让「切模式」隐含「改成本」，两条语义会缠在一起再也解不开。</p>
 *
 * @param paused           暂停位（true=世界时间冻结）
 *
 * @param worldRunning     世界持续运行常驻开关（true=允许引擎推进该项目）
 *
 * @param realtimeDecision 实时决策手动常开标记（true=不依赖页面也持续运行）
 */
public record ModePreset(boolean paused, boolean worldRunning, boolean realtimeDecision) {

    /** 偏离项标识：暂停位（与接口字段同名，前端直接展示） */
    public static final String DEVIATION_PAUSED = "paused";

    /** 偏离项标识：世界持续运行 */
    public static final String DEVIATION_WORLD_RUNNING = "world-running";

    /** 偏离项标识：实时决策激活 */
    public static final String DEVIATION_REALTIME_DECISION = "realtime-decision";

    /**
     * 计算切到目标模式后三个开关应落到的值。
     *
     * <p>世界模式的 {@code paused} 取调用方给的现值：从聊天模式解冻回来时由调用方传
     * {@code false}（那是用户显式确认过的动作），其余情形容貌不变——切模式不该替用户决定
     * 「世界要不要继续跑」。</p>
     *
     * @param target           目标模式
     *
     * @param currentPaused    当前暂停位（世界模式预设沿用）
     *
     * @param currentRealtime  当前实时决策标记（世界模式预设沿用）
     *
     * @return 预设（非空）
     */
    public static ModePreset of(OperatingMode target, boolean currentPaused, boolean currentRealtime) {
        return switch (target) {
            // 聊天模式：时间冻结、保留常驻开关（便于切回）、关掉实时决策（页面也拉不起来）
            case CHAT -> new ModePreset(true, true, false);
            // 陪伴模式：这一层没有世界，连常驻开关一起关掉，避免引擎空转扫这个项目
            case COMPANION -> new ModePreset(true, false, false);
            // 世界模式：只保证「允许推进」，冻结与否沿用现值，实时决策沿用现值
            case WORLD -> new ModePreset(currentPaused, true, currentRealtime);
        };
    }

    /**
     * 与当前开关逐项比对。
     *
     * @param paused           当前暂停位
     *
     * @param worldRunning     当前世界持续运行
     *
     * @param realtimeDecision 当前实时决策标记
     *
     * @return 偏离项标识（固定顺序：暂停 → 持续运行 → 实时决策；空列表=完全一致）
     */
    public List<String> deviations(boolean paused, boolean worldRunning, boolean realtimeDecision) {
        List<String> out = new ArrayList<>(3);
        if (paused != this.paused) {
            out.add(DEVIATION_PAUSED);
        }
        if (worldRunning != this.worldRunning) {
            out.add(DEVIATION_WORLD_RUNNING);
        }
        if (realtimeDecision != this.realtimeDecision) {
            out.add(DEVIATION_REALTIME_DECISION);
        }
        return List.copyOf(out);
    }

    /**
     * 是否与当前开关完全一致。
     *
     * @param paused           当前暂停位
     *
     * @param worldRunning     当前世界持续运行
     *
     * @param realtimeDecision 当前实时决策标记
     *
     * @return true=没有偏离项
     */
    public boolean matches(boolean paused, boolean worldRunning, boolean realtimeDecision) {
        return deviations(paused, worldRunning, realtimeDecision).isEmpty();
    }
}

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
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * 世界推进的模式闸门（推进前的最后一道判定）。
 *
 * <p>职责：回答「这个项目此刻允许世界时间往前走吗，不允许的话是哪个模式拦的」。它是
 * {@code paused} / {@code world_running} / 实时决策激活之外的<b>第四类</b>拦截——前三者都是可以被页面
 * 或用户改写的开关，而模式是这些开关的<b>因</b>：切到聊天模式后，即便有人把 {@code paused} 清零、
 * 把沙盘页重新打开，时间也不许走。</p>
 *
 * <p><b>为什么返回模式而不是布尔</b>：调用方的返回体、日志、界面提示都要说明「是谁拦的」。
 * 布尔只能让每个调用点自己再查一次模式，两次查询之间模式还可能被切换——那就出现了
 * 「判定用旧值、提示用新值」的自相矛盾。一次调用同时给出结论与原因。</p>
 *
 * <p><b>为什么不在这里读开关</b>：模式闸门只回答模式这一件事。让它在聊天模式里再检查
 * {@code paused} 会让「模式说该停、开关说能跑」这种状态在闸门内部被静默消化，而它恰恰是
 * {@code customized} 角标要暴露给用户的信息。</p>
 */
@Component
@RequiredArgsConstructor
public class OperatingModeGate {

    /** 模式读写入口（同一构件内的领域服务；判定与写入必须看同一份数据） */
    private final OperatingModeService operatingModeService;

    /**
     * 拦截世界推进的模式。
     *
     * @param projectId 项目 ID
     *
     * @return 需要拦截时为目标模式；{@link Optional#empty()} 表示允许推进（世界模式）
     */
    public Optional<OperatingMode> blockingModeOf(long projectId) {
        OperatingMode mode = operatingModeService.modeOf(projectId);
        return mode == OperatingMode.WORLD ? Optional.empty() : Optional.of(mode);
    }

    /**
     * 该项目此刻是否允许世界推进。
     *
     * @param projectId 项目 ID
     *
     * @return true=允许（世界模式）；false=被聊天/陪伴模式拦截
     */
    public boolean allowsWorldAdvance(long projectId) {
        return blockingModeOf(projectId).isEmpty();
    }
}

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

package com.holzyn.actor.shared.port.agent;

import com.holzyn.actor.shared.contract.FrozenApi;


/**
 * 世界帧变化 → 环境刺激的挂钩契约（帧服务不再直连刺激实现）。
 *
 * <p><b>为什么入参是两段 JSON 文本</b>：世界帧的结构化模型（天气/宏观事件/信息包/环境变化）
 * 属于世界域，搬进契约层会把 7 个嵌套记录一起做成公共类型；而刺激侧真正需要的只是
 * 「前一帧 vs 当前帧」的<b>同一份快照</b>。JSON 文本在此是双方都认得的唯一载体：
 * 生产方（世界帧）用 Jackson 写出自己的模型，消费方（刺激）用同一个 Jackson 读回自己的模型，
 * 中间没有第二个人解释字段含义。</p>
 *
 * <p><b>为什么 {@code previous} 允许为 {@code null}</b>：首日没有基线帧，消费方须按
 * 「与空帧对比」处理；把这个语义搬到契约里（用空串表达）会让「没有基线」和
 * 「基线是空帧」混成一件事，而刺激侧的帧指纹幂等依赖这个区别。</p>
 *
 * <p><b>为什么要传 {@code gameSecond}</b>：刺激发射时刻用游戏时钟记账（刺激日志的时序依据）；
 * 由调用方传入可以保证「与本次帧生成同一个时刻」，消费方自己读时钟会读到推进后的值。</p>
 */
@FrozenApi(since = "1.2.0", owner = "agent", status = FrozenApi.Status.DRAFT,
        note = "第 141 次：WorldFrameService / WeatherSwitchService 不再直连 EnvironmentStimulusService")
public interface EnvironmentStimulusPort {

    /**
     * 刺激通道是否装配可用（{@code holzyn.actor.environment.enabled=false} 时为 false）。
     *
     * <p>关闭态下帧服务仍然照常生成/落库世界帧——只是没人接收 diff，因此调用方不得跳过帧本身，
     * 只跳过这次挂钩。</p>
     *
     * @return true=环境刺激已装配
     */
    boolean available();

    /**
     * 帧变化挂钩（帧生成/紧急更新落库后调用）。
     *
     * @param projectId        项目 ID
     *
     * @param previousFrameJson 前一帧快照 JSON（{@code null}=首日/无基线）
     *
     * @param currentFrameJson  当前帧 JSON（必填）
     *
     * @param gameSecond        当前游戏秒（{@code null}=由消费方读世界时钟）
     */
    void onFrameChanged(long projectId, String previousFrameJson, String currentFrameJson, Long gameSecond);

    /**
     * 每小时边界复查（P2b；WorldEngine 主决策周期每小时挂钩）。
     *
     * @param projectId 项目 ID
     *
     * @param gameSecond 当前游戏秒
     */
    void checkHourly(long projectId, long gameSecond);
}

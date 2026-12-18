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

package com.holzyn.actor.shared.port.world;

import com.holzyn.actor.shared.contract.FrozenApi;
import com.holzyn.actor.shared.port.project.WorldLifecyclePort;


/**
 * 工作流进度回调（{@link WorldLifecyclePort#runInit} 的第二个参数）。
 *
 * <p><b>谁提供实现</b>：调用方（worldgen 流水线把自己的 SSE 转发器传进来）。
 * <b>谁调用</b>：{@code project} 插件的初始化流程（逐行日志 + 阶段推进）。</p>
 *
 * <p><b>为什么是回调而不是返回值</b>：世界初始化是 6 步、分钟级、可能部分失败的长流程，
 * 调用方要的是「进行中」而不是「结束后的一堆日志」。若改成返回 {@code List<String>}，
 * 要么阻塞到全部结束（前端看不到进度），要么提供方得自己攒缓冲（谁持有进度状态的问题又回来了）。</p>
 *
 * <p><b>为什么放在 {@code port} 包而不是 {@code dto}</b>：它是<b>行为</b>（两个 void 方法），
 * 不是数据；{@code dto} 包的守卫要求全是 record。放在这里并标注 {@code @FrozenApi}，
 * 是为了让它和端口一起进入契约冻结面（改签名同样是破坏性变更）。</p>
 *
 * <p><b>线程语义</b>：提供方保证「同一初始化流程内串行调用」；实现可以假设不会并发重入。
 * 实现抛异常时提供方必须吞掉并继续（进度推送失败不该让世界初始化失败）。</p>
 */
@FrozenApi(since = "1.2.0", owner = "project", status = FrozenApi.Status.DRAFT,
        note = "P46 配套回调；不是能力端口，故方法只有 info/stage 两条")
public interface WorkflowProgress {

    /**
     * 输出一行进度日志。
     *
     * @param message 日志内容（已含业务前缀，可直接展示）
     */
    void info(String message);

    /**
     * 阶段推进。
     *
     * @param name 阶段中文名
     *
     * @param index 当前阶段序号（从 1 开始）
     *
     * @param total 阶段总数
     */
    void stage(String name, int index, int total);
}

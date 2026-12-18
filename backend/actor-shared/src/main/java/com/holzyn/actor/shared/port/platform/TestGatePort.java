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

package com.holzyn.actor.shared.port.platform;

import com.holzyn.actor.shared.contract.FrozenApi;


/**
 * 测试模式门禁契约（P120）。
 *
 * <p><b>它是什么</b>：所有「会改世界状态的调试/测试操作」在入口处的统一闸门——
 * 配置 {@code holzyn.actor.evaluation.test-enabled=false}（默认）时一律拒绝。
 * 判定与异常类型都在 ops 侧（{@code TestRunService#requireTestEnabled}），
 * 消费方只需要「进不去就抛」这一个语义。</p>
 *
 * <p><b>为什么值得单独开一个端口</b>：本仓有 20+ 个调试端点各自引用 ops 的测试服务，
 * 只为了一句「测开关没开就拒」。移植一个领域模块的 debug 控制器进它自己的构件时，
 * 这一句会让整块代码被钉在 ops 里——为一个布尔开关付一条模块边。收成一个动词后，
 * 调试端点可以跟着它服务的领域走。</p>
 *
 * <p><b>为什么没有返回值</b>：门禁只有两种结果——放行（正常返回）或抛异常（拒绝）。
 * 返回 {@code boolean} 会诱导调用方写 {@code if (!allowed) return null}，
 * 于是同一个 403 在不同端点变成不同的空响应，前端无法统一处理。</p>
 */
@FrozenApi(since = "1.2.0", owner = "ops", status = FrozenApi.Status.DRAFT,
        note = "P120；B8 替代调试控制器直连 domain.evaluation.TestRunService")
public interface TestGatePort {

    /**
     * 断言「测试模式已开启」；未开启时抛出与既有测试接口一致的拒绝异常。
     *
     * <p><b>实现约定</b>：拒绝必须是运行时异常（不得是受检异常），异常消息面向最终用户，
     * 由全局异常处理器翻译成 HTTP 错误码。</p>
     */
    void requireTestEnabled();
}

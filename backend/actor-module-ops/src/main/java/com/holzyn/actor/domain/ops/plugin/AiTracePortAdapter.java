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

package com.holzyn.actor.domain.ops.plugin;

import com.holzyn.actor.domain.debug.service.AiCallContext;
import com.holzyn.actor.domain.debug.service.AiCallTrace;
import com.holzyn.actor.domain.debug.service.AiCallTraceService;
import com.holzyn.actor.shared.port.ai.AiTraceHandle;
import com.holzyn.actor.shared.port.ai.AiTracePort;

/**
 * {@link AiTracePort} 的过渡实现：转发到 legacy 的 {@code AiCallTraceService} / {@code AiCallContext}。
 *
 * <p>为什么句柄要包一层 {@link AiTraceHandleAdapter} 而不是让 {@code AiCallTrace} 直接实现接口：
 * 追踪对象还带「落库实体映射」和 detail_json 组装（Jackson + {@code actor_ai_call_log}），
 * 那部分永远不该进契约层。适配器把接口面（标量读写）与实现面（落库）隔开，
 * 以后把追踪搬去 ops 模块时，只需要换掉这一个类。</p>
 */
public class AiTracePortAdapter implements AiTracePort {

    private final AiCallTraceService service;

    /**
     * 构造。
     *
     * @param service 追踪服务
     */
    public AiTracePortAdapter(AiCallTraceService service) {
        this.service = service;
    }

    @Override
    public AiTraceHandle begin(Long projectId) {
        return wrap(service.begin(projectId));
    }

    @Override
    public AiTraceHandle beginScene(Long projectId, String scene) {
        return wrap(service.beginScene(projectId, scene));
    }

    @Override
    public void end(AiTraceHandle handle) {
        if (handle instanceof AiTraceHandleAdapter adapter) {
            service.end(adapter.trace());
        }
    }

    @Override
    public AiTraceHandle current() {
        return wrap(AiCallContext.current());
    }

    @Override
    public String currentTraceId() {
        return AiCallContext.currentTraceId();
    }

    @Override
    public boolean enabled() {
        return service.isEnabled();
    }

    @Override
    public int maxPromptChars() {
        return service.getMaxPromptChars();
    }

    private AiTraceHandle wrap(AiCallTrace trace) {
        return trace == null ? null : new AiTraceHandleAdapter(trace);
    }
}

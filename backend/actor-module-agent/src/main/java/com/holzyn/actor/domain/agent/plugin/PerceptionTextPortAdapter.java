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

package com.holzyn.actor.domain.agent.plugin;

import com.holzyn.actor.domain.agent.perception.PerceptionService;
import com.holzyn.actor.shared.port.agent.PerceptionTextPort;

/**
 * 决策用感知文本端口的过渡实现（P152； 随 agent 构件收口）。
 *
 * <p><b>为什么只是直委托</b>：端口存在的意义是「把有副作用的完整感知链从只读契约里分出来」，
 * 不是再造一层文本处理。适配器一旦开始兜底/裁剪/缓存，世界侧看到的文本就会与角色真实感知
 * 分叉——那正是 P3「世界视图单一入口」要消除的问题。</p>
 *
 * <p><b>为什么异常不吞</b>：感知失败在世界引擎里与决策失败同一条 catch：先入队重试，
 * 入队失败才落缺失。适配器吞掉异常会把「可重试的失败」降级成「一段空情境继续决策」。</p>
 */
public class PerceptionTextPortAdapter implements PerceptionTextPort {

    private final PerceptionService perceptionService;

    /**
     * 构造器。
     *
     * @param perceptionService 感知服务（必需：世界引擎原构造器就要求它，缺失应启动失败）
     */
    public PerceptionTextPortAdapter(PerceptionService perceptionService) {
        this.perceptionService = perceptionService;
    }

    @Override
    public String perceptionText(long projectId, String characterRef, Long gameSecond) {
        return perceptionService.buildPerceptionText(projectId, characterRef, gameSecond);
    }
}

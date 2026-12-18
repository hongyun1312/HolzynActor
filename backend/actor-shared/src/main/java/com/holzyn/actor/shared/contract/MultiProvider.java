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

package com.holzyn.actor.shared.contract;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 「一对多」契约标记（施工图 §5.4 第 4 步的例外声明）。
 *
 * <p><b>为什么需要它</b>：容器的端口自检默认假设「一个契约恰好一个提供方」——这是绝大多数
 * port 的形状（{@code MemoryPort}、{@code SimClock}… 多一个就是装配歧义）。但 之后
 * {@code shared.port} 里有两种契约天然是<b>一对多</b>的：
 * {@link com.holzyn.actor.shared.port.world.WorldEventListener}（14 个订阅方）与
 * {@link com.holzyn.actor.shared.port.world.FactDecayHook}（2 个钩子）。
 * 用同一把尺子量它们，容器会在启动时把「正常的广播订阅」判成冲突并拒绝启动。</p>
 *
 * <p><b>为什么是注解而不是容器里的白名单</b>：白名单只有写它的那个人知道。
 * 注解贴在契约定义处，新增契约的人在看接口时就能看到「这个是被多方实现的」；
 * 而白名单会在下次新增订阅者契约时静默失效（容器不知道，于是误报冲突）。</p>
 *
 * <p><b>它不改变投递语义</b>：谁按什么顺序回调、异常怎么隔离，是<b>消费方</b>的实现细节
 * （{@code WorldEventBus}/{@code FactSweepService} 各自的 try/catch）。本注解只回答
 * 容器的一个问题：「这个契约出现 N 个 Bean，算正常还是算冲突」。</p>
 */
@FrozenApi(since = "1.2.0", owner = "runtime", status = FrozenApi.Status.DRAFT,
        note = "R4a 新增：标记「N 个实现是常态」的契约；容器登记时列出全部实现、不判冲突")
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface MultiProvider {

    /**
     * 为什么这个契约是一对多（写给下一个人看，不是给机器读的）。
     *
     * @return 说明文字
     */
    String value() default "";
}

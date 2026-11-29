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

package com.holzyn.actor.support.web;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 声明某个接口需要的能力，由运行模式决定是否放行。
 *
 * <p><b>为什么用注解而不是在每个控制器里写 if</b>：这类判定是「这一层此刻在跑什么」的横切规则，
 * 写在每个方法里就变成了 N 份各自维护的判断——加一个模式、改一次矩阵，都得回头找全。注解把
 * 「这个接口属于哪种能力」留在它自己头上（就近可读），把「这种能力现在能不能用」交给唯一判定源。</p>
 *
 * <p><b>判定源只有 {@code OperatingModePort#capabilityOf}</b>：注解不描述规则，只描述归属。
 * 谁在哪个模式下可用由后端能力矩阵决定，这样前端路由守卫、接口守卫与文档永远读同一份清单。</p>
 *
 * <p><b>只标注「会改变世界运行」的接口</b>：读接口不标——对谈上下文要读世界状态（时间、天气、角色位置），
 * 把读也拦掉，聊天模式就只剩一个空壳。判据是「这个请求会不会让世界动起来或动过之后的状态被改写」。</p>
 *
 * <p>标注位置：方法优先，其次类（类上标注表示整个控制器同属一种能力）。</p>
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.METHOD, ElementType.TYPE})
public @interface RequiresModeCapability {

    /**
     * 能力标识，取值见 {@code ModeCapabilities}（形如 {@code world.advance}）。
     *
     * <p>写错不会编译失败，但守卫会以 500 明确报出「守卫能力词未登记」——静默放行比报错危险得多。</p>
     *
     * @return 能力标识
     */
    String value();

    /**
     * 拒绝时给用户看的说明（可空，空则用通用文案）。
     *
     * <p>写在这里而不是拼在拦截器里：同一个能力在不同接口上的拒绝理由不一样——「手动推进」是
     * 「聊天模式下世界不推进」，「演化会话」是「演化会驱动世界，得先回世界模式」。就近写清楚，
     * 比在拦截器里按能力名写一张对照表更容易维护。</p>
     *
     * @return 拒绝说明
     */
    String reason() default "";
}

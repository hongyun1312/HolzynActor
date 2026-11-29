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

package com.holzyn.actor.runtime.module;

/**
 * 容器状态（R4a；施工图 §5.4 的启动序列）。
 *
 * <p><b>为什么是一个枚举而不是若干 boolean</b>：容器状态是「同一时刻只能有一种」的事实，
 * 用 {@code started/failed/stopped} 三个布尔会有 2³ 种组合，其中大多数是不可能的。
 * 枚举把不可能状态从代码里删掉，也让 {@code /actuator/modules} 的输出可以直接被人读懂。</p>
 *
 * <p><b>为什么没有 {@code RECOVERING}</b>：R4a 的容器不自我恢复——装配失败就是启动失败
 * （fail-fast），没有「先起来再慢慢修」的中间态。真需要重扫时走「重启」这条最笨但最可靠的路。</p>
 */
public enum ModuleState {

    /** 正在扫描（只在 {@code scan()} 内部可见，端点很少能读到）。 */
    STARTING,

    /** 扫描完成，绑定无 FAIL 级问题。 */
    READY,

    /** 扫描完成但存在装配失败（缺依赖 / 端口冲突）；严格模式下容器不会走到这里。 */
    FAILED,

    /** {@code holzyn.actor.runtime.enabled=false}：容器不登记模块，端点仍可访问。 */
    DISABLED,

    /** 正在关闭（{@code SmartLifecycle.stop} 进入）。 */
    STOPPING,

    /** 已关闭（不发布事件，避免关闭期写库）。 */
    STOPPED
}

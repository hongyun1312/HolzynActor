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

package com.holzyn.actor.shared.view;

/**
 * 到期行动派发的一轮计数（P5：{@code WorldActionDispatchPort} 的返回值）。
 *
 * <p><b>为什么是计数而不是行</b>：容器触发的是「到点干活」，它只需要知道「这一轮有没有事、
 * 有没有被挡住、有没有炸」——把计划行回传给容器等于让容器重新获得对计划表的解释权，
 * 那正是 P5 要收掉的东西。</p>
 *
 * <p><b>为什么 {@code skippedPaused} 与 {@code skippedInactive} 分开记</b>：两者都是「没执行」，
 * 但原因完全不同——前者是玩家把世界冻了（正常），后者是世界没在运行（可能是配置/激活状态错）。
 * 合成一个数会让排障时无法区分「玩家暂停」与「系统未激活」。</p>
 *
 * <p><b>为什么没有「耗时」字段</b>：耗时是观测指标，不属于契约；需要时由调用方自己计时，
 * 契约只回答「发生了什么」。</p>
 *
 * @param due 本轮扫到的到期计划数
 *
 * @param dispatched 真正交给执行/裁决的条数
 *
 * @param skippedPaused 因世界暂停跳过的条数
 *
 * @param skippedInactive 因实时决策未激活跳过的条数
 *
 * @param failed 执行时抛异常（已隔离）的条数
 */
public record ActionDispatchReport(int due, int dispatched, int skippedPaused, int skippedInactive, int failed) {

    /** 空报告（端口实现缺席 / 无到期计划时使用）。 */
    public static final ActionDispatchReport EMPTY = new ActionDispatchReport(0, 0, 0, 0, 0);

    /**
     * 是否无事可做（没扫到任何到期计划）。
     *
     * @return true=本轮零到期
     */
    public boolean idle() {
        return due == 0;
    }

    /**
     * 是否有计划被真正派发出去。
     *
     * @return true=至少一条交给执行/裁决
     */
    public boolean acted() {
        return dispatched > 0;
    }
}

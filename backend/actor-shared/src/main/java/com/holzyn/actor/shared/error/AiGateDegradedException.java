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

package com.holzyn.actor.shared.error;

/**
 * 「请求没发出去就被降级」的专用异常（D6）。
 *
 * <p><b>为什么必须与 {@link AiCallException} 分开</b>：并发闸门排队超时、熔断开路、
 * 网关限流排队超时这三种情况，<b>一个字节都没发给供应商</b>——它们是本地护栏按设计生效，
 * 不是供应商故障。但历史上它们和其它 AI 异常一样走 {@code markFailure}，被记成
 * {@code ai_call_log.status='failed'}。实测（世界 B/B+）这类记录占全部失败记录的
 * 90%（252/280、93/103），直接把「AI 失败率 ≤1%」这条硬红线压成假红，也让真正需要盯的
 * 上游 5xx 淹没在噪声里。</p>
 *
 * <p><b>落库口径</b>：{@code AiTraceHandleAdapter.markFailure} 见到本类即把该行标成
 * {@code status='degraded'}（保留 error_message 供排障）。红线只看 {@code failed}，
 * 降级另行按场景统计——「护栏生效」与「模型坏了」从此是两件事。</p>
 *
 * <p><b>为什么不是「不记账」</b>：不记账会让「这个小时为什么没有决策」变成黑洞。
 * 降级必须留下痕迹，只是不该冒充失败。</p>
 */
public class AiGateDegradedException extends AiCallException {

    /**
     * 构造异常。
     *
     * @param message 中文原因（面向排障，保留「闸门/熔断/限流」等关键词便于聚合）
     */
    public AiGateDegradedException(String message) {
        super(message);
    }

    /**
     * 构造异常（含根因）。
     *
     * @param message 中文原因
     *
     * @param cause 原始异常
     */
    public AiGateDegradedException(String message, Throwable cause) {
        super(message, cause);
    }
}

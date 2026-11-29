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
 * AI 调用相关的业务错误（R3 · B1 从 {@code com.holzyn.actor.ai} 迁入契约层）。
 *
 * <p><b>为什么异常也要进契约层</b>：调用方要能区分「AI 调用失败」与「业务失败」并降级
 * （{@code instanceOf AiCallException} + 取中文提示直接回显）。如果异常住在 {@code actor-infra-ai}，
 * 每个 {@code catch} 都变成一次对实现的编译期依赖——契约收口等于白做。</p>
 *
 * <p>位于 {@code shared.error} 而不是 {@code shared.dto}：{@code dto} 包只允许 record
 * （见 {@code ContractGuardTest} 的形状断言），异常是类。</p>
 */
public class AiCallException extends RuntimeException {

    /**
     * 构造异常。
     *
     * @param message 中文错误提示（面向用户可读，由全局异常处理器兜底返回）
     */
    public AiCallException(String message) {
        super(message);
    }

    /**
     * 构造异常（含根因，用于日志排障）。
     *
     * @param message 中文错误提示
     *
     * @param cause 原始异常
     */
    public AiCallException(String message, Throwable cause) {
        super(message, cause);
    }
}

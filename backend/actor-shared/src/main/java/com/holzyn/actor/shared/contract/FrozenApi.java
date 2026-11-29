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
 * 契约冻结状态标记（V1.2.0 设计文档 §4.3 / E2）。
 *
 * <p><b>谁必须标</b>：{@code shared.port} 与 {@code shared.kernel} 下的每个接口都必标，
 * {@code owner} 必填——它是「这个契约坏了找谁」的唯一答案。{@code ContractGuardTest} 逐类断言，
 * 漏标即构建失败。</p>
 *
 * <p><b>状态怎么演进</b>：V1.1 全 {@link Status#DRAFT}（R3 允许改签名）；提供方模块通过该批 DoD 后翻
 * {@link Status#STABLE}（只加可选）；F1 关闭时一次性翻 {@link Status#FROZEN}（删改走 MAJOR）；
 * 有替代且已发一个 MINOR 才可 {@link Status#DEPRECATED}。</p>
 *
 * <p><b>为什么是注解而不是文档表格</b>：文档表格不会在编译期拦住「悄悄改签名」。
 * 注解能被测试读到，测试能进闸门，闸门才能拦住。</p>
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.TYPE, ElementType.METHOD})
public @interface FrozenApi {

    /** 首次进入契约层的版本，如 {@code "1.2.0"}（本次重构统一记 {@code 1.2.0}）。 */
    String since();

    /** 提供方模块（{@code port-catalog.md} 的「提供方」列，如 {@code memory} / {@code map}）。 */
    String owner();

    /** 冻结状态，默认 {@link Status#DRAFT}。 */
    Status status() default Status.DRAFT;

    /** 可选备注：为什么是现在这个形状、还差什么才能翻 STABLE。 */
    String note() default "";

    /** 冻结状态机（V1.2.0 §4.3）。 */
    enum Status {
        /** V1.1 R2 定义时；允许改，须在批次验收报告写明理由。 */
        DRAFT,
        /** 提供方模块已通过该批 DoD；只允许加可选。 */
        STABLE,
        /** F1 关闭（v1.2.0 发布）；只读集合，删改走 MAJOR。 */
        FROZEN,
        /** 有替代且已发一个 MINOR；只读维护。 */
        DEPRECATED
    }
}

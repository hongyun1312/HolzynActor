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

package com.holzyn.actor.archfixture.plugin;

import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 故意违规的 fixture：port 实现里自己开事务（设计文档 §5.4 T2）。
 *
 * <p>只被 {@code ArchGuardMetaTest} 使用，证明 {@code T2_port实现不得开事务} 规则真的会抛
 * {@link AssertionError}——不做元测试的规则等于没有规则。它不是生产代码，也不参与
 * {@code ArchitectureTest} 的类扫描（{@code ImportOption.DoNotIncludeTests}）。
 */
public class FakePortAdapter {

    /** 违规点：适配器内 {@code REQUIRES_NEW}。 */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void append(String value) {
        // fixture 不做事，只需要让注解进入字节码
    }
}

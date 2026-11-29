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

package com.holzyn.actor.app.plugin.memory;

import com.holzyn.actor.domain.memory.plugin.MemoryImplementationGuard;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 记忆实现选择的启动校验（B2）。
 *
 * <p>它守的是一条「静默失效」边界：{@code @ConditionalOnProperty} 在取值拼错时只是让两个实现
 * 都不装配——不报错。如果消费方是可选注入，世界会安静地不再沉淀记忆。
 * 本测试断言那个值一旦非法，启动就必须失败并带上可读的中文诊断。</p>
 */
class MemoryImplementationGuardTest {

    private static MemoryImplementationGuard guard(String value) {
        MemoryImplementationGuard guard = new MemoryImplementationGuard();
        ReflectionTestUtils.setField(guard, "implementation", value);
        return guard;
    }

    @Test
    void 默认值与合法值都通过() {
        assertDoesNotThrow(() -> guard(null).verify());
        assertDoesNotThrow(() -> guard("legacy").verify());
        assertDoesNotThrow(() -> guard("ephemeral").verify());
        assertDoesNotThrow(() -> guard(" Ephemeral ").verify(), "大小写与空格不该让配置失效");
    }

    @Test
    void 非法值直接拒绝启动并说明后果() {
        IllegalStateException error = assertThrows(IllegalStateException.class, () -> guard("legacyy").verify());

        assertTrue(error.getMessage().contains("legacyy"), "诊断里要带出写错的值：" + error.getMessage());
        assertTrue(error.getMessage().contains("静默"), "诊断里要说明后果（记忆写入静默失效）");
        assertTrue(error.getMessage().contains("可选"), "诊断里要给出合法取值");
    }
}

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

package com.holzyn.actor.domain.worldmap.service;

import com.holzyn.actor.shared.kernel.DeterministicRandom;

import java.util.Objects;
import java.util.Random;

/**
 * 确定性随机源的测试桩（R4b-B2）。
 *
 * <p><b>为什么直接 {@code new Random(seed)}</b>：机制布局的坐标断言是「同 seed 同坐标」，
 * 而改造前 {@code WorldMapMechanismGenerator} 方法体里就是 {@code new Random(seed)}。
 * 桩里保持同一算法，替换前后的坐标断言是同一组数值——测试才真正证明「行为零变化」，
 * 而不是把断言改成迁就新实现。</p>
 */
final class SeededRandomSource implements DeterministicRandom {

    @Override
    public long seedOf(String module, String aggregateRef, long gameSecond, String purpose) {
        return Objects.hash(module, aggregateRef, gameSecond, purpose);
    }

    @Override
    public long nextLong(String module, String aggregateRef, long gameSecond, String purpose) {
        return randomOf(seedOf(module, aggregateRef, gameSecond, purpose)).nextLong();
    }

    @Override
    public double nextDouble(String module, String aggregateRef, long gameSecond, String purpose) {
        return randomOf(seedOf(module, aggregateRef, gameSecond, purpose)).nextDouble();
    }

    @Override
    public Random randomOf(String module, String aggregateRef, long gameSecond, String purpose) {
        return randomOf(seedOf(module, aggregateRef, gameSecond, purpose));
    }

    @Override
    public Random randomOf(long explicitSeed) {
        return new Random(explicitSeed);
    }
}

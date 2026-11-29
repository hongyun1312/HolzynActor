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

package com.holzyn.actor.runtime.random;

import com.holzyn.actor.shared.kernel.DeterministicRandom;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.Objects;
import java.util.Random;

/**
 * {@link DeterministicRandom} 的**回退实现**：还原 R4b-B2 之前的随机行为
 * （施工图 §6.7 的 {@code holzyn.actor.random.mode=legacy}）。
 *
 * <p><b>为什么需要它</b>：B2 把 23 处无种子随机换成「同世界状态同结果」，这是有意的行为改变；
 * G8 要求「三个开关可退回旧行为，无需改代码」。没有这个实现，{@code random.mode} 就只是一个
 * 写了不生效的配置键——那比不写更糟（运维以为能回滚）。</p>
 *
 * <p><b>回退到什么</b>：</p>
 * <ul>
 * <li>{@link #nextLong} / {@link #nextDouble} / {@code randomOf(4 参)}：每次<b>新建无种子</b>
 * {@link Random}——即 A 类 23 处替换前的行为（同一次回放两次跑出不同结果）；</li>
 * <li>{@link #randomOf(long)}：{@code new Random(seed)} 不变（B 类 8 处本来就有种子，回退它们没有意义）；</li>
 * <li>{@link #seedOf}：仍是纯函数（日志/指纹用），但**与派生流无关**——这正是 legacy 的含义。</li>
 * </ul>
 *
 * <p><b>为什么它能住 {@code runtime.random}</b>：{@code RandomSourceGuardTest} 的豁免面就是这个包——
 * 「无种子随机」只能存在于容器随机源的实现里，业务代码永远看不到这个类名。</p>
 *
 * <p><b>它不是默认值</b>：`random.mode` 缺省走 {@link HashedDeterministicRandom}
 * （{@code matchIfMissing=true}）；两个实现互斥装配，容器里永远只有一个
 * {@code DeterministicRandom}（{@code RuntimeModulesWiringTest} 断言「恰好一个实现」）。</p>
 */
@Component
@ConditionalOnProperty(name = "holzyn.actor.random.mode", havingValue = "legacy")
public class LegacyDeterministicRandom implements DeterministicRandom {

    @Override
    public long seedOf(String module, String aggregateRef, long gameSecond, String purpose) {
        // 纯函数即可：legacy 模式下这个值只用于日志/指纹，不参与任何派生
        return (long) Objects.hash(module, aggregateRef, gameSecond, purpose) * 31L + gameSecond;
    }

    @Override
    public long nextLong(String module, String aggregateRef, long gameSecond, String purpose) {
        return randomOf(module, aggregateRef, gameSecond, purpose).nextLong();
    }

    @Override
    public double nextDouble(String module, String aggregateRef, long gameSecond, String purpose) {
        return randomOf(module, aggregateRef, gameSecond, purpose).nextDouble();
    }

    @Override
    public Random randomOf(String module, String aggregateRef, long gameSecond, String purpose) {
        // 回退口径：无种子（= 替换前 A 类 23 处的 new Random()）
        return new Random();
    }

    @Override
    public Random randomOf(long explicitSeed) {
        return new Random(explicitSeed);
    }
}

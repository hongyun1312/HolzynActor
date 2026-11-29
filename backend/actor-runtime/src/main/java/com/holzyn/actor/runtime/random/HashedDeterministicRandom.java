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
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Random;

/**
 * {@link DeterministicRandom} 的唯一实现：SHA-256 派生种子（施工图 §4.6 / R4b-B1）。
 *
 * <p><b>为什么是 SHA-256 而不是 {@link Object#hashCode()} 或 {@code String.hashCode()}</b>：
 * 后者只有 32 位且实现随 JDK 不保证稳定（{@code String.hashCode} 是规范的，但 {@code Objects.hash}
 * 与 record 的 {@code hashCode} 不是——它们随字段顺序与类型漂移）。派生种子要能跨版本、跨机器复算，
 * 只能钉死在密码学散列的前 8 字节上；32 位种子在「角色 × 游戏秒 × purpose」的量级下会撞。</p>
 *
 * <p><b>为什么无状态、无缓存</b>：缓存种子或缓存 {@link Random} 会让「同参同值」退化成
 * 「同参同值，前提是调用顺序相同」——而调用顺序正是确定性要消灭的东西。唯一被复用的对象是
 * {@code MessageDigest}（每线程一个，调用前后 {@code reset()}），它只是一块工作缓冲区，
 * 不携带任何跨调用的信息。</p>
 *
 * <p><b>为什么用 {@code java.util.Random} 而不是 {@code SplittableRandom}</b>：8 处显式种子的调用点
 * 必须<b>行为零变化</b>（{@link #randomOf(long)} 就是 {@code new Random(seed)}），换生成器等于换掉
 * 既有世界的演化序列。派生种子走同一个生成器，才谈得上「替换后可解释」。</p>
 *
 * <p><b>它不是安全随机源</b>：可重放是设计目标，密码学强度不是。安全用途请直接用
 * {@code SecureRandom}，且不要经过本类。</p>
 *
 * @see DeterministicRandom
 */
@Component
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(
        name = "holzyn.actor.random.mode", havingValue = "deterministic", matchIfMissing = true)
public class HashedDeterministicRandom implements DeterministicRandom {

    /** 散列算法（改动等于换世界：派生种子会整批不同）。 */
    private static final String ALGORITHM = "SHA-256";

    /** 参数分隔符：不出现在正常的 Java 标识符与数字字面量里，避免「拼接后撞车」。 */
    private static final byte SEPARATOR = 0x00;

    /**
     * 每线程一个 {@code MessageDigest}。
     *
     * <p>{@code MessageDigest} 不是线程安全的，而容器里的 Bean 是单例——共享一个实例会让
     * 并发调用互相污染状态（表现为「同参不同值」，且只在并发下复现）。每线程初始化的成本是一次
     * {@code getInstance}，换来的是无锁与确定性。</p>
     */
    private final ThreadLocal<MessageDigest> digests =
            ThreadLocal.withInitial(HashedDeterministicRandom::newDigest);

    @Override
    public long seedOf(String module, String aggregateRef, long gameSecond, String purpose) {
        requireText(module, "module");
        requireText(purpose, "purpose");
        if (aggregateRef == null) {
            throw new IllegalArgumentException("aggregateRef 不得为 null（确实没有聚合时传空串）");
        }
        MessageDigest digest = digests.get();
        digest.reset();
        update(digest, module);
        digest.update(SEPARATOR);
        update(digest, aggregateRef);
        digest.update(SEPARATOR);
        update(digest, Long.toString(gameSecond));
        digest.update(SEPARATOR);
        update(digest, purpose);
        byte[] hash = digest.digest();
        long seed = 0L;
        for (int index = 0; index < Long.BYTES; index++) {
            seed = (seed << 8) | (hash[index] & 0xFFL);
        }
        return seed;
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
        return new Random(seedOf(module, aggregateRef, gameSecond, purpose));
    }

    @Override
    public Random randomOf(long explicitSeed) {
        return new Random(explicitSeed);
    }

    private static void update(MessageDigest digest, String text) {
        digest.update(text.getBytes(StandardCharsets.UTF_8));
    }

    private static void requireText(String text, String name) {
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException(name + " 不得为空（确定性派生要求四项参数齐全）");
        }
    }

    private static MessageDigest newDigest() {
        try {
            return MessageDigest.getInstance(ALGORITHM);
        } catch (NoSuchAlgorithmException ex) {
            // SHA-256 是 JDK 规范强制提供的算法（java.security 标准算法名），缺失说明运行环境被裁剪过；
            // 这里不能降级成别的散列——那会静默改变全世界的派生种子。
            throw new IllegalStateException("JDK 缺少 " + ALGORITHM + "（确定性随机无法工作）", ex);
        }
    }
}

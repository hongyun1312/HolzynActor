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
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 确定性随机的契约语义（R4b-B1；施工图 §4.6 / L4-9）。
 *
 * <p><b>为什么这组用例是 B2 全量替换的前提</b>：B2 要改 31 处随机源，改完之后「世界行为变了」
 * 是预期内的——真正必须守住的只有两条底线：① 同一组参数永远得到同一个值（可重放）；
 * ② 显式种子的调用点<b>逐位不变</b>（{@code randomOf(seed)} 就是 {@code new Random(seed)}）。
 * 这两条一旦不成立，「行为差异可解释」就成了空话：解释不了到底是随机源换了，还是派生算错了。</p>
 *
 * <p><b>为什么删掉 {@code new Random()} 的替换不是「换个生成器」</b>：无种子随机的值取决于
 * JVM 内部的种子源与<b>调用顺序</b>；派生种子只取决于四个参数。前者无法回放，后者可以。
 * 因此本类的用例全部围绕「参数 → 值」的映射，而不是「分布是否均匀」——分布由
 * {@link Random} 保证，用例再测一遍只是自欺。</p>
 */
class DeterministicRandomTest {

    /** 一组固定参数（已知向量用；改它就是换世界，必须同步验收记录）。 */
    private static final String MODULE = "npc";

    private static final String REF = "character:1";

    private static final long GAME_SECOND = 60L;

    private static final String PURPOSE = "npc.action";

    private final DeterministicRandom random = new HashedDeterministicRandom();

    @Test
    @DisplayName("同参同值：两次调用、两个实例都得到同一个种子")
    void sameArgumentsAlwaysProduceTheSameSeed() {
        long first = random.seedOf(MODULE, REF, GAME_SECOND, PURPOSE);
        long second = random.seedOf(MODULE, REF, GAME_SECOND, PURPOSE);
        long fromAnotherInstance = new HashedDeterministicRandom()
                .seedOf(MODULE, REF, GAME_SECOND, PURPOSE);

        assertEquals(first, second, "同一实例连续两次派生必须相同（实现不能带调用序状态）");
        assertEquals(first, fromAnotherInstance, "两个实例必须给出同一个种子（无实例级缓存/状态）");
    }

    @Test
    @DisplayName("已知向量：算法改动会立刻红（钉死 SHA-256 前 8 字节大端）")
    void seedMatchesThePinnedVector() {
        // 算不出来就说明派生算法被改了——那会让所有已发布的验收记录、日志里的 seed 指纹全部失效。
        // 期望值 = SHA-256("npc" 0x00 "character:1" 0x00 "60" 0x00 "npc.action") 前 8 字节大端。
        assertEquals(-3239345350184746716L, random.seedOf(MODULE, REF, GAME_SECOND, PURPOSE),
                "派生算法漂移：施工图 §4.6 规定 SHA-256 前 8 字节（大端），不得替换散列或字节序");
    }

    @Test
    @DisplayName("四项参数任一变化都得到不同种子")
    void everyArgumentParticipatesInTheSeed() {
        long base = random.seedOf(MODULE, REF, GAME_SECOND, PURPOSE);

        assertNotEquals(base, random.seedOf("growth", REF, GAME_SECOND, PURPOSE), "module 必须参与派生");
        assertNotEquals(base, random.seedOf(MODULE, "character:2", GAME_SECOND, PURPOSE), "aggregateRef 必须参与派生");
        assertNotEquals(base, random.seedOf(MODULE, REF, GAME_SECOND + 1, PURPOSE), "gameSecond 必须参与派生");
        assertNotEquals(base, random.seedOf(MODULE, REF, GAME_SECOND, "npc.need"), "purpose 必须参与派生");
    }

    @Test
    @DisplayName("分隔符防撞：不同参数组合不会拼出同一个待散列串")
    void separatorsKeepConcatenationsApart() {
        // 没有 0x00 分隔符时 "ab"+"c" 与 "a"+"bc" 完全相同；有分隔符才必然不同。
        assertNotEquals(random.seedOf("ab", "c", 0L, "d"),
                random.seedOf("a", "bc", 0L, "d"),
                "四段参数之间必须有分隔符，否则不同组合会派生出同一个种子");
        // 数字边界的同一问题：ref="a" gs=1 purpose="1b" 与 ref="a" gs=11 purpose="b"
        // 在不加分隔符时都拼成 "a11b"。
        assertNotEquals(random.seedOf("m", "a", 1L, "1b"),
                random.seedOf("m", "a", 11L, "b"),
                "数字与字符串之间也必须分隔：1 与 11 拼在一起会撞车");
        assertEquals(random.seedOf("m", "a", 1L, "1b"), random.seedOf("m", "a", 1L, "1b"),
                "同参同值的前提仍然成立（对照组）");
    }

    @Test
    @DisplayName("显式种子重载与 new Random(seed) 逐位同序列（8 处调用点行为零变化）")
    void explicitSeedOverloadMatchesPlainRandom() {
        long seed = 20261117L;
        Random expected = new Random(seed);
        Random actual = random.randomOf(seed);

        for (int index = 0; index < 100; index++) {
            assertEquals(expected.nextLong(), actual.nextLong(), "第 " + index + " 个 long 不一致");
        }

        Random expectedDouble = new Random(seed);
        Random actualDouble = random.randomOf(seed);
        for (int index = 0; index < 100; index++) {
            assertEquals(expectedDouble.nextDouble(), actualDouble.nextDouble(),
                    "第 " + index + " 个 double 不一致");
        }
    }

    @Test
    @DisplayName("四参派生流 == new Random(seedOf(...))，且单次取值就是流上的第一个值")
    void derivedStreamStartsAtTheSingleShotValue() {
        long seed = random.seedOf(MODULE, REF, GAME_SECOND, PURPOSE);
        Random expected = new Random(seed);
        Random actual = random.randomOf(MODULE, REF, GAME_SECOND, PURPOSE);

        assertEquals(expected.nextLong(), actual.nextLong(), "派生流必须是以 seedOf 初始化的同一序列");
        assertEquals(new Random(seed).nextDouble(), random.nextDouble(MODULE, REF, GAME_SECOND, PURPOSE),
                "nextDouble 必须是派生流上的第一个 double");
        assertEquals(new Random(seed).nextLong(), random.nextLong(MODULE, REF, GAME_SECOND, PURPOSE),
                "nextLong 必须是派生流上的第一个 long");
    }

    @Test
    @DisplayName("单次取值不是流：连续两次调用返回同一个值")
    void singleShotCallsDoNotAdvance() {
        assertEquals(random.nextLong(MODULE, REF, GAME_SECOND, PURPOSE),
                random.nextLong(MODULE, REF, GAME_SECOND, PURPOSE),
                "nextLong 若会推进状态，就成了隐藏的全局流——那是本次改造要消灭的东西");
        assertEquals(random.nextDouble(MODULE, REF, GAME_SECOND, PURPOSE),
                random.nextDouble(MODULE, REF, GAME_SECOND, PURPOSE),
                "nextDouble 同理");
    }

    @Test
    @DisplayName("派生流可连续抽样，且每次新建流从头开始")
    void derivedStreamCanBeDrawnRepeatedly() {
        Random stream = random.randomOf(MODULE, REF, GAME_SECOND, PURPOSE);
        Set<Integer> drawn = new HashSet<>();
        for (int index = 0; index < 200; index++) {
            int value = stream.nextInt(10);
            assertTrue(value >= 0 && value < 10, "nextInt(10) 必须落在 [0,10)");
            drawn.add(value);
        }
        assertTrue(drawn.size() >= 5, "200 次抽样只出现 " + drawn.size() + " 种取值——派生流退化成常数了");

        // 重新派生同一组参数：序列从头再来，前 10 个值必须一模一样。
        Random first = random.randomOf(MODULE, REF, GAME_SECOND, PURPOSE);
        Random again = random.randomOf(MODULE, REF, GAME_SECOND, PURPOSE);
        for (int index = 0; index < 10; index++) {
            assertEquals(first.nextInt(100), again.nextInt(100), "同一组参数的流必须可重放");
        }
    }

    @Test
    @DisplayName("不同聚合/不同时刻的种子不退化（1000 个聚合引用几乎不撞）")
    void seedsDoNotCollideAcrossAggregates() {
        Set<Long> seeds = new HashSet<>();
        for (int index = 0; index < 1000; index++) {
            seeds.add(random.seedOf(MODULE, "character:" + index, GAME_SECOND, PURPOSE));
        }
        assertEquals(1000, seeds.size(), "1000 个不同 aggregateRef 出现碰撞——散列派生已失效");
    }

    @Test
    @DisplayName("并发调用同参同值（MessageDigest 不能跨线程共享）")
    void concurrentCallsStayDeterministic() throws Exception {
        long expected = random.seedOf(MODULE, REF, GAME_SECOND, PURPOSE);
        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            List<Callable<Long>> tasks = new ArrayList<>();
            for (int task = 0; task < 8; task++) {
                tasks.add(() -> {
                    long local = 0L;
                    for (int index = 0; index < 200; index++) {
                        local = random.seedOf(MODULE, REF, GAME_SECOND, PURPOSE);
                    }
                    return local;
                });
            }
            for (Future<Long> future : pool.invokeAll(tasks)) {
                assertEquals(expected, future.get(10, TimeUnit.SECONDS),
                        "并发派生出了不同的种子——共享 MessageDigest 会互相污染状态");
            }
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    @DisplayName("参数校验：module / purpose 非空白，aggregateRef 非 null")
    void rejectsIncompleteArguments() {
        assertThrows(IllegalArgumentException.class,
                () -> random.seedOf(null, REF, GAME_SECOND, PURPOSE), "module 为 null 必须拒绝");
        assertThrows(IllegalArgumentException.class,
                () -> random.seedOf("  ", REF, GAME_SECOND, PURPOSE), "module 空白必须拒绝");
        assertThrows(IllegalArgumentException.class,
                () -> random.seedOf(MODULE, REF, GAME_SECOND, ""), "purpose 空白必须拒绝");
        assertThrows(IllegalArgumentException.class,
                () -> random.seedOf(MODULE, null, GAME_SECOND, PURPOSE), "aggregateRef 为 null 必须拒绝");
    }

    @Test
    @DisplayName("aggregateRef 允许空串（无聚合的全局抽样），仍与其它参数组合可区分")
    void emptyAggregateRefIsAllowed() {
        long global = random.seedOf(MODULE, "", GAME_SECOND, PURPOSE);
        assertNotEquals(global, random.seedOf(MODULE, REF, GAME_SECOND, PURPOSE),
                "空聚合引用仍然参与派生，不能与任意角色撞成同一个种子");
        assertEquals(global, random.seedOf(MODULE, "", GAME_SECOND, PURPOSE), "空串同样要求同参同值");
    }
}

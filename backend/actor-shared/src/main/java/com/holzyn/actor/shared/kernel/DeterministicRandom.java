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

package com.holzyn.actor.shared.kernel;


import java.util.Random;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 确定性随机契约（P150；施工图 §4.6）。
 *
 * <p><b>它承诺什么</b>：同一组 {@code (module, aggregateRef, gameSecond, purpose)} 永远得到同一个值。
 * 不是在讲「随机数生成器」，而是在讲<b>可重放的世界</b>——同一个种子、同一份初始数据、
 * 同一条推进路径，两次跑出来的世界必须逐格一致。混沌行为一旦来自 {@code new Random()}，
 * 复盘「这个 NPC 为什么昨天往东今天往西」就永远只能是猜测。</p>
 *
 * <p><b>为什么住 {@code shared.kernel} 而不是 {@code shared.port}</b>：与 {@link SimClock} 同理，
 * 它不是「某个模块提供的能力」，而是容器统一供应的运行期机制。三个证据：① 实现住在
 * {@code com.holzyn.actor.runtime.random}，插件只依赖 {@code actor-shared}；② 全仓只允许一个实现
 * （两个实现意味着两个世界口径）；③ 消费方是 10 个模块，不属于任何单一方。</p>
 *
 * <p><b>四条规则（B2 全量替换时逐条遵守）</b>：</p>
 * <ol>
 *   <li><b>AI 调用不进此路</b>。模型温度、judge 采样属于「模型行为」而非「世界状态」，走
 *       {@code AiGateway}。把一个 {@code temperature} 塞进确定性派生里，会得到「同参同值但结果
 *       取决于模型版本」的伪确定性——比明着随机更难查。</li>
 *   <li><b>显式种子的调用点行为零变化</b>：{@link #randomOf(long)} 内部就是 {@code new Random(seed)}，
 *       替换前后序列逐位相同，断言一行都不用改。</li>
 *   <li><b>无种子调用点必须给出真实的 {@code aggregateRef} 与 {@code gameSecond}</b>。
 *       {@code gameSecond} 从 {@link SimClock} 读，禁止用「真实流逝 × 速率」自己算（AGENTS.md §8.1.10
 *       的历史事故：一半组件看引擎时钟、一半看流动时钟，恢复基线后差约 120 游戏日）。</li>
 *   <li><b>{@code aggregateRef} 必须是稳定且全局唯一的 ID</b>，且<b>同一业务语义只能用一种拼接写法</b>。
 *       本契约不看 {@code projectId}，所以两个世界的同一个 {@code characterId} 在相同游戏秒上会派生
 *       同一个种子——需要世界作用域时，由调用方固定写成 {@code projectId + ":" + 业务 ID}
 *       （冒号前后不加空格），而不是一半调用点拼、一半不拼：那样「同参同值」还成立，
 *       但同一个角色在不同调用点会得到两个不同的值，属于最难解释的一类不确定性。</li>
 * </ol>
 *
 * <p><b>为什么返回值是 {@link Random} 而不是只给一个数</b>：很多调用点要连续抽 N 次（人群抽样、
 * 遗传重组）。若每次抽样都调一次 {@code nextDouble(...)}，参数得带上「第几次」才能不重复——
 * 那是把流状态搬进参数表。{@link #randomOf(String, String, long, String)} 直接给出「以派生种子
 * 初始化的流」，调用点照旧写 {@code rng.nextInt(n)}，替换成本是一行。</p>
 *
 * <p><b>与 {@code SecureRandom} 无关</b>：这里要的是可重放，不是密码学强度。反过来，任何安全用途
 * 都不许用本契约。</p>
 *
 * @see com.holzyn.actor.shared.kernel.SimClock
 */
@FrozenApi(since = "1.2.0", owner = "runtime", status = FrozenApi.Status.DRAFT,
        note = "R4b-B1：同参同值；显式种子重载与 new Random(seed) 同序列；AI 温度/采样不进此路")
public interface DeterministicRandom {

    /**
     * 派生 64 位种子（纯函数，无状态，无缓存）。
     *
     * <p><b>算法</b>（实现固定在 {@code HashedDeterministicRandom}，改动等于换世界）：
     * {@code SHA-256(module ‖ 0x00 ‖ aggregateRef ‖ 0x00 ‖ gameSecond ‖ 0x00 ‖ purpose)} 的前 8 字节，
     * 按大端序解释为 {@code long}。三段 {@code 0x00} 是分隔符：它不出现在正常的 Java 标识符与
     * 数字字面量里，所以不同参数组合不会拼出同一个待哈希字节串。</p>
     *
     * <p><b>为什么可以用它当「种子指纹」</b>：它就是 {@link #randomOf(String, String, long, String)}
     * 实际使用的那个值。把它写进日志或验收记录，别人就能拿着同一组参数复算出同样的世界分支。</p>
     *
     * @param module 模块标识（如 {@code npc} / {@code growth}；区分同名 purpose 的不同领域）
     *
     * @param aggregateRef 聚合引用（角色 / 计划 / 聚落的稳定 ID，见类注释规则 4）
     *
     * @param gameSecond 游戏秒（必须来自 {@link SimClock}）
     *
     * @param purpose 用途标识（如 {@code npc.action}；同一聚合的不同决策必须用不同 purpose）
     *
     * @return 派生种子（任意 {@code long}，含负数）
     *
     * @throws IllegalArgumentException {@code module} 或 {@code purpose} 为空白，或任一字符串为 {@code null}
     */
    long seedOf(String module, String aggregateRef, long gameSecond, String purpose);

    /**
     * 单次取值。
     *
     * <p><b>它不是流</b>：多次调用返回同一个值（每次都以同一个种子新建 {@link Random}）。
     * 需要连续抽样请用 {@link #randomOf(String, String, long, String)}。</p>
     *
     * @param module 模块标识
     *
     * @param aggregateRef 聚合引用
     *
     * @param gameSecond 游戏秒
     *
     * @param purpose 用途标识
     *
     * @return 派生流上的第一个 {@code long}
     */
    long nextLong(String module, String aggregateRef, long gameSecond, String purpose);

    /**
     * 单次取值（0.0 ≤ x &lt; 1.0，与 {@link Random#nextDouble()} 同口径）。
     *
     * <p>多次调用返回同一个值；连续抽样用 {@link #randomOf(String, String, long, String)}。</p>
     *
     * @param module 模块标识
     *
     * @param aggregateRef 聚合引用
     *
     * @param gameSecond 游戏秒
     *
     * @param purpose 用途标识
     *
     * @return 派生流上的第一个 {@code double}
     */
    double nextDouble(String module, String aggregateRef, long gameSecond, String purpose);

    /**
     * 以派生种子初始化的随机流（连续抽样用）。
     *
     * <p>返回值等价于 {@code new Random(seedOf(module, aggregateRef, gameSecond, purpose))}：
     * 同参同序列，且与 {@link #nextLong} / {@link #nextDouble} 的「第一个值」严格一致。</p>
     *
     * @param module 模块标识
     *
     * @param aggregateRef 聚合引用
     *
     * @param gameSecond 游戏秒
     *
     * @param purpose 用途标识
     *
     * @return 新建的随机流（调用方持有，不共享、不缓存）
     */
    Random randomOf(String module, String aggregateRef, long gameSecond, String purpose);

    /**
     * 已有显式种子的兼容重载：与 {@code new Random(explicitSeed)} 完全同序列。
     *
     * <p><b>为什么保留它</b>：B2 的 8 处显式种子调用点（{@code PlanningService} /
     * {@code TemporalAuditSupport} / {@code FamilyGraphPlanner} / {@code FamilyGenesisService} /
     * {@code GenomeService} / {@code MemoryVectorService} / {@code WorldMapMechanismGenerator} /
     * {@code OrdinaryNpcService}）已经自带种子。让它们改走四参派生会换掉整条序列、让既有断言全红，
     * 而它们本来就是确定性的——本契约对它们的价值只是「不再直接出现 {@code new Random}」，
     * 即随机源守卫可以保持 0 例外。</p>
     *
     * @param explicitSeed 调用方自己算出的种子
     *
     * @return {@code new Random(explicitSeed)}（行为与替换前逐位一致）
     */
    Random randomOf(long explicitSeed);
}

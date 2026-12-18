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

package com.holzyn.actor.shared.dto.growth;

/**
 * 认知注意力快照（{@code AttentionPort} 的唯一返回形状）。
 *
 * <p><b>为什么不返回「档位字符串」就完事</b>：记忆检索的注意力加权要回答四个问题——「加权开不开」
 * 「档位修正开不开」「这个角色现在是什么档」「该层配额多少」。只给档位字符串，等于逼调用方自己
 * 去读 {@code GrowthProperties} 里那两张 tier→配额 的映射，而那是 growth 的配置结构；
 * 一次性把一个角色的全部注意力事实交出去，调用方就只剩业务判断。</p>
 *
 * <p><b>为什么配额可空（{@code Integer}）</b>：配置里没配这一档就是「没有意见」，调用方要用自己的
 * 默认值（fallback）。用 {@code 0} 表达「没意见」会和「配了 0 = 不许注入」撞车——那是两种截然不同的语义。</p>
 *
 * <p><b>为什么 {@code tier} 可空</b>：角色还没建档、或注意力档位算不出来时，事实是「不知道」，
 * 不是「ambient」。调用方对「不知道」的处理是原样返回（不修正），对 {@code ambient} 的处理是
 * 按 ambient 配额收窄——两者行为不同，不能混成一个值。</p>
 *
 * @param memoryWeightEnabled 记忆注意力加权是否启用（成长总开关 + 记忆加权子开关的合取）
 *
 * @param tierAdjustEnabled 「注意力档位修正注入档位」是否启用
 *
 * @param tier 角色当前注意力档位（{@code focus} / {@code ambient} / {@code dormant}；未知为 {@code null}）
 *
 * @param l1Cap 该档位下 L1 清晰段条数上限（未配置为 {@code null}）
 *
 * @param l2TopK 该档位下 L2 语义层 top-K（未配置为 {@code null}）
 */
public record AttentionState(boolean memoryWeightEnabled,
                             boolean tierAdjustEnabled,
                             String tier,
                             Integer l1Cap,
                             Integer l2TopK) {

    /**
     * 「没有注意力信号」：加权关闭、无档位、无配额。
     *
     * <p>调用方拿它当默认值即可让整条注意力链路退化为迁移前的行为（零影响）。</p>
     */
    public static final AttentionState NONE = new AttentionState(false, false, null, null, null);
}

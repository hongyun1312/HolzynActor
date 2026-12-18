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

package com.holzyn.actor.shared.port.ai;

import com.holzyn.actor.shared.contract.FrozenApi;


/**
 * 文本向量化契约。
 *
 * <p><b>为什么签名只有三个参数</b>：供应商解析（用户级 → 项目级默认 embedding 配置）、模型实例化、
 * 调用追踪、用量记账全部在实现侧完成——这些正是 {@code MemoryVectorService} 里那 60 行
 * {@code LangChain4j} 代码在做的事，而 LangChain4j 类型不许进契约。</p>
 *
 * <p><b>为什么失败返回 {@code null} 而不是抛</b>：向量检索是<b>可选增强</b>，未配置 embedding 供应商
 * 是正常状态（默认安装就没有），检索必须回退纯文本 Dice。若契约要求抛，每个调用点都要写
 * try/catch 才能回到「零阻断」，而那层 catch 会把真实的配置错误一起吞掉。</p>
 *
 * <p><b>同文本复用缓存在实现侧</b>：这是「别把同一句话嵌入两次」的调用侧优化，
 * 但它依赖供应商与模型名，只有在能解析配置的那一侧才能建键。放在实现侧后，
 * 所有消费方（memory、knowledge、assistant）自动共享同一份缓存。</p>
 */
@FrozenApi(since = "1.2.0", owner = "infra-ai", status = FrozenApi.Status.DRAFT,
        note = "R3-B2b；first consumer = actor-module-memory")
public interface EmbeddingPort {

    /**
     * 求一段文本的向量。
     *
     * @param userId 用户 ID（写用量时的归属；可空，实现侧按 1 处理）
     *
     * @param projectId 项目 ID（可空：仅用户级配置）
     *
     * @param text 文本（空串直接返回 {@code null}）
     *
     * @return 向量；未配置供应商 / 调用失败 / 响应为空时返回 {@code null}
     */
    float[] embed(Long userId, Long projectId, String text);
}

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

package com.holzyn.actor.shared.dto.ai;

/**
 * 一次 AI 调用的用量记录。
 *
 * <p>替换的是 legacy {@code UsageLogService.record(...)} 的 11 个位置参数：参数一多，
 * 调用方就会把 tokenIn/tokenOut/cacheHit/cacheMiss 写错位（这类错不会编译报错，只会让账目悄悄错）。
 * 换成 record 后每个字段有名字，且 {@link com.holzyn.actor.shared.port.UsageMeter} 只有一个方法。</p>
 *
 * <p>各字段可空：实现方负责归一化成非空默认值（历史语义：null → 0，userId → 1）。</p>
 *
 * @param userId 归属用户 ID（可空）
 *
 * @param projectId 项目 ID（可空）
 *
 * @param characterId 角色 ID（可空）
 *
 * @param providerId API 配置主键（可空）
 *
 * @param model 实际模型名（可空）
 *
 * @param scene 场景：card_gen/dialog/action/embedding/crowd 等
 *
 * @param tokenIn 输入 token（可空）
 *
 * @param tokenOut 输出 token（可空）
 *
 * @param cacheHitTokens 输入中命中上下文缓存的 token（可空）
 *
 * @param cacheMissTokens 输入中未命中缓存的 token（可空）
 *
 * @param durationMs 调用耗时毫秒（可空）
 */
public record AiUsageRecord(Long userId, Long projectId, Long characterId, Long providerId, String model,
                            String scene, Integer tokenIn, Integer tokenOut,
                            Integer cacheHitTokens, Integer cacheMissTokens, Integer durationMs) {

    /**
     * 旧签名（无缓存命中统计）的等价构造：缓存两项按 0 处理，与历史重载一致。
     *
     * @param userId 归属用户 ID
     *
     * @param projectId 项目 ID
     *
     * @param characterId 角色 ID
     *
     * @param providerId API 配置主键
     *
     * @param model 模型名
     *
     * @param scene 场景
     *
     * @param tokenIn 输入 token
     *
     * @param tokenOut 输出 token
     *
     * @param durationMs 耗时毫秒
     *
     * @return 用量记录
     */
    public static AiUsageRecord basic(Long userId, Long projectId, Long characterId, Long providerId,
                                     String model, String scene, Integer tokenIn, Integer tokenOut,
                                     Integer durationMs) {
        return new AiUsageRecord(userId, projectId, characterId, providerId, model, scene,
                tokenIn, tokenOut, null, null, durationMs);
    }
}

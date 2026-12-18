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

package com.holzyn.actor.shared.port.platform;

import com.holzyn.actor.shared.dto.ai.AiProviderConfig;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 供应商配置解析端口（P14 配套）。
 *
 * <p>为什么需要它：{@code infra-ai} 只负责「怎么调模型」，不知道 API Key 存在哪张表、怎么解密——
 * 那是 platform 的设置域。两边只通过这个端口交换「一次调用所需的参数」，
 * 于是 {@code actor-module-* → actor-infra-ai} 的编译期依赖可以彻底删掉，网关也不必认识设置实体。</p>
 *
 * <p>为什么三个入口而不是一个带 role 字符串的方法：role 是 platform 的内部枚举，
 * 传字符串等于把枚举的拼写变成隐性契约（拼错不报错、只在运行时退化成默认供应商）。</p>
 *
 * <p><b>不返回 {@code null} 表示「没配置」</b>：实现方必须抛业务异常（设置页要给出可读提示），
 * 网关不承担「没 Key 就静默不调用」的判断——那正是历史上 AI 静默失效的形态。</p>
 */
@FrozenApi(since = "1.2.0", owner = "infra-ai", status = FrozenApi.Status.DRAFT)
public interface AiProviderPort {

    /**
     * 解析默认（文本）供应商配置。
     *
     * @param userId 归属用户 ID
     *
     * @param projectId 项目 ID（可空，项目级覆盖）
     *
     * @param providerId 指定供应商主键（可空 = 用默认）
     *
     * @return 供应商运行时配置
     */
    AiProviderConfig provider(Long userId, Long projectId, Long providerId);

    /**
     * 解析文本场景（role=text）的供应商配置。
     *
     * @param userId 归属用户 ID
     *
     * @param projectId 项目 ID
     *
     * @param providerId 指定供应商主键（可空）
     *
     * @return 供应商运行时配置
     */
    AiProviderConfig textProvider(Long userId, Long projectId, Long providerId);

    /**
     * 解析判定场景（role=decision）的供应商配置。
     *
     * @param userId 归属用户 ID
     *
     * @param projectId 项目 ID
     *
     * @param providerId 指定供应商主键（可空）
     *
     * @return 供应商运行时配置
     */
    AiProviderConfig decisionProvider(Long userId, Long projectId, Long providerId);

    /**
     * 解析<b>判定层（System-One）</b>的决策模型端点：{@code role=decision}，<b>不做 chat 兼容过滤</b>。
     *
     * <p><b>为什么不能复用 {@link #decisionProvider}</b>：那个入口服务的是<b>聊天形状</b>的决策场景
     * （action / npc_emotion_eval 等），必须跳过 {@code supportsChat=false} 与 {@code local-eval} 这类
     * 只吃 {@code /evaluate} 的模型——一旦被选中，每次决策都会 500 再静默退回程序化（P6 验收现场）。
     * 而判定层自己的 {@code /evaluate} 通道要的正是这类模型，需求恰好相反；合并成一个入口就只能二选一，
     * 所以按「谁要它」拆成两个方法。</p>
     *
     * <p>返回的 {@link AiProviderConfig} 自带该供应商解密后的 Key：判定模型可能配在与默认文本供应商
     * 不同的地方，复用文本 Key 会鉴权失败。</p>
     *
     * @param userId    归属用户 ID
     *
     * @param projectId 项目 ID（可空，项目级覆盖）
     *
     * @return 决策模型运行时配置（端点 + Key + 模型名，非空）
     *
     * @throws RuntimeException 未配置决策模型或 Key 不可用（端口约定：没配置要报错，不能静默返回 null）
     */
    AiProviderConfig decisionEndpointProvider(Long userId, Long projectId);

    /**
     * 解析向量（embedding）供应商配置。
     *
     * @param userId 归属用户 ID
     *
     * @param projectId 项目 ID
     *
     * @return 供应商运行时配置
     */
    AiProviderConfig embeddingProvider(Long userId, Long projectId);

    /**
     * 判断该用户是否已经配好可用的 AI。
     *
     * @param userId 归属用户 ID
     *
     * @return true=至少有一个可用供应商
     */
    boolean aiReady(Long userId);
}

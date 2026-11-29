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

package com.holzyn.actor.shared.port;

import com.holzyn.actor.shared.dto.AiChatRequest;
import com.holzyn.actor.shared.dto.AiChatResult;
import com.holzyn.actor.shared.dto.AiUsage;

import java.util.function.Consumer;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * AI 调用契约（设计文档 §5.1 P14）。
 *
 * <p><b>谁提供</b>：{@code infra-ai} 插件（<b>B1</b>）。<b>谁消费</b>：agent / decision / growth /
 * dialogue / memory / npc / world / worldgen / project / platform / ops——清单③里
 * {@code agent→infra-ai}(19)、{@code world→infra-ai}(13)、{@code dialogue→infra-ai}(9)、
 * {@code growth→infra-ai}(6)、{@code memory→infra-ai}(6)、{@code ops→infra-ai}(6)、
 * {@code platform→infra-ai}(5)、{@code project→infra-ai}(4)、{@code decision→infra-ai}(3)、
 * {@code map→infra-ai}(3)、{@code npc→infra-ai}(3)、{@code worldgen→infra-ai}(1)。</p>
 *
 * <p><b>为什么签名长这样（而不是 {@code chat(request)}）</b>：现状 217 处调用点全部走
 * 「用户 + 项目 + 供应商主键」三参定位（{@code aiChatGateway.chatCompletion(userId, projectId,
 * providerId, request)}，实测 200 + 11 + 6）——供应商解析、场景路由、语义缓存都在网关内部完成。
 * 契约若只收 {@code request}，等于要求每个调用方自己解析供应商配置（也就是把明文 Key 摊到 11 个模块），
 * 那是把安全边界往外推，不是解耦。</p>
 *
 * <p><b>刻意不在契约里</b>：</p>
 * <ul>
 *   <li>{@code testProvider(...)}：返回 {@code Map<String,Object>}，违反签名禁则（V1.2.0 §5.2 R2），
 *       且业务侧 0 处调用——只有设置页连通性测试在用，留在实现层。</li>
 *   <li>{@code embed(...)} / {@code usageOf(...)}：设计文档 §5.1 列了，但本仓目前还没有真实调用方
 *       能通过端口调用（向量写入在 memory/knowledge 内部直连 LangChain4j；
 *       用量聚合在 platform 的 {@code UsageLogService}）。按 S4「新增 port 必须有真实调用方」，
 *       等方法迁移到端口那天再加，避免再造一个 R2 的 {@code ConsolidateCommand} 式错签名。</li>
 *   <li>供应商运行时配置（{@code AiProviderConfig}，含明文 Key）：另有两个
 *       {@code chatCompletion(projectId, config, request)} 重载供判定层自解析供应商时使用，
 *       属于 B14 的收口范围；在它消失之前不进契约，避免把凭据类型钉进冻结面。</li>
 * </ul>
 *
 * <p><b>事务铁律</b>（AGENTS.md §8.1.1 / 设计文档 §5.4 T5）：本端口的方法<b>一律不得</b>在事务内调用。
 * AI 时长不可控，H2 行锁跨 AI 会锁超时并丢掉已付费的结果；编排方（app 层）必须先在事务外拿到结果，
 * 再开事务落库。</p>
 */
@FrozenApi(since = "1.2.0", owner = "infra-ai", status = FrozenApi.Status.DRAFT,
        note = "B1 落地；方法名沿用现状（chatCompletion/chatCompletionJson/chatCompletionStream），"
                + "避免 217 处调用点纯改名噪声；名字收敛到 chat/stream 与 embed/usageOf 一并在 B1b 做")
public interface AiGateway {

    /**
     * 非流式对话补全。
     *
     * <p>网关内部完成：供应商解析（userId→projectId→providerId 逐级回退）→ 场景路由参数档位 →
     * 语义缓存查询（命中直接返回，不调模型）→ 调用 → 用量与 trace 记账。</p>
     *
     * @param userId 归属用户 ID
     * @param projectId 项目 ID（{@code null}=仅用户级配置）
     * @param providerId API 配置主键（{@code null}=取项目级/用户级默认配置）
     * @param request 对话请求（含 jsonMode）
     *
     * @return 对话补全结果（含用量与缓存命中统计，永不 {@code null}）
     *
     * @throws com.holzyn.actor.shared.error.AiCallException 供应商不可用/超时/返回非法
     */
    AiChatResult chatCompletion(Long userId, Long projectId, Long providerId, AiChatRequest request);

    /**
     * 结构化 JSON 输出补全（等价于 {@code jsonMode=true} 的 {@link #chatCompletion}）。
     *
     * <p>保留独立方法而不是让调用方自己置位：JSON 解析失败的兜底（本地 Schema 校验 → 修复 →
     * 定向重试）在业务域，置位散落在 11 处调用点只会让「这个场景要不要 JSON」变成隐式约定。</p>
     *
     * @param userId 归属用户 ID
     * @param projectId 项目 ID（{@code null}=仅用户级配置）
     * @param providerId API 配置主键（{@code null}=默认配置）
     * @param request 对话请求（jsonMode 被强制置 true）
     *
     * @return 对话补全结果
     *
     * @throws com.holzyn.actor.shared.error.AiCallException 供应商不可用/超时/返回非法
     */
    AiChatResult chatCompletionJson(Long userId, Long projectId, Long providerId, AiChatRequest request);

    /**
     * 流式对话补全。
     *
     * <p>回调在调用方的调用线程上逐个到达；本方法返回即代表流结束（正常或异常）。
     * 失败不吞：{@code onToken} 收到部分增量后仍可能抛出 {@code AiCallException}，
     * 由调用方决定已写出的半截内容如何收尾。</p>
     *
     * @param userId 归属用户 ID
     * @param projectId 项目 ID（{@code null}=仅用户级配置）
     * @param providerId API 配置主键（{@code null}=默认配置）
     * @param request 对话请求
     * @param onToken 每个增量 token 的回调（可空）
     * @param onUsage 结束时的用量回调（可空）
     *
     * @throws com.holzyn.actor.shared.error.AiCallException 供应商不可用/超时/流中断
     */
    void chatCompletionStream(Long userId, Long projectId, Long providerId, AiChatRequest request,
                              Consumer<String> onToken, Consumer<AiUsage> onUsage);
}

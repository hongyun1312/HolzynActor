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

import com.holzyn.actor.shared.contract.FrozenApi;


/**
 * Prompt 工程指标端口。
 *
 * <p>「Prompt 工程」页要看的是格式合规率、缓存效率与模板版本分布，这些量只有网关知道
 * （它才看得到真实请求体与用量），但**统计与展示**属于平台域。契约只留四个计数器入口：
 * 调用、格式失败、空输出、模板版本。</p>
 *
 * <p>为什么没有 snapshot/查询方法：那是读侧，由平台域自己的服务暴露给页面，
 * 网关是纯写方。把查询也塞进契约，等于让 infra-ai 反过来依赖平台的可视化模型。</p>
 *
 * <p>允许实现为完全无操作的空实现（指标功能关闭时零成本）。</p>
 */
@FrozenApi(since = "1.2.0", owner = "infra-ai", status = FrozenApi.Status.DRAFT)
public interface PromptMetricsPort {

    /**
     * 计数：一次成功返回（含 token 与缓存命中）。
     *
     * @param scene 场景
     *
     * @param promptTokens 输入 token
     *
     * @param completionTokens 输出 token
     *
     * @param cacheHit 命中缓存的 token
     *
     * @param cacheMiss 未命中缓存的 token
     */
    void recordCall(String scene, int promptTokens, int completionTokens, int cacheHit, int cacheMiss);

    /**
     * 计数：格式合规（JSON 解析成功）。
     *
     * <p>为什么「成功」也要单独计数：只有失败计数时，「这个场景最近失败很多」无法区分
     * 「真的变差」与「调用量涨了」——分母缺失的比率没有意义。成长域的空间生成是第一批
     * 需要看这个比率的地方（生成失败会让 NPC 停在程序化候选集）。</p>
     *
     * @param scene 场景
     */
    void recordJsonOk(String scene);

    /**
     * 计数：格式不合规（JSON 解析失败/护栏拦截等），并留一条告警事件。
     *
     * @param scene 场景
     *
     * @param reason 不合规原因（展示给「Prompt 工程」页）
     */
    void recordJsonFail(String scene, String reason);

    /**
     * 计数：模型输出为空。
     *
     * @param scene 场景
     */
    void recordBlank(String scene);

    /**
     * 计数：本次调用使用的模板版本。
     *
     * @param scene 场景
     *
     * @param version 模板版本号（0=未标注）
     */
    void recordVersion(String scene, int version);

    /**
     * 查当前场景对应的模板版本号（0=未登记）。
     *
     * <p>为什么读也放在这个端口：模板版本的原产地是 agent 域的 {@code PromptSpecRegistry}，
     * 而唯一的读者是「Prompt 工程」页（版本分布），唯一的写者也是本端口的 {@link #recordVersion}。
     * 把读拆成第三个端口只会多一层壳，不增加任何可替换性。</p>
     *
     * @param scene 场景
     *
     * @return 版本号（未登记返回 0）
     */
    int versionOf(String scene);
}

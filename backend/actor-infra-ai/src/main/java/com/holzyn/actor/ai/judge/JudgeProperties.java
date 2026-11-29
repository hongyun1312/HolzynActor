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

package com.holzyn.actor.ai.judge;

import lombok.Getter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Judge 供应商配置（AI 侧的传输参数）。
 *
 * <p><b>为什么从评估域搬到这里</b>：judge 模型是<b>第二个 AI 供应商客户端</b>
 * ——独立 baseUrl / Key / 模型家族 / 超时。这些参数是「怎么把请求发出去」，
 * 与「评分 rubric 怎么算」无关。客户端的调用路径（HTTP/1.1 + 看门狗）属于 infra-ai，
 * 所以它的配置也归 infra-ai；评估域只保留采样/rubric/并发等与评分口径有关的旋钮
 * （见 {@code EvaluationProperties}）。</p>
 *
 * <p><b>配置键一个字都没变</b>：仍是 {@code holzyn.actor.evaluation.judge.*}。
 * 搬的是<b>读它的类</b>，不是键名——env / yml / 文档里的写法全部继续有效
 * （{@code HOLZYN_ACTOR_EVALUATION_JUDGE_BASE_URL} 等）。</p>
 *
 * <p><b>为什么温度默认 0.0</b>：评分必须稳定可复现，同一份样本两次评分不该有分差。</p>
 */
@Component
@Getter
public class JudgeProperties {

    /** judge 供应商 baseUrl（火山方舟 Ark coding v3，OpenAI 兼容） */
    @Value("${holzyn.actor.evaluation.judge.base-url:https://ark.cn-beijing.volces.com/api/coding/v3}")
    private String baseUrl = "https://ark.cn-beijing.volces.com/api/coding/v3";

    /** judge API Key（生产经环境变量注入） */
    @Value("${holzyn.actor.evaluation.judge.api-key:}")
    private String apiKey = "";

    /** judge 模型名（与生成模型不同家族：deepseek-v4-flash vs 本地 qwen3.6-35b） */
    @Value("${holzyn.actor.evaluation.judge.model:deepseek-v4-flash}")
    private String model = "deepseek-v4-flash";

    /** judge 读超时（秒，默认 120，与 AI 层同口径） */
    @Value("${holzyn.actor.evaluation.judge.timeout-read-seconds:120}")
    private long timeoutReadSeconds = 120;

    /** judge 建连超时（秒，默认 30） */
    @Value("${holzyn.actor.evaluation.judge.timeout-connect-seconds:30}")
    private long timeoutConnectSeconds = 30;

    /** judge 单次请求总时长上限（秒，默认 130 硬性兜底） */
    @Value("${holzyn.actor.evaluation.judge.timeout-request-seconds:130}")
    private long timeoutRequestSeconds = 130;

    /** judge 输出上限（token，默认 1024：五维评分 + 理由足够） */
    @Value("${holzyn.actor.evaluation.judge.max-output-tokens:1024}")
    private int maxOutputTokens = 1024;

    /** judge 温度（默认 0.0：评分必须稳定可复现，零随机） */
    @Value("${holzyn.actor.evaluation.judge.temperature:0.0}")
    private double temperature = 0.0;
}

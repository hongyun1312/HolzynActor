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
import com.holzyn.actor.shared.port.map.SandboxQueryPort;


/**
 * 场景路由热更新契约（P144）。
 *
 * <p><b>用途</b>：调试台「场景-模型路由」页——生效档位表预览（场景/类别/温度/长度/供应商 +
 * 来源标记 {@code runtime|scene|tier|default}）与运行时覆盖表的热更新
 * （内存态，重启还原 yml）。</p>
 *
 * <p><b>为什么是 JSON 而不是档位 record</b>：覆盖表的<b>形状就是「场景名 → 三个可空字段」的映射</b>，
 * 前端按场景 key 直接索引；换成 {@code List<Row>} 会让前端先建一次 Map。
 * 而生效档位表每行六个字段还会随路由策略增加（重试、超时、缓存开关）。
 * 两处都是「原样透出」比「钉字段」更贴近真实契约——与 {@link SandboxQueryPort} 同一条裁定。</p>
 *
 * <p><b>为什么写口也是 JSON</b>：三个写动作的返回都是「更新后的整张覆盖表」，
 * 调试页拿它直接替换本地状态。让每个动作各配一个返回 record，等于同一张表定义三遍。</p>
 */
@FrozenApi(since = "1.3.0", owner = "infra-ai", status = FrozenApi.Status.DRAFT,
        note = "P144；ops 调试台的场景路由页（生效表预览 + 运行时覆盖热更新）")
public interface SceneRoutingAdminPort {

    /**
     * 全场景生效档位表（JSON：{@code {enabled:bool, rows:[{scene,category,temperature,
     * maxTokens,providerId,source}]}}）。
     *
     * @return 生效表 JSON（永不为 {@code null}）
     */
    String effectiveJson();

    /**
     * 当前运行时覆盖表（JSON：{@code {场景名: {temperature,maxTokens,providerId}}}）。
     *
     * @return 覆盖表 JSON（无覆盖返回 {@code {}}，永不 {@code null}）
     */
    String overridesJson();

    /**
     * 设置一个场景的运行时覆盖（任一字段 {@code null}＝沿用类别/默认档位）。
     *
     * @param scene       场景码（非空；空白由实现抛运行时异常）
     *
     * @param temperature 采样温度（可空＝不改）
     *
     * @param maxTokens   输出上限（可空＝不改）
     *
     * @param providerId  供应商 ID（可空＝不改）
     *
     * @return 更新后的覆盖表 JSON（永不为 {@code null}）
     */
    String putOverrideJson(String scene, Double temperature, Integer maxTokens, Long providerId);

    /**
     * 移除一个场景的运行时覆盖（回到 yml / 类别 / 默认）。
     *
     * @param scene 场景码
     *
     * @return 更新后的覆盖表 JSON（永不为 {@code null}）
     */
    String removeOverrideJson(String scene);
}

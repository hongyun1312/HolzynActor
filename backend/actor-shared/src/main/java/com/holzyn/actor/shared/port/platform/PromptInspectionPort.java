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
import com.holzyn.actor.shared.port.PromptCatalog;
import com.holzyn.actor.shared.port.map.SandboxQueryPort;


/**
 * Prompt 工程自省契约（P137）。
 *
 * <p><b>它的内容</b>：调试台「Prompt 工程」页与「Prompt 巡检」页要的三样东西——
 * 场景规格注册表（版本/输出契约/温度/输出上限）、各场景运行指标（调用/token/缓存/合规率）、
 * 最近告警事件。这些都是 agent 的 prompt 领域在运行期攒下的自省数据，ops 只读展示。</p>
 *
 * <p><b>为什么与 {@link PromptMetricsPort} 分成两个</b>：那个是<b>写入面</b>
 * （infra-ai 网关每次调用后记账），本端口是<b>读取面</b>（调试台看账）。
 * 读写合一会让网关为了一个调试页的展示需求而拿到「读全量指标」的权限，
 * 也会让「谁在写指标」这件事变得不可审计（AGENTS §8.1.4 同一原则）。</p>
 *
 * <p><b>为什么指标与告警返回 JSON 文本</b>：这两块是「引擎自己定义的报表」——
 * 场景行的字段随指标演进（一致性抽样、缓存命中、降级次数…），而调试前端就是按
 * 报表字段名渲染的。钉成 record 等于每加一个指标都动契约；JSON 文本同时满足
 * 「契约保持窄」与「调用方原样透出」，与 {@link SandboxQueryPort} 同一条裁定。</p>
 *
 * <p><b>场景码从哪来</b>：{@link PromptCatalog#builtinCodes()} 是<b>模板</b>清单（DB 里有的），
 * 本端口给的是<b>规格</b>清单（代码里登记过的）。两者不等——模板可以没有规格
 * （走缺省温度/上限），规格也可以暂时没有模板正文。调试台两个都要，所以两个端口都要。</p>
 */
@FrozenApi(since = "1.3.0", owner = "agent", status = FrozenApi.Status.DRAFT,
        note = "P137；ops 调试台 Prompt 工程页与巡检页的只读自省面")
public interface PromptInspectionPort {

    /**
     * 全场景规格表（按场景码升序的 JSON 数组，每行含
     * {@code scene / version / contract / maxOutputTokens / temperature}）。
     *
     * @return 规格行 JSON 数组（无登记时返回 {@code []}，永不 {@code null}）
     */
    String specTableJson();

    /**
     * 该场景是否要求 JSON 输出契约（{@code SCHEMA_JSON}）。
     *
     * <p><b>为什么这个判断必须在契约里</b>：巡检要「按真实结构调一次」，请求体的
     * {@code jsonMode} 必须与生产一致；让 ops 自己读 {@code contract()} 再比枚举，
     * 等于把契约枚举的成员名抄进第二个构件——加一种契约时两处都要改。</p>
     *
     * @param code 场景码（可空）
     *
     * @return true=JSON 契约（未知场景按 false）
     */
    boolean isJsonContract(String code);

    /**
     * 该场景的采样温度（未知场景返回注册表缺省值）。
     *
     * @param code 场景码（可空）
     *
     * @return 温度
     */
    double temperatureOf(String code);

    /**
     * 该场景的输出上限（token；未知场景返回注册表缺省值）。
     *
     * @param code 场景码（可空）
     *
     * @return 输出上限 token 数
     */
    int maxOutputTokensOf(String code);

    /**
     * 各场景指标快照（JSON 数组：调用数 / token / 缓存命中 / 合规率 / 一致性抽样）。
     *
     * @return 统计行 JSON 数组（无数据返回 {@code []}，永不 {@code null}）
     */
    String metricsSnapshotJson();

    /**
     * 最近的合规/告警事件（新→旧，JSON 数组，每项含 {@code time / scene / type / message}）。
     *
     * @param limit 条数上限（{@code <=0} 由实现取缺省值）
     *
     * @return 事件 JSON 数组（永不为 {@code null}）
     */
    String recentAlertsJson(int limit);
}

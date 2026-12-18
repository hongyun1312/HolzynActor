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

import com.holzyn.actor.shared.dto.platform.PromptTemplateView;
import com.holzyn.actor.shared.dto.platform.ProviderConfigView;

import java.util.List;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 配置巡检契约（P132）。
 *
 * <p><b>谁提供</b>：{@code platform}（{@code actor_model_provider} / {@code actor_prompt_template} 的所有者）。
 * <b>谁消费</b>：{@code ops} 调试台的「配置查看」页（只读 + 脱敏）。</p>
 *
 * <p><b>为什么不把实体给调试台</b>：两张表的实体带 {@code api_key_cipher} 密文列与模板正文，
 * 直接把实体交出去等于让每个消费方自己决定「哪些列能下发」——脱敏规则一旦分叉，
 * 总有一处会把密文漏到响应体里。契约只暴露脱敏后的字段，<b>Key 列根本不在返回类型里</b>。</p>
 *
 * <p><b>为什么模板不带正文</b>：调试台只展示「有没有 system_message / 覆盖层级 / 正文长度」，
 * 把 101 条模板正文一次下发会把「配置查看」变成「模板导出」，且前端原本就不展示正文。</p>
 */
@FrozenApi(since = "1.2.0", owner = "platform", status = FrozenApi.Status.DRAFT,
        note = "P132；ops 调试台配置页不再直连设置域实体与仓储")
public interface ConfigInspectPort {

    /**
     * 模型 API 配置的脱敏列表（不含任何 Key 列）。
     *
     * @return 配置列表（无数据返回空列表）
     */
    List<ProviderConfigView> providers();

    /**
     * Prompt 模板的只读列表（不含模板正文）。
     *
     * @return 模板列表（无数据返回空列表）
     */
    List<PromptTemplateView> templates();
}

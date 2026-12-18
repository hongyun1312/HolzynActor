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
 * 常驻稳定前缀端口。
 *
 * <p>为什么网关需要它：仓库里有一批服务自己拼 messages（对话/记忆/环境/部分决策），
 * 它们把「契约 + 世界常识」塞在自己那条 user 消息里，而对话链路前面还排着几条 assistant 台词，
 * 于是可缓存前缀只剩开头那 200 token。网关是所有 AI 调用的唯一收口，
 * 在这里把「契约 + 常驻前缀」铸成第二条消息，全部场景的开头才逐字一致。</p>
 *
 * <p>只有一个方法：前缀的**内容**由 agent 域装配（人物名册 + 地点 + 民情常识，带 5 分钟缓存），
 * 网关只负责「取一次、放在 system 之后」。多一个方法就是把 agent 的装配策略冻进契约。</p>
 *
 * <p>允许返回 {@code null}/空串（未装配/项目为空/生成失败），语义是「本次只有契约段」。</p>
 */
@FrozenApi(since = "1.2.0", owner = "infra-ai", status = FrozenApi.Status.DRAFT)
public interface PromptPrefixPort {

    /**
     * 本世界的常驻前缀（人物名册 + 地点 + 民情常识），失败即空串。
     *
     * <p>同一游戏日里逐字相同——这正是缓存能跨场景复用的前提。</p>
     *
     * @param projectId 项目 ID（可空）
     *
     * @return 常驻前缀（无则 null 或空串）
     */
    String stablePrefix(Long projectId);
}

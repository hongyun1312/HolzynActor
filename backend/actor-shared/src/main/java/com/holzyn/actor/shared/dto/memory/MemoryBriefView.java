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

package com.holzyn.actor.shared.dto.memory;

import java.time.LocalDateTime;

/**
 * 摘要记忆投影（P12 的只读投影）。
 *
 * <p><b>谁提供</b>：memory（{@code actor_memory} 里 {@code type=semantic} 且
 * {@code context_json.subtype=summary} 的行）。<b>谁消费</b>：world（时间线把长期记忆画成
 * 「记忆里程碑」节点）。</p>
 *
 * <p><b>为什么由提供方筛「算不算摘要」</b>：摘要判定是
 * {@code type=semantic && contextJson.contains("\"subtype\":\"summary\"")} 这条<b>存量数据的
 * 内部约定</b>（历史行里还有 v1 形态）。让消费方各写一份字符串包含判断，等于把记忆表的编码
 * 细节复制到每个模块——一次格式迁移就要改 N 处，且改漏一处就是「节点静默消失」。</p>
 *
 * <p><b>为什么带 {@code createdAt} 而不是 gameSecond</b>：摘要行的真实时间列就是
 * {@code created_at}（记忆写入时刻），游戏时刻由消费方按世界时钟换算（时间线本来就这么做）。
 * 在契约里再存一份换算后的游戏秒，等于制造第二时间源。</p>
 *
 * @param id 记忆 ID
 *
 * @param characterId 归属角色 ID（{@code null}=项目级记忆，即「世界大事记」）
 *
 * @param content 摘要正文
 *
 * @param createdAt 写入时间（真实时间）
 */
public record MemoryBriefView(
        long id,
        Long characterId,
        String content,
        LocalDateTime createdAt
) {
}

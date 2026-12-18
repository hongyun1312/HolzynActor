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

package com.holzyn.actor.shared.port.world;

import com.holzyn.actor.shared.dto.world.WorldFrameSnapshot;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 世界帧只读契约（剩余次批；P41 的读取侧）。
 *
 * <p><b>谁提供</b>：{@code world} 插件（{@code actor_world_frame} 表 + 帧解析）。
 * <b>谁消费</b>：agent 的环境刺激（每小时复查「当前生效帧」与上一帧的差异）、
 * unity 的帧变更适配器（把上报的两份帧 JSON 交给刺激侧）。</p>
 *
 * <p><b>为什么是「当前生效帧」而不是「按 id 查帧」</b>：刺激侧要回答的问题是
 * 「NPC 现在身处什么环境」，答案只可能是 {@code status=active} 的那一帧；按 id 查是
 * 世界帧控制器（已在 world 构件内）的读法，不需要跨模块暴露。</p>
 *
 * <p><b>为什么返回解析后的快照而不是实体</b>：帧实体有 4 个 JSON 列，消费方要的是结构；
 * 让消费方自己解析等于把「四段 JSON 怎么合并」这条口径复制一份（迁移前
 * {@code EnvironmentStimulusService.parseFrame} 就是这么干的，两个解析点迟早分叉）。</p>
 *
 * <p><b>事务语义</b>：只读、不开事务。帧生成/归档的写入口仍只在本构件内。</p>
 */
@FrozenApi(since = "1.2.0", owner = "world", status = FrozenApi.Status.DRAFT,
        note = "P41 读侧；世界帧 diff 的刺激侧不再直连 ActorWorldFrame 实体与仓储")
public interface WorldFramePort {
    /**
     * 当前生效帧（{@code status=active}；同项目多条时取第一条）。
     *
     * @param projectId 项目 ID
     *
     * @return 帧快照；没有生效帧时 {@code null}
     */
    WorldFrameSnapshot activeFrame(long projectId);

    /**
     * 帧 JSON 文本 → 帧快照（容错：空/非法/非对象一律按空帧返回，不抛异常）。
     *
     * <p><b>为什么解析也放进端口</b>：JSON 结构（{@code weather}/{@code macro_events}/
     * {@code info_packages}/{@code environment_changes} 四段、字段别名、缺省兜底）是 world 的知识。
     * 消费方只拿到「两段帧 JSON」（unity 上报的旧/新天气）时若自己解析，就把这套字段口径复制了
     * 第二份——两份解析迟早分叉，而分叉的表现是「刺激漏发」而不是编译错误。</p>
     *
     * @param frameJson 帧 JSON 文本（可空）
     *
     * @param gameDay   帧所属游戏日（{@code null}=不关心，写进快照的 {@code gameDay}）
     *
     * @return 帧快照（永不 {@code null}）
     */
    WorldFrameSnapshot parseFrame(String frameJson, Long gameDay);
}

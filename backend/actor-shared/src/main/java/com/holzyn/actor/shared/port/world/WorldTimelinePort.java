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

import com.holzyn.actor.shared.dto.world.WorldEventView;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 世界时间线写入契约（剩余次批：沙盘/评估的「注入世界事件」不再直连 {@code TimelineService}）。
 *
 * <p><b>谁提供</b>：{@code world} 插件（{@code TimelineService} + 事件总线）。
 * <b>谁消费</b>：assistant 的世界干预（{@code op=event}）、evaluation 的测试运行（{@code intervene_event}）。</p>
 *
 * <p><b>为什么入参是四个具名字段而不是 {@code Map}</b>：迁移前两个调用方各自从
 * {@code Map<String,Object> params} 里抠 {@code content}/{@code kind}/{@code characterId}，
 * 键名写错只在运行期表现为「事件内容不能为空」的 400。具名参数把「有哪些字段」变成编译期事实，
 * 同时让契约签名不必出现 {@code Map}（§8.1.9 契约禁则）。</p>
 *
 * <p><b>为什么返回 {@code WorldEventView} 而不是视图 Map</b>：调用方要的只有事件 id
 * （回显「事件 #12 已注入」）。返回事件视图既满足了 id，也让「注入后的事件长什么样」
 * 与事件总线其它出口同源——不必再维护一份「手动事件视图」的字段拼装。</p>
 *
 * <p><b>事务边界</b>：实现<b>自带事务</b>（{@code TimelineService#createEvent} 本就是
 * {@code @Transactional} 的写入入口）；本端口不要求调用方开事务，也不参与调用方事务
 * ——「注入事件」是独立意图，不该与干预请求的其它步骤同生共死。</p>
 */
@FrozenApi(since = "1.2.0", owner = "world", status = FrozenApi.Status.DRAFT,
        note = "沙盘/评估的手动事件注入收口到 world 的时间线写入口")
public interface WorldTimelinePort {

    /**
     * 手动新增世界事件（{@code source=manual}，落库 + 广播 + 幂等由事件总线负责）。
     *
     * @param projectId 项目 ID
     *
     * @param title 标题（可空）
     *
     * @param content 事件内容（必填，空白时实现抛 {@code BizException(400)}）
     *
     * @param kind 事件类别（可空=实现按 {@code manual} 归一）
     *
     * @param characterId 关联角色 ID（可空=世界级事件）
     *
     * @return 新增的事件视图；实现无法回读时为 {@code null}（调用方按「已注入但无 id」降级）
     */
    WorldEventView createManualEvent(long projectId, String title, String content, String kind, Long characterId);
}

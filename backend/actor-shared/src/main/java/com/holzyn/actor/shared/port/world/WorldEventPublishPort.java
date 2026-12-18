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

import com.holzyn.actor.shared.dto.world.WorldEventCommand;
import com.holzyn.actor.shared.dto.world.WorldEventView;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 世界事件总线的完整契约（P08 的写侧 + P43 的订阅侧）。
 *
 * <p><b>谁提供</b>：{@code world} 插件（{@code WorldEventBus} + {@code ActorEvent} 表）。
 * <b>谁消费</b>：unity（环境上报产生的「天气变化」事件）、world 自身的引擎派生事件
 * （事实/宏观/天气/世界帧/编年史/演化归档）、后续 agent/growth 的派生事件。</p>
 *
 * <p><b>为什么和 {@link EventLogPort} 分成两个端口</b>：{@code EventLogPort} 是<b>只读</b>
 * （记忆检索「最近参与事件」），本端口是<b>唯一写入口</b>（事件表的 append）。读写合一会让
 * 只读消费者（memory）在依赖图里看起来有权写事件——这正是 §8.1.4「单一写入口」要避免的。
 * 两者由同一个 world 实现提供，但契约上必须分开，否则「谁写事件」这一事实就不可审计。</p>
 *
 * <p><b>为什么订阅也挂在写入端口上</b>：订阅方要的是「刚写进去的这条」。拆成独立端口会让
 * 「谁有权订阅」和「谁有权写」变成两套审批，而实际上订阅只是写入的副作用回调——同一个实现、
 * 同一条总线上的一进一出，放一起才说得清「事件总线就这一个入口」。</p>
 *
 * <p><b>事务语义</b>：{@link #publish} <b>不开事务</b>（§5.4 T2）。实现必须在调用方已有事务内参与，
 * 或自行以短事务落库；调用方不得假设「返回即已提交」。事件总线的后续通知（
 * {@code publishAfterCommit}）由实现内部处理，契约不暴露事务钩子。</p>
 *
 * <p><b>异常语义</b>：写库失败抛运行时异常；调用方若把「事件写入」当可降级副作用，
 * 自行 try/catch 并记日志（unity 环境上报即如此：push 失败不影响天气已生效）。
 * 订阅回调抛异常由实现捕获，<b>不影响</b>发布本身与其它订阅方。</p>
 */
@FrozenApi(since = "1.2.0", owner = "world", status = FrozenApi.Status.DRAFT,
        note = "P42 写侧（返回快照）+ P43 订阅侧；与只读的 EventLogPort 分离以守住单一写入口")
public interface WorldEventPublishPort {

    /**
     * 追加一条世界事件，并返回落库后的快照。
     *
     * <p>发布开关关闭（{@code events-enabled=false}）时返回 {@code null}：调用方若要求
     * 「事件必须持久化」，走自己的直写兜底（编年史手动事件与演化归档都是这么做的）。</p>
     *
     * @param userId 归属用户 ID（可为 {@code null}，仅透传给用量归属）
     *
     * @param projectId 项目 ID
     *
     * @param command 事件内容（见 {@link WorldEventCommand}）
     *
     * @return 落库后的事件快照；开关关闭或入参非法时 {@code null}
     */
    WorldEventView publish(Long userId, long projectId, WorldEventCommand command);

    /**
     * 注册事件订阅者（旁路消费；发布后回调，重复注册按实现语义去重）。
     *
     * @param listener 订阅者
     */
    void subscribe(WorldEventListener listener);

    /**
 * 手动新增一条世界事件，并返回<b>面向界面的视图 JSON</b>（补）。
     *
     * <p><b>为什么返回 JSON 文本而不是 {@link WorldEventView} 或 {@code Map}</b>：手动事件的响应体
     * 是「时间线行」的展示口径——比 {@link WorldEventView} 多一个 {@code characterName}
     * （前端直接显示人名，不让前端再查一次），字段还随运维口径演进。把它固化成 record 会让每加一个
     * 展示字段都动契约；{@code Map} 在契约层被禁（§5.2）。JSON 文本同时满足「契约保持窄」
     * 与「调用方原样透出给前端」，与 {@code WorldAdvancePort} 同一条裁定。</p>
     *
     * <p><b>为什么不复用 {@link #publish}</b>：手动事件必须<b>持久化</b>——发布开关关闭时
     * {@code publish} 返回 {@code null}，直写兜底与字段归一（kind 白名单、title 截断）都在时间线服务里。
     * 让沙盘自己走 {@code publish} 再补兜底，等于把那条规则抄第二份。</p>
     *
     * @param userId 归属用户 ID（非空）
     *
     * @param projectId 项目 ID
     *
     * @param kind 事件类型（可空=按 {@code manual}）
     *
     * @param title 标题（可空）
     *
     * @param content 正文（非空；空白由实现抛业务异常）
     *
     * @param characterId 关联角色 ID（可空）
     *
     * @return 事件视图 JSON（非空）
     */
    String appendManualEventJson(long userId, long projectId, String kind, String title,
                                 String content, Long characterId);
}

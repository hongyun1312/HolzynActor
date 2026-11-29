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

package com.holzyn.actor.shared.event;

import com.holzyn.actor.shared.contract.FrozenApi;


/**
 * 域事件信封（设计文档 §5.2；15 个 record 覆盖 E01–E14，其中 E11 是一条「成败对照」）。
 *
 * <p><b>信封只承诺两件事</b>：这事件属于哪个世界（{@code projectId}）、发生在哪个世界时刻
 * （{@code gameSecond}）。其余字段各自定义——因为「移动」和「死亡」没有共同的载荷形状，
 * 硬造一个 {@code payload: Map} 只会让订阅方重新做类型判断（那正是现状 {@code EventSpec} 的问题）。</p>
 *
 * <p><b>容器级事件</b>（{@link PluginLoaded} / {@link PluginFailed}）不属于任何世界：
 * {@code projectId() = }{@link #CONTAINER_SCOPE}，{@code gameSecond() = 0}。
 * 用哨兵值而不是 {@code Optional<Long>}：事件每毫秒都可能产生，装箱与判断不值得；
 * 但哨兵必须有唯一来源，就是下面这个常量。</p>
 *
 * <p><b>陪伴域事件的时间基准是真实时间</b>：{@link CompanionMessageRecorded} 与
 * {@link CompanionStateChanged} 可能发生在完全没有世界的地方（陪伴空间），此时
 * {@code projectId() = }{@link #CONTAINER_SCOPE}、{@code gameSecond() = 0}，时间以各自的
 * {@code atEpochMilli} 为准；角色入场到某个世界后，{@code projectId} 填那个世界、
 * {@code gameSecond} 填事件发生时的世界秒。两个时间源同时存在不是冗余：睡眠、心情回归、
 * 主动间隔按真实时间算，而"这件事发生在世界第几天"只有世界秒能回答。</p>
 */
@FrozenApi(since = "1.2.0", owner = "runtime", status = FrozenApi.Status.DRAFT,
        note = "全集 sealed；新增事件 = 改 permits 列表 + 订阅方，编译期强制")
public sealed interface DomainEvent {

    /** 容器级事件的 {@code projectId} 哨兵（不属于任何世界）。 */
    long CONTAINER_SCOPE = 0L;

    /**
     * 该事件所属世界。
     *
     * @return 项目 ID；容器级事件为 {@link #CONTAINER_SCOPE}
     */
    long projectId();

    /**
     * 该事件发生时的世界时刻。
     *
     * @return 游戏秒；容器级事件为 0
     */
    long gameSecond();

    /**
     * 事件类型名（默认取 record 简单类名，订阅方日志与过滤用）。
     *
     * @return 类型名，如 {@code CharacterMoved}
     */
    default String type() {
        return getClass().getSimpleName();
    }

    /**
     * E01 角色移动（替代 {@code WorldSandboxStateService.onNpcMoved} 的同步回调）。
     *
     * @param projectId 项目 ID
     * @param gameSecond 发生时刻
     * @param characterRef 角色引用
     * @param fromX 起点 X（沙盘格）
     * @param fromZ 起点 Z（沙盘格）
     * @param toX 终点 X（沙盘格）
     * @param toZ 终点 Z（沙盘格）
     * @param reason 移动原因（{@code plan} / {@code flee} / {@code follow} …）
     */
    record CharacterMoved(long projectId, long gameSecond, String characterRef,
                          double fromX, double fromZ, double toX, double toZ, String reason)
            implements DomainEvent {
    }

    /**
     * E02 活动变更（替代 {@code NpcActivityStateService.setActivity} 的旁路调用）。
     *
     * @param projectId 项目 ID
     * @param gameSecond 发生时刻
     * @param characterRef 角色引用
     * @param activity 新活动
     * @param previousActivity 旧活动（首次进入为 null）
     */
    record ActivityChanged(long projectId, long gameSecond, String characterRef,
                           String activity, String previousActivity) implements DomainEvent {
    }

    /**
     * E03 世界事实被确认（替代事实写入后的跨模块连锁调用）。
     *
     * @param projectId 项目 ID
     * @param gameSecond 发生时刻
     * @param subject 主事者（{@code npc:12} / {@code place:3} …）
     * @param predicate 谓词（{@code owns} / {@code located_at} …）
     * @param value 值
     * @param authority 事实权威级别（谁的陈述）
     */
    record WorldFactAsserted(long projectId, long gameSecond, String subject,
                             String predicate, String value, String authority) implements DomainEvent {
    }

    /**
     * E04 记忆已写入（触发 agent 的注意力/反思链）。
     *
     * <p><b>为什么分量叫 {@code memoryType} 而不是 {@code type}</b>（R4a-A4 实测踩到）：
     * record 分量的访问器会把 {@link DomainEvent#type()}（信封方法）<b>遮蔽</b>——
     * {@code MemoryRecorded.type()} 会返回「记忆类型 episodic」而不是「事件名 MemoryRecorded」，
     * 于是总线计数、账本行的事件类型、去重键全部被写成 {@code episodic}。分量改名是唯一
     * 从编译期就能消灭这类遮蔽的做法；{@code DomainEventEnvelopeTest} 逐 record 守着这条。</p>
     *
     * @param projectId 项目 ID
     * @param gameSecond 发生时刻
     * @param characterRef 记忆归属角色
     * @param memoryId 记忆 ID
     * @param importance 重要度
     * @param memoryType 记忆类型（{@code episodic} / {@code semantic} / …）
     */
    record MemoryRecorded(long projectId, long gameSecond, String characterRef,
                          long memoryId, int importance, String memoryType) implements DomainEvent {
    }

    /**
     * E05 一轮对话结束（替代对话结束后的跨模块回写）。
     *
     * @param projectId 项目 ID
     * @param gameSecond 发生时刻
     * @param conversationId 会话 ID
     * @param speakerRef 最后发言者
     * @param turnIndex 轮次序号（会话内自增）
     * @param group 是否群聊
     */
    record DialogueTurnCompleted(long projectId, long gameSecond, long conversationId,
                                 String speakerRef, int turnIndex, boolean group) implements DomainEvent {
    }

    /**
     * E06 角色死亡（替代 {@code executeDeath} 的跨模块同步调用）。
     *
     * @param projectId 项目 ID
     * @param gameSecond 发生时刻
     * @param characterRef 角色引用
     * @param cause 死因
     */
    record NpcDied(long projectId, long gameSecond, String characterRef, String cause)
            implements DomainEvent {
    }

    /**
     * E07 婚姻关系变更（替代婚姻边变更后的跨模块同步）。
     *
     * @param projectId 项目 ID
     * @param gameSecond 发生时刻
     * @param characterRefA 一方
     * @param characterRefB 另一方
     * @param married true=结为夫妻，false=解除
     */
    record MarriageChanged(long projectId, long gameSecond, String characterRefA,
                           String characterRefB, boolean married) implements DomainEvent {
    }

    /**
     * E08 物品转移（替代交易/赠予后的事实连锁）。
     *
     * @param projectId 项目 ID
     * @param gameSecond 发生时刻
     * @param itemKey 物品键
     * @param quantity 数量
     * @param fromRef 来源持有者
     * @param toRef 目标持有者
     * @param reason 原因（{@code trade} / {@code gift} / {@code loot} …）
     */
    record ItemTransferred(long projectId, long gameSecond, String itemKey, int quantity,
                           String fromRef, String toRef, String reason) implements DomainEvent {
    }

    /**
     * E09 跨日（当日结束、新一日开始）。
     *
     * @param projectId 项目 ID
     * @param gameSecond 发生时刻（新一日 00:00）
     * @param day 新的一日的日序号
     */
    record DayAdvanced(long projectId, long gameSecond, long day) implements DomainEvent {
    }

    /**
     * E10 决策缺失（世界该转却没转，留痕给 ops）。
     *
     * @param projectId 项目 ID
     * @param gameSecond 发生时刻
     * @param characterRef 该做决策的角色
     * @param scene 决策场景
     * @param reason 缺失原因（{@code ai-disabled} / {@code gate-blocked} / {@code timeout} …）
     */
    record DecisionMissing(long projectId, long gameSecond, String characterRef,
                           String scene, String reason) implements DomainEvent {
    }

    /**
     * E11a 插件装载成功（容器级）。
     *
     * @param pluginId 插件构件 ID
     * @param version 插件版本
     */
    record PluginLoaded(String pluginId, String version) implements DomainEvent {

        @Override
        public long projectId() {
            return CONTAINER_SCOPE;
        }

        @Override
        public long gameSecond() {
            return 0L;
        }
    }

    /**
     * E11b 插件装载失败（容器级；fail-closed 必须留痕）。
     *
     * @param pluginId 插件构件 ID
     * @param error 失败原因
     */
    record PluginFailed(String pluginId, String error) implements DomainEvent {

        @Override
        public long projectId() {
            return CONTAINER_SCOPE;
        }

        @Override
        public long gameSecond() {
            return 0L;
        }
    }

    /**
     * E12 世界时间被重定基（替代 {@code alignWorldTimeSeconds} 后各模块自行清缓存）。
     *
     * @param projectId 项目 ID
     * @param gameSecond 重定基后的世界时刻
     * @param previousGameSecond 重定基前的世界时刻
     * @param reason 原因（{@code align} / {@code fast-forward} / {@code restore} …）
     */
    record WorldTimeRebased(long projectId, long gameSecond, long previousGameSecond, String reason)
            implements DomainEvent {
    }

    /**
     * E13 陪伴消息已落库（用户发的或她发的，两个方向都发）。
     *
     * <p><b>为什么两个方向共用一个事件</b>：订阅方要的是同一件事——「这一刻对话推进了一格」。
     * 记忆侧据此判断是否该沉淀、列表侧据此更新未读、主动性据此重置"刚聊过"的静默计时。
     * 拆成两个事件会让这三处都必须写两遍相同的逻辑，而它们对方向的唯一需求就是
     * {@link #fromUser()} 这一个布尔。</p>
     *
     * @param projectId 所属世界；陪伴空间的角色为 {@link #CONTAINER_SCOPE}
     * @param gameSecond 事件发生时的世界秒；陪伴空间为 0
     * @param companionId 陪伴角色 ID
     * @param threadId 对话线程 ID（线程按本地日切分，跨日即换线程）
     * @param messageId 消息 ID
     * @param fromUser true=用户发给她，false=她发出去
     * @param proactive 是否由她主动发起（仅 {@code fromUser=false} 时有意义）
     * @param atEpochMilli 发生时刻（真实时间，Unix 毫秒）
     */
    record CompanionMessageRecorded(long projectId, long gameSecond, long companionId, long threadId,
                                    long messageId, boolean fromUser, boolean proactive, long atEpochMilli)
            implements DomainEvent {
    }

    /**
     * E14 陪伴角色状态变化（心情/作息/日记，合并成一条低频事件）。
     *
     * <p><b>为什么三种变化只有一个事件</b>：它们的变化源相同（个人层节拍），消费方也相同
     * （界面状态条、通知中心），且都只需要"变了"这个事实加上一句可展示的摘要。分成三个事件会让
     * 订阅方在同一个节拍里被唤醒三次，而每次读到的都是同一份状态快照。</p>
     *
     * @param projectId 所属世界；陪伴空间的角色为 {@link #CONTAINER_SCOPE}
     * @param gameSecond 事件发生时的世界秒；陪伴空间为 0
     * @param companionId 陪伴角色 ID
     * @param phase 变化后的作息相位落库值（如 {@code asleep}）
     * @param mood 变化后的心情基调 0–100
     * @param summary 一句话摘要（界面直接展示，如「写完今天的日记，心情好了点」）
     * @param atEpochMilli 发生时刻（真实时间，Unix 毫秒）
     */
    record CompanionStateChanged(long projectId, long gameSecond, long companionId, String phase,
                                 int mood, String summary, long atEpochMilli) implements DomainEvent {
    }
}

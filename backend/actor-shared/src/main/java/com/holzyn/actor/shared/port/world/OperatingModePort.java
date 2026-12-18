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

import com.holzyn.actor.shared.contract.FrozenApi;
import com.holzyn.actor.shared.dto.world.ModeView;
import com.holzyn.actor.shared.util.ModeCapabilityState;
import com.holzyn.actor.shared.util.OperatingMode;

/**
 * 项目运行模式的读写入口（P168）。
 *
 * <p><b>为什么必须只有一个入口</b>：模式是「跑不跑、按哪个时钟跑、往哪里写」的判定依据，被世界推进闸门、
 * 接口鉴权、前端菜单三处同时消费。任何一处自己拼「模式大概是什么」（读两个开关、猜一个默认值），
 * 都会在另两处产生不一致——历史事故里最贵的一种就是这个：一半组件看引擎时钟、一半看流动时钟，
 * 恢复基线后两边差了约 120 游戏日。因此本接口只有一条规则：<b>模式只能从这里读</b>。</p>
 *
 * <p><b>读写分离的边界</b>：{@link #modeOf(long)} 与 {@link #viewOf(long)} 是<b>纯读</b>，
 * 不写库、不改开关、不发事件；只有 {@link #switchMode} 与 {@link #refreshCustomized} 会写。
 * 读路径若带副作用，任何一次列表刷新都会变成一次模式切换的竞争者。</p>
 *
 * <p><b>为什么 {@link #capabilityOf} 返回三态而不是布尔</b>：能力矩阵里有「先切模式才可用」这一类
 * （世界模式下想深度对谈、聊天模式下想看世界事件）。折成布尔只能表达「能用 / 不能用」，
 * 于是前端要么把入口藏掉（用户不知道切一下就能用），要么放出去等后端拒绝（点了才发现）。
 * 三态让拒绝原因可展示、可解释、可预期。</p>
 */
@FrozenApi(since = "1.2.0", owner = "world", status = FrozenApi.Status.DRAFT,
        note = "写入口唯一；{@code source} 只用于审计，不参与判定")
public interface OperatingModePort {

    /**
     * 读取项目当前的运行模式。
     *
     * <p>缺行（历史项目、尚未迁移）按世界模式返回，<b>不抛异常</b>：模式是每个请求都要读的热路径，
     * 让它因为「一行数据还没补」而失败，等于把所有旧项目变成故障。</p>
     *
     * @param projectId 项目 ID
     *
     * @return 当前模式（非空）
     */
    OperatingMode modeOf(long projectId);

    /**
     * 读取模式视图（模式 + 自定义标记 + 能力 + 偏离项）。
     *
     * <p>纯读：{@code customized} 与 {@code deviations} 在每次读取时重新比对底层开关得出，
     * 不依赖库里的缓存列是否最新。读多写少，比对成本可忽略——但换来的是「用户手动改了开关，
     * 下一次刷新就能看到自定义角标」，不需要谁记得去同步一个标记。</p>
     *
     * @param projectId 项目 ID
     *
     * @return 模式视图（非空）
     */
    ModeView viewOf(long projectId);

    /**
     * 切换模式，并按目标模式写入整组底层开关。
     *
     * <p>写入是<b>一次事务内的纯库写</b>（无 AI 调用）。失败时整组不生效：模式与开关必须同生共死，
     * 半切换的状态（模式已改、开关没写）会让闸门与 UI 各说一套。</p>
     *
     * @param projectId 项目 ID
     *
     * @param target 目标模式
     *
     * @param source 触发来源，用于审计与徽标：{@code manual}（用户在切换器上点）/ {@code page}
     *        （页面入口引导切换，如从世界页点「对谈」）/ {@code system}（迁移、恢复、初始化）
     *
     * @param confirmThaw 是否已确认「解冻世界」。从聊天模式切回世界模式时，世界从冻结恢复运行是
     *        一次用户可感知的状态变化，必须显式确认；本参数为 {@code false} 时实现应<b>拒绝</b>
     *        而不是默默解冻（历史上「点了一下对谈，世界就停了却没人知道」正是无声状态变化造成的）。
     *        切换到聊天模式时该参数无意义
     *
     * @return 切换后的模式视图（非空）
     */
    ModeView switchMode(long projectId, OperatingMode target, String source, boolean confirmThaw);

    /**
     * 重新比对底层开关并把 {@code customized} 落库（读路径不写库，写路径只做这一件事）。
     *
     * <p>存在的理由只有一个：让「列表/看板」这类不便逐项比对的查询能读到一个已算好的标记。
     * 单个项目的读取请用 {@link #viewOf(long)}，它自己会算——不要为了拿标记而先调本方法，
     * 那会让一次 GET 变成一次写。</p>
     *
     * @param projectId 项目 ID
     *
     * @return 重算后的模式视图（非空）
     */
    ModeView refreshCustomized(long projectId);

    /**
     * 判断某项能力在当前模式下是否可用。
     *
     * <p>这是<b>唯一</b>的能力判定入口：前端菜单、后端鉴权、验收脚本都读它，不各自维护一份矩阵。
     * 未知能力词抛 {@link IllegalArgumentException}——「词写错」与「能力不可用」是两种完全不同的故障，
     * 静默返回 {@link ModeCapabilityState#UNAVAILABLE} 会让前者永远查不出来。</p>
     *
     * @param projectId 项目 ID
     *
     * @param capability 能力标识，取值见 {@link com.holzyn.actor.shared.util.ModeCapabilities}
     *
     * @return 三态可用性（非空）
     *
     * @throws IllegalArgumentException 能力词未知
     */
    ModeCapabilityState capabilityOf(long projectId, String capability);
}

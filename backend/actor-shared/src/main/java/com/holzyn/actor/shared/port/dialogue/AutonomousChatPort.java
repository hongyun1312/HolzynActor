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

package com.holzyn.actor.shared.port.dialogue;

import com.holzyn.actor.shared.contract.FrozenApi;
import com.holzyn.actor.shared.dto.project.ProjectView;


/**
 * 自主群聊测试驱动契约（P139）。
 *
 * <p><b>它的内容</b>：评估台「干预驱动」里的 {@code trigger_chat}——按地点拉起一场群聊剧集，
 * 以及状态面板上的「进行中剧集数」。剧集调度（谁该开口、概率、并发上限）全在 agent 的
 * {@code AutonomousChatService} 里；评估台只负责<b>按一下</b>与<b>看一眼</b>。</p>
 *
 * <p><b>为什么返回值是 JSON 而不是 record</b>：{@code triggerEpisodeForTest} 的返回是
 * 「这一按发生了什么」的运行期说明（是否触发、剧集 ID、参与者、被拒原因、跳过的地点），
 * 字段随调度策略演进，且评估台把它整个塞进 {@code result_json} 落盘。
 * 钉死字段等于把调度策略的内部形状变成契约。</p>
 *
 * <p><b>为什么测试驱动也进契约</b>：它带 {@code test-enabled} 门禁（P120），
 * 门禁在调用方；让 ops 直接注入 agent 的服务来「按一下」，等于把「谁有权拉起剧集」
 * 从门禁挪到了字段可见性上。</p>
 */
@FrozenApi(since = "1.3.0", owner = "agent", status = FrozenApi.Status.DRAFT,
        note = "P139；ops 评估台的 trigger_chat 干预与进行中剧集计数")
public interface AutonomousChatPort {

    /**
     * 当前进行中的群聊剧集数（状态面板「群聊活跃」）。
     *
     * @return 剧集数（&gt;=0）
     */
    int runningEpisodeCount();

    /**
     * 按地点拉起一场群聊剧集（测试驱动；{@code test-enabled} 门禁由调用方先行断言）。
     *
     * <p><b>事务语义</b>：本方法可能触发 AI 调用，<b>不得</b>在调用方事务内使用；
     * 实现自身不开事务（AGENTS §8.1.1 / §5.4 T2）。</p>
     *
     * @param projectId    项目 ID
     *
     * @param userId       发起用户 ID（用量归属）
     *
     * @param locationId   地点 ID（可空：按名称匹配）
     *
     * @param locationName 地点名（可空：按当前位置兜底）
     *
     * @return 运行期说明 JSON（永不为 {@code null}）
     */
    String triggerEpisodeJson(long projectId, long userId, Long locationId, String locationName);

    /**
     * 平时概率闲聊（P2b；WorldEngine 每游戏小时调用，实现内部按概率/时段/人数过滤）。
     *
     * @param project 项目视图（含 ID/用户）
     *
     * @param hour 当前游戏小时（自纪元起）
     */
    void triggerProbabilityAsync(ProjectView project, long hour);
}

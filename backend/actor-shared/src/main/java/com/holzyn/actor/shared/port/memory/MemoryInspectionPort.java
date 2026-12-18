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

package com.holzyn.actor.shared.port.memory;

import com.holzyn.actor.shared.dto.memory.MemoryEvidenceView;

import java.util.List;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 记忆自省契约（P143）。
 *
 * <p><b>与 {@link MemoryQueryPort} 的分工</b>：那个是<b>运行时读取</b>——对话/决策要
 * 「按当前话题取几条记忆注入提示词」，口径是相关性；本端口是<b>调试台自省</b>——
 * 要「这个角色记住了什么、治理健康度如何、核心块长什么样」，口径是<b>完整性</b>
 * 与<b>可解释性</b>（含 L1 工作记忆、L3 核心块、归档/版本链统计）。</p>
 *
 * <p><b>为什么健康度与核心块返回 JSON 文本</b>：两者都是「报表」——
 * 健康度有三个分组（归档/版本链/分层）十几个计数，核心块是「若干块 + 每块正文 + 版本」；
 * 它们的形状由记忆治理的设计决定，且调试前端整块渲染。逐字段钉进契约
 * 会把「治理指标怎么算」变成公共 API，而这件事的权威在记忆模块。</p>
 *
 * <p><b>为什么要给跨项目读法</b>：漂移度量页允许不选项目（「全库反思里有多少条自相矛盾」），
 * 这是<b>唯一</b>合法的跨项目记忆读口，且只用于统计；因此它的返回是
 * {@link MemoryEvidenceView}（不含项目 ID），调用方拿不到「属于哪个世界」。</p>
 */
@FrozenApi(since = "1.3.0", owner = "memory", status = FrozenApi.Status.DRAFT,
        note = "P143；ops 调试台的记忆自省面（健康度/核心块/长期与工作记忆/跨项目统计）")
public interface MemoryInspectionPort {

    /**
     * 记忆治理健康度（JSON：归档量 / 版本链数 / 分层计数）。
     *
     * @param projectId   项目 ID（可空＝全库，调试页未选项目时）
     *
     * @param characterId 角色 ID（可空＝项目级）
     *
     * @return 健康度 JSON（永不为 {@code null}）
     */
    String healthJson(Long projectId, Long characterId);

    /**
     * 指定类型（{@code reflection} / {@code episodic} …）的记忆行，含创建与最近回想时刻。
     *
     * <p><b>为什么需要它</b>：漂移度量的「矛盾率」要数反思记忆里含矛盾关键词的比例；
     * 记忆衰减度的「真实数据层」要比较「事件时间年龄」与「有效年龄（到上次访问）」。
     * 两者都读 {@code createdAt}/{@code lastAccessAt}，这正是 {@link MemoryEvidenceView} 的字段。</p>
     *
     * @param projectId   项目 ID（可空＝全库）
     *
     * @param characterId 角色 ID（可空＝不限角色）
     *
     * @param type        记忆类型（{@code null}/空白＝不限类型）
     *
     * @return 记忆行列表（按 ID 升序；可能为空，永不 {@code null}）
     */
    List<MemoryEvidenceView> memoriesOfType(Long projectId, Long characterId, String type);

    /**
     * 项目级记忆行（数量上限由实现钳制；漂移/衰减度量的真实数据层用）。
     *
     * @param projectId 项目 ID
     *
     * @param limit     条数上限（{@code <=0} 由实现取缺省值）
     *
     * @return 记忆行列表（按 ID 倒序；可能为空，永不 {@code null}）
     */
    List<MemoryEvidenceView> projectMemories(long projectId, int limit);

    /**
     * 核心记忆块详情（JSON：各块 key/name/content/version/更新时间）。
     *
     * @param projectId    项目 ID
     *
     * @param characterRef 角色引用（{@code npc:{id}}）
     *
     * @return 核心块 JSON（永不为 {@code null}）
     */
    String coreDetailJson(long projectId, String characterRef);

    /**
     * L2 长期记忆一页（JSON：{total, list:[...]}，字段与记忆页表格一致）。
     *
     * <p><b>为什么是 JSON 而不是 {@code List<MemoryEntryView>}</b>：调试页要的是
     * 与「记忆管理」页同一份行结构（含来源决策、归档原因等列），
     * 那是 {@code MemoryVO} 的展示口径而不是运行时读取口径。</p>
     *
     * @param projectId    项目 ID
     *
     * @param characterRef 角色引用
     *
     * @param page         页码（从 1 起）
     *
     * @param size         每页条数
     *
     * @return 分页 JSON（永不为 {@code null}）
     */
    String longTermPageJson(long projectId, String characterRef, int page, int size);

    /**
     * L1 工作记忆（JSON 数组；任务槽/感知槽/上下文槽）。
     *
     * @param projectId    项目 ID
     *
     * @param characterRef 角色引用
     *
     * @param limit        条数上限（{@code <=0} 由实现取缺省值）
     *
     * @return 工作记忆 JSON 数组（可能为空数组，永不 {@code null}）
     */
    String workingJson(long projectId, String characterRef, int limit);
}

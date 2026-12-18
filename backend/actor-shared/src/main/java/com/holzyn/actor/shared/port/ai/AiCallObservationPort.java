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

package com.holzyn.actor.shared.port.ai;

import com.holzyn.actor.shared.dto.ai.AiCallLogBrief;
import com.holzyn.actor.shared.dto.ai.AiCallSampleView;
import com.holzyn.actor.shared.dto.ai.AiCallStepView;

import java.time.LocalDateTime;
import java.util.List;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * AI 调用观测契约（P131）。
 *
 * <p><b>谁提供</b>：{@code ops}（{@code actor_ai_call_log} 的聚合与调试查询）。
 * <b>谁消费</b>：{@code platform} 的助手观测工具（「解释某次决策」「AI 调用统计」两类问答）。</p>
 *
 * <p><b>为什么决策链路返回 JSON 文本</b>：链路详情/列表的载荷是<b>调试前端与助手共用的展示形状</b>
 * （{@code steps[].stepType / tokenIn / content …}），字段随调试口径演进。冻结成 record 等于把调试台
 * 的视图模型钉进契约；而 {@code Map} 在契约层被禁。JSON 文本让「形状的唯一定义」留在提供方，
 * 消费方只做透传与只读聚合（与 P38/P40/P56 同一条裁定）。</p>
 *
 * <p><b>为什么日志明细用 DTO</b>：助手的窗口统计只需要六个标量（场景/状态/token 进出行/耗时/错误），
 * 且要做求和与分组——给它 JSON 等于让它再解析一遍；给它实体等于把 JPA 映射搬进契约。</p>
 */
@FrozenApi(since = "1.2.0", owner = "ops", status = FrozenApi.Status.DRAFT,
        note = "P131；助手观测不再直连 DebugTraceService / ActorAiCallLogRepository")
public interface AiCallObservationPort {

    /**
     * 单条决策链路详情（按 trace_id 直查）。
     *
     * @param traceId 决策链路 ID
     *
     * @return JSON：{@code {"traceId":..., "steps":[...]}}；不存在时 {@code steps} 为空数组
     */
    String traceDetail(String traceId);

    /**
     * 某角色最近的决策链路列表。
     *
     * @param characterId 角色 ID
     *
     * @param limit 条数上限（{@code <=0} 用实现默认值）
     *
     * @return JSON：{@code {"items":[...]}}
     */
    String characterTraces(long characterId, int limit);

    /**
     * 某项目最近的决策链路列表。
     *
     * @param projectId 项目 ID
     *
     * @param limit 条数上限（{@code <=0} 用实现默认值）
     *
     * @return JSON：{@code {"items":[...]}}
     */
    String projectTraceList(long projectId, int limit);

    /**
     * 某项目自 {@code from} 起的 AI 调用明细（窗口统计用；只返回六个标量列）。
     *
     * @param projectId 项目 ID
     *
     * @param from 起始时刻（含）
     *
     * @return 明细列表（无数据返回空列表）
     */
    List<AiCallLogBrief> logsOf(long projectId, LocalDateTime from);

    /**
 * 最近若干条指定环节类型的追踪行（按 ID 倒序； 新增）。
     *
     * <p><b>为什么需要按 {@code stepType} 回查</b>：主动记忆检索的冷却判定要问「上一次 need=true 的
     * 探针是什么时候写的」。进程内冷却表重启即空，只能靠持久化的探针行兜底；而探针行落在调用追踪表里
     * （{@code step_type=proactive_retrieval}）。让调用方自己去翻整张表，等于把追踪表的编码约定外泄。</p>
     *
     * @param projectId 项目 ID
     *
     * @param stepType 环节类型（{@code proactive_retrieval} 等）
     *
     * @param limit 最多返回条数（{@code <=0} 按实现默认值）
     *
     * @return 追踪行摘要（按写入顺序倒序；无记录为空列表，永不 {@code null}）
     */
    List<AiCallStepView> recentSteps(long projectId, String stepType, int limit);

    /**
 * 最近若干条「真实成功、带题面」的指定场景调用（取样用； 新增）。
     *
     * <p><b>为什么需要按场景取样</b>：判定层的 A/B 评估要拿真实发生过的情况当题面——
     * 情绪档位题从 {@code npc_emotion_eval} 取，候选选择题从 {@code action} 取，
     * 社交意愿题从 {@code dialog} 类场景取。取样口径（只取 {@code status=success}、
     * {@code step_type} 必须为空或 {@code ai_call}、{@code user_prompt}/{@code response} 非空、
     * 按 ID 倒序）是<b>追踪表的编码约定</b>，只能由拥有这张表的模块表达——
     * 否则每个消费方都要自己写一遍 Specification，且口径会慢慢分叉。</p>
     *
     * @param projectId 项目 ID
     *
     * @param scenes 场景码集合（空／{@code null} 视为「不按场景过滤」，实现可拒绝）
     *
     * @param limit 最多返回条数（{@code <=0} 返回空列表）
     *
     * @return 取样行（按 ID 倒序；无数据为空列表，永不 {@code null}）
     */
    List<AiCallSampleView> recentCalls(long projectId, List<String> scenes, int limit);
}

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

package com.holzyn.actor.domain.debug.plugin;

import com.holzyn.actor.domain.debug.entity.ActorAiCallLog;
import com.holzyn.actor.domain.debug.repository.ActorAiCallLogRepository;
import com.holzyn.actor.domain.debug.service.DebugTraceService;
import com.holzyn.actor.shared.dto.ai.AiCallLogBrief;
import com.holzyn.actor.shared.dto.ai.AiCallSampleView;
import com.holzyn.actor.shared.dto.ai.AiCallStepView;
import com.holzyn.actor.shared.port.ai.AiCallObservationPort;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * {@link AiCallObservationPort}（P131）的实现：ops 拥有 {@code actor_ai_call_log}，
 * 因此由本构件直接实现契约（从 legacy 的 {@code transition/ops} 迁入，去掉了适配层）。
 *
 * <p><b>为什么不再需要 transition 适配器</b>：适配器存在的前提是「契约实现方与表拥有方分居两处」。
 * ops 整域进构件之后，提供方就是本构件，直接 {@code implements} 即可
 * （与 P43 {@code UnitySessionPort} 同一条「提供方直接实现」裁定）。</p>
 *
 * <p><b>为什么链路返回 JSON</b>：调试前端与助手共用同一份「链路/环节」形状，字段随调试口径演进。
 * 适配器只做一次序列化（{@code ObjectMapper.writeValueAsString}），形状的唯一定义仍在
 * {@code DebugTraceService}（与 P38/P40/P56 同一条裁定）。</p>
 *
 * <p><b>为什么明细走 DTO</b>：窗口统计要数值求和/分组，序列化再反序列化只会多一次出错机会。</p>
 */
@Component
@RequiredArgsConstructor
public class AiCallObservationAdapter implements AiCallObservationPort {

    private final DebugTraceService debugTraceService;

    private final ActorAiCallLogRepository aiCallLogRepository;

    private final ObjectMapper objectMapper;

    @Override
    public String traceDetail(String traceId) {
        return objectMapper.writeValueAsString(debugTraceService.traceDetail(traceId));
    }

    @Override
    public String characterTraces(long characterId, int limit) {
        return objectMapper.writeValueAsString(debugTraceService.characterTraces(characterId, limit));
    }

    @Override
    public String projectTraceList(long projectId, int limit) {
        Map<String, Object> page = debugTraceService.traceList(projectId, null, null, null,
                null, null, null, 1, limit);
        return objectMapper.writeValueAsString(page);
    }

    @Override
    public List<AiCallLogBrief> logsOf(long projectId, LocalDateTime from) {
        List<ActorAiCallLog> logs = aiCallLogRepository
                .findByProjectIdAndCreatedAtGreaterThanEqual(projectId, from);
        List<AiCallLogBrief> list = new ArrayList<>(logs.size());
        for (ActorAiCallLog l : logs) {
            list.add(new AiCallLogBrief(l.getScene(), l.getStatus(), l.getTokenIn(), l.getTokenOut(),
                    l.getDurationMs(), l.getErrorMessage()));
        }
        return list;
    }

    /**
     * 最近若干条指定环节类型的追踪行：走仓库的 top-N 查询后按 {@code limit} 截断。
     *
     * <p>仓库只提供了 top-10 这一个命名查询（主动检索冷却的真实需求就是「最近 10 条里有没有
     * need=true」），因此 {@code limit > 10} 时也只能拿到 10 条——契约把「最多」写清楚，
     * 不假装支持任意窗口。</p>
     *
     * @param projectId 项目 ID
     *
     * @param stepType 环节类型
     *
     * @param limit 最多返回条数（{@code <=0} 按 10）
     *
     * @return 追踪行摘要
     */
    @Override
    public List<AiCallStepView> recentSteps(long projectId, String stepType, int limit) {
        if (stepType == null || stepType.isBlank()) {
            return List.of();
        }
        int cap = limit <= 0 ? 10 : Math.min(limit, 10);
        List<ActorAiCallLog> logs = aiCallLogRepository
                .findTop10ByProjectIdAndStepTypeOrderByIdDesc(projectId, stepType);
        List<AiCallStepView> list = new ArrayList<>(Math.min(logs.size(), cap));
        for (ActorAiCallLog l : logs) {
            if (list.size() >= cap) {
                break;
            }
            list.add(new AiCallStepView(l.getStepType(), l.getContent(), l.getCreatedAt()));
        }
        return list;
    }

    /**
     * 取样：最近若干条「真实成功、带题面」的指定场景调用。
     *
     * <p><b>为什么口径写在这里</b>：这段过滤条件是 {@code actor_ai_call_log} 的编码约定——
     * 只有 {@code step_type} 为空或 {@code ai_call} 的行才是「一次真实模型调用」，其余是
     * 决策链路的环节标记（{@code perception} / {@code consolidate} 等），它们的
     * {@code user_prompt}/{@code response} 可能是空的或不是题面。判定层的 A/B 取样此前
     * 直接写这段 Specification，等于把追踪表的约定复制到一个插件里。</p>
     *
     * <p>口径与原实现逐条一致：projectId 相等 ∧ scene ∈ scenes ∧ status=success ∧
     * step_type ∈ {null, ai_call} ∧ user_prompt 非空 ∧ response 非空，按 id 倒序取 N 条。</p>
     *
     * @param projectId 项目 ID
     *
     * @param scenes 场景码集合
     *
     * @param limit 条数上限（{@code <=0} 返回空列表）
     *
     * @return 取样行
     */
    @Override
    public List<AiCallSampleView> recentCalls(long projectId, List<String> scenes, int limit) {
        if (limit <= 0 || scenes == null || scenes.isEmpty()) {
            return List.of();
        }
        Specification<ActorAiCallLog> spec = (root, query, cb) -> {
            List<Predicate> ps = new ArrayList<>();
            ps.add(cb.equal(root.get("projectId"), projectId));
            ps.add(root.get("scene").in(scenes));
            ps.add(cb.equal(root.get("status"), "success"));
            ps.add(cb.or(cb.isNull(root.get("stepType")), cb.equal(root.get("stepType"), "ai_call")));
            ps.add(cb.isNotNull(root.get("userPrompt")));
            ps.add(cb.notEqual(root.get("userPrompt"), ""));
            ps.add(cb.isNotNull(root.get("response")));
            ps.add(cb.notEqual(root.get("response"), ""));
            return cb.and(ps.toArray(new Predicate[0]));
        };
        List<ActorAiCallLog> rows = aiCallLogRepository.findAll(spec,
                PageRequest.of(0, limit, Sort.by(Sort.Direction.DESC, "id"))).getContent();
        List<AiCallSampleView> out = new ArrayList<>(rows.size());
        for (ActorAiCallLog r : rows) {
            out.add(new AiCallSampleView(r.getCharacterId(), r.getScene(), r.getTraceId(),
                    r.getUserPrompt(), r.getResponse()));
        }
        return out;
    }
}

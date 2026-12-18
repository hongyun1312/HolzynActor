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

package com.holzyn.actor.domain.agent.plugin;

import com.holzyn.actor.domain.agent.runtime.entity.ActorDecisionRetry;
import com.holzyn.actor.domain.agent.runtime.service.DecisionRetryService;
import com.holzyn.actor.shared.dto.decision.DecisionRetryJobView;
import com.holzyn.actor.shared.port.decision.DecisionRetryPort;
import org.springframework.beans.factory.ObjectProvider;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 决策重试作业队列端口的过渡实现（P154； 随 agent 构件收口）。
 *
 * <p><b>为什么 {@code mark*} 收 id 还要回表</b>：现有服务的收口方法收实体（它要读
 * {@code attemptCount} 算退避、写状态机）。契约不能带实体，适配器只能用只读
 * {@link DecisionRetryService#jobById(Long)} 把 id 换回行——写仍然只经过服务，
 * 适配器不直接 {@code save}。</p>
 *
 * <p><b>为什么服务走 {@link ObjectProvider}</b>：{@code WorldEngine} 原本就是
 * {@code required=false} 字段；重试服务缺席时世界应退回「失败直接落缺失」的止血行为，
 * 而不是启动失败。</p>
 */
public class DecisionRetryPortAdapter implements DecisionRetryPort {

    private final ObjectProvider<DecisionRetryService> retryProvider;

    /**
     * 构造器。
     *
     * @param retryProvider 决策重试服务（可能不存在）
     */
    public DecisionRetryPortAdapter(ObjectProvider<DecisionRetryService> retryProvider) {
        this.retryProvider = retryProvider;
    }

    @Override
    public boolean enqueue(long projectId, long characterId, String characterRef,
                           Long userId, long gameSecond, String reason) {
        DecisionRetryService service = retryProvider.getIfAvailable();
        return service != null
                && service.enqueue(projectId, characterId, characterRef, userId, gameSecond, reason);
    }

    @Override
    public void reclaimStale(long projectId, LocalDateTime now) {
        DecisionRetryService service = retryProvider.getIfAvailable();
        if (service != null) {
            service.reclaimStale(projectId, now);
        }
    }

    @Override
    public List<DecisionRetryJobView> dueJobs(long projectId, LocalDateTime now, int limit) {
        DecisionRetryService service = retryProvider.getIfAvailable();
        if (service == null) {
            return List.of();
        }
        return service.dueJobs(projectId, now, limit).stream().map(DecisionRetryPortAdapter::viewOf).toList();
    }

    @Override
    public boolean claim(long jobId, LocalDateTime now) {
        DecisionRetryService service = retryProvider.getIfAvailable();
        if (service == null) {
            return false;
        }
        return service.jobById(jobId).map(entity -> service.claim(entity, now)).orElse(false);
    }

    @Override
    public void markSucceeded(long jobId) {
        DecisionRetryService service = retryProvider.getIfAvailable();
        if (service != null) {
            service.jobById(jobId).ifPresent(service::markSucceeded);
        }
    }

    @Override
    public boolean markFailed(long jobId, String error, LocalDateTime now, boolean unlimited) {
        DecisionRetryService service = retryProvider.getIfAvailable();
        if (service == null) {
            return false;
        }
        return service.jobById(jobId)
                .map(entity -> service.markFailed(entity, error, now, unlimited))
                .orElse(false);
    }

    @Override
    public void markAbandoned(long jobId, String reason) {
        DecisionRetryService service = retryProvider.getIfAvailable();
        if (service != null) {
            service.jobById(jobId).ifPresent(entity -> service.markAbandoned(entity, reason));
        }
    }

    /** 实体 → 契约视图（只取重跑所需列；状态机/错误原因不出 agent）。 */
    static DecisionRetryJobView viewOf(ActorDecisionRetry job) {
        return new DecisionRetryJobView(
                job.getId(),
                job.getProjectId(),
                job.getCharacterId(),
                job.getCharacterRef(),
                job.getUserId(),
                job.getGameSecond() == null ? 0L : job.getGameSecond(),
                job.getAttemptCount() == null ? 0 : job.getAttemptCount());
    }
}

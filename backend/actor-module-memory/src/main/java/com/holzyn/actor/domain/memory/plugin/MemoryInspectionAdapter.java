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

package com.holzyn.actor.domain.memory.plugin;

import com.holzyn.actor.domain.memory.service.AgentMemoryService;
import com.holzyn.actor.domain.memory.service.CoreMemoryService;
import com.holzyn.actor.domain.memory.service.MemoryHealthService;
import com.holzyn.actor.domain.memory.entity.ActorMemory;
import com.holzyn.actor.domain.memory.repository.ActorMemoryRepository;
import com.holzyn.actor.shared.dto.memory.MemoryEvidenceView;
import com.holzyn.actor.shared.port.memory.MemoryInspectionPort;
import com.holzyn.actor.shared.util.NpcRefs;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;

/**
 * {@link MemoryInspectionPort}（P143）的过渡实现：读记忆域的健康度、核心块与分层记忆。
 *
 * <p><b>为什么这里允许出现「跨项目」读法</b>：漂移度量页可以不选项目（「全库反思里有多少条
 * 自相矛盾」），而这是唯一合法的跨项目记忆读口；返回的 {@link MemoryEvidenceView}
 * 不含项目 ID，调用方拿不到「属于哪个世界」（见 P143 的接口注释）。</p>
 *
 * <p><b>为什么带条件装配</b>：本适配器读的是旧记忆表。换用其它记忆实现时，这些表不再更新，
 * 自省页会展示一份"冻结的旧数据"；因此只在 {@code implementation=legacy} 时装配，
 * 由当前实现自己提供同端口。</p>
 */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "holzyn.actor.plugins.memory.implementation",
        havingValue = "legacy", matchIfMissing = true)
public class MemoryInspectionAdapter implements MemoryInspectionPort {

    /** 记忆行缺省条数（limit<=0 时） */
    private static final int DEFAULT_LIMIT = 200;

    private final ActorMemoryRepository memoryRepository;
    private final AgentMemoryService agentMemoryService;
    private final CoreMemoryService coreMemoryService;
    private final MemoryHealthService memoryHealthService;
    private final ObjectMapper objectMapper;

    @Override
    public String healthJson(Long projectId, Long characterId) {
        String ref = characterId == null ? null : NpcRefs.of(characterId);
        return objectMapper.writeValueAsString(memoryHealthService.health(projectId, ref));
    }

    @Override
    public List<MemoryEvidenceView> memoriesOfType(Long projectId, Long characterId, String type) {
        List<ActorMemory> rows;
        if (type == null || type.isBlank()) {
            rows = byScope(projectId, characterId);
        } else if (characterId != null) {
            rows = memoryRepository.findByProjectIdAndCharacterIdAndTypeAndDeletedOrderByIdAsc(
                    projectId, characterId, type, 0);
        } else if (projectId != null) {
            rows = memoryRepository.findByProjectIdAndTypeAndDeletedOrderByIdAsc(projectId, type, 0);
        } else {
            rows = memoryRepository.findByTypeAndDeletedOrderByIdAsc(type, 0);
        }
        return project(rows);
    }

    @Override
    public List<MemoryEvidenceView> projectMemories(long projectId, int limit) {
        int cap = limit <= 0 ? DEFAULT_LIMIT : limit;
        List<ActorMemory> rows = memoryRepository.findByProjectIdAndDeletedOrderByIdDesc(projectId, 0);
        List<MemoryEvidenceView> out = new ArrayList<>(Math.min(rows.size(), cap));
        for (ActorMemory m : rows) {
            if (out.size() >= cap) {
                break;
            }
            out.add(toView(m));
        }
        return out;
    }

    @Override
    public String coreDetailJson(long projectId, String characterRef) {
        return objectMapper.writeValueAsString(coreMemoryService.detail(projectId, characterRef));
    }

    @Override
    public String longTermPageJson(long projectId, String characterRef, int page, int size) {
        return objectMapper.writeValueAsString(
                agentMemoryService.list(projectId, null, characterRef, Math.max(1, page), Math.max(1, size)));
    }

    @Override
    public String workingJson(long projectId, String characterRef, int limit) {
        int cap = limit <= 0 ? DEFAULT_LIMIT : limit;
        return objectMapper.writeValueAsString(
                agentMemoryService.listWorking(projectId, null, characterRef, null, 1, cap));
    }

    /** 不限类型时的三档检索（按角色 / 按项目 / 全库），与仓储既有方法逐一对应。 */
    private List<ActorMemory> byScope(Long projectId, Long characterId) {
        if (characterId != null && projectId != null) {
            return memoryRepository.findByProjectIdAndCharacterIdAndDeletedOrderByIdAsc(projectId, characterId, 0);
        }
        if (projectId != null) {
            return memoryRepository.findByProjectIdAndDeletedOrderByIdDesc(projectId, 0);
        }
        return memoryRepository.findAll();
    }

    /** 实体行 → 只读投影。 */
    private List<MemoryEvidenceView> project(List<ActorMemory> rows) {
        List<MemoryEvidenceView> out = new ArrayList<>(rows == null ? 0 : rows.size());
        if (rows == null) {
            return out;
        }
        for (ActorMemory m : rows) {
            out.add(toView(m));
        }
        return out;
    }

    /** 单行投影。 */
    private MemoryEvidenceView toView(ActorMemory m) {
        return new MemoryEvidenceView(m.getId(), m.getType(), m.getContent(), m.getImportance(),
                m.getCreatedAt(), m.getLastAccessAt(), m.getDecisionSource());
    }
}

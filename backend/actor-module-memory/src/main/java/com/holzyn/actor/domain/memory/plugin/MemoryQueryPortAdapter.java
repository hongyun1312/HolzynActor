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
import com.holzyn.actor.domain.memory.entity.ActorCoreMemory;
import com.holzyn.actor.domain.memory.entity.ActorMemory;
import com.holzyn.actor.domain.memory.repository.ActorCoreMemoryRepository;
import com.holzyn.actor.domain.memory.repository.ActorMemoryRepository;
import com.holzyn.actor.shared.dto.memory.CoreMemoryView;
import com.holzyn.actor.shared.dto.memory.MemoryEntryView;
import com.holzyn.actor.shared.dto.memory.MemoryEvidenceView;
import com.holzyn.actor.shared.port.memory.MemoryQueryPort;

import java.util.ArrayList;
import java.util.List;

/**
 * {@link MemoryQueryPort} 的过渡实现（P116， 新增； 随 memory 构件收口）。
 *
 * <p><b>为什么不直接让调用方拿仓储</b>：成长域原来自己拿 {@code ActorMemoryRepository} 查两张表，
 * 于是「按 createdAt 倒序、过滤 deleted、只要 L2 的四列」这套口径在每个调用方各写一遍。
 * 一旦排序或过滤规则改（例如把软删改成「保留 N 天」），要改四处且没人保证一致。</p>
 *
 * <p><b>为什么 {@code retrieve} 委托 {@code AgentMemoryService} 而不是在这里重写打分</b>：
 * 检索的打分公式（重要度 × 重复 × 社交权重 × 时效 × 关键词命中）是记忆域的策略，
 * 也是「换实现前后检索结果一致」的判据所在。契约只声明「给我 topK 条」。</p>
 *
 * <p><b>事务语义</b>：纯读，不开事务（§5.4 T2；仓储自身的只读查询足够）。</p>
 */
public class MemoryQueryPortAdapter implements MemoryQueryPort {

    /** L2 记忆行（可空：裁剪装配下所有读面退化为空列表） */
    private final ActorMemoryRepository memoryRepository;

    /** L3 核心记忆块（可空） */
    private final ActorCoreMemoryRepository coreMemoryRepository;

    /** 记忆服务（只用于「检索」这条带打分的读面；可空） */
    private final AgentMemoryService agentMemoryService;

    /** L3 核心记忆服务（只用于「核心段渲染」这条读面；可空） */
    private final CoreMemoryService coreMemoryService;

    /**
     * 构造。
     *
     * @param memoryRepository L2 记忆仓储（可空）
     *
     * @param coreMemoryRepository L3 核心记忆仓储（可空）
     *
     * @param agentMemoryService 记忆服务（可空：null 时 {@code retrieve} 退化为空列表）
     *
     * @param coreMemoryService 核心记忆服务（可空：null 时 {@code coreSegmentOf} 退化为空串）
     */
    public MemoryQueryPortAdapter(ActorMemoryRepository memoryRepository,
                                  ActorCoreMemoryRepository coreMemoryRepository,
                                  AgentMemoryService agentMemoryService,
                                  CoreMemoryService coreMemoryService) {
        this.memoryRepository = memoryRepository;
        this.coreMemoryRepository = coreMemoryRepository;
        this.agentMemoryService = agentMemoryService;
        this.coreMemoryService = coreMemoryService;
    }

    @Override
    public List<MemoryEntryView> memoriesOfCharacter(long projectId, String characterRef) {
        if (memoryRepository == null || characterRef == null || characterRef.isBlank()) {
            return List.of();
        }
        return views(memoryRepository.findByProjectIdAndCharacterRefAndDeletedOrderByCreatedAtDesc(
                projectId, characterRef, 0));
    }

    @Override
    public List<MemoryEntryView> projectMemories(long projectId) {
        if (memoryRepository == null) {
            return List.of();
        }
        return views(memoryRepository.findByProjectIdAndCharacterIdIsNullAndDeletedOrderByCreatedAtDesc(
                projectId, 0));
    }

    @Override
    public List<CoreMemoryView> coreMemoriesOf(long projectId, String characterRef) {
        if (coreMemoryRepository == null || characterRef == null || characterRef.isBlank()) {
            return List.of();
        }
        List<CoreMemoryView> out = new ArrayList<>();
        for (ActorCoreMemory c : coreMemoryRepository.findByProjectIdAndCharacterRefAndDeletedOrderByImportanceDesc(
                projectId, characterRef, 0)) {
            if (c == null) {
                continue;
            }
            out.add(new CoreMemoryView(c.getId(), c.getCharacterRef(), c.getBlockKey(), c.getBlockName(),
                    c.getContent(), c.getImportance()));
        }
        return out;
    }

    @Override
    public List<MemoryEntryView> retrieve(long projectId, String characterRef, String query, int topK) {
        if (agentMemoryService == null || characterRef == null || characterRef.isBlank()) {
            return List.of();
        }
        return views(agentMemoryService.retrieve(projectId, characterRef, query, topK));
    }

    @Override
    public String promptContextOf(Long userId, Long projectId, Long characterId, String query,
                                  List<String> excludeTexts) {
        if (agentMemoryService == null) {
            return "";
        }
        String text = agentMemoryService.memoryContext(userId, projectId, characterId, query, excludeTexts);
        return text == null ? "" : text;
    }

    @Override
    public String promptContextByRef(Long userId, Long projectId, String characterRef, String query,
                                     List<String> excludeTexts) {
        if (agentMemoryService == null || characterRef == null || characterRef.isBlank()) {
            return "";
        }
        String text = agentMemoryService.memoryContextByRef(userId, projectId, characterRef, query, excludeTexts);
        return text == null ? "" : text;
    }

    /**
     * L3 核心记忆段渲染：委托核心记忆服务，缺省时返回空串。
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用
     *
     * @return 渲染后的核心记忆段
     */
    @Override
    public String coreSegmentOf(long projectId, String characterRef) {
        if (coreMemoryService == null || characterRef == null || characterRef.isBlank()) {
            return "";
        }
        String text = coreMemoryService.renderCoreSegment(projectId, characterRef);
        return text == null ? "" : text;
    }

    /**
     * 会话摘要上下文：委托记忆服务。
     *
     * @param projectId 项目 ID
     *
     * @param characterId 角色 ID
     *
     * @return 摘要段（无则空串）
     */
    @Override
    public String conversationSummaryOf(long projectId, long characterId) {
        if (agentMemoryService == null) {
            return "";
        }
        String text = agentMemoryService.conversationSummaryContext(projectId, characterId);
        return text == null ? "" : text;
    }

    /**
     * 某角色某类型记忆条数：仓储计数，缺省 0。
     *
     * @param projectId 项目 ID
     *
     * @param characterId 角色 ID
     *
     * @param type 记忆类型
     *
     * @return 条数
     */
    @Override
    public long countOfType(long projectId, long characterId, String type) {
        if (memoryRepository == null || type == null) {
            return 0L;
        }
        return memoryRepository.countByProjectIdAndCharacterIdAndTypeAndDeleted(projectId, characterId, type, 0);
    }

    /**
     * 证据行读取：按 ref 查，查不到回退按角色 ID 再查（两条历史分支都要覆盖）。
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用
     *
     * @param type 记忆类型（{@code null}=不限）
     *
     * @param limit 条数上限（{@code <=0} 不限）
     *
     * @return 证据行
     */
    @Override
    public List<MemoryEvidenceView> memoriesOf(long projectId, String characterRef, String type, int limit) {
        if (memoryRepository == null || characterRef == null || characterRef.isBlank()) {
            return List.of();
        }
        List<ActorMemory> rows;
        if (type == null) {
            rows = memoryRepository.findByProjectIdAndCharacterRefAndDeletedOrderByCreatedAtDesc(
                    projectId, characterRef, 0);
        } else {
            rows = memoryRepository.findByProjectIdAndCharacterRefAndTypeAndDeletedOrderByCreatedAtDesc(
                    projectId, characterRef, type, 0);
        }
        if (rows.isEmpty()) {
            Long characterId = com.holzyn.actor.shared.util.NpcRefs.idOf(characterRef);
            if (characterId != null) {
                if (type == null) {
                    rows = memoryRepository.findByProjectIdAndCharacterIdAndDeletedOrderByCreatedAtDesc(
                            projectId, characterId, 0);
                } else {
                    rows = memoryRepository.findByProjectIdAndCharacterIdAndTypeAndDeletedOrderByCreatedAtDesc(
                            projectId, characterId, type, 0);
                }
            }
        }
        List<MemoryEvidenceView> out = new ArrayList<>(rows.size());
        for (ActorMemory m : rows) {
            if (m == null) {
                continue;
            }
            if (limit > 0 && out.size() >= limit) {
                break;
            }
            out.add(new MemoryEvidenceView(m.getId(), m.getType(), m.getContent(), m.getImportance(),
                    m.getCreatedAt(), m.getLastAccessAt(), m.getDecisionSource()));
        }
        return out;
    }

    /** 实体列表 → 契约视图（只搬 6 列；实体不出这一层）。 */    private static List<MemoryEntryView> views(List<ActorMemory> rows) {        List<MemoryEntryView> out = new ArrayList<>();
        if (rows == null) {
            return out;
        }
        for (ActorMemory m : rows) {
            if (m == null) {
                continue;
            }
            out.add(new MemoryEntryView(m.getId(), m.getCharacterId(), m.getCharacterRef(), m.getType(),
                    m.getContent(), m.getImportance(), m.getAccessCount()));
        }
        return out;
    }
}

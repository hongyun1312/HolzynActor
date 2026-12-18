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

package com.holzyn.actor.app.wiring;

import com.holzyn.actor.domain.memory.service.AgentMemoryService;
import com.holzyn.actor.domain.agent.runtime.DecisionSource;
import com.holzyn.actor.domain.memory.service.L1FuzzificationService;
import com.holzyn.actor.domain.memory.entity.ActorMemory;
import com.holzyn.actor.shared.dto.memory.ConsolidateCommand;
import com.holzyn.actor.shared.dto.memory.MemoryBriefView;
import com.holzyn.actor.shared.dto.memory.MemoryHit;
import com.holzyn.actor.shared.dto.memory.MemoryQuery;
import com.holzyn.actor.shared.dto.memory.MemoryWrite;
import com.holzyn.actor.shared.port.memory.MemoryPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/**
 * Legacy bridge for MemoryPort, the default implementation of.
 *
 * It lives in the legacy tree rather than in the memory plugin because it has to call AgentMemoryService, which is
 * 2,033 lines covering extraction, consolidation, budget eviction, and vectors, and the 34 classes behind it have
 * not been migrated yet: they depend on the character entities, the NPC state, the world clock, and the AI gateway,
 * none of which has moved out. A plugin may not depend on legacy, because the star topology allows only legacy to
 * depend on plugins, so this glue has to stay here for now. It follows the same transitional shape as the
 * WorldClockSimClockAdapter, and this package must be empty when deletes legacy.
 *
 * Behaviour equivalence: the methods call straight through with no branching, no content processing, and no
 * exception swallowing, because any convenient optimisation would invalidate the criterion that behaviour is
 * identical before and after switching implementations, which is exactly how is accepted.
 *
 * The meaning of write.source() since the 141st round: the legacy recordObservation has a four-argument and a
 * five-argument overload, and the fifth argument is the decision source (DecisionSource, introduced by P0-03 so that
 * memories produced by fallbacks and degradation are filtered in the learning pipeline). The world effect layer has
 * always passed that source together with memory.add, so the adapter interprets the free-text source of the contract
 * as an enum name: a match uses the five-argument overload, and a missing or unmatched value uses the four-argument
 * overload, which is the old behaviour. This is not branching on source but passing on semantics the caller already
 * stated explicitly; unknown values are ignored silently, matching the tolerance of decisionSource() before the
 * migration.
 *
 * Transactions: this class opens none (T2). recordObservation joins the transaction of the caller (T3), while
 * consolidate can trigger AI work for summarisation and distillation, so the app layer must call it outside a
 * transaction (T5).
 */
public class LegacyMemoryPortAdapter implements MemoryPort {

    private static final Logger log = LoggerFactory.getLogger(LegacyMemoryPortAdapter.class);

    private final AgentMemoryService agentMemoryService;

    /** L1 overnight cleanup service, optional; when absent isSleepAction answers false and onSleepAction is skipped silently. */
    private final L1FuzzificationService fuzzificationService;

    /** L3 core memory self-editing service, optional; self-editing is skipped silently when absent. */
    private final com.holzyn.actor.domain.memory.service.CoreMemoryService coreMemoryService;

    /** Archive service used for the evidence downgrade, optional; the downgrade is skipped when absent. */
    private final com.holzyn.actor.domain.memory.service.MemoryArchiveService archiveService;

    /** Batch consolidation service for game-day boundaries, optional; consolidation is skipped when absent. */
    private final com.holzyn.actor.domain.memory.service.MemoryConsolidationService consolidationService;

    /**
 * Creates the adapter in the original shape, which is equivalent to running without L1 cleanup.
     *
     * The legacy memory service is the single write entry point, and no transaction may be opened in this layer.
     */
    public LegacyMemoryPortAdapter(AgentMemoryService agentMemoryService) {
        this(agentMemoryService, null, null);
    }

    /**
 * Creates the adapter with the L1 overnight cleanup collaborator.
     *
     * The single-argument constructor is kept because this class has three construction sites, in assembly, in an
     * event subscriber, and in unit tests. Under the decision order of AGENTS section 8.1.2, where more than two
     * construction sites mean existing sites must not be broken, adding an overload is safer than changing the
     * signature: existing callers need no change and new assembly passes the cleanup service explicitly.
     */
    public LegacyMemoryPortAdapter(AgentMemoryService agentMemoryService,
                                   L1FuzzificationService fuzzificationService) {
        this(agentMemoryService, fuzzificationService, null);
    }

    /**
 * Creates the adapter with the L3 core memory self-editing collaborator added.
     */
    public LegacyMemoryPortAdapter(AgentMemoryService agentMemoryService,
                                   L1FuzzificationService fuzzificationService,
                                   com.holzyn.actor.domain.memory.service.CoreMemoryService coreMemoryService) {
        this(agentMemoryService, fuzzificationService, coreMemoryService, null);
    }

    /**
 * Creates the adapter with the archive service added.
     */
    public LegacyMemoryPortAdapter(AgentMemoryService agentMemoryService,
                                   L1FuzzificationService fuzzificationService,
                                   com.holzyn.actor.domain.memory.service.CoreMemoryService coreMemoryService,
                                   com.holzyn.actor.domain.memory.service.MemoryArchiveService archiveService) {
        this(agentMemoryService, fuzzificationService, coreMemoryService, archiveService, null);
    }

    /**
 * Creates the adapter with the batch consolidation service added.
     *
     * Overloads are added rather than the signature changed because the construction sites of this class, which
     * include assembly, test doubles, and historical callers, already exceed two, so a new trailing-parameter
     * overload is the way to leave existing sites untouched.
     */
    public LegacyMemoryPortAdapter(AgentMemoryService agentMemoryService,
                                   L1FuzzificationService fuzzificationService,
                                   com.holzyn.actor.domain.memory.service.CoreMemoryService coreMemoryService,
                                   com.holzyn.actor.domain.memory.service.MemoryArchiveService archiveService,
                                   com.holzyn.actor.domain.memory.service.MemoryConsolidationService consolidationService) {
        this.agentMemoryService = agentMemoryService;
        this.fuzzificationService = fuzzificationService;
        this.coreMemoryService = coreMemoryService;
        this.archiveService = archiveService;
        this.consolidationService = consolidationService;
    }

    /**
     * Records one observation. An empty characterRef writes a project-level memory, which is the world chronicle.
     */
    @Override
    public void recordObservation(MemoryWrite write) {
        if (write == null) {
            return;
        }
        if (write.characterRef() == null || write.characterRef().isBlank()) {
            agentMemoryService.recordProjectMemory(write.projectId(), write.content(), write.importance());
            return;
        }
        DecisionSource source = decisionSourceOf(write.source());
        if (source == null) {
            agentMemoryService.recordObservation(write.projectId(), write.characterRef().trim(),
                    write.content(), write.importance());
            return;
        }
        agentMemoryService.recordObservation(write.projectId(), write.characterRef().trim(),
                write.content(), write.importance(), source.name());
    }

    /**
     * Maps the free-text source onto the decision source enum, returning null for a missing or unmatched value so
     * that the old write path is used.
     *
     * The tolerance matches EffectApplierImpl#decisionSource before the migration: an unknown value raises no error
     * and is simply recorded without a source. A failed memory write would disturb the whole dialogue extraction
     * flow, so throwing in order to flag an unrecognised value is not worth the cost.
     */
    private static DecisionSource decisionSourceOf(String source) {
        if (source == null || source.isBlank()) {
            return null;
        }
        try {
            return DecisionSource.valueOf(source.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /**
     * Retrieves memories and maps the legacy entities onto the contract DTOs.
     *
     * The score is always 0 because the legacy implementation scores and sorts inside the service, combining
     * importance, recency, and relevance including the vector path, so the port already receives an ordered list.
     * Inventing a score here would make the contract promise of ordering by descending score disagree with the real
     * ordering; the order itself is the result, and the score is left for the provider to interpret.
     */
    @Override
    public List<MemoryHit> retrieve(MemoryQuery query) {
        if (query == null) {
            return List.of();
        }
        List<ActorMemory> memories = agentMemoryService.retrieve(query.projectId(), query.characterRef(),
                query.text(), query.topK());
        if (memories == null || memories.isEmpty()) {
            return List.of();
        }
        return memories.stream()
                .map(memory -> new MemoryHit(
                        memory.getId() == null ? 0L : memory.getId(),
                        memory.getContent(),
                        memory.getImportance() == null ? 0 : memory.getImportance(),
                        memory.getType(),
                        0d))
                .toList();
    }

    /**
     * Consolidates the memories produced by one conversation round, which may trigger AI work.
     */
    @Override
    public void consolidate(ConsolidateCommand command) {
        if (command == null) {
            return;
        }
        log.debug("[memory][legacy] consolidate：conversation={} user={} force={}",
                command.conversationId(), command.userId(), command.forceSummary());
        agentMemoryService.consolidateByConversation(command.conversationId(), command.userId(),
                command.forceSummary());
    }

    @Override
    public void recordMilestone(long projectId, long characterId, String content, int importance) {
        agentMemoryService.recordMilestone(projectId, characterId, content, importance);
    }

    @Override
    public List<MemoryBriefView> summariesOf(long projectId) {
        return agentMemoryService.summariesOf(projectId).stream()
                .map(m -> new MemoryBriefView(
                        m.getId() == null ? 0L : m.getId(),
                        m.getCharacterId(),
                        m.getContent(),
                        m.getCreatedAt()))
                .toList();
    }

    @Override
    public boolean isSleepAction(String actionText) {
        return fuzzificationService != null && fuzzificationService.isBigSleepAction(actionText);
    }

    @Override
    public boolean onSleepAction(long projectId, String characterRef, Long gameSecond) {
        if (fuzzificationService == null || characterRef == null) {
            return false;
        }
        return fuzzificationService.onSleepAction(projectId, characterRef, gameSecond);
    }

    /**
 * Records a working memory task slot by delegating to the legacy service.
     */
    @Override
    public void recordWorkingTask(long projectId, String characterRef, String content, Integer importanceHint) {
        agentMemoryService.recordWorkingTask(projectId, characterRef, content, importanceHint);
    }

    /**
 * Records a daily plan memory.
     */
    @Override
    public void recordPlan(long projectId, String characterRef, String content, Integer importance) {
        agentMemoryService.recordPlan(projectId, characterRef, content, importance);
    }

    /**
 * Records a reflection memory, with the evidence memories it was derived.
     */
    @Override
    public void recordReflection(long projectId, String characterRef, String content, Integer importance,
                                 List<Long> evidenceIds) {
        agentMemoryService.recordReflection(projectId, characterRef, content, importance, evidenceIds);
    }

    /**
 * Rechecks a batch of memories.
     */
    @Override
    public void recheckMemories(long projectId, List<Long> memoryIds) {
        agentMemoryService.recheckMemories(projectId, memoryIds);
    }

    /**
 * Runs the core memory self-edit triggered by a reflection.
     */
    @Override
    public void selfEditFromReflection(Long userId, Long projectId, String characterRef, String reflectionContext) {
        if (coreMemoryService == null) {
            return;
        }
        coreMemoryService.maybeSelfEditFromReflection(userId, projectId, characterRef, reflectionContext);
    }

    /**
 * Consolidates the memories of a conversation.
     */
    @Override
    public void consolidateConversation(long conversationId, Long userId, boolean forceSummary) {
        agentMemoryService.consolidateByConversation(conversationId, userId, forceSummary);
    }

    /**
 * Extracts facts asynchronously after one dialogue round.
     */
    @Override
    public void extractAfterRound(long conversationId, Long userId) {
        agentMemoryService.extractAfterRoundAsync(conversationId, userId);
    }

    /**
 * Extracts facts as a fallback once the conversation has been idle.
     */
    @Override
    public void maybeExtractAfterIdle(long conversationId, Long userId) {
        agentMemoryService.maybeExtractAfterIdleAsync(conversationId, userId);
    }

    /**
 * Archives downgraded evidence by delegating to the archive service, and does nothing when it is
     * absent.
     */
    @Override
    public void downgradeEvidence(long projectId, String characterRef, List<Long> memoryIds) {
        if (archiveService == null) {
            return;
        }
        archiveService.downgradeEvidence(projectId, characterRef, memoryIds);
    }

    /**
 * Runs batch consolidation at a game-day boundary by delegating to the consolidation service, and
     * returns 0 when it is absent.
     *
     * No transaction is opened because consolidation summarises and merges facts inside, which may trigger AI work,
     * so the caller must drive it outside a transaction as AGENTS section 8.1.1 requires.
     */
    @Override
    public int batchConsolidate(Long projectId, Long gameHour) {
        if (consolidationService == null || projectId == null) {
            return 0;
        }
        return consolidationService.batchConsolidate(projectId, gameHour);
    }
}

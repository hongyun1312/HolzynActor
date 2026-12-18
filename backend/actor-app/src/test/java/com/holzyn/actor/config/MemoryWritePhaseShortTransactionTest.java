package com.holzyn.actor.app.config;

import com.holzyn.actor.domain.agent.brain.service.BrainProfileService;
import com.holzyn.actor.domain.memory.service.AgentMemoryService;
import com.holzyn.actor.domain.memory.service.MemoryArchiveService;
import com.holzyn.actor.domain.memory.service.MemoryWorkingService;
import com.holzyn.actor.domain.npc.profile.entity.ActorAgentProfile;
import com.holzyn.actor.domain.world.service.WorldMemoryService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Transactional;

import java.lang.reflect.Method;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * Positive counterpart of the memory write concurrency guard: the short transaction methods of the write phase must
 * keep their transactional annotation.
 *
 * It mirrors the guard that forbids transactions around AI calls, since the standard layering after the fix keeps
 * the AI outside transactions and the write phase inside short ones. Removing the annotation from a write method
 * turns this red immediately, because the millisecond transaction would otherwise be split into several implicit
 * commits and a half-finished retry could again produce duplicate rows.
 *
 * The class belongs to the config module, which holds regression tests of cross-domain architecture constraints and
 * stays decoupled from the domains it constrains.
 */
class MemoryWritePhaseShortTransactionTest {

    /**
     * Reflection write phase: persisting the insights, rechecking staleness, and downgrading evidence into the
     * archive. With every AI call moved out of the transaction, these three downstream methods are the only
     * transaction boundary of the write phase and must stay short.
     */
    @Test
    @DisplayName("反思写阶段下游短事务方法必须带 @Transactional")
    void reflectionWritePhaseMethodsAreTransactional() throws Exception {
        assertHasTransaction(AgentMemoryService.class, "recordReflection",
                Long.class, String.class, String.class, Integer.class, List.class);
        assertHasTransaction(AgentMemoryService.class, "recheckMemories", Long.class, List.class);
        assertHasTransaction(MemoryArchiveService.class, "downgradeEvidence",
                Long.class, String.class, List.class);
        // Persistence of the reflection cadence counter. The dedicated service was removed and the write surface
        // now goes through the profile port, whose short transaction is supplied by the Spring Data repository
        // layer, since the save method of the base repository is already transactional, and a port implementation
        // must never open a transaction itself, a rule the architecture test enforces.
        // Only the existence of the method is locked here, so that a signature drift fails the test as well.
        assertNotNull(com.holzyn.actor.domain.npc.plugin.AgentProfilePortAdapter.class.getMethod(
                        "applyReflectCounter", long.class, long.class, int.class),
                "反思节奏计数写面已收口到 AgentProfilePort.applyReflectCounter（短事务下沉到仓储层）");
    }

    /**
     * Distillation, fuzzing, and chronicle chain: the write methods that call no AI keep their short transaction,
     * since the caller already split its own transaction and these methods are the only boundary it relies on.
     */
    @Test
    @DisplayName("蒸馏/模糊/编年史写阶段短事务方法必须带 @Transactional")
    void distillFuzzChronicleWritePhaseMethodsAreTransactional() throws Exception {
        // L1 working memory write and consolidation, which call no AI and keep their short transaction.
        assertHasTransaction(MemoryWorkingService.class, "writeDraft",
                Long.class, String.class, String.class, String.class, Integer.class);
        assertHasTransaction(MemoryWorkingService.class, "consolidateSession", String.class);
        // Chronicle: invalidation of entity state, which keeps a version chain, and the routing of dialogue
        // extraction over two channels; neither calls AI and both keep their short transaction.
        assertHasTransaction(WorldMemoryService.class, "upsertEntityState",
                Long.class, String.class, String.class, String.class, String.class, String.class,
                Long.class, String.class, Long.class);
        assertHasTransaction(WorldMemoryService.class, "routeFromExtraction",
                Long.class, Long.class, Long.class, List.class);
    }

    /** Asserts that the named public method exists and is transactional; a missing method fails the test, so a signature change cannot silently let it through. */
    private void assertHasTransaction(Class<?> type, String name, Class<?>... params) throws Exception {
        Method m = type.getMethod(name, params);
        assertNotNull(m.getAnnotation(Transactional.class),
                type.getSimpleName() + "#" + name + " 必须带 @Transactional："
                        + "P0-2 治理后该方法是写阶段短事务边界（AI 在事务外），摘掉事务会退化为"
                        + "多次隐式提交，半截失败重跑产生重复行/半截状态（详见类注释）");
    }
}

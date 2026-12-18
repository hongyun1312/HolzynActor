package com.holzyn.actor.app.plugin.npc;

import com.holzyn.actor.domain.npc.goal.entity.ActorCharacterGoal;
import com.holzyn.actor.domain.npc.goal.repository.ActorCharacterGoalRepository;
import com.holzyn.actor.domain.npc.plugin.CharacterGoalPortAdapter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * Unit tests for goal seed synchronisation, guarding G-GOAL-01 and G-GOAL-02; migrated from PersonaServiceTest for the
 * one hundred and forty-eighth time.
 *
 * The logic moved because the write entry point moved. The seed-row test, priority in {2,4} and description equal to
 * title, together with the soft-delete rule, now exists only in CharacterGoalPortAdapter. Cases that follow the
 * implementation are what keeps runtime goals from being damaged by accident.
 *
 * The pattern is an in-memory goal store called goalStore plus a Mockito repository, with no Spring context.
 * Soft-deleted rows disappear from active queries, matching the AndDeleted(...,0) semantics of the whole database.
 */
class CharacterGoalPortAdapterTest {

    private ActorCharacterGoalRepository goalRepository;
    private CharacterGoalPortAdapter adapter;

    /** In-memory goal store: soft-deleted rows, that is deleted=1, disappear from active queries. */
    private final List<ActorCharacterGoal> goalStore = new ArrayList<>();

    @BeforeEach
    void setUp() {
        goalRepository = Mockito.mock(ActorCharacterGoalRepository.class);
        adapter = new CharacterGoalPortAdapter(goalRepository);
        goalStore.clear();
        when(goalRepository.findByProjectIdAndAgentRefAndDeleted(anyLong(), anyString(), any()))
                .thenAnswer(inv -> goalStore.stream()
                        .filter(g -> g.getProjectId().equals(inv.getArgument(0))
                                && g.getAgentRef().equals(inv.getArgument(1))
                                && Integer.valueOf(0).equals(g.getDeleted()))
                        .toList());
        when(goalRepository.save(any(ActorCharacterGoal.class))).thenAnswer(inv -> {
            ActorCharacterGoal g = inv.getArgument(0);
            if (!goalStore.contains(g)) {
                goalStore.add(g);
            }
            return g;
        });
    }

    /** Builds a seed goal row, where the seed signature is priority in {2,4} and description equal to title. */
    private ActorCharacterGoal seedGoal(String title, int priority, int deleted) {
        ActorCharacterGoal g = new ActorCharacterGoal();
        g.setProjectId(1L);
        g.setAgentRef("npc:7");
        g.setTitle(title);
        g.setDescription(title);
        g.setPriority(priority);
        g.setStatus("active");
        g.setDeleted(deleted);
        return g;
    }

    private List<ActorCharacterGoal> active() {
        return goalStore.stream().filter(g -> Integer.valueOf(0).equals(g.getDeleted())).toList();
    }

    @Test
    @DisplayName("G-GOAL-01: 档案删除目标 → actor_goal 软删（deleted=1，行保留）")
    void sync_softDeletesRemovedSeedGoal() {
        ActorCharacterGoal seed = seedGoal("成为村长", 2, 0);
        goalStore.add(seed);

        adapter.syncSeedGoals(1L, "npc:7", List.of(), List.of());

        assertEquals(1, seed.getDeleted(), "档案移除目标后孤儿行软删 deleted=1");
        assertTrue(active().stream().noneMatch(g -> "成为村长".equals(g.getTitle())),
                "软删后 active 查询不再返回孤儿目标（行保留，deleted=1）");
        assertEquals(1, goalStore.size(), "软删不物理删除");
    }

    @Test
    @DisplayName("G-GOAL-02: 运行期目标不被种子删除同步误伤（守护）")
    void sync_keepsRuntimeCreatedGoals() {
        ActorCharacterGoal seed = seedGoal("成为村长", 2, 0);
        // Runtime goal, simulating what PlanningService creates: priority=3 and description different from title.
        ActorCharacterGoal runtime = seedGoal("给父亲报仇", 3, 0);
        runtime.setDescription("父亲被害，誓要复仇");
        goalStore.add(seed);
        goalStore.add(runtime);

        adapter.syncSeedGoals(1L, "npc:7", List.of("成为村长"), List.of());

        assertEquals(0, seed.getDeleted(), "档案含该目标 → 保留 deleted=0");
        assertEquals(0, runtime.getDeleted(), "运行期目标（非种子特征）不被误删");
    }

    @Test
    @DisplayName("插入语义：人生目标 priority=2 / 当前目标 priority=4，description=title；重复同步幂等")
    void sync_insertsSeedRowsAndIsIdempotent() {
        adapter.syncSeedGoals(1L, "npc:7", List.of("成为村长"), List.of("给父亲报仇"));
        assertEquals(2, active().size());
        ActorCharacterGoal life = active().stream().filter(g -> "成为村长".equals(g.getTitle())).findFirst().orElseThrow();
        ActorCharacterGoal current = active().stream().filter(g -> "给父亲报仇".equals(g.getTitle())).findFirst().orElseThrow();
        assertEquals(2, life.getPriority());
        assertEquals(4, current.getPriority());
        assertEquals("成为村长", life.getDescription(), "种子特征：description==title");
        assertEquals("active", life.getStatus());

        adapter.syncSeedGoals(1L, "npc:7", List.of("成为村长"), List.of("给父亲报仇"));
        assertEquals(2, active().size(), "同标题已存在则不重复插入");
    }
}

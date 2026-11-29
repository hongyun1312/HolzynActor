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
 * 目标种子同步单元测试（G-GOAL-01 / G-GOAL-02 守护，从 {@code PersonaServiceTest} 迁来）。
 *
 * <p>逻辑搬家是因为写入口搬家：种子行的判定（priority∈{2,4} 且 description==title）与软删规则
 * 现在只存在于 {@link CharacterGoalPortAdapter}。用例跟着实现走，才守得住「运行期目标不被误伤」。</p>
 *
 * <p>范式：内存目标仓库（{@code goalStore}）+ Mockito 模拟仓储，无 Spring 上下文。
 * 软删行从 active 查询中消失，与全库 {@code AndDeleted(...,0)} 语义一致。</p>
 */
class CharacterGoalPortAdapterTest {

    private ActorCharacterGoalRepository goalRepository;
    private CharacterGoalPortAdapter adapter;

    /** 内存目标仓库：软删行（deleted=1）从 active 查询中消失 */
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

    /** 种子目标行构造（种子特征 = priority∈{2,4} 且 description==title） */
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
        // 运行期目标（模拟 PlanningService 创建：priority=3 且 description≠title）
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

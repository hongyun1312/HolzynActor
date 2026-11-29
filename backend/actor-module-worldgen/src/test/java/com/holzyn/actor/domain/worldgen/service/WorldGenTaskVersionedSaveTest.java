package com.holzyn.actor.domain.worldgen.service;

import com.holzyn.actor.domain.worldgen.entity.ActorWorldgenNodeAttempt;
import com.holzyn.actor.domain.worldgen.entity.ActorWorldgenTask;
import com.holzyn.actor.domain.worldgen.entity.ActorWorldgenWorkflow;
import com.holzyn.actor.domain.worldgen.model.WorldGenStatus;
import com.holzyn.actor.domain.worldgen.repository.ActorWorldgenNodeAttemptRepository;
import com.holzyn.actor.domain.worldgen.repository.ActorWorldgenTaskRepository;
import com.holzyn.actor.domain.worldgen.repository.ActorWorldgenWorkflowRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;

/**
 * 世界生成任务版本推进回归测试（P6）。
 *
 * <p><b>为什么需要这条用例</b>：{@code taskRepository.save()} 走 JPA {@code merge}，
 * 返回的是<b>新实例</b>且 {@code row_version} 已 +1；旧代码丢弃返回值继续用本地旧对象，
 * 于是第二个节点的 {@code save} 必然抛
 * {@code ObjectOptimisticLockingFailureException: Row was already updated or deleted}。
 * 真实进程里表现为「角色阵容工作流首个节点成功后整任务失败」（P6 冒烟实测，堆栈指向
 * {@code WorldGenTaskRunner.runChainSequential}），而既有并行测试的 save 桩是
 * 「存回同一实例」，永远看不到这个错，所以必须单独锁一条。</p>
 *
 * <p><b>桩的语义</b>：这里刻意让 {@code save} 像真 JPA 一样——返回<b>副本</b>并把
 * {@code rowVersion} +1，入参对象保持旧版本。用例断言：每一次 save 传入的版本号
 * 都必须等于上一次 save 之后的版本（0 → 1 → 2），任何一次「拿旧版本去 merge」都会失败。</p>
 */
class WorldGenTaskVersionedSaveTest {

    /** 两个串行节点：a → b（两个节点 = 至少两次 save，足以暴露旧版本复用）。 */
    private static final String NODES_JSON = """
            [ {"id":"a","label":"节点A","nodeType":"agent","agentType":"wb-a",
               "firstMessage":"A:{{premise}}","outputVariable":"out_a"},
              {"id":"b","label":"节点B","nodeType":"agent","agentType":"wb-b",
               "firstMessage":"B:{{out_a}}","outputVariable":"out_b"} ]
            """;

    private static final String EDGES_JSON = """
            [ {"source":"__start__","target":"a"},
              {"source":"a","target":"b"},
              {"source":"b","target":"__end__"} ]
            """;

    private static final String VARIABLES_JSON = """
            [ {"key":"premise","name":"题材创意","type":"textarea","defaultValue":"","required":true} ]
            """;

    private ActorWorldgenTaskRepository taskRepository;
    private WorldGenTaskRunner runner;

    /** 仓库侧「当前行」（每次 merge 后指向新实例，模拟数据库里的最新版本）。 */
    private ActorWorldgenTask row;

    /** 每次 save 传入的 rowVersion（回归断言用）。 */
    private final List<Long> savedVersions = new ArrayList<>();

    @BeforeEach
    void setUp() {
        ActorWorldgenWorkflowRepository workflowRepository = Mockito.mock(ActorWorldgenWorkflowRepository.class);
        taskRepository = Mockito.mock(ActorWorldgenTaskRepository.class);
        ActorWorldgenNodeAttemptRepository attemptRepository =
                Mockito.mock(ActorWorldgenNodeAttemptRepository.class);
        WorldGenTaskSseHub sseHub = Mockito.mock(WorldGenTaskSseHub.class);

        ActorWorldgenWorkflow workflow = new ActorWorldgenWorkflow();
        workflow.setId(1L);
        workflow.setCode("chain_wf");
        workflow.setName("串行工作流");
        workflow.setVersion(1);
        workflow.setNodesJson(NODES_JSON);
        workflow.setEdgesJson(EDGES_JSON);
        workflow.setVariablesJson(VARIABLES_JSON);
        when(workflowRepository.findById(1L)).thenReturn(Optional.of(workflow));

        row = new ActorWorldgenTask();
        row.setId(10L);
        row.setWorkflowId(1L);
        row.setProjectId(5L);
        row.setStatus(WorldGenStatus.RUNNING);
        row.setInputJson("{\"premise\":\"江南小镇\"}");
        row.setRowVersion(0L);
        when(taskRepository.findById(10L)).thenAnswer(inv -> Optional.of(row));

        // 关键桩：save = merge（返回新实例 + 版本 +1），入参保持旧版本。
        doAnswer(inv -> {
            ActorWorldgenTask passed = inv.getArgument(0);
            savedVersions.add(passed.getRowVersion());
            ActorWorldgenTask merged = new ActorWorldgenTask();
            merged.setId(passed.getId());
            merged.setWorkflowId(passed.getWorkflowId());
            merged.setProjectId(passed.getProjectId());
            merged.setStatus(passed.getStatus());
            merged.setCurrentNodeId(passed.getCurrentNodeId());
            merged.setInputJson(passed.getInputJson());
            merged.setFinishedAt(passed.getFinishedAt());
            merged.setRowVersion(passed.getRowVersion() + 1);
            row = merged;
            return merged;
        }).when(taskRepository).save(any(ActorWorldgenTask.class));

        List<ActorWorldgenNodeAttempt> attempts = new ArrayList<>();
        AtomicLong seq = new AtomicLong();
        when(attemptRepository.findByTaskIdAndNodeIdOrderByIdAsc(anyLong(), anyString()))
                .thenAnswer(inv -> attempts.stream().filter(a -> a.getNodeId().equals(inv.getArgument(1))).toList());
        when(attemptRepository.findByTaskIdOrderByIdAsc(anyLong()))
                .thenAnswer(inv -> new ArrayList<>(attempts));
        doAnswer(inv -> {
            ActorWorldgenNodeAttempt a = inv.getArgument(0);
            a.setId(seq.incrementAndGet());
            attempts.add(a);
            return a;
        }).when(attemptRepository).save(any(ActorWorldgenNodeAttempt.class));

        runner = new WorldGenTaskRunner(workflowRepository, taskRepository, attemptRepository,
                new WorldGenDefinitionParser(), sseHub, List.of(new StubExecutor()));
    }

    @Test
    @DisplayName("多节点链每次 save 都带最新 rowVersion（不重复提交旧版本）")
    void everySaveCarriesTheLatestRowVersion() {
        runner.runChain(10L, 0);

        assertEquals(WorldGenStatus.SUCCEEDED, row.getStatus(), "两个节点都成功，任务应 succeeded");
        // save 顺序：①节点 a 定位（v0）②节点 b 定位（v1）③收尾（v2）
        assertEquals(List.of(0L, 1L, 2L), savedVersions,
                "每次 save 必须使用上一次 merge 后的版本；出现 0L 重复即旧版本复用（真实库会抛 StaleObjectState）");
        assertEquals(3L, row.getRowVersion(), "收尾后行版本应为 3（三次 merge）");
    }

    /** 最简节点执行器：固定成功，返回节点 id 产物。 */
    static final class StubExecutor implements WorldGenNodeExecutor {

        @Override
        public String supportedNodeType() {
            return "agent";
        }

        @Override
        public NodeExecutionResult execute(NodeExecutionContext ctx) {
            return NodeExecutionResult.success("{\"ok\":\"" + ctx.node().getId() + "\"}", 1L);
        }
    }
}

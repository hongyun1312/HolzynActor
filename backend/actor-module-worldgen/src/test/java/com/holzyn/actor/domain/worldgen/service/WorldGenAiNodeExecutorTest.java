package com.holzyn.actor.domain.worldgen.service;

import com.holzyn.actor.shared.dto.ai.AiChatRequest;
import com.holzyn.actor.shared.dto.ai.AiChatResult;
import com.holzyn.actor.shared.dto.ai.AiUsageRecord;
import com.holzyn.actor.shared.port.AiGateway;
import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.shared.port.PromptCatalog;
import com.holzyn.actor.shared.port.TraceContextPort;
import com.holzyn.actor.shared.port.UsageMeter;
import com.holzyn.actor.domain.worldgen.config.WorldGenProperties;
import com.holzyn.actor.domain.worldgen.model.WorkflowDefinition;
import com.holzyn.actor.domain.worldgen.model.WorkflowNode;
import com.holzyn.actor.domain.worldgen.model.WorldGenDimensions;
import com.holzyn.actor.domain.worldgen.model.WorldGenStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * WorldGenAiNodeExecutor（真实 Agent 节点执行——模板+首消息合并 / json_mode / Schema 校验 /
 * 定向重试 / 检查点写盘 / 桩回退 / 模拟失败钩子）单元测试。
 * <p>说明：AiSpringChatGateway/PromptTemplateService 等依赖 Mockito mock；校验器用真实实现；
 * 检查点写盘用临时目录。</p>
 */
class WorldGenAiNodeExecutorTest {

    private AiGateway aiChatGateway;
    private PromptCatalog promptCatalog;
    private IdentityPort identityPort;
    private UsageMeter usageMeter;
    private TraceContextPort traceContextPort;
    private WorldGenSchemaValidator schemaValidator;
    private LocalArchiveService archiveService;
    private WorldGenProperties props;
    private WorldGenAiNodeExecutor executor;
    private Path dataDir;

    /** 合法 core_laws 输出（mock router 返回） */
    private static final String VALID_OUTPUT = """
            {"core_laws":{"essence":"灵气循雾脉流转，离脉则力竭","power_system":"四阶修炼体系","axioms":[{"name":"雾脉守恒","statement":"总量守恒","cost":"施法耗灵","boundary":"禁区无效","enforcement":"雾脉自行纠正"}],"taboos":["弑杀雾脉之灵"],"power_manifestation":"雾光环绕"}}
            """;

    @BeforeEach
    void setUp() throws IOException {
        dataDir = Files.createTempDirectory("worldgen-ai-test");
        aiChatGateway = Mockito.mock(AiGateway.class);
        promptCatalog = Mockito.mock(PromptCatalog.class);
        identityPort = Mockito.mock(IdentityPort.class);
        usageMeter = Mockito.mock(UsageMeter.class);
        traceContextPort = Mockito.mock(TraceContextPort.class);
        schemaValidator = new WorldGenSchemaValidator();
        archiveService = new LocalArchiveService();
        ReflectionTestUtils.setField(archiveService, "dataDir", dataDir.toString());
        props = new WorldGenProperties();

        when(identityPort.currentUserId()).thenReturn(1L);
        when(promptCatalog.render(anyLong(), anyLong(), anyString(), any()))
                .thenReturn("【角色模板】你是一位世界底层规则架构师。\n【Schema】{\"core_laws\":{...}}");
        when(promptCatalog.systemMessage(anyLong(), anyLong(), anyString(), any()))
                .thenReturn("你只输出严格的 JSON 对象，不输出任何其他文字。");
        // traceAiCall 直接执行动作（契约语义：上下文包裹 + 原样返回）
        when(traceContextPort.traceAiCall(any(), any(), Mockito.anyInt(), any()))
                .thenAnswer(inv -> ((java.util.function.Supplier<?>) inv.getArgument(3)).get());
        // inTrace 必须真的执行（生产实现是把整段 AI 调用包进 trace 上下文）
        Mockito.doAnswer(inv -> {
            inv.getArgument(1, Runnable.class).run();
            return null;
        }).when(traceContextPort).inTrace(any(), any());

        executor = new WorldGenAiNodeExecutor(aiChatGateway, promptCatalog, identityPort,
                usageMeter, traceContextPort, schemaValidator, archiveService, props);
    }

    private NodeExecutionContext corelawsCtx(boolean withFailHook) {
        WorkflowNode node = new WorkflowNode();
        node.setId("agent_corelaws");
        node.setLabel("维度一：核心法则");
        node.setNodeType("agent");
        node.setAgentType("novel-worldbuilder-corelaws");
        node.setFirstMessage("【题材创意】{{premise}}\n请生成世界观维度一：核心法则。\n输出语言：{{language}}。");
        node.setOutputVariable("agent_corelaws_output");
        node.setSaveOutputToFile(true);
        node.setOutputFilePath("world/core_laws.json");
        Map<String, String> inputs = Map.of("premise", "废土之上", "genre", "科幻末世", "language", "中文");
        Set<String> fail = withFailHook ? Set.of("agent_corelaws") : Set.of();
        return new NodeExecutionContext(10L, 5L, "worldgen_build_v1", node,
                "【题材创意】废土之上\n请生成世界观维度一：核心法则。\n输出语言：中文。", inputs, Map.of(), fail);
    }

    @Test
    void successPathCallsAiWithJsonModeAndWritesCheckpoint() {
        when(aiChatGateway.chatCompletion(anyLong(), anyLong(), any(), any()))
                .thenReturn(new AiChatResult(VALID_OUTPUT, "doubao", 100, 50, 150, null, null, 9L));

        NodeExecutionResult result = executor.execute(corelawsCtx(false));

        assertEquals(WorldGenStatus.SUCCEEDED, result.status());
        assertEquals(100, result.tokenIn());
        assertEquals(50, result.tokenOut());
        // 请求 json_mode=true 且用户消息 = 模板 + 首消息（合并策略）
        ArgumentCaptor<AiChatRequest> reqCaptor = ArgumentCaptor.forClass(AiChatRequest.class);
        verify(aiChatGateway).chatCompletion(anyLong(), anyLong(), any(), reqCaptor.capture());
        assertTrue(reqCaptor.getValue().jsonMode());
        String userMsg = reqCaptor.getValue().messages().get(1).content();
        assertTrue(userMsg.contains("【角色模板】你是一位世界底层规则架构师"));
        assertTrue(userMsg.contains("【题材创意】废土之上"));
        // 检查点写盘
        Path checkpoint = dataDir.resolve("worldgen").resolve("5").resolve("10").resolve("world/core_laws.json");
        assertTrue(Files.exists(checkpoint));
        // 用量记录（契约：单条 AiUsageRecord）
        verify(usageMeter).record(any(AiUsageRecord.class));
    }

    @Test
    void schemaFailureThenRetrySucceeds() {
        // 首次输出非法（taboos 是字符串），第二次合法
        when(aiChatGateway.chatCompletion(anyLong(), anyLong(), any(), any()))
                .thenReturn(new AiChatResult("{\"core_laws\":{\"essence\":\"x\",\"power_system\":\"y\","
                                + "\"axioms\":[],\"taboos\":\"not array\",\"power_manifestation\":\"z\"}}",
                        "doubao", 10, 10, 20, null, null, 9L))
                .thenReturn(new AiChatResult(VALID_OUTPUT, "doubao", 20, 20, 40, null, null, 9L));

        NodeExecutionResult result = executor.execute(corelawsCtx(false));

        assertEquals(WorldGenStatus.SUCCEEDED, result.status());
        verify(aiChatGateway, times(2)).chatCompletion(anyLong(), anyLong(), any(), any());
        // 重试提示已带上次错误回传
        ArgumentCaptor<AiChatRequest> captor = ArgumentCaptor.forClass(AiChatRequest.class);
        verify(aiChatGateway, times(2)).chatCompletion(anyLong(), anyLong(), any(), captor.capture());
        assertTrue(captor.getAllValues().get(1).messages().get(1).content()
                .contains("Previous output failed validation"));
    }

    @Test
    void allSchemaFailuresYieldFailure() {
        when(aiChatGateway.chatCompletion(anyLong(), anyLong(), any(), any()))
                .thenReturn(new AiChatResult("{\"core_laws\":{\"essence\":\"x\"}}", "doubao", 5, 5, 10, null, null, 9L));

        NodeExecutionResult result = executor.execute(corelawsCtx(false));

        assertEquals(WorldGenStatus.FAILED, result.status());
        assertTrue(result.error().contains("校验失败"));
        // 总尝试 = schemaRetry(2) + 1 = 3
        verify(aiChatGateway, times(3)).chatCompletion(anyLong(), anyLong(), any(), any());
    }

    @Test
    void aiDisabledFallsBackToStub() {
        props.setAiEnabled(false);
        NodeExecutionResult result = executor.execute(corelawsCtx(false));
        assertEquals(WorldGenStatus.SUCCEEDED, result.status());
        assertTrue(result.outputJson().contains("stub"));
        verify(aiChatGateway, Mockito.never()).chatCompletion(anyLong(), anyLong(), any(), any());
    }

    @Test
    void simulateFailHookStillWorks() {
        NodeExecutionResult result = executor.execute(corelawsCtx(true));
        assertEquals(WorldGenStatus.FAILED, result.status());
        assertTrue(result.error().contains("simulateFailNodeIds"));
        verify(aiChatGateway, Mockito.never()).chatCompletion(anyLong(), anyLong(), any(), any());
    }

    @Test
    void unknownAgentTypeFails() {
        WorkflowNode node = new WorkflowNode();
        node.setId("agent_x");
        node.setLabel("未知维度");
        node.setNodeType("agent");
        node.setAgentType("novel-worldbuilder-unknown");
        node.setFirstMessage("x");
        NodeExecutionContext ctx = new NodeExecutionContext(10L, 5L, "worldgen_build_v1", node,
                "x", Map.of(), Map.of(), Set.of());
        NodeExecutionResult result = executor.execute(ctx);
        assertEquals(WorldGenStatus.FAILED, result.status());
        assertTrue(result.error().contains("未配置维度提示词模板"));
    }

    /**
     * 工作流里出现的每个 agentType 都必须能落到提示词模板与维度键。
     *
     * <p>为什么要在工作流定义上做全量扫描：模板映射与工作流定义分居两个模块，新增一档维度时
     * 只加工作流节点、忘掉执行器映射，编译与单测都不会报错，只有在真实生成跑到那个节点时才
     * 会以「未配置维度提示词模板」失败。这类漏配必须由定义文件本身兜住。</p>
     */
    @Test
    void everyWorkflowAgentTypeHasPromptTemplate() throws IOException {
        String[][] workflows = {
                {"worldgen/worldgen_build_v1.json", "worldgen_build_v1"},
                {"worldgen/worldgen_build_daily_v1.json", "worldgen_build_daily_v1"}
        };
        java.util.regex.Pattern agentTypePattern = java.util.regex.Pattern.compile("\"agentType\"\\s*:\\s*\"([^\"]+)\"");
        for (String[] workflow : workflows) {
            String resource = workflow[0];
            String workflowCode = workflow[1];
            String json;
            try (var in = getClass().getClassLoader().getResourceAsStream(resource)) {
                assertNotNull(in, "工作流定义缺失：" + resource);
                json = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }
            var matcher = agentTypePattern.matcher(json);
            int seen = 0;
            while (matcher.find()) {
                seen++;
                String agentType = matcher.group(1);
                assertNotNull(WorldGenAiNodeExecutor.promptCodeOf(workflowCode, agentType),
                        resource + " 的 agentType 没有提示词模板映射：" + agentType);
                assertNotNull(WorldGenDimensions.dimKeyOf(agentType), "维度键映射缺失：" + agentType);
            }
            assertTrue(seen >= 6, resource + " 未解析到 agentType（至少应有 6 个维度节点）");
        }
        // 两档同名槽位的模板不能是同一份：日常版校验的是 common_sense/festivals/daily_supplies，
        // 共用正常版模板会让模型按 power_system 那套字段产出，必然校验失败。
        assertNotEquals(WorldGenAiNodeExecutor.promptCodeOf("worldgen_build_v1", "novel-worldbuilder-corelaws"),
                WorldGenAiNodeExecutor.promptCodeOf("worldgen_build_daily_v1", "novel-worldbuilder-corelaws"),
                "核心法则两档必须各用一份模板");
    }

    /**
     * 开跑前的模板预检：缺配的 Agent 节点一次列全（带标签与 agentType），已配齐的不误报。
     *
     * <p>为什么单独守这条：预检漏报等于回到「跑到该维度才失败、前面的维度已经付过费」；
     * 误报则会把一个本来能跑的工作流整条拦住。</p>
     */
    @Test
    void relationWebThinAnchorSpendsOneRetry() {
        String roster = "{\"characters\":["
                + "{\"name\":\"陈阿桂\",\"role\":\"船行东家\",\"gender\":\"女\",\"age\":\"25\"},"
                + "{\"name\":\"陈阿福\",\"role\":\"船工头\",\"gender\":\"男\",\"age\":\"24\"}]}";
        // The first sample leaves one character with a single tie: that costs one retry.
        String thin = "{\"relations\":[],\"attached\":[{\"anchor\":\"陈阿桂\",\"type\":\"PARENT\"}]}";
        String complete = "{\"relations\":[{\"from\":\"陈阿桂\",\"to\":\"陈阿福\",\"type\":\"FRIEND\","
                + "\"label\":\"旧识\",\"note\":\"一条船上的搭档\"}],\"attached\":["
                + "{\"anchor\":\"陈阿桂\",\"type\":\"PARENT\"},"
                + "{\"anchor\":\"陈阿福\",\"type\":\"FRIEND\"}]}";
        when(aiChatGateway.chatCompletion(anyLong(), anyLong(), any(), any()))
                .thenReturn(new AiChatResult(thin, "doubao", 10, 10, 20, null, null, 9L))
                .thenReturn(new AiChatResult(complete, "doubao", 20, 20, 40, null, null, 9L));

        NodeExecutionResult result = executor.execute(relationWebCtx(roster));

        assertEquals(WorldGenStatus.SUCCEEDED, result.status());
        verify(aiChatGateway, times(2)).chatCompletion(anyLong(), anyLong(), any(), any());
        ArgumentCaptor<AiChatRequest> captor = ArgumentCaptor.forClass(AiChatRequest.class);
        verify(aiChatGateway, times(2)).chatCompletion(anyLong(), anyLong(), any(), captor.capture());
        String retryPrompt = captor.getAllValues().get(1).messages().get(1).content();
        assertTrue(retryPrompt.contains("不足"), "重试提示必须说明谁不足几条：" + retryPrompt);
        assertTrue(result.outputJson().contains("\"attached\""), result.outputJson());
    }

    @Test
    void relationWebWithoutCastTiesSpendsOneRetry() {
        String roster = "{\"characters\":["
                + "{\"name\":\"陈阿桂\",\"role\":\"船行东家\",\"gender\":\"女\",\"age\":\"25\"},"
                + "{\"name\":\"陈阿福\",\"role\":\"船工头\",\"gender\":\"男\",\"age\":\"24\"}]}";
        // Two ties per character, all of them attached: the slots are full, yet the cast is isolated.
        String split = "{\"relations\":[],\"attached\":["
                + "{\"anchor\":\"陈阿桂\",\"type\":\"PARENT\"},{\"anchor\":\"陈阿桂\",\"type\":\"FRIEND\"},"
                + "{\"anchor\":\"陈阿福\",\"type\":\"PARENT\"},{\"anchor\":\"陈阿福\",\"type\":\"FRIEND\"}]}";
        String tied = "{\"relations\":[{\"from\":\"陈阿桂\",\"to\":\"陈阿福\",\"type\":\"FRIEND\","
                + "\"label\":\"旧识\",\"note\":\"一条船上的搭档\"}],\"attached\":["
                + "{\"anchor\":\"陈阿桂\",\"type\":\"PARENT\"},"
                + "{\"anchor\":\"陈阿福\",\"type\":\"PARENT\"}]}";
        when(aiChatGateway.chatCompletion(anyLong(), anyLong(), any(), any()))
                .thenReturn(new AiChatResult(split, "doubao", 10, 10, 20, null, null, 9L))
                .thenReturn(new AiChatResult(tied, "doubao", 20, 20, 40, null, null, 9L));

        NodeExecutionResult result = executor.execute(relationWebCtx(roster));

        assertEquals(WorldGenStatus.SUCCEEDED, result.status());
        verify(aiChatGateway, times(2)).chatCompletion(anyLong(), anyLong(), any(), any());
        ArgumentCaptor<AiChatRequest> captor = ArgumentCaptor.forClass(AiChatRequest.class);
        verify(aiChatGateway, times(2)).chatCompletion(anyLong(), anyLong(), any(), captor.capture());
        String retryPrompt = captor.getAllValues().get(1).messages().get(1).content();
        assertTrue(retryPrompt.contains("核心角色之间只有 0 条关系"), retryPrompt);
        assertTrue(result.outputJson().contains("\"relations\""), result.outputJson());
    }

    /** 关系网节点的上下文：上游带已生成的阵容，供「每人 2-4 条」判定使用。 */
    private NodeExecutionContext relationWebCtx(String rosterJson) {
        WorkflowNode node = new WorkflowNode();
        node.setId("agent_relation_web");
        node.setLabel("核心角色关系网设计");
        node.setNodeType("agent");
        node.setAgentType(WorldGenAiNodeExecutor.AGENT_RELATION_WEB);
        node.setFirstMessage("【Cast】\n{{agent_roster_output}}\n\n选择关系并输出 JSON。");
        node.setOutputVariable("agent_relation_web_output");
        return new NodeExecutionContext(10L, 5L, WorldGenCharacterService.CODE_CHARACTER_V1, node,
                "【Cast】\n" + rosterJson + "\n\n选择关系并输出 JSON。",
                Map.of("language", "中文"),
                Map.of(WorldGenCharacterService.VAR_ROSTER_OUTPUT, rosterJson), Set.of());
    }

    @Test
    void relationWebAgentTypeHasPromptTemplate() {
        // 关系网节点与阵容/深度同属 character 工作流：漏映射只会在跑到该节点时才失败，
        // 而阵容与深度的 AI 费用已经花掉了。
        assertEquals(PromptCatalog.CODE_WORLDGEN_RELATION_WEB,
                WorldGenAiNodeExecutor.promptCodeOf(WorldGenCharacterService.CODE_CHARACTER_V1,
                        WorldGenAiNodeExecutor.AGENT_RELATION_WEB));
    }

    @Test
    void missingPromptTemplatesListsEveryUnmappedAgentNode() {
        WorkflowDefinition def = new WorkflowDefinition();
        def.setCode("worldgen_build_daily_v1");
        def.setNodes(List.of(
                agentNode("agent_a", "维度一：人际与营生", "novel-worldbuilder-dailylife"),
                agentNode("agent_b", "维度二：未知维度", "novel-worldbuilder-unknown"),
                agentNode("agent_c", "维度三：同一缺配维度", "novel-worldbuilder-unknown"),
                agentNode("script_x", "脚本节点", null)));

        List<String> missing = WorldGenAiNodeExecutor.missingPromptTemplates(def);
        assertEquals(1, missing.size(), "同一 agentType 只报一次：" + missing);
        assertTrue(missing.get(0).contains("维度二：未知维度"), missing.get(0));
        assertTrue(missing.get(0).contains("novel-worldbuilder-unknown"), missing.get(0));
        assertTrue(WorldGenAiNodeExecutor.missingPromptTemplates(null).isEmpty(), "空定义不产生缺失项");
    }

    /** 构造预检用例的节点（agentType 为空即脚本节点，预检应跳过） */
    private static WorkflowNode agentNode(String id, String label, String agentType) {
        WorkflowNode node = new WorkflowNode();
        node.setId(id);
        node.setLabel(label);
        node.setNodeType(agentType == null ? "script" : "agent");
        node.setAgentType(agentType);
        return node;
    }
}

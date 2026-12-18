package com.holzyn.actor.domain.agent.memory;

import com.holzyn.actor.shared.dto.ai.AiChatRequest;
import com.holzyn.actor.shared.dto.ai.AiChatResult;
import com.holzyn.actor.shared.dto.memory.KnowledgeHit;
import com.holzyn.actor.ai.spring.AiSpringChatGateway;
import com.holzyn.actor.domain.agent.context.AgentCallContext;
import com.holzyn.actor.domain.debug.service.AiCallContext;
import com.holzyn.actor.domain.debug.service.AiCallTrace;
import com.holzyn.actor.domain.knowledge.service.KnowledgeRetrievalService;
import com.holzyn.actor.domain.memory.service.AgentMemoryService;
import com.holzyn.actor.domain.memory.entity.ActorMemory;
import com.holzyn.actor.domain.memory.repository.ActorMemoryRepository;
import com.holzyn.actor.shared.port.PromptCatalog;
import com.holzyn.actor.domain.usage.service.UsageLogService;
import com.holzyn.actor.domain.world.service.WorldClockService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for the proactive memory retrieval of ProactiveRetrievalService, following the Ask Only When Needed
 * approach of ProactAgent.
 *
 * It verifies the gate (switch and blank situation), the AI verdict (need true or false, parse failure and fail-open),
 * the three-source retrieval (character memories, world chronicle and knowledge cards, with cross-source
 * deduplication), the assembly of the proactively recalled section with budget truncation, the cooldown that prevents
 * asking again right after need=true, and the trace target of stepType=proactive_retrieval with a ref prefix.
 */
class ProactiveRetrievalServiceTest {

    private final Consumer<AiCallTrace>[] capturedSink = new Consumer[1];
    private final List<AiCallTrace> traces = new ArrayList<>();

    private ProactiveRetrievalService service;
    private ActorMemoryRepository memoryRepository;
    private AgentMemoryService agentMemoryService;
    private KnowledgeRetrievalService knowledgeRetrievalService;
    private WorldClockService worldClockService;
    private PromptCatalog promptTemplateService;
    /** and: AI calls and usage records go through contracts, so the mock types must be ports, not implementations. */
    private com.holzyn.actor.shared.port.AiGateway aiChatGateway;
    private com.holzyn.actor.shared.port.UsageMeter usageLogService;

    @BeforeEach
    void setUp() {
        service = new ProactiveRetrievalService();
        // the trace now goes out through AgentCallContext and TraceContextPort, and an unbound port is a no-op.
        AgentCallContext.bind(new com.holzyn.actor.domain.ops.plugin.TraceContextPortAdapter());
        memoryRepository = mock(ActorMemoryRepository.class);
        agentMemoryService = mock(AgentMemoryService.class);
        knowledgeRetrievalService = mock(KnowledgeRetrievalService.class);
        worldClockService = mock(WorldClockService.class);
        promptTemplateService = mock(PromptCatalog.class);
        aiChatGateway = mock(com.holzyn.actor.shared.port.AiGateway.class);
        usageLogService = mock(com.holzyn.actor.shared.port.UsageMeter.class);
        ReflectionTestUtils.setField(service, "memoryRepository",
                com.holzyn.actor.testsupport.ViewFixtures.memoryQueryPort(memoryRepository, null));
        ReflectionTestUtils.setField(service, "agentMemoryService",
                com.holzyn.actor.testsupport.ViewFixtures.memoryQueryPort(agentMemoryService));
        ReflectionTestUtils.setField(service, "knowledgeRetrievalService", knowledgeRetrievalService);
        ReflectionTestUtils.setField(service, "worldClockService", worldClockService);
        ReflectionTestUtils.setField(service, "promptTemplateService", promptTemplateService);
        ReflectionTestUtils.setField(service, "aiChatGateway", aiChatGateway);
        ReflectionTestUtils.setField(service, "usageLogService", usageLogService);
        // Determinism for the test: top-k=3 and a cooldown of two game hours.
        ReflectionTestUtils.setField(service, "topK", 3);
        ReflectionTestUtils.setField(service, "cooldownGameHours", 2L);
    }

    @AfterEach
    void tearDown() {
        AiCallContext.setSink(null);
        AgentCallContext.bind(null);
        AiCallContext.clearProactiveSegment();
    }

    private void captureTraces() {
        capturedSink[0] = traces::add;
        AiCallContext.setSink(capturedSink[0]);
    }

    /** Filters out the proactive retrieval step traces, which use stepType=proactive_retrieval; AI call rows share the scene name but use stepType=ai_call. */
    private List<AiCallTrace> proactiveTraces() {
        return traces.stream().filter(t -> ProactiveRetrievalService.STEP_TYPE_PROACTIVE_RETRIEVAL.equals(t.getStepType())).toList();
    }

    private void stubGateway(String json) throws Exception {
        when(promptTemplateService.render(anyLong(), eq(100L), eq(ProactiveRetrievalService.SCENE_PROACTIVE_RETRIEVAL), any()))
                .thenReturn("prompt");
        when(promptTemplateService.systemMessage(anyLong(), eq(100L), eq(ProactiveRetrievalService.SCENE_PROACTIVE_RETRIEVAL), any()))
                .thenReturn("你只输出严格的 JSON 对象，不输出任何其他文字。");
        when(aiChatGateway.chatCompletion(anyLong(), eq(100L), any(), any(AiChatRequest.class)))
                .thenReturn(new AiChatResult(json, "qwen", 100, 50, 150, 0, 100, 1L));
    }

    private void stubClock() {
        when(worldClockService.gameHourAt(eq(100L), any(LocalDateTime.class))).thenReturn(100L);
    }

    private ActorMemory memory(Long id, Long charId, String content) {
        ActorMemory m = new ActorMemory();
        m.setId(id);
        m.setProjectId(100L);
        m.setCharacterId(charId);
        m.setCharacterRef(charId == null ? null : "npc:" + charId);
        m.setContent(content);
        m.setImportance(3);
        m.setDeleted(0);
        m.setCreatedAt(LocalDateTime.now());
        return m;
    }

    private ActorMemory projectMemory(Long id, String content) {
        ActorMemory m = new ActorMemory();
        m.setId(id);
        m.setProjectId(100L);
        m.setCharacterId(null);
        m.setContent(content);
        m.setImportance(4);
        m.setDeleted(0);
        m.setCreatedAt(LocalDateTime.now());
        return m;
    }

    // ==================== Gate ====================

    /** With the master switch off the work is skipped, with no AI call and no trace. */
    @Test
    void skipsWhenDisabled() throws Exception {
        captureTraces();
        ReflectionTestUtils.setField(service, "enabled", false);
        assertNull(service.maybeRetrieve(100L, "npc:3", 1L, "茶馆里坐着几个人"));
        assertTrue(proactiveTraces().isEmpty(), "开关关不写 trace");
        verify(aiChatGateway, never()).chatCompletion(anyLong(), anyLong(), any(), any());
    }

    /** A blank situation is skipped, because there is no input for the verdict. */
    @Test
    void skipsWhenBlankSituation() throws Exception {
        captureTraces();
        assertNull(service.maybeRetrieve(100L, "npc:3", 1L, null));
        assertNull(service.maybeRetrieve(100L, "npc:3", 1L, "   "));
        assertTrue(proactiveTraces().isEmpty());
        verify(aiChatGateway, never()).chatCompletion(anyLong(), anyLong(), any(), any());
    }

    // ==================== AI verdict ====================

    /** need=false retrieves nothing and starts no cooldown, while a need=false trace is written for audit. */
    @Test
    void needFalseNoRetrievalAndNoCooldown() throws Exception {
        captureTraces();
        stubGateway("{\"need\": false, \"query\": \"\", \"reason\": \"熟悉场景无需回想\"}");
        stubClock();
        assertNull(service.maybeRetrieve(100L, "npc:3", 1L, "茶馆里坐着几个人"));
        List<AiCallTrace> tr = proactiveTraces();
        assertEquals(1, tr.size(), "need=false 留痕一条");
        assertTrue(tr.get(0).getContent().startsWith("ref=npc:3 "), "content 带 ref 前缀");
        assertTrue(tr.get(0).getContent().contains("need=false"), "need=false 标记");
        // No cooldown is set, because need=false is not a recall, so the second call still runs the verdict.
        stubGateway("{\"need\": true, \"query\": \"上次与张屠户的交易\", \"reason\": \"想起\"}");
        stubMemoryOnly();
        ProactiveRetrievalService.ProactiveResult r = service.maybeRetrieve(100L, "npc:3", 1L, "茶馆里坐着几个人");
        assertNotNull(r, "need=false 不进入冷却，第二次可再判定");
        verify(aiChatGateway, times(2)).chatCompletion(anyLong(), eq(100L), any(), any());
    }

    /** need=true with a hit in all three sources assembles the proactively recalled section and writes a need=true trace. */
    @Test
    void needTrueRetrievesThreeSources() throws Exception {
        captureTraces();
        stubGateway("{\"need\": true, \"query\": \"上次与张屠户的交易他提过什么要求\", \"reason\": \"关系到本次交易\"}");
        stubClock();
        when(agentMemoryService.retrieve(eq(100L), eq("npc:3"), eq("上次与张屠户的交易他提过什么要求"), eq(3)))
                .thenReturn(List.of(memory(11L, 3L, "上次交易时张屠户说过自家铺子的米是从邻县进的")));
        when(memoryRepository.findByProjectIdAndCharacterIdIsNullAndDeletedOrderByCreatedAtDesc(100L, 0))
                .thenReturn(List.of(projectMemory(22L, "村口粮仓前夜失火，村长带人扑灭了")));
        when(knowledgeRetrievalService.search(eq(1L), eq(100L), eq(3L),
                eq("上次与张屠户的交易他提过什么要求"), eq(3)))
                .thenReturn(List.of(new KnowledgeHit(33L, "人物知识卡", "张屠户：卖米为生，最重信用", 0.9, 3L)));

        ProactiveRetrievalService.ProactiveResult result =
                service.maybeRetrieve(100L, "npc:3", 1L, "茶馆里坐着几个人，准备与张屠户谈米价");
        assertNotNull(result);
        assertNotNull(result.segment());
        assertTrue(result.segment().startsWith("[Recalled]"), "段以【主动想起】开头");
        assertTrue(result.segment().contains("[经历]"), "含角色记忆");
        assertTrue(result.segment().contains("[世界]"), "含世界大事记");
        assertTrue(result.segment().contains("[所知]"), "含知识卡");
        assertEquals(3, result.hits().size(), "三源各 1 条");
        // need=true trace
        List<AiCallTrace> tr = proactiveTraces();
        assertEquals(1, tr.size());
        assertTrue(tr.get(0).getContent().startsWith("ref=npc:3 "));
        assertTrue(tr.get(0).getContent().contains("need=true"));
        assertTrue(tr.get(0).getContent().contains("mem#11") && tr.get(0).getContent().contains("proj#22")
                && tr.get(0).getContent().contains("doc#33"), "trace 含三源命中 id");
    }

    /** need=true with one empty source still injects the other sources as usual. */
    @Test
    void needTruePartialSources() throws Exception {
        captureTraces();
        stubGateway("{\"need\": true, \"query\": \"村里最近的大事\", \"reason\": \"想知道近况\"}");
        stubClock();
        when(agentMemoryService.retrieve(eq(100L), eq("npc:3"), anyString(), anyInt()))
                .thenReturn(List.of(memory(11L, 3L, "我在村口见过一队陌生商贩")));
        when(memoryRepository.findByProjectIdAndCharacterIdIsNullAndDeletedOrderByCreatedAtDesc(100L, 0))
                .thenReturn(List.of());
        when(knowledgeRetrievalService.search(anyLong(), eq(100L), eq(3L), anyString(), anyInt()))
                .thenReturn(List.of());
        ProactiveRetrievalService.ProactiveResult result =
                service.maybeRetrieve(100L, "npc:3", 1L, "独自走在村口");
        assertNotNull(result);
        assertTrue(result.segment().contains("[经历]"), "仅角色记忆源注入");
        assertFalse(result.segment().contains("[世界]"), "无世界大事记不注入");
        assertEquals(1, result.hits().size());
    }

    /** need=true with no hit in any source writes a trace and injects nothing, which is the fail-open zero-injection path. */
    @Test
    void needTrueNoHits() throws Exception {
        captureTraces();
        stubGateway("{\"need\": true, \"query\": \"一件我没听说过的事\", \"reason\": \"想查证\"}");
        stubClock();
        when(agentMemoryService.retrieve(eq(100L), eq("npc:3"), anyString(), anyInt())).thenReturn(List.of());
        when(memoryRepository.findByProjectIdAndCharacterIdIsNullAndDeletedOrderByCreatedAtDesc(100L, 0))
                .thenReturn(List.of());
        when(knowledgeRetrievalService.search(anyLong(), eq(100L), eq(3L), anyString(), anyInt())).thenReturn(List.of());
        assertNull(service.maybeRetrieve(100L, "npc:3", 1L, "听到一件奇怪的事"));
        List<AiCallTrace> tr = proactiveTraces();
        assertEquals(1, tr.size());
        assertTrue(tr.get(0).getContent().contains("need=true"), "need=true 无命中也留痕");
        assertTrue(tr.get(0).getContent().contains("检索无命中"));
    }

    /** need=true without a query degrades to retrieving with the situational text, which is the fail-open fallback. */
    @Test
    void needTrueEmptyQueryFallsBackToSituation() throws Exception {
        captureTraces();
        stubGateway("{\"need\": true, \"query\": \"\", \"reason\": \"想起来了\"}");
        stubClock();
        when(agentMemoryService.retrieve(eq(100L), eq("npc:3"), anyString(), anyInt()))
                .thenReturn(List.of(memory(11L, 3L, "茶馆老板娘今日换了新茶")));
        when(memoryRepository.findByProjectIdAndCharacterIdIsNullAndDeletedOrderByCreatedAtDesc(100L, 0))
                .thenReturn(List.of());
        when(knowledgeRetrievalService.search(anyLong(), eq(100L), eq(3L), anyString(), anyInt())).thenReturn(List.of());
        ProactiveRetrievalService.ProactiveResult result =
                service.maybeRetrieve(100L, "npc:3", 1L, "走进茶馆，老板娘正招呼客人");
        assertNotNull(result, "query 空 → 情境文本检索仍可命中");
        verify(agentMemoryService).retrieve(eq(100L), eq("npc:3"), org.mockito.ArgumentMatchers.contains("茶馆"), anyInt());
    }

    /** A failed AI verdict caused by a gateway exception is skipped fail-open, writing no proactive trace and starting no cooldown. */
    @Test
    void failOpenOnAiFailure() throws Exception {
        captureTraces();
        when(promptTemplateService.render(anyLong(), eq(100L), eq(ProactiveRetrievalService.SCENE_PROACTIVE_RETRIEVAL), any()))
                .thenReturn("prompt");
        when(promptTemplateService.systemMessage(anyLong(), eq(100L), eq(ProactiveRetrievalService.SCENE_PROACTIVE_RETRIEVAL), any()))
                .thenReturn("system");
        when(aiChatGateway.chatCompletion(anyLong(), eq(100L), any(), any(AiChatRequest.class)))
                .thenThrow(new RuntimeException("gateway down"));
        assertNull(service.maybeRetrieve(100L, "npc:3", 1L, "情境"));
        assertTrue(proactiveTraces().isEmpty(), "AI 失败不写 proactive trace");
        // No cooldown is set, so the next call can retry.
        stubGateway("{\"need\": true, \"query\": \"某事\", \"reason\": \"r\"}");
        stubClock();
        when(agentMemoryService.retrieve(eq(100L), eq("npc:3"), anyString(), anyInt()))
                .thenReturn(List.of(memory(11L, 3L, "一些记忆")));
        when(memoryRepository.findByProjectIdAndCharacterIdIsNullAndDeletedOrderByCreatedAtDesc(100L, 0))
                .thenReturn(List.of());
        when(knowledgeRetrievalService.search(anyLong(), eq(100L), eq(3L), anyString(), anyInt())).thenReturn(List.of());
        assertNotNull(service.maybeRetrieve(100L, "npc:3", 1L, "情境"), "AI 失败不冷却，下次可重试");
    }

    /** An illegal verdict JSON is skipped fail-open. */
    @Test
    void invalidVerdictFailsOpen() throws Exception {
        captureTraces();
        stubGateway("不是JSON");
        assertNull(service.maybeRetrieve(100L, "npc:3", 1L, "情境"));
        assertTrue(proactiveTraces().isEmpty());
    }

    /** Batch 4 alignment of the memory and reflection chain with segment 2F: the proactive retrieval verdict is prefixed with memoryChainContext made of segments 1A, 1C, 2D and 2E. */
    @Test
    void judgePrependsMemoryChainContextToPrompt() throws Exception {
        captureTraces();
        com.holzyn.actor.domain.agent.context.AiContextInjector injector =
                mock(com.holzyn.actor.domain.agent.context.AiContextInjector.class);
        when(injector.memoryChainContext(eq(100L), eq("npc:3"), any()))
                .thenReturn("【World setting】\n青禾村四面环山。\n\n【Who you are】\n姓名：林安\n\n"
                        + "【World now】\n世界历 0420-05-15 06时00分 · 夏季\n\n【Current state】\n- 需求：饥饿 68/100（略饿）");
        ReflectionTestUtils.setField(service, "aiContextInjector", injector);
        stubGateway("{\"need\": false, \"query\": \"\", \"reason\": \"日常熟悉场景，无需额外想起\"}");
        stubClock();
        stubMemoryOnly();
        assertNull(service.maybeRetrieve(100L, "npc:3", 1L, "日常情境"));
        // Capture the real request: the user message must be prefixed with the memory chain segments, that is segment
        // 1A worldview, segment 1C character card, segment 2D world dynamics and segment 2E state.
        org.mockito.ArgumentCaptor<AiChatRequest> reqCaptor = org.mockito.ArgumentCaptor.forClass(AiChatRequest.class);
        verify(aiChatGateway).chatCompletion(anyLong(), eq(100L), any(), reqCaptor.capture());
        String user = reqCaptor.getValue().messages().get(1).content();
        assertTrue(user.contains("【World setting】"), "应含段1A世界观: " + user);
        assertTrue(user.contains("【Who you are】"), "应含段1C角色卡: " + user);
        assertTrue(user.contains("【World now】"), "应含段2D世界动态: " + user);
        assertTrue(user.contains("【Current state】"), "应含段2E当前状态: " + user);
        assertTrue(user.contains("日常熟悉场景") || user.contains("prompt"), "模板仍在注入段之后: " + user);
    }

    // ==================== Cooldown ====================

    /** need=true starts a cooldown, during which a new self-query is skipped without calling the AI again. */
    @Test
    void cooldownAfterNeedTrueBlocksSecondAttempt() throws Exception {
        captureTraces();
        stubGateway("{\"need\": true, \"query\": \"上次交易的事\", \"reason\": \"想起\"}");
        stubClock();
        stubMemoryOnly();
        assertNotNull(service.maybeRetrieve(100L, "npc:3", 1L, "情境一"));
        verify(aiChatGateway, times(1)).chatCompletion(anyLong(), eq(100L), any(), any());
        // The second call in the same game hour has a difference of 0, below 2, so the cooldown skips it without
        // calling the AI again.
        assertNull(service.maybeRetrieve(100L, "npc:3", 1L, "情境二"));
        verify(aiChatGateway, times(1)).chatCompletion(anyLong(), eq(100L), any(), any());
        assertTrue(proactiveTraces().stream().noneMatch(t -> t.getContent() != null && t.getContent().contains("need=false")),
                "冷却跳过不写 need=false trace");
    }

    /** Cooldown window check, package visible: a game hour difference below the cooldown means still cooling down. */
    @Test
    void withinCooldownWindowGameHours() {
        LocalDateTime last = LocalDateTime.now().minusMinutes(10);
        // The last call was at 100 hours and now is 101 hours, a difference of 1 below 2, so the window is still
        // cooling down.
        when(worldClockService.gameHourAt(eq(100L), any(LocalDateTime.class))).thenAnswer(inv -> {
            LocalDateTime at = inv.getArgument(1);
            return Math.abs(java.time.Duration.between(last, at).getSeconds()) < 5 ? 100L : 101L;
        });
        assertTrue(service.withinCooldownWindow(100L, last), "1 游戏小时差 < 2 → 冷却内");
    }

    /** Cooldown window check: a difference at or above the cooldown means the window expired and the work passes. */
    @Test
    void withinCooldownWindowExpired() {
        LocalDateTime last = LocalDateTime.now().minusMinutes(10);
        when(worldClockService.gameHourAt(eq(100L), any(LocalDateTime.class))).thenAnswer(inv -> {
            LocalDateTime at = inv.getArgument(1);
            return Math.abs(java.time.Duration.between(last, at).getSeconds()) < 5 ? 100L : 103L;
        });
        assertFalse(service.withinCooldownWindow(100L, last), "3 游戏小时差 ≥ 2 → 已过期");
    }

    /** A cooldown of 0 disables cooling and always passes. */
    @Test
    void cooldownZeroAlwaysAllows() {
        ReflectionTestUtils.setField(service, "cooldownGameHours", 0L);
        assertFalse(service.withinCooldownWindow(100L, LocalDateTime.now().minusMinutes(1)), "冷却 0 恒放行");
    }

    /** When the world clock is unavailable the check falls back to real hours, so a difference below two hours still counts as cooling down. */
    @Test
    void withinCooldownWindowRealTimeFallback() {
        ReflectionTestUtils.setField(service, "worldClockService", null);
        assertTrue(service.withinCooldownWindow(100L, LocalDateTime.now().minusMinutes(1)), "回退真实时间仍冷却内");
        assertFalse(service.withinCooldownWindow(100L, LocalDateTime.now().minusHours(5)), "超真实 2 小时已过期");
    }

    // ==================== Static pure logic ====================

    /** parseVerdict fully parses need=true. */
    @Test
    void parseVerdictNeedTrue() {
        var v = ProactiveRetrievalService.parseVerdict(
                "{\"need\": true, \"query\": \"上次与张屠户的交易\", \"reason\": \"关系到本次交易\"}");
        assertNotNull(v);
        assertTrue(v.need());
        assertEquals("上次与张屠户的交易", v.query());
        assertEquals("关系到本次交易", v.reason());
    }

    /** parseVerdict parses need=false. */
    @Test
    void parseVerdictNeedFalse() {
        var v = ProactiveRetrievalService.parseVerdict("{\"need\": false, \"reason\": \"熟悉\"}");
        assertNotNull(v);
        assertFalse(v.need());
        assertNull(v.query());
    }

    /** parseVerdict returns null for illegal or blank input. */
    @Test
    void parseVerdictInvalid() {
        assertNull(ProactiveRetrievalService.parseVerdict(null));
        assertNull(ProactiveRetrievalService.parseVerdict(""));
        assertNull(ProactiveRetrievalService.parseVerdict("not json"));
        assertNull(ProactiveRetrievalService.parseVerdict("{\"query\": \"x\"}"));
    }

    /** buildSegment renders the label of each source, and no hit yields an empty string. */
    @Test
    void buildSegmentRenders() {
        String seg = ProactiveRetrievalService.buildSegment("q", "r", List.of(
                new ProactiveRetrievalService.Hit("mem", 1L, "经历A"),
                new ProactiveRetrievalService.Hit("proj", 2L, "世界B"),
                new ProactiveRetrievalService.Hit("doc", 3L, "所知C")), 300);
        assertTrue(seg.startsWith("[Recalled]"));
        assertTrue(seg.contains("[经历] 经历A"));
        assertTrue(seg.contains("[世界] 世界B"));
        assertTrue(seg.contains("[所知] 所知C"));
        assertEquals("", ProactiveRetrievalService.buildSegment("q", "r", List.of(), 300));
        assertEquals("", ProactiveRetrievalService.buildSegment("q", "r", null, 300));
    }

    /** buildSegment follows the decision that there is no token budget, so every hit is injected in full and nothing is dropped for budget reasons. */
    @Test
    void buildSegmentKeepsAllHitsWithoutBudget() {
        String longText = "长".repeat(500);
        String seg = ProactiveRetrievalService.buildSegment("q", "r", List.of(
                new ProactiveRetrievalService.Hit("mem", 1L, longText),
                new ProactiveRetrievalService.Hit("proj", 2L, longText)), 64);
        assertTrue(seg.contains("[经历]"), "首条保留");
        assertTrue(seg.contains("[世界]"), "不设预算：后续命中全量保留（此前按 token 预算丢弃）");
    }

    /** maxTokensOf defaults to 300 and falls back for 0 or a negative value. */
    @Test
    void maxTokensOfDefault() {
        assertEquals(300, ProactiveRetrievalService.maxTokensOf(0));
        assertEquals(300, ProactiveRetrievalService.maxTokensOf(-5));
        assertEquals(200, ProactiveRetrievalService.maxTokensOf(200));
    }

    /** kindLabel maps mem, proj and doc to their labels. */
    @Test
    void kindLabel() {
        assertEquals("经历", ProactiveRetrievalService.kindLabel("mem"));
        assertEquals("世界", ProactiveRetrievalService.kindLabel("proj"));
        assertEquals("所知", ProactiveRetrievalService.kindLabel("doc"));
        assertEquals("记忆", ProactiveRetrievalService.kindLabel("other"));
    }

    /** abbreviate truncates and appends an ellipsis. */
    @Test
    void abbreviateTrims() {
        assertNull(ProactiveRetrievalService.abbreviate(null, 5));
        assertNull(ProactiveRetrievalService.abbreviate("   ", 5));
        assertEquals("12345…", ProactiveRetrievalService.abbreviate("1234567890", 5));
        assertEquals("abc", ProactiveRetrievalService.abbreviate("abc", 5));
    }

    // ==================== Private helpers ====================

    private void stubMemoryOnly() {
        when(agentMemoryService.retrieve(eq(100L), eq("npc:3"), anyString(), anyInt()))
                .thenReturn(List.of(memory(11L, 3L, "我上回在茶馆见过一个熟客")));
        when(memoryRepository.findByProjectIdAndCharacterIdIsNullAndDeletedOrderByCreatedAtDesc(100L, 0))
                .thenReturn(List.of());
        when(knowledgeRetrievalService.search(anyLong(), eq(100L), eq(3L), anyString(), anyInt())).thenReturn(List.of());
    }
}

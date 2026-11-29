package com.holzyn.actor.ai.decision;

import com.holzyn.actor.shared.dto.AiProviderConfig;
import com.holzyn.actor.ai.decision.adapter.DecisionAdapters;
import com.holzyn.actor.ai.decision.adapter.LayaAdapter;
import com.holzyn.actor.ai.decision.adapter.NanojevAdapter;
import com.holzyn.actor.ai.decision.adapter.StrandsDeciderAdapter;
import com.holzyn.actor.ai.decision.local.DecisionLocalRuntime;
import com.holzyn.actor.ai.decision.local.DecisionLocalStore;
import com.holzyn.actor.ai.decision.protocol.JevSystemOneProtocol;
import com.holzyn.actor.ai.decision.protocol.NanojevBatchProtocol;
import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.domain.debug.service.AiCallContext;
import com.holzyn.actor.shared.port.AiProviderPort;
import com.holzyn.actor.shared.port.AiTraceHandle;
import com.holzyn.actor.shared.port.AiTracePort;
import com.holzyn.actor.shared.port.TraceContextPort;
import com.holzyn.actor.shared.dto.AiUsageRecord;
import com.holzyn.actor.shared.port.UsageMeter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * N1 接入基建单测：DecisionCallClient（契约构造→HTTP→解析→记账→fail-closed 全链路）。
 *
 * <p>测试纪律（V1.3 第六层）：字段注入 + {@code ReflectionTestUtils.setField}，不改构造器；
 * HTTP 层注入内存 fake executor（零网络）；AI 不真实调用；分布级断言（argmax 项）而非点断言。</p>
 *
 * <p>所属模块：ai/decision（N 轨道 N1）</p>
 */
class DecisionCallClientTest {

    /** 官方样例响应（与 {@link DecisionResponseTest#OFFICIAL_SAMPLE} 同源）。 */
    private static final String SAMPLE_RESPONSE = """
            {"execution":{"device":"cuda:0","states":1,"questions":3,"candidate_paths":6,
              "forward_passes":1,"autoregressive_decode_steps":0,"network_model_calls":0,
              "persistent_model_load_count":1,"inference_call_index":1,"server_evaluation_seconds":0.0417},
             "states":[{"id":"s1","answers":{
               "action":{"type":"choice","probabilities":{"rest":0.145,"chat":0.376,"work":0.479},"choice":"work","value":"work"},
               "willing":{"type":"boolean","probabilities":{"false":0.194,"true":0.806},"p_true":0.806,"value":true},
               "mood":{"type":"score","probabilities":{"0":0.245,"1":0.307,"2":0.447},"score":1.20,"level":2}}}]}
            """;

    /** chat 静默回退形状（无 execution、有 choices）。 */
    private static final String CHAT_FALLBACK = """
            {"choices":[{"message":{"role":"assistant","content":"Hello!"}}],
             "model":"qwen3.6-35b-q4-un","usage":{"completion_tokens":8,"prompt_tokens":13}}
            """;

    /** 内存 fake executor：记录调用并返回脚本化结果。 */
    private static class FakeExecutor implements DecisionHttpExecutor {
        final List<String> calls = new ArrayList<>();
        final List<HttpResult> results = new ArrayList<>();
        int failFirstN = 0; // 前 N 次抛异常（重试验证）

        @Override
        public HttpResult postJson(String url, String apiKey, String bodyJson, int connectSec, int readSec) {
            calls.add("POST " + url + " key=" + apiKey);
            if (calls.size() <= failFirstN) {
                throw new RuntimeException("模拟网络故障");
            }
            return results.isEmpty() ? new HttpResult(200, SAMPLE_RESPONSE, 42) : results.remove(0);
        }

        @Override
        public HttpResult getJson(String url, String apiKey, int connectSec, int readSec) {
            calls.add("GET " + url);
            return results.isEmpty() ? new HttpResult(200, SAMPLE_RESPONSE, 10) : results.remove(0);
        }
    }

    private DecisionCallClient client;
    private DecisionProperties properties;
    private DecisionAdapters adapters;
    private DecisionLocalRuntime localRuntime;
    private AiProviderPort modelApiService;
    private AiTracePort aiTracePort;
    private AiTraceHandle trace;
    private TraceContextPort traceContextPort;
    private UsageMeter usageLogService;
    private IdentityPort currentUserProvider;
    private FakeExecutor executor;
    private Consumer<com.holzyn.actor.domain.debug.service.AiCallTrace> savedSink;

    @BeforeEach
    void setUp() {
        savedSink = null;
        // 保存并隔离静态 SINK（防其他测试类残留 sink 干扰）
        try {
            java.lang.reflect.Field f = AiCallContext.class.getDeclaredField("SINK");
            f.setAccessible(true);
            savedSink = (Consumer<com.holzyn.actor.domain.debug.service.AiCallTrace>) f.get(null);
        } catch (Exception ignored) {
            // 反射失败（JDK 约束）则保持默认 null
        }
        AiCallContext.setSink(null);

        properties = new DecisionProperties();
        properties.setEnabled(true);
        properties.setBaseUrl("https://llm.example.com/v1");
        properties.setMaxRetries(1);
        properties.setTimeoutConnectSeconds(10);
        properties.setTimeoutReadSeconds(30);
        properties.setSampling(new DecisionProperties.Sampling());
        adapters = new DecisionAdapters(List.of(
                new NanojevAdapter(new NanojevBatchProtocol()),
                new StrandsDeciderAdapter(new JevSystemOneProtocol()),
                new LayaAdapter(new JevSystemOneProtocol())));
        localRuntime = mock(DecisionLocalRuntime.class);
        modelApiService = mock(AiProviderPort.class);
        aiTracePort = mock(AiTracePort.class);
        trace = mock(AiTraceHandle.class);
        traceContextPort = mock(TraceContextPort.class);
        usageLogService = mock(UsageMeter.class);
        currentUserProvider = mock(IdentityPort.class);
        executor = new FakeExecutor();
        when(currentUserProvider.currentUserId()).thenReturn(1L);
        when(aiTracePort.begin(1L)).thenReturn(trace);
        // 上下文端口按「直接执行」桩： 起 scene/characterId 由 TraceContextPort.traceScope 承载
        org.mockito.Mockito.doAnswer(inv -> {
            Runnable action = inv.getArgument(2);
            action.run();
            return null;
        }).when(traceContextPort).traceScope(anyString(), any(), any());
        when(modelApiService.provider(1L, 1L, null)).thenReturn(
                new AiProviderConfig(67L, "https://llm.example.com/v1", "test-key", "qwen3.6-35b-q4-un", false));

        //：trace 与上下文两个端口走构造器注入（其余七个依赖仍按既有形状反射回填）
        client = new DecisionCallClient(aiTracePort, traceContextPort);
        ReflectionTestUtils.setField(client, "properties", properties);
        ReflectionTestUtils.setField(client, "adapters", adapters);
        ReflectionTestUtils.setField(client, "localRuntime", localRuntime);
        ReflectionTestUtils.setField(client, "modelApiService", modelApiService);
        ReflectionTestUtils.setField(client, "usageLogService", usageLogService);
        ReflectionTestUtils.setField(client, "currentUserProvider", currentUserProvider);
        ReflectionTestUtils.setField(client, "executor", executor);
    }

    @AfterEach
    void tearDown() {
        AiCallContext.setSink(savedSink);
    }

    /** 抓取一次用量记录： 起 UsageMeter 只收 AiUsageRecord，不再是 11 个位置参数。 */
    private AiUsageRecord captureUsage() {
        org.mockito.ArgumentCaptor<AiUsageRecord> captor =
                org.mockito.ArgumentCaptor.forClass(AiUsageRecord.class);
        verify(usageLogService).record(captor.capture());
        return captor.getValue();
    }

    private static List<DecisionState> sampleStates() {
        Map<String, DecisionQuestion> qs = DecisionState.newQuestions();
        qs.put("action", DecisionQuestion.choice("此刻最想做什么？",
                Map.of("rest", "歇一歇", "chat", "聊几句", "work", "继续干活")));
        qs.put("willing", DecisionQuestion.bool("是否愿意停下攀谈？", "不愿意", "愿意"));
        qs.put("mood", DecisionQuestion.score("此刻心情档位？", List.of("低落", "平常", "不错")));
        return List.of(DecisionState.text("s1", "青禾村·午后。孙二娘在溪边洗衣。", qs));
    }

    @Test
    @DisplayName("成功链路：真实响应解析 + trace 记账 + usage_log 0 token + 静默回退防护通过")
    void evaluateSuccessRecordsTraceAndUsage() {
        List<DecisionResponse> result = client.evaluate(1L, 1L, 1L, "decision_sample", sampleStates());
        assertNotNull(result, "成功链路必须返回响应");
        assertEquals(1, result.size());
        DecisionResponse resp = result.get(0);
        assertTrue(resp.isForwardProof(), "forward_passes=1 证明");
        assertFalse(resp.isChatFallback());
        assertEquals("work", resp.answerOf("s1", "action").choice(), "argmax=work");
        assertTrue(resp.answerOf("s1", "willing").pTrue() > 0.8);
        assertEquals(2, resp.answerOf("s1", "mood").level());

        // 请求 URL 与 Key 复用（N1 用户决策 A：Key 来自 chat provider）
        assertEquals(1, executor.calls.size());
        assertTrue(executor.calls.get(0).startsWith("POST https://llm.example.com/v1/nanojev/evaluate key=test-key"),
                "实际请求：" + executor.calls.get(0));

        // trace 记账：model/baseUrl/paramsSnapshot/raw/0 token
        verify(trace).setModel("nanojev");
        verify(trace).setBaseUrl("https://llm.example.com/v1");
        verify(trace).setStream(false);
        verify(trace).setProviderId(67L);
        verify(trace).setDecisionParams("states=1, questions=3, paths=7");
        //：state 文本走 AiTraceHandle#setUserPrompt（决策模型没有 chat 的 user 消息）
        verify(trace).setUserPrompt(anyString());
        verify(trace).setInputRaw(anyString());
        verify(trace).setOutputRaw(anyString());
        verify(trace).markSuccess(anyString(), eq("nanojev"), eq(0), eq(0), eq(0), eq(0), eq(67L));

        // usage_log：0 token（completion_tokens=0 语义），请求数/耗时维度可见
        AiUsageRecord usage = captureUsage();
        assertEquals(1L, usage.userId().longValue());
        assertEquals(1L, usage.projectId().longValue());
        assertEquals(1L, usage.characterId().longValue());
        assertEquals(67L, usage.providerId().longValue());
        assertEquals("nanojev", usage.model());
        assertEquals("decision_sample", usage.scene());
        assertEquals(0, usage.tokenIn().intValue());
        assertEquals(0, usage.tokenOut().intValue());
    }

    @Test
    @DisplayName("未启用（enabled=false / 空 base-url）→ null，零 HTTP")
    void disabledReturnsNull() {
        properties.setEnabled(false);
        assertNull(client.evaluate(1L, 1L, 1L, "decision_sample", sampleStates()));
        assertEquals(0, executor.calls.size(), "未启用不得发请求");
        properties.setEnabled(true);
        properties.setBaseUrl("  ");
        assertNull(client.evaluate(1L, 1L, 1L, "decision_sample", sampleStates()));
        assertEquals(0, executor.calls.size());
    }

    @Test
    @DisplayName("空 states → null（fail-closed）")
    void emptyStatesReturnsNull() {
        assertNull(client.evaluate(1L, 1L, 1L, "decision_sample", List.of()));
        assertEquals(0, executor.calls.size());
    }

    @Test
    @DisplayName("Key 解析失败 → null（fail-closed，不发起请求）")
    void keyResolutionFailureReturnsNull() {
        when(modelApiService.provider(1L, 1L, null))
                .thenThrow(new RuntimeException("未配置主 AI API"));
        assertNull(client.evaluate(1L, 1L, 1L, "decision_sample", sampleStates()));
        assertEquals(0, executor.calls.size());
    }

    @Test
    @DisplayName("决策模型 专用 Key 优先于主供应商 Key，且不再解析主供应商（第 3 轮：主模型=DeepSeek 官方 / 决策模型=内网网关）")
    void dedicatedApiKeyOverridesProviderKey() {
        properties.setApiKey("hk-dedicated-gateway-key");
        // 等价场景：主模型已切到 DeepSeek 官方（其 Key 在内网网关 401）——
        // 专用 Key 必须让 决策模型 完全不依赖主供应商解析结果（此处刻意让解析抛异常）
        when(modelApiService.provider(1L, 1L, null))
                .thenThrow(new RuntimeException("主供应商与 决策模型 不同网关（DeepSeek 官方 Key 在内网网关无效）"));

        List<DecisionResponse> result = client.evaluate(1L, 1L, 1L, "decision_social", sampleStates());

        assertNotNull(result, "专用 Key 场景不得因主供应商异常而 fail-closed");
        assertEquals(1, executor.calls.size());
        assertTrue(executor.calls.get(0).endsWith("key=hk-dedicated-gateway-key"),
                "请求应携带专用 Key，实际：" + executor.calls.get(0));
        // 未解析主供应商 → 供应商主键为 null（不误记为主模型供应商）
        verify(trace).setProviderId(isNull());
        verify(trace).markSuccess(anyString(), eq("nanojev"), eq(0), eq(0), eq(0), eq(0), isNull());
        AiUsageRecord dedicatedUsage = captureUsage();
        assertNull(dedicatedUsage.providerId(), "未解析主供应商 → 供应商主键为 null");
        assertEquals("decision_social", dedicatedUsage.scene());
    }

    @Test
    @DisplayName("专用 Key 为空白 → 沿用主供应商 Key 与主供应商主键（第 1/2 轮行为不变）")
    void blankDedicatedApiKeyFallsBackToProvider() {
        properties.setApiKey("   ");
        List<DecisionResponse> result = client.evaluate(1L, 1L, 1L, "decision_sample", sampleStates());

        assertNotNull(result);
        assertTrue(executor.calls.get(0).endsWith("key=test-key"), "实际请求：" + executor.calls.get(0));
        verify(trace).setProviderId(67L);
    }

    @Test
    @DisplayName("健康检查同样优先使用专用 Key（专用 Key 下主供应商解析失败仍可探活）")
    void healthCheckUsesDedicatedApiKey() {
        properties.setApiKey("hk-dedicated-gateway-key");
        when(modelApiService.provider(1L, 1L, null))
                .thenThrow(new RuntimeException("主供应商不可用"));
        executor.results.add(new DecisionHttpExecutor.HttpResult(200,
                "{\"object\":\"list\",\"data\":[{\"id\":\"nanojev\",\"owned_by\":\"local-nanojev\"}]}", 12));

        Map<String, Object> out = client.healthCheck(1L, 1L);

        assertEquals(Boolean.TRUE, out.get("ready"), "专用 Key 下探活应成功：" + out);
        assertTrue(executor.calls.get(0).contains("GET "), "healthCheck 走 GET：" + executor.calls.get(0));
    }

    @Test
    @DisplayName("HTTP 500（契约超限/服务未就绪）→ null + trace failed（fail-closed）")
    void http500ReturnsNull() {
        // maxRetries=1 → 两次尝试都会拿到 500（否则第二次会取默认样例响应而误判成功）
        executor.results.add(new DecisionHttpExecutor.HttpResult(500, "{\"code\":500,\"message\":\"Local demo limit\"}", 10));
        executor.results.add(new DecisionHttpExecutor.HttpResult(500, "{\"code\":500,\"message\":\"Local demo limit\"}", 10));
        assertNull(client.evaluate(1L, 1L, 1L, "decision_sample", sampleStates()));
        verify(trace).markFailure(any(Exception.class));
        verify(usageLogService, never()).record(any(AiUsageRecord.class));
    }

    @Test
    @DisplayName("chat 静默回退响应 → null（防假调用）")
    void chatFallbackReturnsNull() {
        executor.results.add(new DecisionHttpExecutor.HttpResult(200, CHAT_FALLBACK, 10));
        executor.results.add(new DecisionHttpExecutor.HttpResult(200, CHAT_FALLBACK, 10));
        assertNull(client.evaluate(1L, 1L, 1L, "decision_sample", sampleStates()));
        verify(trace).markFailure(any(Exception.class));
    }

    @Test
    @DisplayName("forward_passes!=1 响应 → null（静默回退防护）")
    void nonForwardProofReturnsNull() {
        executor.results.add(new DecisionHttpExecutor.HttpResult(200,
                SAMPLE_RESPONSE.replace("\"forward_passes\":1", "\"forward_passes\":2"), 10));
        executor.results.add(new DecisionHttpExecutor.HttpResult(200,
                SAMPLE_RESPONSE.replace("\"forward_passes\":1", "\"forward_passes\":2"), 10));
        assertNull(client.evaluate(1L, 1L, 1L, "decision_sample", sampleStates()));
        verify(trace).markFailure(any(Exception.class));
    }

    @Test
    @DisplayName("网络异常重试：第 1 次失败第 2 次成功（maxRetries=1），trace 记成功")
    void retriesThenSucceeds() {
        executor.failFirstN = 1;
        List<DecisionResponse> result = client.evaluate(1L, 1L, 1L, "decision_sample", sampleStates());
        assertNotNull(result, "重试后成功");
        assertEquals(2, executor.calls.size(), "失败 1 次 + 成功 1 次");
        verify(trace).markSuccess(anyString(), eq("nanojev"), eq(0), eq(0), eq(0), eq(0), eq(67L));
    }

    @Test
    @DisplayName("重试耗尽仍失败 → null（fail-closed）")
    void retriesExhaustedReturnsNull() {
        executor.failFirstN = 5; // maxRetries=1 → 最多 2 次尝试
        assertNull(client.evaluate(1L, 1L, 1L, "decision_sample", sampleStates()));
        assertEquals(2, executor.calls.size(), "恰好尝试 2 次后放弃");
        verify(trace).markFailure(any(Exception.class));
    }

    @Test
    @DisplayName("多批拆分：33 states → 2 次请求 → 2 个响应")
    void multiBatchEvaluate() {
        List<DecisionState> states = new ArrayList<>();
        for (int i = 0; i < 33; i++) {
            Map<String, DecisionQuestion> qs = DecisionState.newQuestions();
            qs.put("q", DecisionQuestion.bool("命题" + i));
            states.add(DecisionState.text("s" + i, "上下文" + i, qs));
        }
        List<DecisionResponse> result = client.evaluate(1L, 1L, 1L, "decision_sample", states);
        assertNotNull(result);
        assertEquals(2, result.size(), "32+1 两批");
        assertEquals(2, executor.calls.size(), "每批一次请求");
    }

    @Test
    @DisplayName("健康检查：协议健康端点 200 → ready；非 200 → ready=false；未配置/未启用 → ready=false")
    void healthCheck() {
        executor.results.add(new DecisionHttpExecutor.HttpResult(200,
                "{\"object\":\"list\",\"data\":[{\"id\":\"nanojev\",\"owned_by\":\"local-nanojev\"}]}", 15));
        Map<String, Object> ok = client.healthCheck(1L, 1L);
        assertEquals(Boolean.TRUE, ok.get("ready"), "健康端点 200 → ready：" + ok);
        assertEquals("ok", ok.get("reason"));
        assertEquals("nanojev", ok.get("adapter"));
        assertEquals("nanojev-batch", ok.get("protocol"));

        executor.results.add(new DecisionHttpExecutor.HttpResult(503, "{\"message\":\"loading\"}", 15));
        Map<String, Object> bad = client.healthCheck(1L, 1L);
        assertEquals(Boolean.FALSE, bad.get("ready"), "健康端点非 200 → ready=false");
        assertTrue(String.valueOf(bad.get("reason")).contains("503"), "原因应带状态码：" + bad.get("reason"));

        properties.setBaseUrl("  ");
        Map<String, Object> noBase = client.healthCheck(1L, 1L);
        assertEquals(Boolean.FALSE, noBase.get("ready"), "未配置 base-url → ready=false");

        properties.setBaseUrl("https://llm.example.com/v1");
        properties.setEnabled(false);
        Map<String, Object> disabled = client.healthCheck(1L, 1L);
        assertEquals(Boolean.FALSE, disabled.get("ready"), "未启用 → ready=false");
        assertEquals(Boolean.FALSE, disabled.get("enabled"));
    }

    @Test
    @DisplayName("适配器切换：adapter=laya 走 /systemone 协议，请求体为 state+questions（非 states 数组）")
    void layaAdapterUsesSystemOneProtocol() {
        properties.setAdapter("laya");
        properties.setBaseUrl("http://127.0.0.1:8001/v1");
        executor.results.add(new DecisionHttpExecutor.HttpResult(200, """
                {"model":"convaiinnovations/laya","answers":{
                  "action":{"type":"choice","choice":"chat","probabilities":{"rest":0.2,"chat":0.6,"work":0.2},
                            "confidence":0.6,"answer_confidence":0.9},
                  "willing":{"type":"noul","noul":0.81,"probabilities":{"false":0.19,"true":0.81}},
                  "mood":{"type":"score","score":1.63,"probabilities":{"0":0.2,"1":0.4,"2":0.4}}},
                 "usage":{"input_tokens":83,"output_tokens":1},"latency_ms":12.5}
                """, 12));

        List<DecisionResponse> result = client.evaluate(1L, 1L, 1L, "decision_sample", sampleStates());

        assertNotNull(result, "systemone 响应必须可解析");
        assertEquals(1, result.size());
        DecisionResponse resp = result.get(0);
        assertEquals("laya", client.adapterId());
        assertEquals("jev-systemone", client.protocolId());
        assertEquals("chat", resp.answerOf("s1", "action").choice());
        assertTrue(resp.answerOf("s1", "willing").pTrue() > 0.8);
        assertTrue(resp.isForwardProof(), "systemone 无 execution → 按协议语义合成一次前向证据");
        assertTrue(executor.calls.get(0).startsWith("POST http://127.0.0.1:8001/v1/systemone"),
                "实际请求：" + executor.calls.get(0));
    }

    @Test
    @DisplayName("远程形态：设置页保存的地址与适配器优先于配置文件（桌面端用户改不了 yml）")
    void remoteModeUsesSelectionBaseUrlAndAdapter() {
        // 配置文件里的默认地址可被设置页覆盖；设置页选了 laya + 自建服务，调用就必须打到自建服务
        DecisionLocalStore localStore = mock(DecisionLocalStore.class);
        DecisionLocalStore.Selection selection = new DecisionLocalStore.Selection();
        selection.setMode("api");
        selection.setAdapter("laya");
        selection.setBaseUrl("http://10.0.0.5:9300/v1");
        when(localStore.readSelection()).thenReturn(selection);
        ReflectionTestUtils.setField(client, "localStore", localStore);
        executor.results.add(new DecisionHttpExecutor.HttpResult(200, """
                {"model":"convaiinnovations/laya","answers":{
                  "action":{"type":"choice","choice":"rest","probabilities":{"rest":0.6,"chat":0.2,"work":0.2}},
                  "willing":{"type":"noul","noul":0.22,"probabilities":{"false":0.78,"true":0.22}},
                  "mood":{"type":"score","score":0.91,"probabilities":{"0":0.5,"1":0.3,"2":0.2}}},
                 "latency_ms":9.0}
                """, 9));

        List<DecisionResponse> result = client.evaluate(1L, 1L, 1L, "decision_sample", sampleStates());

        assertNotNull(result, "按选择解析出的端点必须可调用");
        assertEquals("laya", client.adapterId(), "适配器以设置页选择为准");
        assertEquals("api", client.mode());
        assertEquals("http://10.0.0.5:9300/v1", client.baseUrl(), "端点以设置页保存的地址为准");
        assertTrue(executor.calls.get(0).startsWith("POST http://10.0.0.5:9300/v1/systemone"),
                "实际请求：" + executor.calls.get(0));
    }

    @Test
    @DisplayName("单 state 协议多 state：逐 state 调用后合并成一个响应（不丢答案）")
    void systemOneMergesMultipleStates() {
        properties.setAdapter("strands-decider-2b");
        properties.setBaseUrl("http://127.0.0.1:8000/v1");
        for (int i = 0; i < 2; i++) {
            executor.results.add(new DecisionHttpExecutor.HttpResult(200,
                    "{\"model\":\"strands-decider\",\"answers\":{\"willing\":{\"type\":\"noul\",\"noul\":0.7}},"
                            + "\"latency_ms\":8.0}", 8));
        }
        List<DecisionState> states = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            Map<String, DecisionQuestion> qs = DecisionState.newQuestions();
            qs.put("willing", DecisionQuestion.bool("是否愿意？"));
            states.add(DecisionState.text("s" + i, "上下文" + i, qs));
        }

        List<DecisionResponse> result = client.evaluate(1L, 1L, 1L, "decision_sample", states);

        assertNotNull(result);
        assertEquals(1, result.size(), "单 state 协议必须合并为单个响应");
        assertEquals(2, executor.calls.size(), "每个 state 一次调用");
        assertTrue(executor.calls.get(0).endsWith("/systemone key=test-key"), "实际：" + executor.calls.get(0));
    }

    @Test
    @DisplayName("本地形态：端点来自托管进程，不发 Authorization（也不解析主供应商）")
    void localModeUsesRuntimeEndpointWithoutKey() {
        properties.setMode("local");
        when(localRuntime.activeEndpoint()).thenReturn(java.util.Optional.of(
                new DecisionEndpoint("nanojev", "http://127.0.0.1:8765", "/api/evaluate", "nanojev", true)));
        when(modelApiService.provider(1L, 1L, null))
                .thenThrow(new RuntimeException("本地形态不得解析主供应商"));

        List<DecisionResponse> result = client.evaluate(1L, 1L, 1L, "decision_sample", sampleStates());

        assertNotNull(result, "本地端点就绪时必须成功");
        assertTrue(executor.calls.get(0).startsWith("POST http://127.0.0.1:8765/api/evaluate"),
                "实际请求：" + executor.calls.get(0));
        assertTrue(executor.calls.get(0).endsWith("key=null"), "本地形态不发 Key：" + executor.calls.get(0));
        verify(trace).setProviderId(isNull());
    }

    @Test
    @DisplayName("本地形态但进程未就绪 → null（fail-closed，零 HTTP）")
    void localModeNotReadyReturnsNull() {
        properties.setMode("local");
        when(localRuntime.activeEndpoint()).thenReturn(java.util.Optional.empty());
        assertNull(client.evaluate(1L, 1L, 1L, "decision_sample", sampleStates()));
        assertEquals(0, executor.calls.size());
    }
}

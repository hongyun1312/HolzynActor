package com.holzyn.actor.ai.decision;

import com.holzyn.actor.shared.dto.ai.AiProviderConfig;
import com.holzyn.actor.ai.decision.adapter.DecisionAdapters;
import com.holzyn.actor.ai.decision.adapter.LayaAdapter;
import com.holzyn.actor.ai.decision.adapter.LocalEvalAdapter;
import com.holzyn.actor.ai.decision.adapter.StrandsDeciderAdapter;
import com.holzyn.actor.ai.decision.local.DecisionLocalRuntime;
import com.holzyn.actor.ai.decision.local.DecisionLocalStore;
import com.holzyn.actor.ai.decision.protocol.JevSystemOneProtocol;
import com.holzyn.actor.ai.decision.protocol.LocalEvalBatchProtocol;
import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.domain.debug.service.AiCallContext;
import com.holzyn.actor.shared.port.platform.AiProviderPort;
import com.holzyn.actor.shared.port.ai.AiTraceHandle;
import com.holzyn.actor.shared.port.ai.AiTracePort;
import com.holzyn.actor.shared.port.TraceContextPort;
import com.holzyn.actor.shared.dto.ai.AiUsageRecord;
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
        int timeoutFirstN = 0; // 前 N 次抛超时（熔断不得计入）

        @Override
        public HttpResult postJson(String url, String apiKey, String bodyJson, int connectSec, int readSec) {
            calls.add("POST " + url + " key=" + apiKey);
            if (calls.size() <= timeoutFirstN) {
                throw new RuntimeException("决策模型 HTTP 调用失败：request timed out");
            }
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

    /** 半开探测用 fake：首请求进入后挂起，直到测试放行，用来观察「探测在途时其他调用必须降级」。 */
    private static class GatedExecutor extends FakeExecutor {
        final java.util.concurrent.CountDownLatch entered = new java.util.concurrent.CountDownLatch(1);
        final java.util.concurrent.CountDownLatch release = new java.util.concurrent.CountDownLatch(1);
        private final java.util.concurrent.atomic.AtomicInteger posts =
                new java.util.concurrent.atomic.AtomicInteger();

        @Override
        public HttpResult postJson(String url, String apiKey, String bodyJson, int connectSec, int readSec) {
            if (posts.incrementAndGet() == 1) {
                entered.countDown();
                try {
                    release.await(5, java.util.concurrent.TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            return super.postJson(url, apiKey, bodyJson, connectSec, readSec);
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
                new LocalEvalAdapter(new LocalEvalBatchProtocol()),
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
        assertTrue(executor.calls.get(0).startsWith("POST https://llm.example.com/v1/local-eval/evaluate key=test-key"),
                "实际请求：" + executor.calls.get(0));

        // trace 记账：model/baseUrl/paramsSnapshot/raw/0 token
        verify(trace).setModel("local-eval");
        verify(trace).setBaseUrl("https://llm.example.com/v1");
        verify(trace).setStream(false);
        verify(trace).setProviderId(67L);
        verify(trace).setDecisionParams("states=1, questions=3, paths=7");
        //：state 文本走 AiTraceHandle#setUserPrompt（决策模型没有 chat 的 user 消息）
        verify(trace).setUserPrompt(anyString());
        verify(trace).setInputRaw(anyString());
        verify(trace).setOutputRaw(anyString());
        verify(trace).markSuccess(anyString(), eq("local-eval"), eq(0), eq(0), eq(0), eq(0), eq(67L));

        // usage_log：0 token（completion_tokens=0 语义），请求数/耗时维度可见
        AiUsageRecord usage = captureUsage();
        assertEquals(1L, usage.userId().longValue());
        assertEquals(1L, usage.projectId().longValue());
        assertEquals(1L, usage.characterId().longValue());
        assertEquals(67L, usage.providerId().longValue());
        assertEquals("local-eval", usage.model());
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
        verify(trace).markSuccess(anyString(), eq("local-eval"), eq(0), eq(0), eq(0), eq(0), isNull());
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
                "{\"object\":\"list\",\"data\":[{\"id\":\"local-eval\",\"owned_by\":\"local-eval\"}]}", 12));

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
    @DisplayName("HTTP 5xx 属网关自身抖动：同一尝试预算内重试一次，成功即返回")
    void serverErrorIsRetriedOnceBeforeGivingUp() {
        executor.results.add(new DecisionHttpExecutor.HttpResult(503, "{\"message\":\"loading\"}", 10));
        List<DecisionResponse> result = client.evaluate(1L, 1L, 1L, "decision_sample", sampleStates());
        assertNotNull(result, "5xx 后重试成功");
        assertEquals(2, executor.calls.size(), "5xx 一次 + 重试一次");
        org.mockito.Mockito.verify(trace).setAttempt(2);
    }

    @Test
    @DisplayName("超时收缩自适应并发上限，连续成功后缓慢放回（D-02：把尾部超时换成快速降级）")
    void saturationShrinksAdaptiveCeilingAndSuccessGrowsItBack() {
        properties.setMaxConcurrent(8);
        properties.setQueueWaitMs(0L);
        java.util.concurrent.atomic.AtomicInteger permits = (java.util.concurrent.atomic.AtomicInteger)
                ReflectionTestUtils.getField(client, "adaptivePermits");

        executor.timeoutFirstN = 1;
        assertNull(client.evaluate(1L, 1L, 1L, "decision_sample", sampleStates()), "超时 fail-closed");
        assertEquals(6, permits.get(), "8 → 8 - max(1, 8/4) = 6（乘法收缩）");

        for (int i = 0; i < 12; i++) {
            assertNotNull(client.evaluate(1L, 1L, 1L, "decision_sample", sampleStates()), "恢复期调用成功");
        }
        assertEquals(7, permits.get(), "12 次连续成功放回 1 格（加法恢复）");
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
        org.mockito.Mockito.verify(trace).setAttempt(1);
        org.mockito.Mockito.verify(trace).setAttempt(2);
        verify(trace).markSuccess(anyString(), eq("local-eval"), eq(0), eq(0), eq(0), eq(0), eq(67L));
    }

    @Test
    @DisplayName("重试耗尽仍失败 → null（fail-closed）")
    void retriesExhaustedReturnsNull() {
        executor.failFirstN = 5; // maxRetries=1 → 最多 2 次尝试
        assertNull(client.evaluate(1L, 1L, 1L, "decision_sample", sampleStates()));
        assertEquals(2, executor.calls.size(), "恰好尝试 2 次后放弃");
        org.mockito.Mockito.verify(trace).setAttempt(1);
        org.mockito.Mockito.verify(trace).setAttempt(2);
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
                "{\"object\":\"list\",\"data\":[{\"id\":\"local-eval\",\"owned_by\":\"local-eval\"}]}", 15));
        Map<String, Object> ok = client.healthCheck(1L, 1L);
        assertEquals(Boolean.TRUE, ok.get("ready"), "健康端点 200 → ready：" + ok);
        assertEquals("ok", ok.get("reason"));
        assertEquals("local-eval", ok.get("adapter"));
        assertEquals("local-eval-batch", ok.get("protocol"));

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
                new DecisionEndpoint("local-eval", "http://127.0.0.1:8765", "/api/evaluate", "local-eval", true)));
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

    @Test
    @DisplayName("模型配置自动开启：手工开关关、base-url 空，但配了决策模型 → 照常调用，端点/模型/Key 都取该供应商")
    void autoEnabledByModelConfigUsesConfiguredEndpoint() {
        properties.setEnabled(false);
        properties.setBaseUrl("");
        DecisionAvailability availability = mock(DecisionAvailability.class);
        when(availability.enabled()).thenReturn(true);
        when(availability.configuredModel()).thenReturn(
                new AiProviderConfig(88L, "https://gw.example.com:14443/v1", "auto-key", "local-eval", false));
        client.setAvailability(availability);

        assertTrue(client.isEnabled(), "配了决策模型就该自动可用，不需要再设环境变量");
        DecisionResponse resp = client.evaluateOnce(1L, 1L, null, "action", sampleStates());

        assertNotNull(resp);
        assertTrue(executor.calls.get(0).startsWith(
                        "POST https://gw.example.com:14443/v1/local-eval/evaluate key=auto-key"),
                "实际请求：" + executor.calls.get(0));
        verify(trace).setProviderId(88L);
    }

    @Test
    @DisplayName("判定层关闭：手工开关关且模型配置里没有决策模型 → isEnabled=false，调用 fail-closed 且零 HTTP")
    void disabledWhenNeitherSwitchNorModelConfig() {
        properties.setEnabled(false);
        properties.setBaseUrl("");
        DecisionAvailability availability = mock(DecisionAvailability.class);
        when(availability.enabled()).thenReturn(false);
        when(availability.configuredModel()).thenReturn(null);
        client.setAvailability(availability);

        assertFalse(client.isEnabled());
        assertNull(client.evaluateOnce(1L, 1L, null, "action", sampleStates()));
        assertEquals(0, executor.calls.size());
    }

    @Test
    @DisplayName("熔断：连续传输失败达到阈值后开路，开路期间一个字节都不发（直接降级）")
    void openBreakerStopsHttp() {
        properties.setBreakerFailureThreshold(2);
        properties.setBreakerOpenMs(60_000L);
        properties.setMaxRetries(0);
        executor.failFirstN = 2;

        assertNull(client.evaluate(1L, 1L, 1L, "decision_sample", sampleStates()), "第 1 次失败");
        assertEquals(1, executor.calls.size());
        assertNull(client.evaluate(1L, 1L, 1L, "decision_sample", sampleStates()), "第 2 次失败 → 开路");
        assertEquals(2, executor.calls.size());

        assertNull(client.evaluate(1L, 1L, 1L, "decision_sample", sampleStates()), "开路期内 fail-closed");
        assertEquals(2, executor.calls.size(), "开路期内不得发 HTTP");
    }

    @Test
    @DisplayName("熔断半开：开窗结束后只放行一次探测，探测在途时其他调用继续降级，探测成功即恢复")
    void expiredBreakerAdmitsSingleHalfOpenProbe() throws Exception {
        properties.setBreakerFailureThreshold(2);
        properties.setBreakerOpenMs(1L);
        properties.setMaxRetries(0);
        executor.failFirstN = 2;
        assertNull(client.evaluate(1L, 1L, 1L, "decision_sample", sampleStates()));
        assertNull(client.evaluate(1L, 1L, 1L, "decision_sample", sampleStates()));

        Thread.sleep(10L); // 让开窗到期
        GatedExecutor gated = new GatedExecutor();
        ReflectionTestUtils.setField(client, "executor", gated);
        java.util.concurrent.CompletableFuture<List<DecisionResponse>> probe =
                java.util.concurrent.CompletableFuture.supplyAsync(
                        () -> client.evaluate(1L, 1L, 1L, "decision_sample", sampleStates()));
        assertTrue(gated.entered.await(2, java.util.concurrent.TimeUnit.SECONDS), "半开探测必须发出 HTTP");

        assertNull(client.evaluate(1L, 1L, 1L, "decision_sample", sampleStates()),
                "探测在途时其他调用继续降级");
        assertEquals(1, gated.posts.get(), "探测在途时不得再发 HTTP");

        gated.release.countDown();
        assertNotNull(probe.get(5, java.util.concurrent.TimeUnit.SECONDS), "探测成功后必须返回响应");
        assertNotNull(client.evaluate(1L, 1L, 1L, "decision_sample", sampleStates()),
                "探测结束后恢复全量放行");
        assertEquals(2, gated.posts.get());
    }

    @Test
    @DisplayName("熔断半开：探测失败后按新计数重新累计，单次失败不得立刻再次开路（旧实现的开路放大）")
    void failedProbeDoesNotReopenBreakerImmediately() throws Exception {
        properties.setBreakerFailureThreshold(2);
        properties.setBreakerOpenMs(1L);
        properties.setMaxRetries(0);
        executor.failFirstN = 3; // 前两次开路，第三次是探测（也失败），第四次成功
        assertNull(client.evaluate(1L, 1L, 1L, "decision_sample", sampleStates()));
        assertNull(client.evaluate(1L, 1L, 1L, "decision_sample", sampleStates()));

        Thread.sleep(10L);
        assertNull(client.evaluate(1L, 1L, 1L, "decision_sample", sampleStates()), "探测失败");

        assertNotNull(client.evaluate(1L, 1L, 1L, "decision_sample", sampleStates()),
                "探测失败只累计 1 次，不到阈值不得开路");
        assertEquals(4, executor.calls.size());
    }

    @Test
    @DisplayName("熔断开窗只由跨过阈值的那一次失败决定：在途请求接连失败不得反复延长开窗")
    void inFlightFailuresDoNotExtendOpenWindow() throws Exception {
        properties.setBreakerFailureThreshold(1);
        properties.setBreakerOpenMs(60_000L);

        ReflectionTestUtils.invokeMethod(client, "recordTransportFailure", "attention");
        long firstDeadline = (long) ReflectionTestUtils.getField(client, "breakerOpenUntilMs");
        assertTrue(firstDeadline > System.currentTimeMillis(), "跨过阈值必须开路");

        Thread.sleep(5L);
        ReflectionTestUtils.invokeMethod(client, "recordTransportFailure", "attention");
        ReflectionTestUtils.invokeMethod(client, "recordTransportFailure", "attention");
        assertEquals(firstDeadline, (long) ReflectionTestUtils.getField(client, "breakerOpenUntilMs"),
                "已在开窗中，后续失败不得把截止时刻往后推");
    }

    @Test
    @DisplayName("超时不计入传输熔断：一次超时只降级本次调用，全局熔断器不开路（场景层另有超时熔断）")
    void timeoutDoesNotTripBreaker() {
        properties.setBreakerFailureThreshold(1);
        properties.setBreakerOpenMs(60_000L);
        properties.setMaxRetries(0);
        executor.timeoutFirstN = 1;

        assertNull(client.evaluate(1L, 1L, 1L, "decision_sample", sampleStates()), "超时 → 本次 fail-closed");
        assertEquals(1, executor.calls.size());
        assertEquals(0L, (long) ReflectionTestUtils.getField(client, "breakerOpenUntilMs"),
                "传输熔断器不得因一次超时开路");
        assertEquals(1, client.sceneHealthSnapshot().get("decision_sample").get("consecutiveTimeouts"),
                "超时只记在场景层，且阈值未到之前不熔断");
    }

    // ==================== 按场景熔断（D-02：把整场景的超时换成快速降级） ====================

    @Test
    @DisplayName("场景熔断：同一场景连续超时达标后该场景不再发请求，其他场景照常调用")
    void sceneTimeoutsShedOnlyThatScene() {
        executor.timeoutFirstN = 5;
        for (int i = 0; i < 5; i++) {
            assertNull(client.evaluateOnce(1L, 1L, 1L, "attention", sampleStates()),
                    "超时 → 本次 fail-closed");
        }
        assertEquals(5, executor.calls.size(), "超时不重试，一次调用一条请求");

        assertNull(client.evaluateOnce(1L, 1L, 1L, "attention", sampleStates()),
                "熔断期间 → 降级（fail-closed），不发请求");
        assertEquals(5, executor.calls.size(), "熔断场景一个字节都不许发");

        assertNotNull(client.evaluateOnce(1L, 1L, 1L, "micro_decision", sampleStates()),
                "未熔断的场景不受影响");
        assertEquals(6, executor.calls.size());
    }

    @Test
    @DisplayName("场景熔断：连续超时达标但不是全部超时 → 成功一次即清零，不得把整场景关掉")
    void sceneShedRequiresConsecutiveTimeouts() {
        executor.timeoutFirstN = 4;
        for (int i = 0; i < 4; i++) {
            assertNull(client.evaluateOnce(1L, 1L, 1L, "attention", sampleStates()));
        }
        assertNotNull(client.evaluateOnce(1L, 1L, 1L, "attention", sampleStates()), "第 5 次成功");

        executor.timeoutFirstN = 9;
        for (int i = 0; i < 4; i++) {
            assertNull(client.evaluateOnce(1L, 1L, 1L, "attention", sampleStates()));
        }
        assertNotNull(client.evaluateOnce(1L, 1L, 1L, "attention", sampleStates()),
                "计数已被中间那次成功清零 → 不许熔断");
        assertEquals(10, executor.calls.size());
    }

    @Test
    @DisplayName("场景熔断：开窗结束只放行一次探测，探测成功即关窗并清零计数")
    @SuppressWarnings("unchecked")
    void sceneShedAdmitsProbeAndClosesOnSuccess() {
        executor.timeoutFirstN = 5;
        for (int i = 0; i < 5; i++) {
            assertNull(client.evaluateOnce(1L, 1L, 1L, "attention", sampleStates()));
        }
        Map<String, Object> shed = client.sceneHealthSnapshot().get("attention");
        assertNotNull(shed, "熔断状态必须可观测");
        assertTrue((long) shed.get("shedRemainingMs") > 0L, "应处于熔断开窗中");

        // Pull the deadline into the past instead of sleeping out a one-minute floor.
        Map<String, Object> healthMap = (Map<String, Object>) ReflectionTestUtils.getField(client, "sceneHealth");
        ReflectionTestUtils.setField(healthMap.get("attention"), "openUntilMs", System.currentTimeMillis() - 1L);

        assertNotNull(client.evaluateOnce(1L, 1L, 1L, "attention", sampleStates()), "半开探测必须放行一次");
        assertEquals(6, executor.calls.size());
        Map<String, Object> closed = client.sceneHealthSnapshot().get("attention");
        assertEquals(0L, closed.get("shedRemainingMs"), "成功后关窗");
        assertEquals(0, closed.get("consecutiveTimeouts"), "成功后清零");
    }
}

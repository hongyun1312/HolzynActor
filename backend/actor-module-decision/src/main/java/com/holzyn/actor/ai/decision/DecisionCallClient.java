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

package com.holzyn.actor.ai.decision;

import com.holzyn.actor.shared.error.AiCallException;
import com.holzyn.actor.shared.dto.ai.AiProviderConfig;
import com.holzyn.actor.ai.decision.adapter.DecisionAdapter;
import com.holzyn.actor.ai.decision.adapter.DecisionAdapters;
import com.holzyn.actor.ai.decision.local.DecisionLocalRuntime;
import com.holzyn.actor.ai.decision.protocol.DecisionProtocol;
import com.holzyn.actor.ai.decision.text.TextDecisionClient;
import com.holzyn.actor.shared.dto.ai.AiUsageRecord;
import com.holzyn.actor.shared.port.platform.AiProviderPort;
import com.holzyn.actor.shared.port.ai.AiTraceHandle;
import com.holzyn.actor.shared.port.ai.AiTracePort;
import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.shared.port.TraceContextPort;
import com.holzyn.actor.shared.port.UsageMeter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

/**
 * 决策模型统一调用客户端（<b>适配器驱动</b>）。
 *
 * <p><b>定位</b>：决策模型是 System One 判定层——<b>不吃 messages、不生成文字</b>，
 * 输入 {@code state + questions}（choice/boolean/score 三题型）、输出完整概率分布、零解码。
 * 本客户端旁路 chat 契约（不复用 {@code AiSpringChatGateway} 的 messages 路径）。</p>
 *
 * <p><b>分层（本类只做编排）</b>：</p>
 * <ol>
 *   <li>{@link DecisionAdapters}：按配置 {@code adapter} 选一家模型；</li>
 *   <li>{@link DecisionProtocol}：报文形状（批量 / 单 state 两族，见 protocol 包）；</li>
 *   <li>本类：分批、逐批 HTTP、重试、静默回退防护、trace/用量记账、fail-closed；</li>
 *   <li>{@link DecisionLocalRuntime}：{@code mode=local} 时提供本机托管进程的端点。</li>
 * </ol>
 *
 * <p><b>fail-closed 回退骨架</b>：任何异常（未启用/未配置/网络/超时/HTTP 非 200/
 * 契约校验失败/本地进程未就绪）→ 返回 {@code null}（或空列表），<b>调用方按三级回退处置</b>
 * （同题文本模型重问 → 程序化默认值）——决策模型只是加速层，永不卡死决策链路。</p>
 *
 * <p><b>架构不变量</b>：本类公开 AI 调用方法一律<b>不带 {@code @Transactional}</b>
 * （AiCallOutsideTransactionTest 反射断言守护）。</p>
 */
@Slf4j
@Component
public class DecisionCallClient {

    /**
     * 两个<b>必需</b>的基础设施端口：trace 记账（P22）与调用上下文（P25）。
     *
     * <p><b>为什么这两个走构造器、其余七个走字段</b>（AGENTS.md §8.1.2 的判定顺序）：
     * 本类全仓只有 1 个手工构造点（`DecisionCallClientTest`），构造点 ≤ 2 → 改构造器注入；
     * 其余七个依赖（`DecisionProperties` / `DecisionAdapters` / `DecisionLocalRuntime` /
     * `DecisionLocalStore` / `AiProviderPort` / `UsageMeter` / `IdentityPort`）在 20 余个测试
     * 场景里按需缺省，改成构造参数会打断「未装配即禁用」的既有语义。改完之后本类的
     * `@Autowired` 字段从 8 个降到 7 个（R03 只减不增），并且没有再新增一条字段注入。</p>
     */
    private final AiTracePort aiTracePort;

    private final TraceContextPort traceContextPort;

    /**
     * 构造（Spring 与单测共用）。
     *
     * @param aiTracePort AI 调用 trace 埋点端口（P22；actor_ai_call_log 记账）
     *
     * @param traceContextPort 决策链路上下文端口（P25；scene/characterId 进当前线程，供 trace 行归属）
     */
    @Autowired
    public DecisionCallClient(AiTracePort aiTracePort, TraceContextPort traceContextPort) {
        this.aiTracePort = aiTracePort;
        this.traceContextPort = traceContextPort;
    }

    /** Jackson 序列化器（健康检查模型列表解析） */
    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** 用户选择缓存 TTL（毫秒）：设置页改完 2 秒内生效，避免每次判定都读盘 */
    private static final long SELECTION_TTL_MS = 2000L;

    /**
     * 决策调用并发闸门（懒初始化，许可数取 {@code max-concurrent}）。
     *
     * <p><b>为什么必须有</b>：决策模型是单进程小模型服务（0.6B，单次前向数十 ms～数秒），
     * 并发吃不下会自动排队；一旦客户端无上限地并发打进去，服务端队列越积越长，
 * 每个请求都拖到超时 → 重试 → 队列更长，形成自激的死亡螺旋（实跑事故：
     * 12 个刺激同 tick 齐发，5 分钟内 400+ 次超时、6900+ 次防重入重试）。
     * 闸门把「无界并发」换成「有界并发 + 有界排队」：等不到许可立即 fail-closed 降级，
     * 由调用方走程序化兜底，绝不把压力转嫁给服务端队列。</p>
     */
    private volatile Semaphore concurrencyGate;

    /** Consecutive transport failures (timeouts and connection errors); a success clears the count. */
    private final AtomicInteger consecutiveFailures = new AtomicInteger();

    /** Breaker open deadline in epoch millis; 0 means closed. While open, calls degrade without HTTP. */
    private volatile long breakerOpenUntilMs;

    /**
     * Half-open probe slot. When the open window expires exactly one caller is let through and the
     * rest keep degrading until it reports back, so a single slow request can not re-open the window
     * for every scene at once.
     */
    private final AtomicBoolean breakerProbeInFlight = new AtomicBoolean();

    /**
     * Per-scene health: consecutive read timeouts, the shed window, and the single probe slot.
     *
 * <p>Why a per-scene layer sits next to the global breaker: the run failed 1,295 of
     * 12,824 decision calls (10.1%), and the failures were not spread evenly - {@code space_decision}
     * 53.4%, {@code micro_decision} 51.6%, {@code attention} 51.0%. Those scenes were systematically
     * slower than the batch that carried them, and every attempt burned a full read timeout of a
     * global gate slot before failing closed. Shrinking the shared ceiling (the AIMD layer below)
     * punished the healthy scenes too. A scene that keeps timing out is the one to stop calling: it
     * degrades to the programmatic path either way, so the only difference is whether it costs a
     * gate slot and twenty seconds first.</p>
     */
    private final Map<String, SceneHealth> sceneHealth = new ConcurrentHashMap<>();

    /** Minimum shed window of a scene, so a slow scenario is not re-probed every few seconds. */
    private static final long SCENE_SHED_MIN_MS = 60_000L;

    /** Upper bound of the escalated shed window of a scene. */
    private static final long SCENE_SHED_MAX_MS = 15 * 60_000L;

    /** One scene's timeout streak and shed state. */
    private static final class SceneHealth {
        /** Read timeouts in a row; a successful call clears it. */
        final AtomicInteger consecutiveTimeouts = new AtomicInteger();
        /** How many times the scene was shed without a success in between (drives the window growth). */
        final AtomicInteger consecutiveOpens = new AtomicInteger();
        /** Set while the single half-open probe of this scene is in flight. */
        final AtomicBoolean probeInFlight = new AtomicBoolean();
        /** Shed deadline in epoch millis; 0 means the scene is callable. */
        volatile long openUntilMs;
    }

    /** 决策模型配置（@Component + @ConfigurationProperties；可空=未装配视为禁用） */
    @Autowired(required = false)
    private DecisionProperties properties;

    /** 适配器注册表（Spring 收集全部实现） */
    @Autowired(required = false)
    private DecisionAdapters adapters;

    /** 本地托管运行时（mode=local 时提供端点；可空=未装配） */
    @Autowired(required = false)
    private DecisionLocalRuntime localRuntime;

    /** 本地选择存储（selection.json：用户在设置页选的形态与适配器；可空=未装配） */
    @Autowired(required = false)
    private com.holzyn.actor.ai.decision.local.DecisionLocalStore localStore;

    /** 主 AI 供应商配置端口（P20；设置域的 API Key 解析） */
    @Autowired
    private AiProviderPort modelApiService;

    /** AI 用量计量（P16；usage_log 记账，0 token） */
    @Autowired
    private UsageMeter usageLogService;

    /** 当前用户提供者（P16b；单用户 id=1；用量/trace 归属） */
    @Autowired
    private IdentityPort currentUserProvider;

    /**
     * 判定层可用性判据（手工开关或模型配置里的决策模型；可空=未装配则只看 {@link #properties}）。
     *
     * <p>用 setter 注入而不是字段注入：本类字段注入已被 R03 冻结库登记，只减不增；
     * 而单测大量直构（不装配它）时行为必须回落到「只看 properties」。</p>
     */
    private DecisionAvailability availability;

    /**
     * 注入判定层可用性判据（Spring 装配；可空）。
     *
     * @param availability 可用性判据
     */
    @Autowired(required = false)
    public void setAvailability(DecisionAvailability availability) {
        this.availability = availability;
    }

    /** Text-model decision route; injected through a setter to keep constructor call sites intact. */
    private TextDecisionClient textDecisionClient;

    @Autowired(required = false)
    public void setTextDecisionClient(@Lazy TextDecisionClient textDecisionClient) {
        this.textDecisionClient = textDecisionClient;
    }

    /** 选择缓存时间戳 */
    private volatile long selectionCachedAt;

    /** 选择缓存 */
    private volatile com.holzyn.actor.ai.decision.local.DecisionLocalStore.Selection selectionCache;

    /** HTTP 执行器（默认 JDK HttpClient；单测注入内存 fake） */
    private DecisionHttpExecutor executor = new DecisionHttpExecutor.HttpDecisionExecutor();

    // ==================== 状态查询（设置页/调试页/门面共用） ====================

    /** 当前适配器（未装配注册表时返回 null）。 */
    public DecisionAdapter adapter() {
        String selected = selectedAdapterId();
        String effective = selected == null || selected.isBlank()
                ? (properties == null ? null : properties.getAdapter()) : selected;
        return adapters == null ? null : adapters.resolve(effective);
    }

    /** 当前适配器 ID（未装配返回空串）。 */
    public String adapterId() {
        DecisionAdapter a = adapter();
        return a == null ? "" : a.id();
    }

    /** 当前线协议 ID（未装配返回空串）。 */
    public String protocolId() {
        DecisionAdapter a = adapter();
        return a == null || a.protocol() == null ? "" : a.protocol().id();
    }

    /** Effective run mode: text, local or api. */
    public String mode() {
        if (usesTextModel()) {
            return "text";
        }
        String selected = selectedMode();
        if (selected != null && !selected.isBlank()) {
            return selected;
        }
        return properties == null ? "api" : properties.getMode();
    }

    /**
     * Whether the effective route is the text-model judge. An explicit text selection always wins.
     * An explicit local selection keeps the existing fail-closed local path. The api route is
     * promoted to text only when no decision endpoint is configured and a default text model exists.
     */
    public boolean usesTextModel() {
        if (properties == null) {
            return false;
        }
        String selected = selectedMode();
        String effective = selected == null || selected.isBlank() ? properties.getMode() : selected;
        if ("text".equalsIgnoreCase(effective)) {
            return true;
        }
        if ("local".equalsIgnoreCase(effective)) {
            return false;
        }
        String base = selectedBaseUrl();
        if (base != null && !base.isBlank()) {
            return false;
        }
        if (autoModel() != null) {
            return false;
        }
        return availability != null && availability.hasDefaultTextModel();
    }

    /**
     * 用户在设置页保存的适配器选择（selection.json；空=未选过）。
     * <p>为什么读文件而不是读配置：桌面端用户没有能力改 yml/env，设置页必须能即时生效；
     * 2 秒 TTL 缓存避免每次判定都读盘（判定调用频率高，文件只在小配置改动时变化）。</p>
     */
    private String selectedAdapterId() {
        com.holzyn.actor.ai.decision.local.DecisionLocalStore.Selection s = selection();
        return s == null ? null : s.getAdapter();
    }

    private String selectedMode() {
        com.holzyn.actor.ai.decision.local.DecisionLocalStore.Selection s = selection();
        return s == null ? null : s.getMode();
    }

    /**
     * 远程形态的服务地址：设置页保存的覆盖值优先，空则回落配置文件 base-url。
     *
     * <p>为什么不能只读配置：桌面端用户改不了 yml/env，设置页里填了地址、点了「保存并启用」，
     * 真实请求就必须打到那个地址——否则这个开关只是记了个字符串，判定永远打到旧的默认端点。</p>
     */
    private String selectedBaseUrl() {
        com.holzyn.actor.ai.decision.local.DecisionLocalStore.Selection s = selection();
        if (s != null && s.getBaseUrl() != null && !s.getBaseUrl().isBlank()) {
            return s.getBaseUrl().trim();
        }
        return properties == null ? null : properties.getBaseUrl();
    }

    private com.holzyn.actor.ai.decision.local.DecisionLocalStore.Selection selection() {
        if (localStore == null) {
            return null;
        }
        long now = System.currentTimeMillis();
        if (now - selectionCachedAt < SELECTION_TTL_MS) {
            return selectionCache;
        }
        try {
            selectionCache = localStore.readSelection();
        } catch (Exception e) {
            selectionCache = null;
        }
        selectionCachedAt = now;
        return selectionCache;
    }

    /** 是否可用（判定层开关：手工开关或模型配置自动开启；且目标端点可解析）。 */
    public boolean isEnabled() {
        if (properties == null) {
            return false;
        }
        if (usesTextModel()) {
            return textModelAvailable();
        }
        if (!effectiveEnabled()) {
            return false;
        }
        return resolveEndpoint(null) != null;
    }

    /** True when the default text model can serve the text decision route. */
    private boolean textModelAvailable() {
        if (availability != null) {
            return availability.hasDefaultTextModel();
        }
        if (modelApiService == null || currentUserProvider == null) {
            return false;
        }
        try {
            Long uid = currentUserProvider.currentUserId();
            if (uid == null) {
                return false;
            }
            AiProviderConfig config = modelApiService.textProvider(uid, null, null);
            return config != null && config.id() != null && config.model() != null
                    && !config.model().isBlank();
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * 判定层是否开启：手工开关（yml/环境变量）<b>或</b>模型配置里已配决策模型。
     *
     * <p>二者都要求装配了 {@link DecisionProperties}——它是适配器/超时/并发等所有参数的载体，
     * 没有它连请求都拼不出来。</p>
     *
     * @return true=可以发起判定调用
     */
    private boolean effectiveEnabled() {
        if (properties == null) {
            return false;
        }
        if (properties.isEnabled()) {
            return true;
        }
        return availability != null && availability.enabled();
    }

    /**
     * 模型配置里那个决策模型（自动开启时的端点来源；没有则 null）。
     *
     * @return 决策模型配置（含解密后的 Key）
     */
    private AiProviderConfig autoModel() {
        return availability == null ? null : availability.configuredModel();
    }

    private AiProviderConfig defaultTextConfig() {
        if (availability != null) {
            return availability.defaultTextModel();
        }
        if (modelApiService == null || currentUserProvider == null) {
            return null;
        }
        try {
            Long uid = currentUserProvider.currentUserId();
            return uid == null ? null : modelApiService.textProvider(uid, null, null);
        } catch (Exception e) {
            return null;
        }
    }

    /** 生效 base-url（本地形态返回本地端点；不可解析返回空串）。 */
    public String baseUrl() {
        DecisionEndpoint ep = resolveEndpoint(null);
        return ep == null ? "" : ep.baseUrl();
    }

    /**
     * 全量评估入口：按协议形态分批（批量协议按四轴上限切分；单 state 协议逐 state 调用后合并）。
     *
     * @param userId 归属用户 ID（可空=取当前用户）
     *
     * @param projectId 项目 ID（可空；trace/用量归属）
     *
     * @param characterId 角色 ID（可空；trace/用量归属）
     *
     * @param scene 场景码（trace 归属）
     *
     * @param states state 列表（非空）
     *
     * @return 每批一个响应；单 state 协议返回合并后的单响应；未启用/失败返回 null
     */
    public List<DecisionResponse> evaluate(Long userId, Long projectId, Long characterId,
                                                  String scene, List<DecisionState> states) {
        return evaluateInternal(userId, projectId, characterId, scene, states, null);
    }

    /**
     * 单批便捷入口：返回首个响应。
     *
     * @param userId 归属用户 ID（可空）
     *
     * @param projectId 项目 ID（可空）
     *
     * @param characterId 角色 ID（可空）
     *
     * @param scene 场景码
     *
     * @param states state 列表
     *
     * @return 首个响应；未启用/失败返回 null
     */
    public DecisionResponse evaluateOnce(Long userId, Long projectId, Long characterId,
                                                String scene, List<DecisionState> states) {
        List<DecisionResponse> list = evaluateInternal(userId, projectId, characterId, scene, states, null);
        return list == null || list.isEmpty() ? null : list.get(0);
    }

    /**
     * 指定 base-url 的评估（调试页「不可达地址回退链路」验证用）。
     *
     * @param userId 归属用户 ID（可空）
     *
     * @param projectId 项目 ID（可空）
     *
     * @param characterId 角色 ID（可空）
     *
     * @param scene 场景码
     *
     * @param states state 列表
     *
     * @param overrideBaseUrl 覆盖 base-url（可空=用配置值）
     *
     * @return 首个响应；未启用/失败返回 null（fail-closed）
     */
    public DecisionResponse evaluateWithOverride(Long userId, Long projectId, Long characterId,
                                                        String scene, List<DecisionState> states, String overrideBaseUrl) {
        List<DecisionResponse> list = evaluateInternal(userId, projectId, characterId, scene, states,
                overrideBaseUrl);
        return list == null || list.isEmpty() ? null : list.get(0);
    }

    /**
     * 健康检查：优先打协议健康端点；批量协议额外在模型列表里确认模型名。
     *
     * @param userId 归属用户 ID（可空）
     *
     * @param projectId 项目 ID（可空）
     *
     * @return 结果 Map（ready/reason/enabled/baseUrl/adapter/protocol/status/latencyMs/models）
     */
    public Map<String, Object> healthCheck(Long userId, Long projectId) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (usesTextModel()) {
            AiProviderConfig text = defaultTextConfig();
            out.put("adapter", "");
            out.put("protocol", "text-judge");
            out.put("mode", "text");
            out.put("enabled", text != null);
            out.put("ready", text != null);
            if (text == null) {
                out.put("reason", "默认文本模型未配置，文本决策不可用");
            } else {
                out.put("auto", true);
                out.put("model", text.model());
                out.put("baseUrl", text.baseUrl());
                out.put("reason", "ok（默认文本模型承接决策）");
            }
            return out;
        }
        DecisionAdapter adapter = adapter();
        DecisionEndpoint endpoint = resolveEndpoint(null);
        out.put("adapter", adapter == null ? "" : adapter.id());
        out.put("protocol", adapter == null || adapter.protocol() == null ? "" : adapter.protocol().id());
        out.put("mode", mode());
        if (adapter == null) {
            out.put("ready", false);
            out.put("enabled", false);
            out.put("reason", "决策模型适配器未装配");
            return out;
        }
        if (!effectiveEnabled()) {
            out.put("ready", false);
            out.put("enabled", false);
            out.put("reason", "判定层未启用（手工开关关闭，且模型配置里没有决策模型）");
            return out;
        }
        if (endpoint == null) {
            out.put("ready", false);
            out.put("enabled", true);
            out.put("reason", "local".equalsIgnoreCase(mode())
                    ? "本地决策模型未就绪（未安装或未启动）"
                    : "未配置决策模型端点（手工 base-url 与模型配置都为空）");
            return out;
        }
        out.put("enabled", true);
        out.put("auto", endpoint.auto());
        out.put("baseUrl", endpoint.baseUrl());
        out.put("samplingMode", properties.getSampling() == null ? "sample" : properties.getSampling().getMode());
        String healthPath = adapter.protocol() == null ? null : adapter.protocol().healthPath();
        if (healthPath == null || healthPath.isBlank()) {
            out.put("ready", true);
            out.put("reason", "ok（协议无独立健康端点，按端点可解析判定）");
            return out;
        }
        try {
            Long uid = userId;
            if (uid == null ) {
                uid = currentUserProvider.currentUserId();
            }
            String key = resolveApiKey(uid, projectId, endpoint);
            DecisionHttpExecutor.HttpResult r = executor.getJson(
                    endpoint.baseUrl() + healthPath, key,
                    properties.getTimeoutConnectSeconds(), properties.getTimeoutReadSeconds());
            out.put("status", r.status());
            out.put("latencyMs", r.durationMs());
            if (r.status() == 200) {
                out.put("ready", true);
                out.put("reason", "ok");
                return out;
            }
            out.put("ready", false);
            out.put("reason", "健康端点 HTTP " + r.status() + "（" + endpoint.baseUrl() + healthPath + "）");
            return out;
        } catch (Exception e) {
            out.put("ready", false);
            out.put("reason", "健康检查失败：" + e.getMessage());
            return out;
        }
    }

    // ==================== 端点解析 ====================

    /**
     * 解析本次调用的端点（overrideBaseUrl 仅调试用）。
     *
     * @param overrideBaseUrl 覆盖 base-url（可空）
     *
     * @return 端点；不可解析返回 null（调用方 fail-closed）
     */
    private DecisionEndpoint resolveEndpoint(String overrideBaseUrl) {
        if (usesTextModel()) {
            return null;
        }
        DecisionAdapter adapter = adapter();
        if (adapter == null || properties == null) {
            return null;
        }
        String modelId = properties.getModelId() == null || properties.getModelId().isBlank()
                ? adapter.defaultModelId() : properties.getModelId().trim();
        if (overrideBaseUrl != null && !overrideBaseUrl.isBlank()) {
            return new DecisionEndpoint(adapter.id(), DecisionEndpoint.trimSlash(overrideBaseUrl),
                    evaluatePathOf(adapter), modelId, false);
        }
        if ("local".equalsIgnoreCase(mode())) {
            if (localRuntime == null) {
                log.warn("[Decision] mode=local 但本地运行时未装配，判定 fail-closed");
                return null;
            }
            Optional<DecisionEndpoint> ep = localRuntime.activeEndpoint();
            if (ep.isEmpty()) {
                log.warn("[Decision] mode=local 但本地决策模型未就绪（未安装/未启动/启动失败），判定 fail-closed");
                return null;
            }
            DecisionEndpoint local = ep.get();
            return new DecisionEndpoint(adapter.id(), local.baseUrl(), local.evaluatePath(), modelId, true);
        }
        String base = selectedBaseUrl();
        if (base == null || base.isBlank()) {
            // 手工配置没给端点：看模型配置里有没有决策模型（配了就自动生效）
            AiProviderConfig auto = autoModel();
            if (auto == null || auto.baseUrl() == null || auto.baseUrl().isBlank()) {
                return null;
            }
            String autoModelId = auto.model() == null || auto.model().isBlank()
                    ? modelId : auto.model().trim();
            return new DecisionEndpoint(adapter.id(), DecisionEndpoint.trimSlash(auto.baseUrl()),
                    evaluatePathOf(adapter), autoModelId, false, true);
        }
        return new DecisionEndpoint(adapter.id(), DecisionEndpoint.trimSlash(base),
                evaluatePathOf(adapter), modelId, false);
    }

    /** evaluate 路径：配置覆盖 > 适配器默认 > 协议默认。 */
    private String evaluatePathOf(DecisionAdapter adapter) {
        String configured = properties == null ? null : properties.getEvaluatePath();
        if (configured != null && !configured.isBlank()) {
            return configured.trim();
        }
        String def = adapter.defaultEvaluatePath();
        if (def != null && !def.isBlank()) {
            return def;
        }
        return adapter.protocol() == null ? "" : adapter.protocol().defaultEvaluatePath();
    }

    // ==================== 内部实现 ====================

    /** 评估主流程（overrideBaseUrl 仅调试冒烟用）。 */
    private List<DecisionResponse> evaluateInternal(Long userId, Long projectId, Long characterId,
                                                           String scene, List<DecisionState> states,
                                                           String overrideBaseUrl) {
        if (usesTextModel()) {
            if (!textModelAvailable() || textDecisionClient == null) {
                log.warn("[Decision] text decision route unavailable, fail-closed: scene={}", scene);
                return null;
            }
            Long uid = userId == null ? currentUserProvider.currentUserId() : userId;
            if (uid == null) {
                log.warn("[Decision] cannot resolve user for text decision, fail-closed: scene={}", scene);
                return null;
            }
            DecisionResponse response = textDecisionClient.evaluate(
                    uid, projectId, characterId, scene, states);
            return response == null ? null : List.of(response);
        }
        DecisionAdapter adapter = adapter();
        if (adapter == null || !effectiveEnabled()) {
            log.warn("[Decision] 未启用（手工开关关闭且模型配置里没有决策模型，或适配器未装配），判定 fail-closed 回退：scene={}", scene);
            return null;
        }
        DecisionProtocol protocol = adapter.protocol();
        if (protocol == null) {
            log.warn("[Decision] 适配器 {} 未绑定协议，判定 fail-closed 回退：scene={}", adapter.id(), scene);
            return null;
        }
        DecisionEndpoint endpoint = resolveEndpoint(overrideBaseUrl);
        if (endpoint == null) {
            return null;
        }
        if (states == null || states.isEmpty()) {
            log.warn("[Decision] 空 states，fail-closed 回退：scene={}", scene);
            return null;
        }
        Long uid = userId;
        if (uid == null ) {
            uid = currentUserProvider.currentUserId();
        }
        if (uid == null) {
            log.warn("[Decision] 无法解析用户，fail-closed 回退：scene={}", scene);
            return null;
        }
        AiProviderConfig keySource;
        try {
            // 本地形态/无 Key 网关：不发 Authorization，也不解析主供应商（避免连带失效）
            if (isDedicatedApiKey() || endpoint.local()) {
                keySource = null;
            } else if (endpoint.auto()) {
                // 自动开启：Key 必须取「决策模型所在供应商」的那一份，可能不是默认文本供应商
                keySource = autoModel();
                if (keySource == null) {
                    keySource = modelApiService.provider(uid, projectId, null);
                }
            } else {
                keySource = modelApiService.provider(uid, projectId, null);
            }
        } catch (Exception e) {
            log.warn("[Decision] 解析文本模型供应商 Key 失败（fail-closed 回退）：scene={} 原因={}",
                    scene, e.getMessage());
            return null;
        }
        // 分批：批量协议按四轴切分；单 state 协议每个 state 一次调用（在单次 trace 内合并）
        List<List<DecisionState>> chunks = protocol.batched()
                ? DecisionBatchSplitter.split(states, properties)
                : states.stream().map(List::of).toList();
        List<DecisionResponse> out = new ArrayList<>();
        for (List<DecisionState> chunk : chunks) {
            DecisionResponse resp;
            try {
                resp = callChunk(uid, projectId, characterId, scene, chunk, keySource, endpoint, adapter, protocol);
            } catch (Exception e) {
                log.warn("[Decision] 批调用失败（fail-closed 回退）：scene={} 原因={}", scene, e.getMessage());
                return null;
            }
            if (resp == null) {
                return null;
            }
            out.add(resp);
        }
        if (!protocol.batched() && out.size() > 1) {
            return List.of(DecisionResponse.merged(out, null));
        }
        return out;
    }

    /** 单块调用（含 trace 记账 + 重试 + 静默回退防护 + fail-closed）。 */
    private DecisionResponse callChunk(Long uid, Long projectId, Long characterId, String scene,
                                       List<DecisionState> chunk, AiProviderConfig keySource,
                                       DecisionEndpoint endpoint, DecisionAdapter adapter,
                                       DecisionProtocol protocol) {
        return inCallContext(scene, characterId, () -> callChunkTraced(uid, projectId, characterId, scene,
                chunk, keySource, endpoint, adapter, protocol));
    }

    /**
     * 在「调用上下文」里执行一段动作（{@code scene}/{@code characterId} 落在当前线程上）。
     *
     * <p><b>为什么不再用 {@code AiCallContext.run}</b>：那是 ops 的静态类，判定插件
     * 在编译期不许看见它。语义换成 {@link TraceContextPort#traceScope}——同一份 ThreadLocal，
     * 同一个 {@code finally} 收口，只是入口从静态类换成了契约。端口未装配（单测直构）时
     * 直接执行，与旧实现在「未注册 sink」时的行为一致。</p>
     *
     * @param scene 调用场景
     *
     * @param characterId 角色 ID（可空）
     *
     * @param action 动作
     *
     * @param <T> 返回类型
     *
     * @return {@code action} 的返回值
     */
    @SuppressWarnings("unchecked")
    private <T> T inCallContext(String scene, Long characterId, Supplier<T> action) {
        TraceContextPort port = traceContextPort;
        Object[] out = new Object[1];
        port.traceScope(scene, characterId, () -> out[0] = action.get());
        return (T) out[0];
    }

    /** 单块调用的主体（trace 行的填充与收口）。 */
    private DecisionResponse callChunkTraced(Long uid, Long projectId, Long characterId, String scene,
                                             List<DecisionState> chunk, AiProviderConfig keySource,
                                             DecisionEndpoint endpoint, DecisionAdapter adapter,
                                             DecisionProtocol protocol) {
        AiTraceHandle trace = aiTracePort.begin(projectId);
        try {
            if (trace != null) {
                trace.setBaseUrl(endpoint.baseUrl());
                trace.setStream(false);
                trace.setModel(endpoint.modelId());
                trace.setProviderId(providerIdOf(keySource));
                trace.setDecisionParams(protocol.paramsSnapshot(chunk));
                // 决策模型调用没有 chat 的 user 消息：把本批 state 文本写入 trace.user_prompt，
                // 否则 actor_ai_call_log 只有 detail_json（结构化请求体），验收无法直接核对
                // 「本轮世界事实是否进入决策输入」（L6 断链的可观测性根因）。
                trace.setUserPrompt(stateTextOf(chunk));
            }
            long t0 = System.currentTimeMillis();
            List<DecisionResponse> parts = new ArrayList<>();
            StringBuilder rawJoined = new StringBuilder();
            AtomicInteger sentAttempts = new AtomicInteger();
            for (List<DecisionState> single : chunkUnits(chunk, protocol)) {
                String body = protocol.buildBody(single);
                if (rawJoined.length() > 0) {
                    rawJoined.append('\n');
                }
                rawJoined.append(body);
                IntConsumer attemptListener = ignored -> {
                    int attemptsMade = sentAttempts.incrementAndGet();
                    if (trace != null) {
                        trace.setAttempt(attemptsMade);
                    }
                };
                DecisionHttpExecutor.HttpResult result = postWithRetry(
                        scene, endpoint, keySource, body, attemptListener);
                DecisionResponse parsed = protocol.parse(result.body(), single);
                if (parsed == null) {
                    throw new AiCallException("决策模型响应解析失败（协议 " + protocol.id()
                            + " 非预期报文形状，端点 " + endpoint.evaluateUrl() + "）");
                }
                if (parsed.isChatFallback()) {
                    throw new AiCallException("决策模型静默回退检测：响应为 chat 形状（choices 字段）——"
                            + "请求被路由到生成模型而非决策模型，按失败处置（防假调用）");
                }
                if (!parsed.isForwardProof()) {
                    throw new AiCallException("决策模型静默回退检测：execution.forward_passes="
                            + parsed.execution().forwardPasses() + "（应为 1）/decode_steps="
                            + parsed.execution().decodeSteps() + "——响应不是决策模型一次前向，"
                            + "也不在确定性缓存命中路径（cache_hit=true 合法）");
                }
                parts.add(parsed);
            }
            long durationMs = System.currentTimeMillis() - t0;
            DecisionResponse resp = parts.size() == 1 ? parts.get(0)
                    : DecisionResponse.merged(parts, rawJoined.toString());
            if (trace != null) {
                trace.setInputRaw(rawJoined.toString());
                trace.setOutputRaw(resp.raw() == null ? "" : resp.raw());
                trace.markSuccess(resp.raw(), endpoint.modelId(), 0, 0, 0, 0, providerIdOf(keySource));
            }
            recordUsage(uid, projectId, characterId, providerIdOf(keySource), scene, durationMs, endpoint.modelId());
            log.info("[Decision] adapter={} protocol={} local={} scene={} states={} questions={} paths={} "
                            + "forwardPasses={} cacheHit={} durationMs={} chars={}",
                    adapter.id(), protocol.id(), endpoint.local(), scene,
                    resp.execution().states(), resp.execution().questions(),
                    resp.execution().candidatePaths(), resp.execution().forwardPasses(),
                    resp.execution().cacheHit(), durationMs, rawJoined.length());
            return resp;
        } catch (Exception e) {
            if (trace != null) {
                trace.markFailure(e);
            }
            log.warn("[Decision] 判定失败（fail-closed 回退）：scene={} 原因={}", scene, e.getMessage());
            throw e;
        } finally {
            aiTracePort.end(trace);
        }
    }

    /** 单块内的调用单元：批量协议=整块一次；单 state 协议=逐 state。 */
    private static List<List<DecisionState>> chunkUnits(List<DecisionState> chunk, DecisionProtocol protocol) {
        if (protocol.batched()) {
            return List.of(chunk);
        }
        List<List<DecisionState>> units = new ArrayList<>(chunk.size());
        for (DecisionState s : chunk) {
            units.add(List.of(s));
        }
        return units;
    }

    /**
     * 拼接本批 state 的文本上下文（仅取字符串形态的 state），写入 trace.user_prompt。
     *
     * <p>决策模型协议没有 chat 的 user 消息；不做这一步，{@code actor_ai_call_log} 的
     * user_prompt 恒为空，验收只能翻 detail_json 才能判断事实是否进入判定输入。</p>
     *
     * @param states 本批 state
     *
     * @return 文本上下文；无字符串 state 返回 null
     */
    private static String stateTextOf(List<DecisionState> states) {
        if (states == null || states.isEmpty()) {
            return null;
        }
        StringBuilder sb = new StringBuilder();
        for (DecisionState s : states) {
            if (s == null || !(s.state() instanceof String text) || text.isBlank()) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append("\n\n");
            }
            sb.append(text);
        }
        return sb.length() == 0 ? null : sb.toString();
    }

    /**
     * One guarded POST: admit the scene, run the call, and feed the per-scene timeout streak.
     *
     * @param scene decision scene, the unit that gets shed
     * @param endpoint resolved endpoint
     * @param keySource provider credentials (nullable for local/dedicated keys)
     * @param body request body of one unit
     * @return the HTTP result of a 200 call
     * @throws AiCallException when the call failed, timed out, or was degraded by a guard
     */
    private DecisionHttpExecutor.HttpResult postWithRetry(String scene, DecisionEndpoint endpoint,
                                                          AiProviderConfig keySource, String body,
                                                          IntConsumer attemptListener) {
        // Scene admission first: a scenario that keeps timing out is shed before it can take a gate
        // slot, and the probe bookkeeping stays paired with the call no matter how it ends.
        boolean sceneProbe = acquireSceneSlot(scene);
        try {
            DecisionHttpExecutor.HttpResult result = postWithRetryInner(
                    scene, endpoint, keySource, body, attemptListener);
            onSceneSuccess(scene);
            return result;
        } catch (AiCallException e) {
            if (!(e instanceof com.holzyn.actor.shared.error.AiGateDegradedException) && isTimeout(e)) {
                onSceneTimeout(scene);
            }
            throw e;
        } finally {
            if (sceneProbe) {
                healthOf(scene).probeInFlight.set(false);
            }
        }
    }

    /**
     * POST guarded by the concurrency gate, the breaker, and a no-retry-on-timeout rule.
 * <p>The three guards mirror the three amplification layers of the run:</p>
     * <ol>
     *   <li><b>Concurrency gate</b>: at most {@code max-concurrent} requests in flight; the rest wait
     *       {@code queue-wait-ms} on this side and then degrade instead of piling into the server queue;</li>
     *   <li><b>No retry on timeout</b>: a timeout means the server is already queueing, so a retry only
     *       doubles the load; only transient connection errors are retried ({@code max-retries});</li>
     *   <li><b>Breaker</b>: {@code breaker-failure-threshold} consecutive transport failures open the
     *       circuit for {@code breaker-open-ms}, then a single half-open probe decides whether traffic
     *       resumes;</li>
     *   <li><b>Adaptive ceiling</b>: the in-flight limit shrinks by a quarter on every timeout, 5xx, or
     *       transport failure and grows one slot per {@code GROW_AFTER_SUCCESSES} successes, so a
     *       saturated gateway sheds callers before they burn the read timeout;</li>
     *   <li><b>5xx retry</b>: a server-side status is retried once inside the same attempt budget (the
     *       gateway reports "loading" and transient contract rejections that way).</li>
     * </ol>
     */
    private DecisionHttpExecutor.HttpResult postWithRetryInner(String scene, DecisionEndpoint endpoint,
                                                               AiProviderConfig keySource, String body,
                                                               IntConsumer attemptListener) {
        int attempts = 1 + Math.max(0, properties.getMaxRetries());
        long queueWaitMs = Math.max(0L, properties.getQueueWaitMs());
        boolean probe = acquireBreakerSlot(scene);
        DecisionHttpExecutor.HttpResult result = null;
        Exception lastError = null;
        Integer lastStatus = null;
        int attemptsMade = 0;
        try {
            for (int i = 0; i < attempts && result == null; i++) {
                Semaphore gate = concurrencyGate();
                boolean acquired = false;
                boolean counted = false;
                int ceiling = softPermits();
                if (inFlight.get() >= ceiling) {
                    // Adaptive ceiling: measured tail latency says the gateway is already queueing, so a
                    // caller that would only lengthen that queue degrades now instead of burning the
                    // whole read timeout and failing there.
                    // D6: guard doing its job, no byte sent -> degraded, not failed.
                    throw new com.holzyn.actor.shared.error.AiGateDegradedException(
                            "决策模型自适应并发已满（降级，不发请求）：scene=" + scene
                                    + " 在途=" + inFlight.get() + " 自适应上限=" + ceiling);
                }
                try {
                    acquired = gate.tryAcquire(queueWaitMs, TimeUnit.MILLISECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new AiCallException("决策模型并发闸门等待被中断（fail-closed）：scene=" + scene);
                }
                try {
                    if (!acquired) {
                        // Gate wait exhausted: the server is most likely saturated, so degrade instead of
                        // stacking another request on its queue.
                        // D6: this is a guard doing its job (not a single byte was sent) -> degraded, not failed.
                        throw new com.holzyn.actor.shared.error.AiGateDegradedException(
                                "决策模型并发闸门排队超时（降级，不重试）：scene=" + scene
                                        + " 在途上限=" + gatePermits());
                    }
                    inFlight.incrementAndGet();
                    counted = true;
                    attemptsMade++;
                    attemptListener.accept(attemptsMade);
                    result = executor.postJson(endpoint.evaluateUrl(), effectiveApiKey(keySource, endpoint.local()),
                            body, properties.getTimeoutConnectSeconds(), effectiveReadSeconds());
                    consecutiveFailures.set(0);
                    if (result.status() >= 500) {
                        // 5xx is the gateway's own hiccup (loading, contract rejection, restart): retrying
                        // once inside the same attempt budget recovers most of them without new load.
                        lastStatus = result.status();
                        if (i + 1 < attempts) {
                            log.warn("[Decision] 第 {} 次调用 HTTP {}（服务端错误，重试一次）：scene={}",
                                    i + 1, result.status(), scene);
                            result = null;
                            continue;
                        }
                        recordSaturation();
                    } else {
                        recordSuccess();
                    }
                } catch (Exception e) {
                    lastError = e;
                    if (isTimeout(e)) {
                        // A timeout means this batch hit a slow gateway, not that the server is gone: the
                        // concurrency gate already bounds the damage, and counting it would let one burst
                        // switch the whole layer off. A two-game-day run showed exactly that - 134 read
                        // timeouts opened the circuit 66 times, and every scene spent 77% of the window
                        // degraded even though 97% of the calls would have succeeded.
                        log.warn("[Decision] 第 {} 次调用超时（不再重试，直接降级）：scene={} 原因={}",
                                i + 1, scene, e.getMessage());
                        recordSaturation();
                        break;
                    }
                    recordTransportFailure(scene);
                    recordSaturation();
                    log.warn("[Decision] 第 {} 次调用异常（将重试/回退）：scene={} 原因={}", i + 1, scene, e.getMessage());
                } finally {
                    if (counted) {
                        inFlight.decrementAndGet();
                    }
                    if (acquired) {
                        gate.release();
                    }
                }
            }
        } finally {
            if (probe) {
                breakerProbeInFlight.set(false);
            }
        }
        if (result == null) {
            throw new AiCallException("决策模型调用失败（共尝试 " + attemptsMade + " 次，重试 "
                    + Math.max(0, attemptsMade - 1) + " 次后仍失败）："
                    + (lastError == null
                    ? (lastStatus == null ? "未知" : "HTTP " + lastStatus)
                    : lastError.getMessage()));
        }
        if (result.status() != 200) {
            throw new AiCallException("决策模型调用失败：HTTP " + result.status()
                    + "（端点 " + endpoint.evaluateUrl() + "；批上限/服务未就绪/鉴权失败均可导致）");
        }
        return result;
    }

    /**
     * Adaptive ceiling of concurrent requests, in slots; -1 until the first call.
     *
     * <p>The configured {@code max-concurrent} is the hard gate, but the useful number is lower
     * whenever the gateway queues: at 12 slots a decision that averages 11 s still timed out at the
     * 20 s cap about one call in five, because the last requests in a burst wait behind the rest.
     * Shrinking on saturation turns those timeouts (a sent, wasted, failed call) into immediate
     * degradations (nothing sent, same programmatic fallback, no read-timeout burn).</p>
     */
    private final AtomicInteger adaptivePermits = new AtomicInteger(-1);

    /** Requests currently holding a gate slot; bookkeeping for the adaptive ceiling. */
    private final AtomicInteger inFlight = new AtomicInteger();

    /** Consecutive successful calls; a sustained run grows the ceiling back one slot at a time. */
    private final AtomicInteger successStreak = new AtomicInteger();

    /** Successes needed before the ceiling grows by one slot. */
    private static final int GROW_AFTER_SUCCESSES = 12;

    /** Current soft ceiling: starts at {@code max-concurrent} and never falls below a third of it. */
    private int softPermits() {
        int configured = gatePermits();
        if (adaptivePermits.get() <= 0) {
            adaptivePermits.compareAndSet(adaptivePermits.get(), configured);
        }
        return Math.min(Math.max(adaptivePermits.get(), 1), configured);
    }

    /**
     * Shrink the soft ceiling after a timeout, a 5xx, or a transport failure.
     *
     * <p>Multiplicative decrease by a quarter, floored at a third of {@code max-concurrent}: the floor
     * keeps enough throughput for the decision layer to matter on a slow gateway, which a collapse to
     * a single slot would not.</p>
     */
    private void recordSaturation() {
        successStreak.set(0);
        int floor = Math.max(2, gatePermits() / 3);
        adaptivePermits.updateAndGet(cur -> {
            int base = cur <= 0 ? gatePermits() : cur;
            return Math.max(floor, base - Math.max(1, base / 4));
        });
    }

    /** Grow the soft ceiling one slot after {@link #GROW_AFTER_SUCCESSES} consecutive successes. */
    private void recordSuccess() {
        int streak = successStreak.incrementAndGet();
        if (streak < GROW_AFTER_SUCCESSES) {
            return;
        }
        successStreak.set(0);
        adaptivePermits.updateAndGet(cur -> {
            int base = cur <= 0 ? gatePermits() : cur;
            return Math.min(gatePermits(), base + 1);
        });
    }

    /** 并发闸门（首次使用时按配置许可数创建；配置为 0/负数时按 1 兜底）。 */
    private Semaphore concurrencyGate() {
        Semaphore gate = concurrencyGate;
        if (gate == null) {
            synchronized (this) {
                if (concurrencyGate == null) {
                    concurrencyGate = new Semaphore(gatePermits(), true);
                }
                gate = concurrencyGate;
            }
        }
        return gate;
    }

    /** 闸门许可数（配置快照）。 */
    private int gatePermits() {
        return properties == null ? 1 : Math.max(1, properties.getMaxConcurrent());
    }

    /** 每次请求的实际读超时（request 总时长上限优先，防止 read 配置宽松导致单次悬挂过久）。 */
    private int effectiveReadSeconds() {
        int read = Math.max(1, properties.getTimeoutReadSeconds());
        int request = properties.getTimeoutRequestSeconds();
        return request > 0 ? Math.min(read, request) : read;
    }

    /**
     * Count one transport failure and open the breaker once the threshold is reached.
     *
     * <p>Only connection-class failures reach this method: read timeouts are shed by the caller because
     * they describe one slow batch, not a dead model server (`postWithRetry` explains the measurement).</p>
     *
     * <p>Only the first failure past the threshold opens the window: requests that were already in
     * flight keep failing after the circuit opens, and letting each of them push the deadline back
     * stacked one burst into a window many times the configured length.</p>
     *
     * @param scene decision scene, for the log line only
     */
    private void recordTransportFailure(String scene) {
        int fails = consecutiveFailures.incrementAndGet();
        int threshold = Math.max(1, properties.getBreakerFailureThreshold());
        if (fails >= threshold && breakerOpenUntilMs <= 0) {
            breakerOpenUntilMs = System.currentTimeMillis() + Math.max(0L, properties.getBreakerOpenMs());
            log.warn("[Decision] 决策模型熔断打开：连续传输失败 {} 次，{} ms 内直接降级不再发请求（scene={}）",
                    fails, properties.getBreakerOpenMs(), scene);
        }
    }

    /**
     * Reserve a call slot for a scene, or degrade without sending anything.
     *
     * <p>Three states: callable (0 open window), shed (inside the window), and probing (window
     * expired, one half-open call decides). The shed state is what turns "send, wait 20 s, fail
     * closed" into "degrade now": the caller still falls back to the programmatic path, but the gate
     * slot and the read timeout are not spent first.</p>
     *
     * @param scene decision scene
     * @return true when this caller holds the scene's probe slot and must release it afterwards
     * @throws com.holzyn.actor.shared.error.AiGateDegradedException while the scene is shed or probing
     */
    private boolean acquireSceneSlot(String scene) {
        SceneHealth health = healthOf(scene);
        long now = System.currentTimeMillis();
        long openUntil = health.openUntilMs;
        if (openUntil > now) {
            throw new com.holzyn.actor.shared.error.AiGateDegradedException(
                    "决策模型场景熔断中（降级，暂不发请求）：scene=" + scene
                            + " 剩余 " + (openUntil - now) + " ms");
        }
        if (openUntil > 0) {
            // Window expired: exactly one half-open probe, everyone else keeps degrading.
            if (!health.probeInFlight.compareAndSet(false, true)) {
                throw new com.holzyn.actor.shared.error.AiGateDegradedException(
                        "决策模型场景半开探测中（降级，等探测结果）：scene=" + scene);
            }
            health.openUntilMs = 0L;
            log.info("[Decision] 场景 {} 熔断开窗结束，放行单次探测（此前连续开路 {} 次）",
                    scene, health.consecutiveOpens.get());
            return true;
        }
        if (health.probeInFlight.get()) {
            throw new com.holzyn.actor.shared.error.AiGateDegradedException(
                    "决策模型场景半开探测中（降级，等探测结果）：scene=" + scene);
        }
        return false;
    }

    /**
     * Count one read timeout of a scene and shed it once the streak reaches the breaker threshold.
     *
     * <p>The window starts at {@link #SCENE_SHED_MIN_MS} and doubles per consecutive open, capped at
     * {@link #SCENE_SHED_MAX_MS}: a scenario that was slow for a whole run stays slow for minutes,
     * and re-probing it every few seconds would just burn one read timeout per probe. The shed is
     * logged once, when the window opens.</p>
     *
     * @param scene decision scene
     */
    private void onSceneTimeout(String scene) {
        SceneHealth health = healthOf(scene);
        int fails = health.consecutiveTimeouts.incrementAndGet();
        int threshold = properties == null ? 5 : Math.max(1, properties.getBreakerFailureThreshold());
        if (fails < threshold || health.openUntilMs > 0) {
            return;
        }
        int opens = health.consecutiveOpens.incrementAndGet();
        long base = properties == null ? SCENE_SHED_MIN_MS
                : Math.max(SCENE_SHED_MIN_MS, properties.getBreakerOpenMs());
        long window = Math.min(SCENE_SHED_MAX_MS, base << Math.min(4, opens - 1));
        health.openUntilMs = System.currentTimeMillis() + window;
        log.warn("[Decision] 场景 {} 连续超时 {} 次，熔断 {} ms：该场景改走程序化兜底，"
                + "网关并发留给其他场景（scene={}）", scene, fails, window, scene);
    }

    /**
     * Clear a scene's timeout streak after a successful call and close its shed window.
     *
     * @param scene decision scene
     */
    private void onSceneSuccess(String scene) {
        SceneHealth health = healthOf(scene);
        health.consecutiveTimeouts.set(0);
        health.consecutiveOpens.set(0);
        if (health.openUntilMs > 0) {
            health.openUntilMs = 0L;
            log.info("[Decision] 场景 {} 探测成功，熔断关闭", scene);
        }
    }

    /** Per-scene health state (created on first use). */
    private SceneHealth healthOf(String scene) {
        String key = scene == null || scene.isBlank() ? "unknown" : scene;
        return sceneHealth.computeIfAbsent(key, k -> new SceneHealth());
    }

    /**
     * Read-only snapshot of the per-scene timeout streaks and shed windows.
     *
     * <p>Shape is flat on purpose: the debug page prints it as a table, and a nested record would
     * need a converter for values the operator reads by eye.</p>
     *
     * @return scene → {consecutiveTimeouts, consecutiveOpens, shedRemainingMs}
     */
    public Map<String, Map<String, Object>> sceneHealthSnapshot() {
        Map<String, Map<String, Object>> out = new LinkedHashMap<>();
        long now = System.currentTimeMillis();
        sceneHealth.forEach((scene, health) -> {
            long openUntil = health.openUntilMs;
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("consecutiveTimeouts", health.consecutiveTimeouts.get());
            row.put("consecutiveOpens", health.consecutiveOpens.get());
            row.put("shedRemainingMs", openUntil > now ? openUntil - now : 0L);
            out.put(scene, row);
        });
        return out;
    }

    /**
     * Reserve one call slot against the breaker.
     *
     * <p>Open window: the caller degrades immediately and no HTTP is sent. Expired window: the first
     * caller becomes the single half-open probe, clears the failure count and closes the breaker; the
     * others keep degrading until the probe reports back. Without that gate a single timeout after the
     * window re-opened the circuit for another full window, because the failure count was only cleared
     * on success, so one burst kept every scene degraded for minutes.</p>
     *
     * @param scene decision scene, for the degrade message only
     *
     * @return true when this caller holds the probe slot and must release it afterwards
     */
    private boolean acquireBreakerSlot(String scene) {
        long openUntil = breakerOpenUntilMs;
        if (openUntil <= 0) {
            if (breakerProbeInFlight.get()) {
                // D6: the probe is a guard waiting for its verdict, not a provider failure -> degraded.
                throw new com.holzyn.actor.shared.error.AiGateDegradedException(
                        "决策模型熔断半开探测中（降级，等探测结果）：scene=" + scene);
            }
            return false;
        }
        long now = System.currentTimeMillis();
        if (now < openUntil) {
            // D6: the open breaker is a guard working as designed, not a provider failure -> degraded.
            throw new com.holzyn.actor.shared.error.AiGateDegradedException(
                    "决策模型熔断中（降级，暂不发请求）：scene=" + scene
                            + " 剩余 " + (openUntil - now) + " ms");
        }
        if (!breakerProbeInFlight.compareAndSet(false, true)) {
            throw new com.holzyn.actor.shared.error.AiGateDegradedException(
                    "决策模型熔断半开探测中（降级，等探测结果）：scene=" + scene);
        }
        consecutiveFailures.set(0);
        breakerOpenUntilMs = 0L;
        log.info("[Decision] 熔断开窗结束，放行单次半开探测：scene={}", scene);
        return true;
    }

    /** 是否超时类异常（含 cause 链）：超时不重试。 */
    private static boolean isTimeout(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            String name = t.getClass().getSimpleName().toLowerCase();
            String msg = t.getMessage() == null ? "" : t.getMessage().toLowerCase();
            if (name.contains("timeout") || msg.contains("timed out") || msg.contains("time out")
                    || msg.contains("timeout") || msg.contains("超时")) {
                return true;
            }
            if (t.getCause() == t) {
                break;
            }
        }
        return false;
    }


    /** 用量入账（0 token；失败仅告警）。 */
    private void recordUsage(Long uid, Long projectId, Long characterId, Long providerId, String scene,
                             long durationMs, String modelId) {
        try {
            usageLogService.record(new AiUsageRecord(uid, projectId, characterId, providerId, modelId,
                    scene, 0, 0, 0, 0, (int) Math.min(Integer.MAX_VALUE, durationMs)));
        } catch (Exception e) {
            log.warn("[Decision] 用量入账失败（已忽略）：scene={} 原因={}", scene, e.getMessage());
        }
    }

    /**
     * 解析 API Key（专用 Key 优先；自动开启时取决策模型所在供应商；否则复用当前文本模型供应商；
     * 失败由调用方 fail-closed）。
     *
     * @param userId    归属用户
     *
     * @param projectId 项目 ID
     *
     * @param endpoint  已解析的端点（自动开启时决定 Key 来源）
     *
     * @return 生效 Key（本地形态返回 null）
     */
    private String resolveApiKey(Long userId, Long projectId, DecisionEndpoint endpoint) {
        if (endpoint != null && endpoint.local()) {
            return null;
        }
        String dedicated = properties.getApiKey();
        if (dedicated != null && !dedicated.isBlank()) {
            return dedicated.trim();
        }
        AiProviderConfig config = endpoint != null && endpoint.auto() ? autoModel() : null;
        if (config == null) {
            config = modelApiService.provider(userId, projectId, null);
        }
        if (config == null || config.apiKey() == null || config.apiKey().isBlank()) {
            throw new AiCallException("文本模型供应商未配置 API Key（决策模型与其同 Key）");
        }
        return config.apiKey();
    }

    /**
     * 生效的决策模型 API Key（专用配置优先，缺省沿用文本模型供应商 Key；本地形态不鉴权）。
     *
     * @param keySource 已解析的供应商凭据（可空=专用 Key/本地形态）
     *
     * @param local 是否本地托管端点
     *
     * @return 生效 Key（可空）
     */
    private String effectiveApiKey(AiProviderConfig keySource, boolean local) {
        if (local) {
            return null;
        }
        String dedicated = properties.getApiKey();
        if (dedicated != null && !dedicated.isBlank()) {
            return dedicated.trim();
        }
        return keySource == null ? null : keySource.apiKey();
    }

    /** 专用 Key 是否已配置（非空即启用，不再解析主供应商）。 */
    private boolean isDedicatedApiKey() {
        String dedicated = properties.getApiKey();
        return dedicated != null && !dedicated.isBlank();
    }

    /** 供应商主键（专用 Key/本地形态未解析主供应商 → null，记账字段可空）。 */
    private static Long providerIdOf(AiProviderConfig keySource) {
        return keySource == null ? null : keySource.id();
    }

    /** 测试注入 HTTP 执行器（包级可见，单测用内存 fake）。 */
    void setExecutor(DecisionHttpExecutor executor) {
        this.executor = executor;
    }

    /** 健康检查用：模型列表解析（保留给调试页展示可用模型名）。 */
    static List<String> parseModelIds(String body) {
        List<String> models = new ArrayList<>();
        try {
            JsonNode root = MAPPER.readTree(body);
            JsonNode data = root.get("data");
            if (data != null && data.isArray()) {
                for (JsonNode m : data) {
                    String id = m.path("id").asText();
                    if (!id.isBlank()) {
                        models.add(id);
                    }
                }
            }
        } catch (Exception ignored) {
            // 解析失败返回空列表（调用方按不可用处置）
        }
        return models;
    }
}

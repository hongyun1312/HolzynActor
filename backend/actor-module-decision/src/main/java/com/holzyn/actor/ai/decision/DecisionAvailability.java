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

import com.holzyn.actor.shared.dto.ai.AiProviderConfig;
import com.holzyn.actor.shared.port.platform.AiProviderPort;
import com.holzyn.actor.shared.port.IdentityPort;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * 判定层「是否可用」的唯一判据：<b>手工开关</b>或<b>模型配置里配了决策模型</b>。
 *
 * <p><b>为什么要有这个组件</b>：判定层原先只有一个环境变量开关
 * （{@code holzyn.actor.ai.decision.enabled}，默认 false）。用户在设置页把 {@code local-eval}
 * 配成决策模型之后，界面显示「已配置」，但判定层仍然整层关闭——配上不等于启用，
 * 这正是本次要消掉的落差：<b>模型配置里有决策模型，就该自动生效</b>。</p>
 *
 * <p><b>两条来源的优先级</b>：</p>
 * <ol>
 *   <li>手工开关（yml / 环境变量）为 true → 直接可用，端点也以手工配置为准（运维可指向任意网关）；</li>
 *   <li>否则看模型配置：{@code sys.model_provider} 里有启用的 {@code role=decision} 模型 →
 *       自动可用，端点取该供应商的 {@code base_url} + 模型名，Key 用该供应商自己的（可能不是默认文本供应商）。</li>
 * </ol>
 *
 * <p><b>只读、短缓存、不抛异常</b>：判定层是「锦上添花」，读配置失败按「不可用」处理（fail-closed），
 * 绝不因为一次数据库抖动把世界推进打断。5 秒 TTL 让设置页改完模型后自动生效，
 * 又不至于每次判定都查一次库。</p>
 *
 * <p>所属模块：ai/decision（判定层）</p>
 */
@Slf4j
@Component
public class DecisionAvailability {

    /** 模型配置查询缓存 TTL（毫秒）：设置页保存后 5 秒内生效 */
    private static final long TTL_MS = 5_000L;

    /** 判定层配置（{@code holzyn.actor.ai.decision.*}；可空=未装配，视为未手工开启） */
    private final DecisionProperties properties;

    /** 供应商配置解析端口（可空=未装配，自动开启这条路径整体不可用） */
    private final ObjectProvider<AiProviderPort> providerPort;

    /** 当前用户（自动开启要按用户查配置；可空=未装配） */
    private final ObjectProvider<IdentityPort> identityPort;

    /** 配置缓存（{@code config == null} 表示"查过、没有"） */
    private volatile Snapshot snapshot;

    /** Cached default role=text provider used by the automatic text decision route. */
    private volatile Snapshot textSnapshot;

    /** 上次日志记录的开启状态（只在状态翻转时打一条，避免每次判定刷日志） */
    private volatile Boolean loggedEnabled;

    /**
     * 构造（Spring 装配；单测直接 new 传 mock）。
     *
     * @param properties   判定层配置
     *
     * @param providerPort 供应商配置端口
     *
     * @param identityPort 当前用户端口
     */
    public DecisionAvailability(DecisionProperties properties,
                                ObjectProvider<AiProviderPort> providerPort,
                                ObjectProvider<IdentityPort> identityPort) {
        this.properties = properties;
        this.providerPort = providerPort;
        this.identityPort = identityPort;
    }

    /**
     * 判定层是否可用（手工开关或模型配置自动开启）。
     *
     * @return true=可以发起判定调用
     */
    public boolean enabled() {
        if (properties != null && properties.isEnabled()) {
            return true;
        }
        boolean auto = configuredModel() != null;
        logTransition(auto);
        return auto;
    }

    /**
     * 模型配置里那个决策模型（没有则 null）。
     *
     * @return 决策模型端点配置（含解密后的 Key）；未配置/读取失败返回 null
     */
    public AiProviderConfig configuredModel() {
        long now = System.currentTimeMillis();
        Snapshot cached = snapshot;
        if (cached != null && now - cached.at() < TTL_MS) {
            return cached.config();
        }
        AiProviderConfig config = loadFromModelConfig();
        snapshot = new Snapshot(now, config);
        return config;
    }

    /**
     * Default role=text provider for the automatic text decision route, or null when unavailable.
     */
    public AiProviderConfig defaultTextModel() {
        long now = System.currentTimeMillis();
        Snapshot cached = textSnapshot;
        if (cached != null && now - cached.at() < TTL_MS) {
            return cached.config();
        }
        AiProviderConfig config = loadDefaultTextModel();
        textSnapshot = new Snapshot(now, config);
        return config;
    }

    /** True when a usable default text model is configured. */
    public boolean hasDefaultTextModel() {
        return defaultTextModel() != null;
    }

    /** 丢弃缓存（设置页保存后如能触达可立即生效；当前靠 TTL 自然过期）。 */
    public void invalidate() {
        snapshot = null;
        textSnapshot = null;
    }

    /**
     * 读模型配置里的决策模型（只读；任何异常按"没有配置"处理）。
     *
     * @return 配置（可空）
     */
    private AiProviderConfig loadFromModelConfig() {
        AiProviderPort port = providerPort == null ? null : providerPort.getIfAvailable();
        if (port == null) {
            return null;
        }
        Long userId = currentUserId();
        if (userId == null) {
            return null;
        }
        try {
            AiProviderConfig config = port.decisionEndpointProvider(userId, null);
            if (config != null && config.baseUrl() != null && !config.baseUrl().isBlank()
                    && config.apiKey() != null && !config.apiKey().isBlank()) {
                return config;
            }
            return null;
        } catch (RuntimeException e) {
            // 未配置/Key 解不出来：判定层按不可用处理，不打断调用方
            log.debug("[判定层] 模型配置里没有可用的决策模型：{}", e.getMessage());
            return null;
        }
    }

    private AiProviderConfig loadDefaultTextModel() {
        AiProviderPort port = providerPort == null ? null : providerPort.getIfAvailable();
        if (port == null) {
            return null;
        }
        Long userId = currentUserId();
        if (userId == null) {
            return null;
        }
        try {
            AiProviderConfig config = port.textProvider(userId, null, null);
            if (config != null && config.id() != null && config.model() != null
                    && !config.model().isBlank() && config.baseUrl() != null
                    && !config.baseUrl().isBlank()) {
                return config;
            }
            return null;
        } catch (RuntimeException e) {
            log.debug("[判定层] 默认文本模型不可用：{}", e.getMessage());
            return null;
        }
    }

    /** 当前用户（端口未装配/抛错时返回 null）。 */
    private Long currentUserId() {
        IdentityPort port = identityPort == null ? null : identityPort.getIfAvailable();
        if (port == null) {
            return null;
        }
        try {
            return port.currentUserId();
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * 开启状态翻转时打一条日志（自动开启/关闭用户要能从日志里看出来）。
     *
     * @param auto 是否由模型配置自动开启
     */
    private void logTransition(boolean auto) {
        Boolean last = loggedEnabled;
        if (last != null && last == auto) {
            return;
        }
        loggedEnabled = auto;
        if (auto) {
            AiProviderConfig config = configuredModel();
            log.info("[判定层] 检测到模型配置里有决策模型，判定层自动开启：model={} baseUrl={}（无需再做环境变量配置）",
                    config == null ? "" : config.model(), config == null ? "" : config.baseUrl());
        } else {
            log.info("[判定层] 模型配置里没有决策模型，判定层保持关闭（配好后自动开启）");
        }
    }

    /**
     * 缓存快照。
     *
     * @param at     查询时刻（毫秒）
     *
     * @param config 配置（null=查过、没有）
     */
    private record Snapshot(long at, AiProviderConfig config) {
    }
}

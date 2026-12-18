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

package com.holzyn.actor.domain.agent.plugin;

import com.holzyn.actor.domain.agent.runtime.EnvironmentStimulusService;
import com.holzyn.actor.domain.agent.runtime.RealTimeDecisionService;
import com.holzyn.actor.domain.agent.runtime.StimulusType;
import com.holzyn.actor.shared.port.agent.StimulusPort;

import java.util.List;

/**
 * 外部感知刺激端口的过渡实现（随 agent 构件收口）。
 *
 * <p><b>为什么这里固定 {@code StimulusType.UNITY_PERCEPTION}</b>：刺激类型是投递语义，不是调用方
 * 的参数——本端口存在的理由就是「Unity 感知通道」这一条入边。若将来桌面端也要投递，它应该拿到
 * 自己的方法（并给出自己的类型），而不是让所有调用方共享一个可传类型的开关。把类型钉在适配器里，
 * 同时也就把「谁在什么时候触发即时决策」这件事留在了可审计的一处。</p>
 *
 * <p><b>为什么环境变化走独立服务而不是复用 {@code onStimulus}</b>：天气 diff 需要「帧指纹幂等 +
 * 逐区域差异 + 人群/特殊角色分流 + 每日预算」，这套判定已经在
 * {@code EnvironmentStimulusService.onFrameChanged} 里。契约只传两段 JSON，解析成帧快照的责任
 * 收在 world 侧（{@code WorldFramePort#parseFrame}）——帧结构是 world 的领域模型，
 * 上移到契约等于让 unity 认识世界帧的全部字段，留在本适配器等于复制第二份解析口径。</p>
 *
 * <p><b>为什么 {@code oldWeatherJson} 为空时传 {@code null}</b>：{@code onFrameChanged} 对
 * {@code null} 的处理是「没有基线 → 用上次 diff 快照或空帧」，这正是首日/无天气时的语义；
 * 传空串会走进 JSON 解析并按空帧处理，虽结果相近，但丢掉「没有基线」这个信息。</p>
 */
public class StimulusPortAdapter implements StimulusPort {

    /** 即时决策服务（激活闸门 / 冷却 / 预算 / 钳制 / 异步全链路） */
    private final RealTimeDecisionService realTimeDecisionService;

    /** 环境刺激服务（帧天气差异 → 逐区域/逐角色环境刺激；可空=环境感知未装配） */
    private final EnvironmentStimulusService environmentStimulusService;

    /**
     * 构造器。
     *
     * @param realTimeDecisionService 即时决策服务（可空）
     *
     * @param environmentStimulusService 环境刺激服务（可空）
     */
    public StimulusPortAdapter(RealTimeDecisionService realTimeDecisionService,
                               EnvironmentStimulusService environmentStimulusService) {
        this.realTimeDecisionService = realTimeDecisionService;
        this.environmentStimulusService = environmentStimulusService;
    }

    @Override
    public void onPerception(long projectId, String characterRef, String text, Long gameSecond) {
        if (realTimeDecisionService == null) {
            // 决策层未装配（fail-closed 配置/模型缺失）：投递是无处可去的意图，静默丢弃。
            // 与 legacy 调用点「逐个 try/catch 计数」的隔离口径一致——感知上报本身不该因此失败。
            return;
        }
        realTimeDecisionService.onStimulus(projectId, characterRef, StimulusType.UNITY_PERCEPTION,
                text, gameSecond);
    }

    @Override
    public void onEnvironmentChanged(long projectId, String oldWeatherJson, String newWeatherJson,
                                     Long gameSecond) {
        if (environmentStimulusService == null || newWeatherJson == null || newWeatherJson.isBlank()) {
            return;
        }
        // 帧 JSON 的解析已收进 world 侧（WorldFramePort#parseFrame）：本适配器只做投递，
        // 不再认识帧结构——两段 JSON 原样交给刺激服务，由它经端口读成契约层快照。
        environmentStimulusService.onFrameChanged(projectId, oldWeatherJson, newWeatherJson, gameSecond);
    }

    @Override
    public void onFactPerception(long projectId, List<String> characterRefs, String text, Long gameSecond) {
        if (realTimeDecisionService == null || characterRefs == null || characterRefs.isEmpty()) {
            return;
        }
        realTimeDecisionService.onFactChanged(projectId, characterRefs, text, gameSecond);
    }

    @Override
    public void onWorldEvent(long projectId, String characterRef, String text, Long gameSecond) {
        if (realTimeDecisionService == null || characterRef == null || characterRef.isBlank()) {
            return;
        }
        realTimeDecisionService.onStimulus(projectId, characterRef, StimulusType.WORLD_EVENT, text, gameSecond);
    }

    @Override
    public void onMentalUrge(long projectId, String characterRef, String text, Long gameSecond) {
        if (realTimeDecisionService == null || characterRef == null || characterRef.isBlank()) {
            return;
        }
        realTimeDecisionService.onStimulus(projectId, characterRef, StimulusType.MENTAL_URGE, text, gameSecond);
    }
}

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

package com.holzyn.actor.domain.growth.evolution;

import com.holzyn.actor.shared.util.NpcRefs;
import com.holzyn.actor.domain.growth.stage.GrowthStage;
import com.holzyn.actor.shared.port.WorkingMemoryPort;
import com.holzyn.actor.shared.dto.BooleanVerdictView;
import com.holzyn.actor.shared.dto.DecisionSubjectView;
import com.holzyn.actor.shared.dto.NpcDiagnosticView;
import com.holzyn.actor.shared.dto.NpcStateDiagnosticView;
import com.holzyn.actor.shared.dto.SubjectBooleanVerdictView;
import com.holzyn.actor.shared.dto.WorldEventView;
import com.holzyn.actor.shared.port.DecisionGatePort;
import com.holzyn.actor.shared.port.NpcDiagnosticsPort;
import com.holzyn.actor.shared.port.StimulusPort;
import com.holzyn.actor.shared.port.WorldEventListener;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 意外事件判定。
 * <p><b>定位</b>：世界里的「意外」不该全部由脚本写死——真人会扭伤、受凉、失手打翻东西，
 * 危险劳作/恶劣天气/虚弱疲劳时概率略高，但总体仍是低概率事件。决策模型 boolean 低概率采样
 * 让 NPC 偶发小意外，写进 L1 感知记忆 + 触发一次即时决策（WORLD_EVENT 刺激），影响其当下
 * 状态而不致死（与既有世界事件体系共存，不新增事件类型）。</p>
 * <p><b>开关</b>：{@code scenes.accident} <b>默认关</b>——仅调试开启时
 * 生效（boolean 场景 sample 采样天然低频，低概率项也会偶发选中）。默认关确保生产零成本。</p>
 * <p><b>执行模型</b>：异步虚拟线程执行、不进 tick 屏障；任何失败 fail-closed 零阻断。
 * 含 决策模型 调用，<b>不带 {@code @Transactional}</b>（AiCallOutsideTransactionTest 反射守护）。</p>
 *
 * <p><b>为什么实现 {@code WorldEventListener}</b>（剩余次批）：事件总线搬进世界域后，
 * 世界构件不能再反向依赖 growth 的服务类，因此由本类<b>订阅契约</b>而不是被总线直连。
 * 事件实现按 {@code WorldEventListener} 类型自动发现订阅者，无需注册代码。</p>
 */
@Slf4j
@Service
public class AccidentJudge implements WorldEventListener {

    /** 异步执行器（虚拟线程每任务一线程，用完即弃） */
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    // ==================== 依赖（字段注入，构造器不变——治理纪律） ====================

    /** 决策模型 判定门 */
    @Autowired(required = false)
    private DecisionGatePort decisionGate;

    /** 角色档案只读面（存活名单/名称/位置/当前行动； 起不再直连实体仓储） */
    @Autowired(required = false)
    private NpcDiagnosticsPort npcDiagnosticsPort;

    /** L1 工作记忆（意外留痕；null=跳过记忆写入） */
    @Autowired(required = false)
    private WorkingMemoryPort workingMemory;

    /** 实时决策打断（意外刺激投递面；null=跳过打断） */
    @Autowired(required = false)
    private StimulusPort stimulusPort;

    // ==================== 对外入口 ====================

    /**
     * 事件驱动的意外判定：事件发布时异步批量判定全 NPC 是否因此遭遇小意外。
     * <p>仅 importance≥2 的事件值得判定；accident 场景默认关（生产零成本），调试开启后
     * boolean 低概率采样偶发命中。命中 → 写 L1 感知记忆 + WORLD_EVENT 即时决策打断
     * （NPC 会因此反应：停下/慌神/求助），不致死。</p>
     *
     * @param event 已发布的世界事件（可空=跳过）
     */
    @Override
    public void onEvent(WorldEventView event) {
        if (event == null) {
            return;
        }
        Long projectId = event.getProjectId();
        if (projectId == null || event.getId() == null
                || event.getContent() == null || event.getContent().isBlank()) {
            return;
        }
        if (event.getImportance() == null || event.getImportance() < 2) {
            return; // 琐碎事件不值得意外判定
        }
        if (decisionGate == null || !decisionGate.enabled(DecisionGatePort.SCENE_ACCIDENT)) {
            return; // accident 场景未启用（默认关）→ 零成本跳过
        }
        executor.submit(() -> {
            try {
                sync(projectId, event);
            } catch (Exception e) {
                log.warn("[意外判定] 批量执行失败（零阻断）: project={} evt={} : {}",
                        projectId, event.getId(), e.getMessage());
            }
        });
    }

    // ==================== 内部实现 ====================

    /** 意外判定批量（同步体，异步线程内执行）。 */
    private void sync(Long projectId, WorldEventView event) {
        List<NpcDiagnosticView> chars = aliveCharacters(projectId);
        if (chars.isEmpty()) {
            return;
        }
        String eventText = event.getContent().trim();
        Long gameSecond = event.getGameHour() == null ? null : event.getGameHour() * 3600L;
        List<DecisionSubjectView> subjects = new ArrayList<>();
        for (NpcDiagnosticView ch : chars) {
            String npcRef = NpcRefs.of(ch.characterId());
            subjects.add(new DecisionSubjectView(npcRef,
                    buildStateText(projectId, ch, eventText, gameSecond)));
        }
        Map<String, BooleanVerdictView> verdicts = new LinkedHashMap<>();
        if (decisionGate != null) {
            for (SubjectBooleanVerdictView verdict : decisionGate.judgeAccident(projectId, subjects)) {
                if (verdict != null && verdict.subject() != null && verdict.verdict() != null) {
                    verdicts.put(verdict.subject(), verdict.verdict());
                }
            }
        }
        int hits = 0;
        for (NpcDiagnosticView ch : chars) {
            String npcRef = NpcRefs.of(ch.characterId());
            BooleanVerdictView bo = verdicts.get(npcRef);
            if (bo == null || !bo.adopted() || !Boolean.TRUE.equals(bo.value())) {
                continue;
            }
            hits++;
            String why = "遭遇小意外（" + truncate(eventText, 40) + "）";
            if (workingMemory != null) {
                try {
                    workingMemory.writePerception(projectId, npcRef,
                            "出了点意外：" + why + "，人没事但吓了一跳", 2);
                } catch (Exception e) {
                    log.debug("[意外判定] 记忆写入失败（跳过）: ref={} : {}", npcRef, e.getMessage());
                }
            }
            if (stimulusPort != null) {
                try {
                    stimulusPort.onWorldEvent(projectId, npcRef, why, gameSecond);
                } catch (Exception e) {
                    log.debug("[意外判定] 即时决策打断失败（跳过）: ref={} : {}", npcRef, e.getMessage());
                }
            }
            log.debug("[意外判定] 命中：ref={} 意外={} pTrue={}", npcRef, why,
                    bo.pTrue() == null ? "?" : String.format("%.3f", bo.pTrue()));
        }
        if (hits > 0) {
            log.info("[意外判定] 事件 evt={}：{} 人遭遇小意外", event.getId(), hits);
        }
    }

    /** 存活角色名单（排除 DECEASED；软删已在投影侧过滤）。 */
    private List<NpcDiagnosticView> aliveCharacters(Long projectId) {
        if (npcDiagnosticsPort == null) {
            return List.of();
        }
        List<NpcDiagnosticView> out = new ArrayList<>();
        for (NpcDiagnosticView ch : npcDiagnosticsPort.charactersOfProject(projectId)) {
            if (ch == null || ch.characterId() == null) {
                continue;
            }
            if (GrowthStage.DECEASED.name().equalsIgnoreCase(ch.stage())) {
                continue;
            }
            out.add(ch);
        }
        return out;
    }

    /** 单 NPC 意外判定情境文本（自包含：名称/当前行动/地点/身体状态/事件背景）。 */
    private String buildStateText(Long projectId, NpcDiagnosticView ch, String eventText, Long gameSecond) {
        StringBuilder sb = new StringBuilder();
        sb.append(ch.name() == null || ch.name().isBlank() ? "该角色" : ch.name());
        sb.append("此刻").append(ch.currentActivity() == null || ch.currentActivity().isBlank()
                ? "正在忙自己的事" : truncate(ch.currentActivity().trim(), 40));
        if (ch.location() != null && !ch.location().isBlank()) {
            sb.append("，在").append(truncate(ch.location().trim(), 30));
        }
        NpcStateDiagnosticView st = null;
        if (npcDiagnosticsPort != null) {
            try {
                st = npcDiagnosticsPort.stateOf(projectId, NpcRefs.of(ch.characterId()));
            } catch (Exception ignored) {
                // 状态读取失败按未知
            }
        }
        if (st != null) {
            List<String> flags = new ArrayList<>();
            if (st.energy() != null && st.energy() < 40) {
                flags.add("疲惫");
            }
            if (st.hunger() != null && st.hunger() < 40) {
                flags.add("饥饿");
            }
            if (st.thirst() != null && st.thirst() < 40) {
                flags.add("口渴");
            }
            if (st.health() != null && st.health() < 60) {
                flags.add("身体不适");
            }
            if (!flags.isEmpty()) {
                sb.append("，").append(String.join("、", flags));
            }
        }
        if (eventText != null && !eventText.isBlank()) {
            sb.append("。正在发生的事：").append(truncate(eventText, 80));
        }
        sb.append("。");
        return truncate(sb.toString(), 160);
    }

    /** 截断（null/空返回 null；超长截断）。 */
    private static String truncate(String s, int max) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        if (t.isEmpty()) {
            return null;
        }
        return t.length() > max ? t.substring(0, max) : t;
    }
}

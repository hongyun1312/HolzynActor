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

package com.holzyn.actor.domain.world.mode;

import com.holzyn.actor.domain.world.dto.ModeCapabilityMatrixView;
import com.holzyn.actor.domain.world.dto.WorldClockDTO;
import com.holzyn.actor.domain.world.entity.ActorOperatingMode;
import com.holzyn.actor.domain.world.repository.ActorOperatingModeRepository;
import com.holzyn.actor.domain.world.service.WorldClockService;
import com.holzyn.actor.domain.world.vo.WorldClockVO;
import com.holzyn.actor.shared.dto.world.ModeView;
import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.port.decision.DecisionActivationPort;
import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.shared.port.world.WorldEngineConfigPort;
import com.holzyn.actor.shared.util.ModeCapabilities;
import com.holzyn.actor.shared.util.ModeCapabilityState;
import com.holzyn.actor.shared.util.OperatingMode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * 运行模式的唯一写入口（wld.operating_mode）与模式视图装配。
 *
 * <p>职责：读模式 / 切换模式 / 重算自定义标记 / 能力判定。它同时是「模式」与「它驱动的三个开关」
 * 之间的翻译层——{@link ModePreset} 决定写什么，{@link WorldClockService} 与激活闸门负责真正落库。</p>
 *
 * <p><b>为什么不直接写时钟与引擎表</b>：{@code wld.world_clock} 与 {@code ops.world_engine} 各有
 * 自己的唯一写入口（时钟服务、引擎配置服务）。模式服务绕过它们写，会让「暂停锚点搬迁」「回补基准
 * 重置」这些不变量只在其中一条路径上生效——切换后世界要么补推一段冻结期，要么锚点对不上。</p>
 *
 * <p><b>为什么整个切换是一个事务</b>：模式与开关必须同生共死。半切换（模式改了、开关没写）会让
 * 闸门与界面各说一套，而这正是模式要消灭的错乱。三个目标表都在世界库，同一事务成立；
 * 事务内没有任何 AI 调用。</p>
 *
 * <p><b>为什么读路径不写库</b>：{@code customized} 与偏离项在每次读取时现算。用户手动改了一个开关，
 * 下一次刷新就该看到角标，而不是等谁记得去同步一个标记。缓存列 {@code customized} 只服务
 * 「不便逐项比对」的聚合查询，由 {@link #refreshCustomized(long)} 单独写。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OperatingModeService {

    /** 缺行、脏值、空值统一落到世界模式：模式是每个请求都要读的热路径，不能因为一行数据没补而失败 */
    private static final OperatingMode DEFAULT_MODE = OperatingMode.WORLD;

    /** 切换来源：用户在切换器上点（缺省） */
    public static final String SOURCE_MANUAL = "manual";

    /** 切换来源：页面入口引导（如从世界页点「对谈」） */
    public static final String SOURCE_PAGE = "page";

    /** 切换来源：迁移 / 初始化 / 系统恢复 */
    public static final String SOURCE_SYSTEM = "system";

    /** 模式行仓库（本表唯一写入口） */
    private final ActorOperatingModeRepository repository;

    /** 世界时钟服务（{@code paused} 与 {@code world_running} 的唯一写入口） */
    private final WorldClockService worldClockService;

    /** 引擎配置端口（读实时决策的<b>持久化</b>值：界面上的开关就是这个值） */
    private final WorldEngineConfigPort engineConfigPort;

    /** 当前身份（切换是用户动作，时钟写入需要归属校验；单用户模式恒为 1） */
    private final IdentityPort identityPort;

    /**
     * 实时决策激活闸门（写开关必须经它，{@code null}=未装配）。
     *
     * <p><b>为什么不直接用 {@link WorldEngineConfigPort#setRealtimeDecisionEnabled}</b>：那个方法只写库，
     * 而激活服务在内存里还缓存着一份「手动常开」态。绕过它写会让「库里关了、内存还开着」，
     * 于是在聊天模式里页面一打开世界就重新跑起来——模式闸门之外又多一条旁路。
     * 装配缺失时退回直写库，宁可缓存不新鲜，也不能让开关与模式对不上。</p>
     */
    private DecisionActivationPort decisionActivationPort;

    /**
     * 注入实时决策激活闸门（可缺失）。
     *
     * @param decisionActivationPort 激活闸门端口
     */
    @Autowired(required = false)
    public void setDecisionActivationPort(DecisionActivationPort decisionActivationPort) {
        this.decisionActivationPort = decisionActivationPort;
    }

    /**
     * 读取项目当前运行模式。
     *
     * @param projectId 项目 ID
     *
     * @return 当前模式（缺行/脏值返回世界模式，不抛）
     */
    @Transactional(readOnly = true)
    public OperatingMode modeOf(long projectId) {
        return modeOfRow(repository.findByProjectId(projectId).orElse(null));
    }

    /**
     * 读取模式视图（模式 + 自定义标记 + 可用能力 + 偏离项）。
     *
     * @param projectId 项目 ID
     *
     * @return 模式视图（非空）
     */
    @Transactional(readOnly = true)
    public ModeView viewOf(long projectId) {
        ActorOperatingMode row = repository.findByProjectId(projectId).orElse(null);
        OperatingMode mode = modeOfRow(row);
        Switches now = switchesOf(projectId);
        List<String> deviations = deviationsOf(row, now);
        return new ModeView(mode, !deviations.isEmpty(),
                ModeCapabilityCatalog.availableIn(mode), deviations);
    }

    /**
     * 切换模式，并按目标模式写入整组底层开关。
     *
     * <p>幂等：切到当前已经是的模式不写库、不改开关，直接返回现状。否则「点一下自己」会把用户
     * 手动调过的世界持续运行开关重新打开——一次无效点击不该改变世界。</p>
     *
     * @param projectId   项目 ID
     *
     * @param target      目标模式
     *
     * @param source      触发来源（{@code manual} / {@code page} / {@code system}；空或未知按 manual）
     *
     * @param confirmThaw 是否确认解冻：从聊天模式切回世界模式会恢复世界时间，必须显式确认
     *
     * @return 切换后的模式视图（非空）
     *
     * @throws BizException 目标模式为空（400）；聊天模式 → 世界模式未确认解冻（409）
     */
    @Transactional
    public ModeView switchMode(long projectId, OperatingMode target, String source, boolean confirmThaw) {
        if (target == null) {
            throw new BizException(400, "请指定目标运行模式（world/chat）");
        }
        OperatingMode current = modeOfRow(repository.findByProjectId(projectId).orElse(null));
        if (current == target) {
            return viewOf(projectId);
        }
        // 从冻结的聊天模式回到世界，是一次用户可感知的状态变化（世界重新开始跑）。
        // 不确认时就拒绝，而不是默默解冻——「点了一下对谈，世界就停了却没人知道」的反面同样成立。
        if (target == OperatingMode.WORLD && current == OperatingMode.CHAT && !confirmThaw) {
            throw new BizException(409, "从聊天模式切回世界模式会解冻世界时间，请确认后再切换");
        }
        Switches now = switchesOf(projectId);
        boolean paused = target == OperatingMode.WORLD && confirmThaw ? false : now.paused();
        ModePreset preset = ModePreset.of(target, paused, now.realtimeDecision());
        worldClockService.updateClock(projectId, identityPort.currentUserId(),
                new WorldClockDTO(null, preset.paused(), preset.worldRunning() ? 1 : 0, null, null));
        applyRealtimeDecision(projectId, now.realtimeDecision(), preset.realtimeDecision());
        persist(projectId, target, preset, normalizeSource(source));
        log.info("[运行模式] 切换：项目={} {} → {}（来源={}，暂停={}，常驻={}，实时决策={}）",
                projectId, current.token(), target.token(), normalizeSource(source),
                preset.paused(), preset.worldRunning(), preset.realtimeDecision());
        return viewOf(projectId);
    }

    /**
     * 重算并落库 {@code customized} 列（只给不便逐项比对的聚合查询用）。
     *
     * @param projectId 项目 ID
     *
     * @return 重算后的模式视图（非空）
     */
    @Transactional
    public ModeView refreshCustomized(long projectId) {
        repository.findByProjectId(projectId).ifPresent(row -> {
            boolean customized = !deviationsOf(row, switchesOf(projectId)).isEmpty();
            if (row.isCustomized() != customized) {
                row.setCustomized(customized);
                repository.save(row);
            }
        });
        return viewOf(projectId);
    }

    /**
     * 判断某项能力在当前模式下是否可用（唯一判定入口）。
     *
     * @param projectId  项目 ID
     *
     * @param capability 能力标识（取值见 {@link ModeCapabilities}）
     *
     * @return 三态可用性（非空）
     *
     * @throws IllegalArgumentException 能力词未知
     */
    @Transactional(readOnly = true)
    public ModeCapabilityState capabilityOf(long projectId, String capability) {
        if (!ModeCapabilities.isKnown(capability)) {
            throw new IllegalArgumentException("未知能力标识：" + capability);
        }
        return ModeCapabilityCatalog.stateOf(modeOf(projectId), capability);
    }

    /**
     * 模式能力矩阵（前端唯一来源：菜单裁剪与路由守卫都读它，不各自硬编码）。
     *
     * @return 矩阵视图（非空；模式按枚举声明序，能力按词表行序）
     */
    public ModeCapabilityMatrixView capabilityMatrix() {
        List<ModeCapabilityMatrixView.ModeEntry> entries = new ArrayList<>();
        for (OperatingMode mode : OperatingMode.values()) {
            entries.add(new ModeCapabilityMatrixView.ModeEntry(mode.token(),
                    ModeCapabilityCatalog.matrix().get(mode)));
        }
        return new ModeCapabilityMatrixView(List.copyOf(ModeCapabilities.ALL), entries);
    }

    // ==================== 内部 ====================

    /** 落库模式行：有则改，无则建；预设快照一并写入，自定义标记归零。 */
    private void persist(long projectId, OperatingMode target, ModePreset preset, String source) {
        // 时钟写入已清过持久化上下文（窄列更新），这里重新取一次受管实例
        ActorOperatingMode row = repository.findByProjectId(projectId).orElseGet(ActorOperatingMode::new);
        row.setProjectId(projectId);
        row.setMode(target.token());
        row.setPresetPaused(preset.paused());
        row.setPresetWorldRunning(preset.worldRunning());
        row.setPresetRealtimeDecision(preset.realtimeDecision());
        row.setCustomized(false);
        row.setLastSwitchAt(LocalDateTime.now());
        row.setLastSwitchSrc(source);
        repository.save(row);
    }

    /** 写实时决策开关：经激活闸门（库 + 内存缓存），缺失时退化为直写库。 */
    private void applyRealtimeDecision(long projectId, boolean current, boolean target) {
        if (current == target) {
            return;
        }
        if (decisionActivationPort != null) {
            decisionActivationPort.setManual(projectId, target);
        } else {
            engineConfigPort.setRealtimeDecisionEnabled(projectId, target);
        }
    }

    /** 由行取模式（缺行/脏值回落世界模式）。 */
    private OperatingMode modeOfRow(ActorOperatingMode row) {
        if (row == null) {
            return DEFAULT_MODE;
        }
        Optional<OperatingMode> parsed = OperatingMode.fromToken(row.getMode());
        if (parsed.isEmpty()) {
            log.warn("[运行模式] 无法识别的模式取值 {}，按 {} 处理", row.getMode(), DEFAULT_MODE.token());
            return DEFAULT_MODE;
        }
        return parsed.get();
    }

    /** 当前三个开关的实际值（缺时钟行按未暂停/未常驻处理：与引擎缺行语义一致）。 */
    private Switches switchesOf(long projectId) {
        WorldClockVO clock = worldClockService.findClockView(projectId);
        boolean paused = clock != null && Integer.valueOf(1).equals(clock.getPaused());
        boolean running = clock != null && Integer.valueOf(1).equals(clock.getWorldRunning());
        return new Switches(paused, running, engineConfigPort.realtimeDecisionEnabled(projectId));
    }

    /** 偏离项（行里没有预设的开关不参与比对）。 */
    private List<String> deviationsOf(ActorOperatingMode row, Switches now) {
        if (row == null || row.getPresetPaused() == null || row.getPresetWorldRunning() == null
                || row.getPresetRealtimeDecision() == null) {
            return List.of();
        }
        ModePreset preset = new ModePreset(row.getPresetPaused(), row.getPresetWorldRunning(),
                row.getPresetRealtimeDecision());
        return preset.deviations(now.paused(), now.worldRunning(), now.realtimeDecision());
    }

    /** 来源归一：只保留约定的三个取值，其余（含空）按手动处理（来源仅用于审计与徽标）。 */
    private String normalizeSource(String source) {
        if (SOURCE_PAGE.equals(source) || SOURCE_SYSTEM.equals(source)) {
            return source;
        }
        return SOURCE_MANUAL;
    }

    /**
     * 三个底层开关的当前值。
     *
     * @param paused           暂停位
     *
     * @param worldRunning     世界持续运行
     *
     * @param realtimeDecision 实时决策激活
     */
    private record Switches(boolean paused, boolean worldRunning, boolean realtimeDecision) {
    }
}

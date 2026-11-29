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

package com.holzyn.actor.domain.dialogue.service;

import com.holzyn.actor.shared.util.NpcRefs;
import com.holzyn.actor.shared.dto.ClockView;
import com.holzyn.actor.shared.dto.CharacterProfileView;
import com.holzyn.actor.shared.dto.NpcInnerStateView;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.port.NpcStatePort;
import com.holzyn.actor.shared.port.WorldRuntimePort;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * 对谈冻结快照服务（零 AI、零写入）。
 * <p>职责：进入对谈时把世界<b>快照</b>到「当下」——权威引擎位置 + 角色冻结状态[位置/情绪]
 * + 同地点在场快照 + 世界动态行。聊天期间角色与世界状态一律以会话冻结快照为「当下」。</p>
 *
 * <p><b>本类不冻结世界</b>：把世界停下来是运行模式的事实（{@code 模式 = chat} 时引擎闸门不推进），
 * 由 {@code OperatingModeService} 唯一写入。历史上这里直接调 {@code applyPaused(projectId,true)}，
 * 于是同一件事有了两个写入口：页面点一下对谈，世界就停了却没人知道是谁停的，顶栏也说不出来。
 * 现在进入对谈先切模式、再由模式落 {@code paused}——「谁停的」永远答得出来，且能一键切回。</p>
 *
 * <p><b>fail-open</b>：时钟/状态服务缺失时快照字段逐位降级（null/空串），会话仍可创建。</p>
 * <p><b>：本类不再依赖 world 域</b>——时钟读/引擎秒读全部走 {@link WorldRuntimePort}（P36），
 * `dialogue -> world` 这条边因此归零。字段名沿用 legacy 的 {@code worldClockService}：
 * 冻结库按「类 + 字段名」记账，改名会凭空新增一条 R03 违规（AGENTS §8.4.9），所以只换类型不换名。</p>
 */
@Slf4j
@Service
public class DialogueFreezeService {

    /** 世界推进运行时（读运行态 + 暂停/恢复 + 冻结时刻；null=跳过暂停与时间快照） */
    @Lazy
    @Autowired(required = false)
    private WorldRuntimePort worldClockService;

    /** 上下文注入契约（P120，世界动态行=时间·季节·天气；null=跳过动态行） */
    @Lazy
    @Autowired(required = false)
    private com.holzyn.actor.shared.port.AgentContextPort contextInjector;

    /** 角色只读契约（角色名 + 位置 + 同地点在场快照全部改走 P01） */
    @Autowired(required = false)
    private CharacterQueryPort characterQueryPort;

    /** 状态契约（冻结角色的情绪走 P02；null=跳过状态位） */
    @Lazy
    @Autowired(required = false)
    private NpcStatePort npcStatePort;

    /**
     * 冻结快照（进入对谈时的世界与角色状态）。
     *
     * @param gameSecond        冻结时刻（权威世界时间秒；可能 null=时钟缺失）
     * @param worldDynamics     世界动态行（时间 · 季节 · 天气；可能空串）
     * @param characterName     对谈角色名
     * @param characterLocation 角色冻结位置
     * @param characterMood     角色冻结心情
     * @param presentRefs       同地点在场角色引用（M5 群聊场景用）
     * @param wasRunning        进入前世界是否运行中（诊断）
     */
    public record FreezeSnapshot(Long gameSecond, String worldDynamics, String characterName,
                                 String characterLocation, String characterMood, List<String> presentRefs,
                                 boolean wasRunning) {
    }

    /**
     * 进入对谈快照：冻结时刻/世界动态行/角色状态/在场（只读，不改变世界运行态）。
     *
     * <p>调用方必须已经确认进入聊天模式——世界是否推进由运行模式决定，本方法不做任何写入。</p>
     *
     * @param projectId    项目 ID
     * @param characterRef 对谈角色（npc:{id}；单聊必填）
     *
     * @return 冻结快照（字段逐位降级 fail-open）
     */
    public FreezeSnapshot freeze(Long projectId, String characterRef) {
        boolean wasRunning = false;
        // ① 读取运行态：paused / worldRunning（诊断用：冻结快照要记下「进来之前世界在不在跑」）
        if (worldClockService != null) {
            try {
                ClockView clock = worldClockService.clockView(projectId);
                wasRunning = clock != null
                        && Integer.valueOf(0).equals(clock.paused())
                        && Integer.valueOf(1).equals(clock.worldRunning());
            } catch (Exception e) {
                log.warn("[对谈冻结] 读取世界运行态失败（跳过）: project={} : {}", projectId, e.getMessage());
            }
        }
        // ② 快照：权威引擎位置 + 世界动态行 + 角色状态 + 在场
        Long gameSecond = worldClockService == null ? null : safeGameSecond(projectId);
        String worldDynamics = contextInjector == null ? "" : safeWorldDynamics(projectId);
        String characterName = characterNameOf(characterRef);
        String location = locationOf(projectId, characterRef);
        String mood = moodOf(projectId, characterRef);
        List<String> presentRefs = presentRefsOf(projectId, characterRef, location);
        return new FreezeSnapshot(gameSecond, worldDynamics, characterName, location, mood, presentRefs, wasRunning);
    }

    /**
     * 权威引擎位置（读取失败返回 null）。
     *
     * <p>取 {@link ClockView#engineGameSecond()}：与 legacy {@code currentEngineGameSecond()}
     * 同源（{@code toVO} 里 {@code engineGameSecond = lastGameSecond}），但<b>可空而不抛</b>——
     * 冻结快照要的是「可能没有」，不是「必须读到」。</p>
     */
    private Long safeGameSecond(Long projectId) {
        try {
            ClockView view = worldClockService.clockView(projectId);
            return view == null ? null : view.engineGameSecond();
        } catch (Exception e) {
            log.debug("[对谈冻结] 冻结时刻读取失败（降级 null）: {}", e.getMessage());
            return null;
        }
    }

    /** 世界动态行（时间 · 季节 · 天气；读取失败空串）。 */
    private String safeWorldDynamics(Long projectId) {
        try {
            String line = contextInjector.worldDynamicsLine(projectId);
            return line == null ? "" : line;
        } catch (Exception e) {
            log.debug("[对谈冻结] 世界动态行读取失败（降级空串）: {}", e.getMessage());
            return "";
        }
    }

    /** 角色名（解析失败返回 null）。 */
    private String characterNameOf(String characterRef) {
        if (characterQueryPort == null || characterRef == null) {
            return null;
        }
        Long id = NpcRefs.idOf(characterRef);
        if (id == null) {
            return null;
        }
        try {
            return characterQueryPort.nameOf(id);
        } catch (Exception e) {
            return null;
        }
    }

    /** 角色冻结位置（读角色主表 location；读取失败返回 null）。 */
    private String locationOf(Long projectId, String characterRef) {
        if (characterQueryPort == null || characterRef == null) {
            return null;
        }
        Long id = NpcRefs.idOf(characterRef);
        if (id == null) {
            return null;
        }
        try {
            CharacterProfileView profile = characterQueryPort.profileOf(id);
            return profile == null ? null : profile.location();
        } catch (Exception e) {
            log.debug("[对谈冻结] 角色位置读取失败（降级 null）: {}", e.getMessage());
            return null;
        }
    }

    /** 角色冻结心情（读取失败返回 null）。 */
    private String moodOf(Long projectId, String characterRef) {
        NpcInnerStateView st = innerStateOf(projectId, characterRef);
        if (st == null) {
            return null;
        }
        return st.dominantEmotion();
    }

    /** 角色内部状态（读取失败返回 null）。 */
    private NpcInnerStateView innerStateOf(Long projectId, String characterRef) {
        if (npcStatePort == null || characterRef == null) {
            return null;
        }
        try {
            return npcStatePort.innerStateOf(projectId, characterRef);
        } catch (Exception e) {
            log.debug("[对谈冻结] 角色状态读取失败（降级 null）: {}", e.getMessage());
            return null;
        }
    }

    /** 同地点在场角色引用（M5 群聊场景快照；best-effort，失败返回空表）。 */
    private List<String> presentRefsOf(Long projectId, String characterRef, String location) {
        if (characterQueryPort == null || location == null || location.isBlank()) {
            return List.of();
        }
        Long selfId = NpcRefs.idOf(characterRef);
        List<String> out = new ArrayList<>();
        try {
            for (CharacterProfileView c : characterQueryPort.profilesOfProject(projectId)) {
                if (c.characterId() != null && c.characterId().equals(selfId)) {
                    continue;
                }
                if (location.equals(c.location())) {
                    String ref = NpcRefs.of(c.characterId());
                    if (ref != null) {
                        out.add(ref);
                    }
                }
            }
        } catch (Exception e) {
            log.debug("[对谈冻结] 在场快照失败（降级空表）: {}", e.getMessage());
            return List.of();
        }
        return out;
    }
}

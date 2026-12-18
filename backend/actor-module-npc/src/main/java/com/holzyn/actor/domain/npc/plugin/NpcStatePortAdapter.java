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

package com.holzyn.actor.domain.npc.plugin;

import com.holzyn.actor.domain.npc.state.config.NpcStateProperties;
import com.holzyn.actor.domain.npc.state.entity.ActorNpcState;
import com.holzyn.actor.domain.npc.state.repository.ActorNpcStateRepository;
import com.holzyn.actor.domain.npc.state.service.NpcActivityStateService;
import com.holzyn.actor.domain.npc.state.service.NpcStateService;
import com.holzyn.actor.shared.dto.character.NpcInnerStateView;
import com.holzyn.actor.shared.dto.character.NpcNeedDraft;
import com.holzyn.actor.shared.dto.character.NpcStateDiagnosticView;
import com.holzyn.actor.shared.dto.character.NpcStateView;
import com.holzyn.actor.shared.port.character.NpcStatePort;
import org.springframework.beans.factory.ObjectProvider;

/**
 * {@link NpcStatePort} 的过渡实现：把 {@code actor_npc_state} 的两条写入面收成一个端口。
 *
 * <p><b>为什么两个服务都走 {@link ObjectProvider}</b>：{@code NpcStateService} 挂在决策链路里
 * （策略链 → 状态刷新），而本适配器被 world 的图谱/编排服务持有；直接构造注入会把
 * 「world 服务 → 状态端口 → 策略链 → world 服务」接成一个启动期 Bean 环（§8.1.5 已实测同类环）。
 * 这里取到的是「用到时再解析」，环在运行期不存在（因为调用方向始终是轻量读/写，不回跳）。</p>
 *
 * <p><b>为什么状态缺失返回 {@code null} 而不是空视图</b>：调用方要区分「这个人还没建状态行」
 * （跳过该通道）与「这个人体力 0」（真的做不了事）。给空视图会把后者伪装成前者。</p>
 */
public class NpcStatePortAdapter implements NpcStatePort {

    private final ObjectProvider<NpcStateService> stateService;

    private final ObjectProvider<NpcActivityStateService> activityStateService;

    /** 状态配置（只为读「事件重要度阈值」这一个数；缺席时按「不门控」处理，见 {@link #evaluateEmotion}） */
    private final ObjectProvider<NpcStateProperties> stateProperties;

    /** 状态行仓库（growth 写面：需求/生理/阶段码/妊娠四族列的短事务落库） */
    private final ActorNpcStateRepository stateRepository;

    /**
     * 构造。
     *
     * @param stateService 状态服务（可能不存在）
     *
     * @param activityStateService 活动状态服务（可能不存在）
     *
     * @param stateProperties 状态配置（可能不存在）
     *
     * @param stateRepository 状态行仓库（写面直连：绕开状态服务的衰减/广播，只做「改这几列」）
     */
    public NpcStatePortAdapter(ObjectProvider<NpcStateService> stateService,
                               ObjectProvider<NpcActivityStateService> activityStateService,
                               ObjectProvider<NpcStateProperties> stateProperties,
                               ActorNpcStateRepository stateRepository) {
        this.stateService = stateService;
        this.activityStateService = activityStateService;
        this.stateProperties = stateProperties;
        this.stateRepository = stateRepository;
    }

    @Override
    public NpcStateView stateOf(long projectId, String actorRef) {
        NpcStateService service = stateService.getIfAvailable();
        if (service == null) {
            return null;
        }
        ActorNpcState state = service.stateFor(projectId, actorRef);
        if (state == null) {
            return null;
        }
        return new NpcStateView(state.getHealth(), state.getEnergy(),
                state.getEmotionPleasure(), state.getEmotionIntensity());
    }

    @Override
    public int applyUrgencyDelta(long projectId, String actorRef, int delta, String reason) {
        NpcStateService service = stateService.getIfAvailable();
        if (service == null) {
            return 0;
        }
        return service.applyUrgencyDelta(projectId, actorRef, delta, reason);
    }

    @Override
    public void applyLivelihoodShock(long projectId, double priceFactor) {
        NpcStateService service = stateService.getIfAvailable();
        if (service == null) {
            return;
        }
        service.applyMacroLivelihoodAdjust(projectId, priceFactor);
    }

    @Override
    public void markLastAction(long projectId, String actorRef, String lastAction) {
        NpcActivityStateService service = activityStateService.getIfAvailable();
        if (service == null) {
            return;
        }
        service.setLastAction(projectId, actorRef, lastAction);
    }

    @Override
    public void evaluateEmotion(long projectId, String npcRef, String npcType, String contextKind,
                                String contextText, Long gameSecond, int importance) {
        NpcStateService service = stateService.getIfAvailable();
        if (service == null) {
            return;
        }
        NpcStateProperties props = stateProperties.getIfAvailable();
        // 阈值读的是 npc 自己的配置项（emotion.eval-event-importance，默认 3）：世界事件重要度 4 恒通过，
        // 手动注入按重大事件口径同样为 4；低重要度事件不投入 AI 评估。配置缺席时按不门控处理——
        // 缺席只可能发生在「整个状态模块没装配」的退化场景，而那时 service 也已经是 null。
        if (props != null && importance < props.getEmotion().getEvalEventImportance()) {
            return;
        }
        service.evaluateEmotion(projectId, npcRef, npcType, contextKind, contextText, gameSecond);
    }

    @Override
    public NpcInnerStateView innerStateOf(long projectId, String actorRef) {
        NpcStateService service = stateService.getIfAvailable();
        if (service == null) {
            return null;
        }
        return NpcStateService.innerStateView(service.stateFor(projectId, actorRef));
    }

    @Override
    public String stateSegment(long projectId, String npcRef, Long gameSecond) {
        NpcStateService service = stateService.getIfAvailable();
        if (service == null) {
            return "";
        }
        String segment = service.stateSegment(projectId, npcRef, gameSecond);
        return segment == null ? "" : segment;
    }

    //
    // growth 写面
    //

    @Override
    public NpcStateDiagnosticView ensure(long projectId, String npcType, String npcRef, Long gameSecond) {
        NpcStateService service = stateService.getIfAvailable();
        if (service == null) {
            return null;
        }
        return toView(service.ensureState(projectId, npcType, npcRef, gameSecond));
    }

    @Override
    public void applyNeeds(long projectId, String npcRef, NpcNeedDraft needs) {
        if (needs == null) {
            return;
        }
        NpcStateService service = stateService.getIfAvailable();
        if (service != null) {
            service.applyNeeds(projectId, npcRef, needs);
            return;
        }
        // Without the service the gauges still land, but mood is left to the state service:
        // it is a derived column and a fallback that invented its own value would be a second rule.
        patch(projectId, npcRef, st -> {
            if (needs.hunger() != null) {
                st.setHunger(needs.hunger());
            }
            if (needs.thirst() != null) {
                st.setThirst(needs.thirst());
            }
            if (needs.energy() != null) {
                st.setEnergy(needs.energy());
            }
            if (needs.bladder() != null) {
                st.setBladder(needs.bladder());
            }
            if (needs.health() != null) {
                st.setHealth(needs.health());
            }
            st.setMood(NpcStateService.deriveMood(st, stateProperties.getIfAvailable()));
        });
    }

    @Override
    public void applyPhysioJson(long projectId, String npcRef, String physioJson) {
        patch(projectId, npcRef, st -> st.setPhysioJson(physioJson));
    }

    @Override
    public void applyPhysioCoef(long projectId, String npcRef, String physioCoefJson) {
        patch(projectId, npcRef, st -> st.setPhysioCoefJson(physioCoefJson));
    }

    @Override
    public void applyPhysioBaseline(long projectId, String npcRef, String physioJson,
                                    com.holzyn.actor.shared.dto.character.PhysioDimsView physioDims,
                                    Integer personaVersion, Integer endurance) {
        patch(projectId, npcRef, st -> {
            st.setPhysioJson(physioJson);
            st.setPhysioCoefJson(com.holzyn.actor.shared.util.PhysioProfile.from(physioDims)
                    .withEndurance(endurance).toJson());
            st.setPhysioVersion(personaVersion == null ? 0 : personaVersion);
        });
    }

    @Override
    public void markStage(long projectId, String npcRef, String stage) {
        patch(projectId, npcRef, st -> st.setStageAtLastTick(stage));
    }

    @Override
    public void applyExpressed(long projectId, String npcRef, double pleasure, double arousal,
                               double dominance, String maskSnapshotJson) {
        patch(projectId, npcRef, st -> {
            st.setExpressedPleasure(pleasure);
            st.setExpressedArousal(arousal);
            st.setExpressedDominance(dominance);
            st.setMaskSnapshotJson(maskSnapshotJson);
        });
    }

    @Override
    public void beginPregnancy(long projectId, String motherRef, String fatherRef,
                               long startGameSecond, long dueGameSecond) {
        patch(projectId, motherRef, st -> {
            st.setPregnancyFromRef(fatherRef);
            st.setPregnancyStartGameSecond(startGameSecond);
            st.setPregnancyDueGameSecond(dueGameSecond);
        });
    }

    @Override
    public void endPregnancy(long projectId, String motherRef, long gameSecond) {
        patch(projectId, motherRef, st -> {
            st.setPregnancyFromRef(null);
            st.setPregnancyStartGameSecond(null);
            st.setPregnancyDueGameSecond(null);
            st.setLastBirthGameSecond(gameSecond);
        });
    }

    @Override
    public void advance(long projectId, long toSecond) {
        NpcStateService service = stateService == null ? null : stateService.getIfAvailable();
        if (service == null) {
            return;
        }
        service.advance(projectId, toSecond);
    }

    @Override
    public void onNpcAction(long projectId, String npcRef, String npcType, String actionText,
                            String actionType, Long gameSecond) {
        NpcStateService service = stateService == null ? null : stateService.getIfAvailable();
        if (service == null) {
            return;
        }
        service.onNpcAction(projectId, npcRef, npcType, actionText, actionType, gameSecond);
    }

    @Override
    public com.holzyn.actor.shared.util.PhysioProfile physioProfileOf(long projectId, String npcRef) {
        NpcStateService service = stateService == null ? null : stateService.getIfAvailable();
        if (service == null) {
            return null;
        }
        return service.physioProfileOf(projectId, npcRef);
    }

    /**
     * 读改写一行（找不到就静默跳过）。
     *
     * <p><b>为什么缺失不报错</b>：这些写入都挂在游戏循环的「尽力而为」路径上——阶段机 tick、
     * 面具重算、婴儿照护。某个角色没有状态行（刚建档、或已被清理）不该让整轮 tick 抛异常；
     * 调用方本来也没有第二种处理方式（补建行是 {@link #ensure} 的职责）。</p>
     */
    private void patch(long projectId, String npcRef, java.util.function.Consumer<ActorNpcState> mutator) {
        if (npcRef == null || npcRef.isBlank()) {
            return;
        }
        ActorNpcState st = stateRepository.findByProjectIdAndNpcRef(projectId, npcRef).orElse(null);
        if (st == null) {
            return;
        }
        mutator.accept(st);
        stateRepository.save(st);
    }

    /**
     * 实体 → 原样投影（与 {@code NpcDiagnosticsPortAdapter} 同一张表的同一份映射）。
     *
     * <p>这里刻意重复一份而不是抽公共类：两个适配器都在 {@code transition} 过渡层，
 * 搬 {code npc} 时它们会一起消失（映射改由构件内部持有）；此刻抽出来只会多一个
     * 过渡期临时类，反而增加搬迁面。</p>
     */
    static NpcStateDiagnosticView toView(ActorNpcState st) {
        if (st == null) {
            return null;
        }
        return new NpcStateDiagnosticView(st.getNpcRef(), st.getNpcType(), st.getActivityState(),
                st.getLastAction(), st.getHunger(), st.getThirst(), st.getEnergy(), st.getBladder(),
                st.getHygiene(), st.getSocial(), st.getFun(), st.getComfort(), st.getMood(), st.getHealth(),
                st.getEmotionPleasure(), st.getEmotionArousal(), st.getEmotionDominance(), st.getDominantEmotion(),
                st.getEmotionIntensity(), st.getExpressedPleasure(), st.getExpressedArousal(),
                st.getExpressedDominance(), st.getUrgencyLevel(), st.getUrgencyText(), st.getEnvModifier(),
                st.getGameSecond(), st.getLastEatGameSecond(), st.getLastSleepGameSecond(), st.getPhysioJson(),
                st.getPhysioCoefJson(), st.getDailyPlanJson(), st.getMaskSnapshotJson(), st.getUpdatedAt(),
                st.getStageAtLastTick(), st.getPregnancyFromRef(), st.getPregnancyStartGameSecond(),
                st.getPregnancyDueGameSecond(), st.getLastBirthGameSecond(), st.getDeleted());
    }
}

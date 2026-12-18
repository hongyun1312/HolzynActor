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

import com.holzyn.actor.domain.npc.state.service.NpcActivityStateService;
import com.holzyn.actor.shared.dto.character.ActivitySnapshot;
import com.holzyn.actor.shared.dto.character.ActivityUpdateView;
import com.holzyn.actor.shared.port.character.NpcActivityPort;
import com.holzyn.actor.shared.util.NpcRefs;
import org.springframework.beans.factory.ObjectProvider;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 活动状态语义端口的过渡实现（写入； 随 npc 构件收口）。
 *
 * <p><b>为什么映射表只转发静态方法</b>：{@code toActivityState}/{@code toMoveState} 是
 * 「走路」这件事在系统里的唯一判定（哪些行动文本算移动、移动状态怎么命名）。契约暴露的是
 * <b>判定入口</b>，不是另写一张表——沙盘侧照旧与 npc 侧用同一份逻辑，才不会有
 * 「npc 认为他在走、沙盘认为他在站」的分裂。</p>
 *
 * <p><b>为什么快照要重排</b>：{@code activityByRef} 返回 {@code Map<String, ActivityUpdate>}
 * （按 ref 索引），契约改成列表后顺序就成了接口的一部分——这里按 {@link NpcRefs#idOf} 解析出的
 * 角色 ID 升序排，与 {@link ActivitySnapshot} 的类注释一致；解析不到 ID 的历史引用排最后，
 * 不比大小、不丢弃。</p>
 *
 * <p><b>为什么走 {@code ObjectProvider}</b>：活动状态服务依赖 {@code actor_state} 的仓储，
 * 纯地图上下文（只有布局与生成）不该因为「沙盘状态同步」起不来；缺席时返回空列表，
 * 消费方（{@code WorldSandboxStateService}）原本就有 {@code null} 判空分支。</p>
 *
 * <p><b>事务语义</b>：只读端口，不开事务（§5.4 T2）。</p>
 */
public class NpcActivityPortAdapter implements NpcActivityPort {

    /** 活动状态服务（npc；可空——裁剪装配下没有它，快照退化为空列表） */
    private final ObjectProvider<NpcActivityStateService> stateServiceProvider;

    /**
     * 构造器。
     *
     * @param stateServiceProvider 活动状态服务提供者（装配期不解析）
     */
    public NpcActivityPortAdapter(ObjectProvider<NpcActivityStateService> stateServiceProvider) {
        this.stateServiceProvider = stateServiceProvider;
    }

    @Override
    public List<ActivitySnapshot> activityByRef(long projectId) {
        NpcActivityStateService service =
                stateServiceProvider == null ? null : stateServiceProvider.getIfAvailable();
        if (service == null) {
            return List.of();
        }
        Map<String, NpcActivityStateService.ActivityUpdate> raw = service.activityByRef(projectId);
        if (raw == null || raw.isEmpty()) {
            return List.of();
        }
        List<ActivitySnapshot> snapshots = new ArrayList<>(raw.size());
        raw.forEach((npcRef, update) -> {
            if (npcRef == null || update == null) {
                return;
            }
            snapshots.add(new ActivitySnapshot(npcRef, update.state(), update.lastAction()));
        });
        snapshots.sort(Comparator.comparingLong(snapshot -> idOf(snapshot.npcRef())));
        return snapshots;
    }

    @Override
    public String toActivityState(String activityText) {
        return NpcActivityStateService.toActivityState(activityText);
    }

    @Override
    public String toMoveState(String activityState) {
        return NpcActivityStateService.toMoveState(activityState);
    }

    @Override
    public String activityStateOf(long projectId, String npcRef) {
        NpcActivityStateService service = service();
        if (service == null) {
            return NpcActivityPort.DEFAULT_ACTIVITY;
        }
        String state = service.activityState(projectId, npcRef);
        return state == null || state.isBlank() ? NpcActivityPort.DEFAULT_ACTIVITY : state;
    }

    @Override
    public ActivityUpdateView activityOf(long projectId, String npcRef) {
        NpcActivityStateService service = service();
        if (service == null) {
            return null;
        }
        NpcActivityStateService.ActivityUpdate update = service.activityOf(projectId, npcRef);
        if (update == null) {
            return null;
        }
        String planJson = service.dailyPlanJson(projectId, npcRef);
        return new ActivityUpdateView(npcRef, update.state(), update.lastAction(), planJson);
    }

    @Override
    public void setActivity(long projectId, String npcRef, String state, String lastAction) {
        NpcActivityStateService service = service();
        if (service == null) {
            return;
        }
        service.setActivity(projectId, npcRef, state, lastAction);
    }

    @Override
    public void setDailyPlan(long projectId, String npcRef, String planJson) {
        NpcActivityStateService service = service();
        if (service == null) {
            return;
        }
        service.setDailyPlanJson(projectId, npcRef, planJson);
    }

    @Override
    public void setActivities(long projectId, List<ActivityUpdateView> updates) {
        NpcActivityStateService service = service();
        if (service == null || updates == null || updates.isEmpty()) {
            return;
        }
        Map<String, NpcActivityStateService.ActivityUpdate> byRef = new LinkedHashMap<>();
        for (ActivityUpdateView update : updates) {
            if (update == null || update.npcRef() == null) {
                continue;
            }
            byRef.put(update.npcRef(),
                    new NpcActivityStateService.ActivityUpdate(update.state(), update.lastAction()));
        }
        if (!byRef.isEmpty()) {
            service.setActivities(projectId, byRef);
        }
    }

    /** 活动状态服务（可空：裁剪装配下没有它）。 */
    private NpcActivityStateService service() {
        return stateServiceProvider == null ? null : stateServiceProvider.getIfAvailable();
    }

    /**
     * 取排序用的角色 ID（解析不到排最后）。
     *
     * @param npcRef 角色引用
     *
     * @return 角色 ID；无法解析时返回 {@link Long#MAX_VALUE}
     */
    private static long idOf(String npcRef) {
        Long id = NpcRefs.idOf(npcRef);
        return id == null ? Long.MAX_VALUE : id;
    }
}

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

import com.holzyn.actor.domain.npc.goal.entity.ActorInterruptRecord;
import com.holzyn.actor.domain.npc.goal.repository.ActorInterruptRecordRepository;
import com.holzyn.actor.shared.dto.character.InterruptRecordView;
import com.holzyn.actor.shared.port.character.InterruptRecordPort;
import lombok.extern.slf4j.Slf4j;

import java.util.List;

/**
 * {@link InterruptRecordPort} 的过渡实现（agent 侧打断恢复收口）。
 *
 * <p><b>为什么「取最新一条 active」要在这里兜重复行</b>：历史数据里出现过同一角色两条 active
 * （两次打断之间没结算）。仓储按 id 倒序返回，本实现的契约是「取第一条」，于是重复行对消费方
 * 不可见——但也不删：删掉会丢失「这个人被打断过两次」的事实，而恢复只需要最近那次。</p>
 */
@Slf4j
public class InterruptRecordPortAdapter implements InterruptRecordPort {

    /** 活动文本列宽（{@code interrupted_activity} 是 255）。 */
    private static final int ACTIVITY_MAX = 255;

    private final ActorInterruptRecordRepository interruptRepository;

    /**
     * 构造。
     *
     * @param interruptRepository 打断记录仓储
     */
    public InterruptRecordPortAdapter(ActorInterruptRecordRepository interruptRepository) {
        this.interruptRepository = interruptRepository;
    }

    @Override
    public InterruptRecordView latestActiveInterrupt(long projectId, String npcRef) {
        if (npcRef == null || npcRef.isBlank()) {
            return null;
        }
        List<ActorInterruptRecord> actives =
                interruptRepository.findByProjectIdAndNpcRefAndStatusOrderByIdDesc(projectId, npcRef, "active");
        if (actives.isEmpty()) {
            return null;
        }
        return toView(actives.get(0));
    }

    @Override
    public Long openInterrupt(long projectId, String npcType, String npcRef, Long planId,
                              String interruptedActivity, String interruptedLocation,
                              Long interruptedAtGameSecond, Long expireAtGameSecond) {
        ActorInterruptRecord rec = new ActorInterruptRecord();
        rec.setProjectId(projectId);
        rec.setNpcType(npcType);
        rec.setNpcRef(npcRef);
        rec.setPlanId(planId);
        rec.setInterruptedActivity(truncate(interruptedActivity, ACTIVITY_MAX));
        rec.setInterruptedLocation(truncate(interruptedLocation, 100));
        rec.setInterruptedAtGameSecond(interruptedAtGameSecond);
        rec.setExpireAtGameSecond(expireAtGameSecond);
        rec.setStatus("active");
        return interruptRepository.save(rec).getId();
    }

    @Override
    public void settleInterrupt(long recordId, String status, Long consumedAtGameSecond) {
        ActorInterruptRecord rec = interruptRepository.findById(recordId).orElse(null);
        if (rec == null) {
            log.warn("[打断恢复] 结算跳过：记录不存在 id={}", recordId);
            return;
        }
        rec.setStatus(status);
        rec.setConsumedAtGameSecond(consumedAtGameSecond);
        interruptRepository.save(rec);
    }

    /** 截断到列宽（{@code null} 原样返回）。 */
    private static String truncate(String s, int max) {
        if (s == null) {
            return null;
        }
        return s.length() <= max ? s : s.substring(0, max);
    }

    /** 实体 → 视图（只搬契约声明的列；实体本身不出这层）。 */
    private static InterruptRecordView toView(ActorInterruptRecord r) {
        return new InterruptRecordView(r.getId(), r.getProjectId(), r.getNpcType(), r.getNpcRef(),
                r.getPlanId(), r.getInterruptedActivity(), r.getInterruptedLocation(),
                r.getInterruptedAtGameSecond(), r.getExpireAtGameSecond(),
                r.getStatus(), r.getConsumedAtGameSecond());
    }
}

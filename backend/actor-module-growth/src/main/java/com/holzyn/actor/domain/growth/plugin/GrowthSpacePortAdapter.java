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

package com.holzyn.actor.domain.growth.plugin;

import com.holzyn.actor.domain.growth.space.GrowthSpaceService;
import com.holzyn.actor.domain.growth.space.GrowthSpaceTrigger;
import com.holzyn.actor.shared.port.growth.GrowthSpacePort;
import org.springframework.beans.factory.ObjectProvider;

/**
 * 「此刻可发生空间」维护面的过渡实现（随 growth 构件收口）。
 *
 * <p><b>为什么空实现而不是抛异常</b>：空间是增强项。空间服务缺席（裁剪装配/单测）时
 * 「保证存在」「渲染段」都只能退化成「什么也不做 / 空串」，与 legacy 里
 * {@code if (growthSpaceService == null) return;} 的三处判断同口径。</p>
 *
 * <p><b>为什么触发器码用字符串映射</b>：{@code GrowthSpaceTrigger} 是 growth 的枚举，
 * 进不了契约（{@code shared} 只依赖 JDK，且枚举成员一改就断二进制兼容）。
 * 适配器用 {@code valueOf} + 兜底把「未知码」吃掉——调用方写错触发器码的后果是
 * 「按 LOD 升档处理」，而不是启动期炸。</p>
 */
public class GrowthSpacePortAdapter implements GrowthSpacePort {

    /** 空间服务（可能不存在） */
    private final ObjectProvider<GrowthSpaceService> growthSpaceProvider;

    /**
     * 构造器。
     *
     * @param growthSpaceProvider 空间服务（可能不存在）
     */
    public GrowthSpacePortAdapter(ObjectProvider<GrowthSpaceService> growthSpaceProvider) {
        this.growthSpaceProvider = growthSpaceProvider;
    }

    @Override
    public void ensureSpace(long projectId, String npcRef, Long gameSecond) {
        GrowthSpaceService service = growthSpaceProvider.getIfAvailable();
        if (service == null || npcRef == null) {
            return;
        }
        try {
            service.ensureSpace(projectId, npcRef, gameSecond);
        } catch (Exception e) {
            // 零阻断：空间生成失败不阻断组装
        }
    }

    @Override
    public String spaceSegment(long projectId, String npcRef, Long gameSecond) {
        GrowthSpaceService service = growthSpaceProvider.getIfAvailable();
        if (service == null || npcRef == null) {
            return "";
        }
        try {
            String text = service.spaceSegment(projectId, npcRef, gameSecond);
            return text == null ? "" : text;
        } catch (Exception e) {
            return "";
        }
    }

    @Override
    public boolean recordDecisionInSpace(long projectId, String npcRef, String actionDetail) {
        GrowthSpaceService service = growthSpaceProvider.getIfAvailable();
        if (service == null || npcRef == null || actionDetail == null || actionDetail.isBlank()) {
            return false;
        }
        try {
            return service.recordDecisionInSpace(projectId, npcRef, actionDetail);
        } catch (Exception e) {
            return false;
        }
    }

    @Override
    public void triggerRegenerate(long projectId, String npcRef, String trigger, Long gameSecond) {
        GrowthSpaceService service = growthSpaceProvider.getIfAvailable();
        if (service == null || npcRef == null) {
            return;
        }
        try {
            service.triggerRegenerate(projectId, npcRef, triggerOf(trigger), gameSecond);
        } catch (Exception e) {
            // 零阻断：重算失败下一轮定期兜底会补上
        }
    }

    @Override
    public void periodicRecompute(long projectId, Long gameSecond) {
        GrowthSpaceService service = growthSpaceProvider.getIfAvailable();
        if (service == null) {
            return;
        }
        try {
            service.periodicRecompute(projectId, gameSecond);
        } catch (Exception e) {
            // 零阻断：定期兜底失败不影响引擎推进
        }
    }

    /**
     * 触发器码 → 枚举（未知码按 LOD 升档处理，与唯一已知调用方同义）。
     *
     * @param trigger 触发器码（可空）
     *
     * @return 触发器枚举（永不 {@code null}）
     */
    private static GrowthSpaceTrigger triggerOf(String trigger) {
        if (trigger == null || trigger.isBlank()) {
            return GrowthSpaceTrigger.LOD_PROMOTE;
        }
        try {
            return GrowthSpaceTrigger.valueOf(trigger.trim());
        } catch (IllegalArgumentException e) {
            return GrowthSpaceTrigger.LOD_PROMOTE;
        }
    }
}

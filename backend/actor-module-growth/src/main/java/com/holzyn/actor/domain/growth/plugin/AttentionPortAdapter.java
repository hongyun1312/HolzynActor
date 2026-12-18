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

import com.holzyn.actor.domain.growth.attention.AttentionLevelProvider;
import com.holzyn.actor.domain.growth.config.GrowthProperties;
import com.holzyn.actor.shared.dto.growth.AttentionState;
import com.holzyn.actor.shared.port.growth.AttentionPort;

import java.util.Map;

/**
 * 认知注意力端口的过渡实现（随 growth 构件收口）。
 *
 * <p><b>为什么「全局开关」在这里合取</b>：{@code GrowthProperties.isEnabled()} 是成长系统的总开关，
 * 关掉它时注意力档位既不该被读、也不该影响任何东西。把它留在适配器（提供方）里，
 * 消费方就只需要看 {@link AttentionState#memoryWeightEnabled()} 一个布尔——两个开关分处两个模块，
 * 消费方每处都合取一遍，就会出现「有人漏了一个」的分叉。</p>
 *
 * <p><b>为什么配额在这里解析</b>：{@code memoryL1CapByTier} / {@code memoryL2TopKByTier} 是
 * {@code GrowthProperties} 里的两张 tier→条数 映射，属于成长的配置结构。让消费方拿到映射就得
 * 把 {@code Map} 塞进契约（已禁），或让消费方自己再实现一遍「按档位取值 + 空值回退」。
 * 解析成两个 {@code Integer} 是唯一不越过契约红线的形状。</p>
 *
 * <p><b>为什么异常也返回 NONE</b>：注意力是检索的调节项，读失败只能意味着「这轮别调节」。
 * 与 legacy 三个调用点的 try/catch 口径一致（fail-open 零阻断）。</p>
 */
public class AttentionPortAdapter implements AttentionPort {

    /** 成长配置（总开关 + 注意力子开关 + 两张 tier→配额 表） */
    private final GrowthProperties growthProperties;

    /** 注意力档位提供器（focus / ambient / dormant） */
    private final AttentionLevelProvider attentionLevelProvider;

    /**
     * 构造器。
     *
     * @param growthProperties 成长配置
     *
     * @param attentionLevelProvider 注意力档位提供器
     */
    public AttentionPortAdapter(GrowthProperties growthProperties, AttentionLevelProvider attentionLevelProvider) {
        this.growthProperties = growthProperties;
        this.attentionLevelProvider = attentionLevelProvider;
    }

    @Override
    public AttentionState attentionOf(Long projectId, String characterRef) {
        if (growthProperties == null || !growthProperties.isEnabled()
                || growthProperties.getAttention() == null
                || !growthProperties.getAttention().isMemoryWeightEnabled()) {
            return AttentionState.NONE;
        }
        boolean tierAdjust = growthProperties.getAttention().isMemoryTierAdjustEnabled();
        if (attentionLevelProvider == null || projectId == null || characterRef == null) {
            return new AttentionState(true, tierAdjust, null, null, null);
        }
        String tier;
        try {
            tier = attentionLevelProvider.tierOf(projectId, characterRef);
        } catch (Exception e) {
            return new AttentionState(true, tierAdjust, null, null, null);
        }
        if (tier == null) {
            return new AttentionState(true, tierAdjust, null, null, null);
        }
        return new AttentionState(true, tierAdjust, tier,
                capFor(growthProperties.getAttention().getMemoryL1CapByTier(), tier),
                capFor(growthProperties.getAttention().getMemoryL2TopKByTier(), tier));
    }

    /**
     * 从 tier→条数 映射里取当前档位的值。
     *
     * @param byTier 映射（可空）
     *
     * @param tier 档位
     *
     * @return 条数；未配置返回 {@code null}
     */
    private static Integer capFor(Map<String, Integer> byTier, String tier) {
        return byTier == null ? null : byTier.get(tier);
    }

    /**
     * 记录一次群聊参与（加宽）。
     *
     * <p>参与度只影响「下一句谁更想说话」的权重：总开关关掉、档位提供器缺席、参数非法
     * 一律静默跳过——记不上不该打断这一轮对话。</p>
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用
     *
     * @param kind 参加种类
     *
     * @param gameSecond 当前游戏秒（可空）
     */
    @Override
    public void recordParticipation(Long projectId, String characterRef, String kind, Long gameSecond) {
        if (growthProperties == null || !growthProperties.isEnabled()
                || growthProperties.getAttention() == null || attentionLevelProvider == null
                || projectId == null || characterRef == null || kind == null) {
            return;
        }
        try {
            attentionLevelProvider.recordParticipation(projectId, characterRef, kind, gameSecond);
        } catch (Exception e) {
            // 零阻断：参与度只是调节项
        }
    }

    @Override
    public String tierOf(Long projectId, String characterRef) {
        if (growthProperties == null || !growthProperties.isEnabled() || attentionLevelProvider == null
                || projectId == null || characterRef == null) {
            return null;
        }
        try {
            return attentionLevelProvider.tierOf(projectId, characterRef);
        } catch (Exception e) {
            return null;
        }
    }

    @Override
    public int participationLevel(Long projectId, String characterRef) {
        if (growthProperties == null || !growthProperties.isEnabled() || attentionLevelProvider == null
                || projectId == null || characterRef == null) {
            return 0;
        }
        try {
            return attentionLevelProvider.participationLevel(projectId, characterRef);
        } catch (Exception e) {
            return 0;
        }
    }
}

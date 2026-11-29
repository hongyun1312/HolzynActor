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

import com.holzyn.actor.shared.util.ModeCapabilities;
import com.holzyn.actor.shared.util.ModeCapabilityState;
import com.holzyn.actor.shared.util.OperatingMode;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 三模式能力矩阵（「这个能力现在能不能用」的<b>唯一</b>判定表）。
 *
 * <p>矩阵的每一格是三态而非布尔：{@link ModeCapabilityState#SWITCH_REQUIRED} 表示「切一下模式就能用」，
 * 界面据此把入口显示成可引导而不是藏掉或放出去等 403。</p>
 *
 * <p><b>为什么行序固定为 {@link ModeCapabilities#ALL} 的顺序</b>：前端矩阵按返回顺序渲染，
 * 顺序若由 {@link HashMap} 的哈希决定，同一份数据在两次发布之间会换位置——用户会以为「功能没了」。
 * 新增能力只允许追加到 {@code ALL} 末尾。</p>
 *
 * <p><b>为什么在这里做词表校验</b>：矩阵是手写的常量表，错拼一个能力名不会编译失败，
 * 只会让那一行永远落在「未覆盖→不可用」。类初始化时直接失败，比上线后排查「为什么这个世界模式
 * 里对谈按钮点不动」便宜得多。</p>
 */
public final class ModeCapabilityCatalog {

    /** 模式 → （能力 → 三态），行序与 {@link ModeCapabilities#ALL} 一致 */
    private static final Map<OperatingMode, Map<String, ModeCapabilityState>> MATRIX = build();

    private ModeCapabilityCatalog() {
    }

    /**
     * 某能力在某模式下的三态。
     *
     * @param mode       运行模式（可空，按世界模式处理）
     *
     * @param capability 能力标识
     *
     * @return 三态（非空）
     *
     * @throws IllegalArgumentException 能力词未知
     */
    public static ModeCapabilityState stateOf(OperatingMode mode, String capability) {
        if (!ModeCapabilities.isKnown(capability)) {
            throw new IllegalArgumentException("未知能力标识：" + capability
                    + "（取值见 ModeCapabilities）");
        }
        return rowOf(mode).get(capability.trim());
    }

    /**
     * 该模式下<b>直接可用</b>的能力（顺序同矩阵行序）。
     *
     * @param mode 运行模式（可空，按世界模式处理）
     *
     * @return 可用能力标识列表（不可变）
     */
    public static List<String> availableIn(OperatingMode mode) {
        return filter(mode, ModeCapabilityState.AVAILABLE);
    }

    /**
     * 该模式下<b>切换模式后可用</b>的能力（顺序同矩阵行序）。
     *
     * @param mode 运行模式（可空，按世界模式处理）
     *
     * @return 需切换的能力标识列表（不可变）
     */
    public static List<String> switchRequiredIn(OperatingMode mode) {
        return filter(mode, ModeCapabilityState.SWITCH_REQUIRED);
    }

    /**
     * 全矩阵（前端唯一来源）。
     *
     * @return 模式 → （能力 → 三态）的只读视图，模式按枚举声明序
     */
    public static Map<OperatingMode, Map<String, ModeCapabilityState>> matrix() {
        Map<OperatingMode, Map<String, ModeCapabilityState>> copy = new EnumMap<>(OperatingMode.class);
        MATRIX.forEach((mode, row) -> copy.put(mode, Collections.unmodifiableMap(new LinkedHashMap<>(row))));
        return Collections.unmodifiableMap(copy);
    }

    /** 取某模式的能力行（空模式按世界模式）。 */
    private static Map<String, ModeCapabilityState> rowOf(OperatingMode mode) {
        Map<String, ModeCapabilityState> row = MATRIX.get(mode == null ? OperatingMode.WORLD : mode);
        if (row == null) {
            throw new IllegalArgumentException("未登记运行模式：" + mode);
        }
        return row;
    }

    /** 按三态筛选能力标识（保持矩阵行序）。 */
    private static List<String> filter(OperatingMode mode, ModeCapabilityState state) {
        List<String> out = new ArrayList<>();
        rowOf(mode).forEach((capability, actual) -> {
            if (actual == state) {
                out.add(capability);
            }
        });
        return List.copyOf(out);
    }

    /** 构建矩阵：以「全部不可用」为底再覆盖，避免 33 行样板把真正有信息量的格子埋掉。 */
    private static Map<OperatingMode, Map<String, ModeCapabilityState>> build() {
        Map<OperatingMode, Map<String, ModeCapabilityState>> matrix = new EnumMap<>(OperatingMode.class);
        matrix.put(OperatingMode.WORLD, row(Map.of(
                ModeCapabilities.WORLD_ADVANCE, ModeCapabilityState.AVAILABLE,
                ModeCapabilities.WORLD_LIVE_DIALOGUE, ModeCapabilityState.AVAILABLE,
                ModeCapabilities.DIALOGUE_FROZEN, ModeCapabilityState.SWITCH_REQUIRED,
                ModeCapabilities.DIALOGUE_GROUP, ModeCapabilityState.SWITCH_REQUIRED,
                ModeCapabilities.DIALOGUE_WORLDBOOK, ModeCapabilityState.SWITCH_REQUIRED,
                ModeCapabilities.RELATION_MULTI_ROLE, ModeCapabilityState.AVAILABLE,
                ModeCapabilities.MEMORY_TIERED, ModeCapabilityState.AVAILABLE,
                ModeCapabilities.COMPANION_LIFE, ModeCapabilityState.SWITCH_REQUIRED,
                ModeCapabilities.PLAYER_AVATAR, ModeCapabilityState.AVAILABLE,
                ModeCapabilities.COMPANION_PRESENCE, ModeCapabilityState.AVAILABLE)));
        matrix.put(OperatingMode.CHAT, row(Map.of(
                ModeCapabilities.WORLD_ADVANCE, ModeCapabilityState.SWITCH_REQUIRED,
                ModeCapabilities.DIALOGUE_FROZEN, ModeCapabilityState.AVAILABLE,
                ModeCapabilities.DIALOGUE_GROUP, ModeCapabilityState.AVAILABLE,
                ModeCapabilities.DIALOGUE_WORLDBOOK, ModeCapabilityState.AVAILABLE,
                ModeCapabilities.RELATION_MULTI_ROLE, ModeCapabilityState.AVAILABLE,
                ModeCapabilities.MEMORY_TIERED, ModeCapabilityState.AVAILABLE)));
        matrix.put(OperatingMode.COMPANION, row(Map.ofEntries(
                Map.entry(ModeCapabilities.MEMORY_TIERED, ModeCapabilityState.AVAILABLE),
                Map.entry(ModeCapabilities.COMPANION_LIFE, ModeCapabilityState.AVAILABLE),
                Map.entry(ModeCapabilities.COMPANION_SPACE, ModeCapabilityState.AVAILABLE),
                // 世界侧与对谈能力在陪伴模式下是「切回去就能用」，不是「没有」：
                // 判成不可用会把所有世界页面变成弹回原地的死路——用户在陪伴模式里点任何
                // 世界入口都只会看到「当前模式下不可用」，而且没有任何入口能切回去（模式成了单行道）。
                Map.entry(ModeCapabilities.WORLD_ADVANCE, ModeCapabilityState.SWITCH_REQUIRED),
                Map.entry(ModeCapabilities.WORLD_LIVE_DIALOGUE, ModeCapabilityState.SWITCH_REQUIRED),
                Map.entry(ModeCapabilities.DIALOGUE_FROZEN, ModeCapabilityState.SWITCH_REQUIRED),
                Map.entry(ModeCapabilities.DIALOGUE_GROUP, ModeCapabilityState.SWITCH_REQUIRED),
                Map.entry(ModeCapabilities.DIALOGUE_WORLDBOOK, ModeCapabilityState.SWITCH_REQUIRED),
                Map.entry(ModeCapabilities.RELATION_MULTI_ROLE, ModeCapabilityState.SWITCH_REQUIRED),
                Map.entry(ModeCapabilities.PLAYER_AVATAR, ModeCapabilityState.SWITCH_REQUIRED),
                // 入场（变成世界里的跟随者）依赖世界侧的位置与感知，属于切回世界才成立的能力。
                Map.entry(ModeCapabilities.COMPANION_PRESENCE, ModeCapabilityState.SWITCH_REQUIRED))));
        return Collections.unmodifiableMap(matrix);
    }

    /** 生成一行：未覆盖的能力一律不可用，并校验覆盖项都是已知词。 */
    private static Map<String, ModeCapabilityState> row(Map<String, ModeCapabilityState> overrides) {
        for (String capability : overrides.keySet()) {
            if (!ModeCapabilities.isKnown(capability)) {
                throw new IllegalStateException("能力矩阵登记了未知能力词：" + capability);
            }
        }
        Map<String, ModeCapabilityState> row = new LinkedHashMap<>();
        for (String capability : ModeCapabilities.ALL) {
            row.put(capability, overrides.getOrDefault(capability, ModeCapabilityState.UNAVAILABLE));
        }
        return Collections.unmodifiableMap(row);
    }
}

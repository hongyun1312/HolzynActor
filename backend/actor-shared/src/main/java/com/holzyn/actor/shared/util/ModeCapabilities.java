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

package com.holzyn.actor.shared.util;

import java.util.List;

/**
 * 模式能力词表（契约里的<b>唯一</b>能力标识来源）。
 *
 * <p><b>为什么能力是字符串而不是枚举</b>：能力是「打开/关闭」的横切开关，词表会长（越往后越像
 * 「一堆可选功能」），而枚举一旦进冻结面，每加一项都是一次契约变更。字符串常量放在这里，
 * 由 {@link com.holzyn.actor.shared.port.OperatingModePort#capabilityOf(long, String)} 收口：
 * 传错词不静默返回「不可用」，而是抛出——错拼一个能力名与「该能力确实不可用」必须能被区分开。</p>
 *
 * <p><b>为什么前缀是 {@code 域.能力} 两段</b>：前端按前缀分组渲染能力矩阵，运维按前缀判断
 * 「这条拒绝属于哪个域」。单段词（{@code advance}）在日志里看不出主语，三段以上又会让人开始
 * 猜层级。</p>
 *
 * <p><b>加词的三条自查</b>：① 它有明确的提供方（哪个模块、哪个入口）；② 它在三个模式下不会永真
 * （恒为可用说明它其实是基础能力，不该进矩阵）；③ 它有对应的拒绝路径（403/409 或入口不可达），
 * 否则「能力」只是文档里的形容词。</p>
 */
public final class ModeCapabilities {

    /** 世界推进：时钟、地图、宏观演化、决策流水线，以及它们产生的世界事件。 */
    public static final String WORLD_ADVANCE = "world.advance";

    /** 世界内实时对话：世界仍在推进时与角色说话，消耗世界分钟。 */
    public static final String WORLD_LIVE_DIALOGUE = "world.live-dialogue";

    /** 冻结对谈：世界静止下的单聊/群聊，不产生世界事件。 */
    public static final String DIALOGUE_FROZEN = "dialogue.frozen";

    /** 群聊编排：换场、拉人、多角色同台。 */
    public static final String DIALOGUE_GROUP = "dialogue.group";

    /** 世界书与作者注释：只在冻结对谈里可编辑，避免运行中的世界被中途改设定。 */
    public static final String DIALOGUE_WORLDBOOK = "dialogue.worldbook";

    /** 多角色关系与玩家档案的读面。 */
    public static final String RELATION_MULTI_ROLE = "relation.multi-role";

    /** 分层记忆的读写（世界记忆、陪伴记忆、核心记忆各自分域）。 */
    public static final String MEMORY_TIERED = "memory.tiered";

    /** 单角色的拟人生活：节奏器、作息、心情、主动、日记。 */
    public static final String COMPANION_LIFE = "companion.life";

    /** 玩家化身：世界内的「你」，有位置、可移动、可被感知。 */
    public static final String PLAYER_AVATAR = "player.avatar";

    /** 陪伴角色入场：变成世界里的跟随者，可被 NPC 看见、可与 NPC 交互。 */
    public static final String COMPANION_PRESENCE = "companion.presence";

    /** 陪伴空间：不依赖任何项目的角色与对话。 */
    public static final String COMPANION_SPACE = "companion.space";

    /** 全部能力（顺序即前端矩阵的行序，新增能力追加在末尾而不是插队）。 */
    public static final List<String> ALL = List.of(
            WORLD_ADVANCE,
            WORLD_LIVE_DIALOGUE,
            DIALOGUE_FROZEN,
            DIALOGUE_GROUP,
            DIALOGUE_WORLDBOOK,
            RELATION_MULTI_ROLE,
            MEMORY_TIERED,
            COMPANION_LIFE,
            PLAYER_AVATAR,
            COMPANION_PRESENCE,
            COMPANION_SPACE);

    private ModeCapabilities() {
    }

    /**
     * 是否为已知能力词。
     *
     * @param capability 能力标识
     *
     * @return 已知返回 {@code true}；{@code null} 或未知词返回 {@code false}
     */
    public static boolean isKnown(String capability) {
        return capability != null && ALL.contains(capability.trim());
    }
}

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

package com.holzyn.actor.life.memory.recall;

/**
 * 确信度：一条记忆到底"有多确定"。
 *
 * <p><b>为什么需要它</b>：同一天的两件事，角色可能记得清清楚楚，也可能只记得"好像有这么回事"。
 * 把确信度写进数据、并在渲染时换成不同的措辞（"我记得"／"我印象里"／"我好像记得"），
 * 角色才会像人一样对记忆有把握程度的差别，而不是永远用肯定句复述数据库。</p>
 *
 * <p><b>口径</b>：{@code certainty} 取值 0~100。随时间衰减，被重要度与情绪强度托住——
 * 越重要、情绪越强的事，衰减越慢；被反复想起的事由调用方回填得更清楚。</p>
 */
public final class LifeCertainty {

    /** 清楚记得的下限。 */
    public static final int CLEAR = 80;

    /** 有印象的下限。 */
    public static final int VAGUE = 55;

    /** 只剩"有这么回事"的下限。 */
    public static final int BARE = 30;

    private LifeCertainty() {
        // 纯静态工具
    }

    /**
     * 按年龄、重要度、情绪强度推算当前确信度。
     *
     * @param base     写入时的确信度（0~100）
     * @param ageDays  距事件发生的游戏日数（负数按 0 处理）
     * @param importance 重要度 1~5
     * @param affectAbs 情绪强度绝对值 0~2
     *
     * @return 当前确信度（5~98）
     */
    public static int decay(int base, long ageDays, int importance, int affectAbs) {
        long days = Math.max(0, ageDays);
        double importanceGuard = importance >= 4 ? 1.1 : 2.4;
        double emotionalGuard = Math.min(2, Math.abs(affectAbs)) * 3.5;
        double value = base - days * importanceGuard + emotionalGuard;
        return clamp((int) Math.round(value), 5, 98);
    }

    /**
     * 确信度对应的第一人称措辞。
     *
     * @param certainty 确信度 0~100
     *
     * @return 措辞（永不为空）
     */
    public static String wording(int certainty) {
        if (certainty >= CLEAR) {
            return "我记得很清楚";
        }
        if (certainty >= VAGUE) {
            return "我记得";
        }
        if (certainty >= BARE) {
            return "我印象里";
        }
        return "我好像记得";
    }

    /**
     * 确信度档位：0=清楚，1=有印象，2=模糊。
     *
     * @param certainty 确信度
     *
     * @return 档位
     */
    public static int tier(int certainty) {
        if (certainty >= CLEAR) {
            return 0;
        }
        return certainty >= VAGUE ? 1 : 2;
    }

    /**
     * 是否需要在句子里补"大概/好像"这类不确定词。
     *
     * @param certainty 确信度
     *
     * @return true=需要
     */
    public static boolean needsHedge(int certainty) {
        return certainty < VAGUE;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}

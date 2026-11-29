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

package com.holzyn.actor.shared.port;

import com.holzyn.actor.shared.contract.FrozenApi;


/**
 * AI 强度闸门契约（P28；，第三批加宽）。
 *
 * <p>四档联动（{@code programmatic} 纯规则 / {@code light} 低频 AI / {@code full}·{@code max} 全 AI）
 * 是 agent 侧的策略，但<b>判定结果</b>是各模块每个 AI 调用前的必读开关：{@code programmatic} 档下
 * 记忆必须走规则兜底而不是发请求。把「档位字符串比较」留给调用方写过 3 次，就会出现
 * 「有人按 {@code light} 降频、有人按 {@code !programmatic} 判断」的分叉。</p>
 *
 * <p><b>为什么加宽出 {@code intensityOf}</b>：记忆侧只问两个是非题，但世界侧的算法
 * 是<b>按档位分叉</b>的（程序化档不调 AI、轻档乘倍率、满档全量、最大档放宽额度），
 * 只给是非题它就只能把 {@code "programmatic"} 写成字符串字面量自己比。加宽时把四个档位常量
 * 一并搬到端口上——判定与取值同源，才不会出现「一边按 light 降频、一边按 full 算预算」。</p>
 */
@FrozenApi(since = "1.2.0", owner = "agent", status = FrozenApi.Status.DRAFT,
        note = "R3-B2b 定义；第 141 次第三批加宽档位常量 / intensityOf / isMax / effectiveCap")
public interface AiIntensityPort {

    /** 纯程序化档：0 AI 调用。 */
    String PROGRAMMATIC = "programmatic";

    /** 轻档：AI 只做轻量改写/判断。 */
    String LIGHT = "light";

    /** 满档：正常 AI 调用。 */
    String FULL = "full";

    /** 最大档：额度放宽（仍受全局预算约束）。 */
    String MAX = "max";

    /** 档位 → 中文显示名（调试页/评估台回显； 从 agent 收口到契约）。 */
    java.util.Map<String, String> LABELS = java.util.Map.of(
            PROGRAMMATIC, "纯规则", LIGHT, "轻 AI", FULL, "标准", MAX, "Max 全 AI");

    /**
     * 档位归一化（未知/空白回退 {@link #FULL}）。
     *
     * <p><b>为什么归一化要住在契约上</b>：档位字符串有三个生产者
     * （agent 引擎、评估台切档、调试页筛选）和两个消费者（预算折算、开关判定）。
     * 归一是「哪些写法算同一个档」的唯一口径，放在任一模块里，
     * 另一方就得复制一份 {@code switch}——加档那天必然漏一处。
     * 静态方法不参与装配，因此不需要实现方，也不会因为「谁来提供它」产生 Bean 依赖。</p>
     *
     * @param v 原始档位（可空、可带空白）
     *
     * @return 四档之一，永不为 {@code null}
     */
    static String normalize(String v) {
        if (v == null || v.isBlank()) {
            return FULL;
        }
        String t = v.trim();
        return switch (t) {
            case PROGRAMMATIC, LIGHT, MAX -> t;
            default -> FULL;
        };
    }

    /**
     * 档位显示名（未知回退「标准」）。
     *
     * @param level 档位（可空）
     *
     * @return 中文显示名，永不为 {@code null}
     */
    static String label(String level) {
        return LABELS.getOrDefault(normalize(level), LABELS.get(FULL));
    }

    /**
     * 切换项目档位（评估台/沙盘「AI 强度」下拉；写入引擎行并刷缓存）。
     *
     * <p><b>为什么写动作也在本端口</b>：档位的读与写是同一行同一列的两个面，
     * 拆成两个端口会让「谁有权改档位」变成字段可见性问题。写口只有这一个，
     * 并且它<b>不开事务</b>（单列更新，落在调用方事务或自身短事务里，
     * 见 AGENTS §5.4 T2）。</p>
     *
     * @param projectId 项目 ID
     *
     * @param level     目标档位（未知值按 {@link #FULL} 处理）
     */
    void setIntensity(Long projectId, String level);

    /**
     * 当前项目是否允许发起 AI 调用（{@code programmatic} 档为 false）。
     *
     * @param projectId 项目 ID
     *
     * @return true=允许
     */
    boolean allowsAi(Long projectId);

    /**
     * 当前项目是否处于低频档（{@code light}：只跑关键调用）。
     *
     * @param projectId 项目 ID
     *
     * @return true=低频档
     */
    boolean isLight(Long projectId);

    /**
     * 当前强度档（返回值见本接口四个常量；未知档按 {@link #FULL} 处理）。
     *
     * @param projectId 项目 ID
     *
     * @return 档位字符串
     */
    String intensityOf(Long projectId);

    /**
     * 是否最大档。
     *
     * @param projectId 项目 ID
     *
     * @return true=最大档
     */
    boolean isMax(Long projectId);

    /**
     * 按当前档位折算后的额度上限。
     *
     * @param projectId 项目 ID
     *
     * @param baseCap 满档额度
     *
     * @return 实际可用额度（程序化档为 0）
     */
    int effectiveCap(Long projectId, int baseCap);
}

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
import java.util.Map;

/**
 * 行为质量评分 rubric 的五维定义（下沉）。
 *
 * <p><b>为什么必须下沉</b>：五维键有三个读者——评估域（批次报告/评分行/前端表格）、
 * judge 输出解析（只认这五个键，其余键一律丢弃）、以及测试用例（断言维度顺序）。
 * 把 judge 客户端与解析器迁进 infra-ai 之后，解析器若继续读评估域的常量，
 * infra-ai 就会反向依赖 ops；而维度键本身<b>没有任何业务状态</b>，是纯字面量。</p>
 *
 * <p><b>谁是权威</b>：本类是唯一权威。{@code EvaluationProperties} 的同名常量与方法
 * 改为委托这里（{@code static final List} 直接引用是常量表达式，注解与 switch 照旧可用），
 * 于是「五维叫什么、顺序如何」只有一处定义——加维那天不会出现「报告多一列、解析仍丢」。</p>
 *
 * <p><b>为什么顺序有意义</b>：报告表头、提示词模板里的维度顺序、前端表格列顺序三处都按
 * 本列表渲染；用 {@code Set} 会丢掉顺序，让「同一批数据两次导出列序不同」。</p>
 */
public final class RubricTexts {

    /** 角色一致性（OOC） */
    public static final String CONSISTENCY = "consistency";

    /** 决策合理性（动机/行为逻辑） */
    public static final String REASONABILITY = "reasonability";

    /** 记忆与环境利用 */
    public static final String CONTEXT_USAGE = "context_usage";

    /** 前瞻性 */
    public static final String FORESIGHT = "foresight";

    /** 语言与行为自然度 */
    public static final String NATURALNESS = "naturalness";

    /** 五维键（顺序即模板/报告/表格的展示顺序）。 */
    public static final List<String> DIMENSIONS = List.of(
            CONSISTENCY, REASONABILITY, CONTEXT_USAGE, FORESIGHT, NATURALNESS);

    /** 维度键 → 中文名。 */
    public static final Map<String, String> LABELS = Map.of(
            CONSISTENCY, "角色一致性",
            REASONABILITY, "决策合理性",
            CONTEXT_USAGE, "记忆与环境利用",
            FORESIGHT, "前瞻性",
            NATURALNESS, "语言与行为自然度");

    private RubricTexts() {
    }

    /**
     * 维度中文名（未知键原样返回）。
     *
     * @param key 维度键（可空）
     *
     * @return 中文名；未知键返回入参
     */
    public static String label(String key) {
        return LABELS.getOrDefault(key == null ? "" : key, key);
    }

    /**
     * 是否「前瞻性」维度（未注入前瞻样本时按中性处理：该维不参与总分）。
     *
     * @param key 维度键（可空）
     *
     * @return true=前瞻性
     */
    public static boolean isForesight(String key) {
        return FORESIGHT.equals(key);
    }
}

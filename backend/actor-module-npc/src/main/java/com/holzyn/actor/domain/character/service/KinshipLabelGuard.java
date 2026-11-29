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

package com.holzyn.actor.domain.character.service;

import java.util.Set;

/**
 * 亲属标签校验（D38）：生成期 AI 给的「父女/母子/兄妹」这类标签，先过一遍年龄常识。
 *
 * <p><b>现场</b>：世界 40 里 42 岁的林秀娘被标成 50 岁周先生的「父女关联」——
 * 一个 42 岁的女人不可能是一个 50 岁男人的女儿。更糟的是这条标签会被记忆/提示词
 * 当真：后续生成了「他是我爹」这种记忆条目，一次错标污染整条人物线。</p>
 *
 * <p><b>为什么在入库时判而不是在渲染时判</b>：标签一旦落库就会被关系段、记忆、
 * 决策上下文反复读取；渲染时再纠正只是给每个读取方各加一道补丁，而库里那条错标签
 * 永远在。入库时挡一次，后面所有读者都干净。</p>
 *
 * <p><b>为什么只判年龄不判血缘</b>：血缘权威在 {@code per.growth_lineage}（growth 域），
 * 跨域查一遍会把这条写路径变成跨模块同步调用；而年龄是本地就有的、且「父母比子女大
 * 至少 14 岁」「兄弟姐妹年龄差不超过 15 岁」这两条常识足以挡住绝大多数错标。
 * 判不了（年龄缺失）就<b>原样保留</b>——宁可放过存疑，不可把真关系改错。</p>
 *
 * <p>本类是纯函数（零 IO），单测穷举。</p>
 */
public final class KinshipLabelGuard {

    /** 父母与子女的最小年龄差（14：低于这个数连「十几岁生孩子」都不成立）。 */
    static final int MIN_PARENT_AGE_GAP = 14;

    /** 兄弟姐妹的最大年龄差（15：同父同母的兄弟姐妹几乎不可能差得更多）。 */
    static final int MAX_SIBLING_AGE_GAP = 15;

    /** 成年门槛（夫妻/配偶标签要求双方至少到这个岁数）。 */
    static final int ADULT_AGE = 15;

    /** 父母类标签（含方向：父/母 在前表示发起方是长辈）。 */
    private static final Set<String> PARENT_CHILD = Set.of(
            "父子", "父女", "母女", "母子", "父与子", "父与女", "母与子", "母与女");

    /** 非定向的父母类标签（不区分谁长）。 */
    private static final Set<String> PARENT_CHILD_ANY = Set.of("父母", "子女", "双亲", "爹娘");

    /** 兄弟姐妹类标签。 */
    private static final Set<String> SIBLING = Set.of("兄弟", "姐妹", "兄妹", "姐弟", "姊妹", "手足");

    /** 配偶类标签。 */
    private static final Set<String> SPOUSE = Set.of("夫妻", "配偶", "夫妇", "丈夫", "妻子");

    /** 降级后的中性标签（保留原标签在描述里，便于事后核对）。 */
    public static final String FALLBACK_LABEL = "同乡";

    private KinshipLabelGuard() {
    }

    /**
     * 校验结果。
     *
     * @param label 最终应写入的标签（校验通过=原标签；不通过=降级标签）
     *
     * @param note  否决原因（校验通过时为 {@code null}）
     */
    public record Verdict(String label, String note) {

        /** 是否被降级。 */
        public boolean downgraded() {
            return note != null;
        }
    }

    /**
     * 校验一条亲属标签。
     *
     * @param label    关系类型（AI 给的原文，如「父女关联」）
     *
     * @param fromName 发起方姓名（写日志/描述用，可空）
     *
     * @param fromAge  发起方年龄（可空=未知，未知时不判）
     *
     * @param toName   目标方姓名（可空）
     *
     * @param toAge    目标方年龄（可空=未知）
     *
     * @return 校验结果（恒非 {@code null}）
     */
    public static Verdict check(String label, String fromName, Integer fromAge,
                                String toName, Integer toAge) {
        String raw = label == null ? "" : label.trim();
        if (raw.isEmpty()) {
            return new Verdict(raw, null);
        }
        // 「父女关联」「父子关系」这类后缀先剥掉，再按纯标签判
        String base = raw.replace("关联", "").replace("关系", "").trim();
        boolean parent = containsAny(base, PARENT_CHILD) || containsAny(base, PARENT_CHILD_ANY);
        boolean sibling = containsAny(base, SIBLING);
        boolean spouse = containsAny(base, SPOUSE);
        if (!parent && !sibling && !spouse) {
            return new Verdict(raw, null);
        }
        // 年龄未知：判不了就不判（宁可放过存疑，不可把真关系改错）
        if (fromAge == null || toAge == null) {
            return new Verdict(raw, null);
        }
        int gap = Math.abs(fromAge - toAge);
        if (parent) {
            if (gap < MIN_PARENT_AGE_GAP) {
                return downgrade(raw, fromName, fromAge, toName, toAge,
                        "年龄差 " + gap + " 岁，不足以构成父母子女");
            }
            // 不判方向：关系行是「双向各存一行」的（周先生→周小翠 与 周小翠→周先生 各一条，
            // 类型都是「父女」）。按「父/母 在前=发起方是长辈」判方向，会把**正确**的那条反向行
            // 一起降级（实测 #37 周小翠 19 → 周先生 50 就是这种情况）。
            return new Verdict(raw, null);
        }
        if (sibling) {
            if (gap > MAX_SIBLING_AGE_GAP) {
                return downgrade(raw, fromName, fromAge, toName, toAge,
                        "年龄差 " + gap + " 岁，超过兄弟姐妹的常识上限 " + MAX_SIBLING_AGE_GAP);
            }
            return new Verdict(raw, null);
        }
        // spouse：只要求双方成年（年龄差不设限，老夫少妻在叙事里成立）
        if (fromAge < ADULT_AGE || toAge < ADULT_AGE) {
            return downgrade(raw, fromName, fromAge, toName, toAge,
                    "有一方未满 " + ADULT_AGE + " 岁");
        }
        return new Verdict(raw, null);
    }

    /** 降级并给出理由（原标签写进理由，便于事后核对）。 */
    private static Verdict downgrade(String label, String fromName, int fromAge,
                                     String toName, int toAge, String why) {
        return new Verdict(FALLBACK_LABEL, "原标注「" + label + "」不成立（"
                + nameOr(fromName, "发起方") + " " + fromAge + " 岁 / "
                + nameOr(toName, "目标方") + " " + toAge + " 岁，" + why + "）");
    }

    private static String nameOr(String name, String fallback) {
        return name == null || name.isBlank() ? fallback : name;
    }

    /** 标签是否包含集合里任一词。 */
    private static boolean containsAny(String text, Set<String> words) {
        for (String w : words) {
            if (text.contains(w)) {
                return true;
            }
        }
        return false;
    }
}

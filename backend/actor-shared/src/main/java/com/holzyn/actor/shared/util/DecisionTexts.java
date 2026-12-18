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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 决策输出文本的纯函数口径：{@code action_type} → 旧 {@code type} 映射、
 * 「继续当前行为」兜底决策。
 *
 * <p><b>为什么单独抽出来</b>：这两段逻辑原本住在 {@code DecisionReActParse} 里，而那个类
 * 依赖 Jackson（解析模型原始输出）。growth 的空间候选映射（{@code SpaceChoiceMapper}）
 * 只需要「旧键怎么拼」，却因此被迫依赖整个解析器所在构件——一条 {@code growth -> agent}
 * 的编译期边，只为拿两个静态映射。把纯文本部分下沉到 shared，解析器改为委托，
 * 口径仍然只有一份。</p>
 *
 * <p><b>为什么键集合是「新键 + 旧键」双写</b>：新键（{@code actionType} 系）是权威契约，
 * 旧键（{@code type}/{@code action}/{@code reason} 系）喂的是尚未迁完的旁路执行链
 * （冲突检测、状态增量、宏观入账）。只写新键会让这些旁路静默取不到动作；
 * 只写旧键则让新契约形同虚设。两侧同源产出是这一批迁移的既定做法。</p>
 *
 * <p><b>为什么是 {@code Map} 而不是 record</b>：这是<b>工具方法</b>不是契约——它的返回值
 * 直接交给下游 {@code Map}-驱动的执行链（键是动态的、可选键按输入出现）。真正跨构件的
 * 形状走 {@code shared.dto} 的 record，本类不参与契约冻结。</p>
 */
public final class DecisionTexts {

    /** {@code action_type} 枚举（固定五值）。 */
    public static final Set<String> ACTION_TYPES = Set.of("continue", "start_action", "move_to", "speak_to", "wait");

    private DecisionTexts() {
    }

    /**
     * {@code action_type} → 旧 {@code type} 枚举映射（下游旁路执行链兼容用）。
     * <ul>
     * <li>move_to → move（移动）；speak_to → speak（交谈）；wait → rest（等待类计划）；</li>
     * <li>start_action → 按 action_detail 关键词推断（含「前往/去/到/赴」→move；含「吃/喝/用膳」→rest；
     * 含「找/见/聊/问」→speak；否则 custom）；</li>
     * <li>continue → custom（不切换行动）。</li>
     * </ul>
     *
     * @param actionType action_type 枚举（可空 → custom）
     *
     * @param actionDetail 行动描述（可空）
     *
     * @return 旧 type 枚举（move/speak/rest/custom）
     */
    public static String legacyType(String actionType, String actionDetail) {
        String d = actionDetail == null ? "" : actionDetail;
        if (actionType == null) {
            return "custom";
        }
        switch (actionType) {
            case "move_to":
                return "move";
            case "speak_to":
                return "speak";
            case "wait":
                return "rest";
            case "start_action":
                if (d.contains("前往") || d.contains("去") || d.contains("到") || d.contains("赴")
                        || d.contains("回到") || d.contains("赶往")) {
                    return "move";
                }
                if (d.contains("找") || d.contains("见") || d.contains("聊") || d.contains("问") || d.contains("商量")) {
                    return "speak";
                }
                if (d.contains("吃") || d.contains("喝") || d.contains("用膳") || d.contains("进食")) {
                    return "rest";
                }
                return "custom";
            default:
                return "custom";
        }
    }

    /**
     * 程序化兜底决策（AI 超时/不合规时）=「继续当前行为」。
     *
     * @param activity 当前行为描述（可空；空用通用继续语）
     *
     * @return 内部规范决策 Map（actionType=continue）
     */
    public static Map<String, Object> continueDecision(String activity) {
        String cur = activity == null || activity.isBlank() ? "手头的事" : activity.trim();
        Map<String, Object> decision = new LinkedHashMap<>();
        decision.put("actionType", "continue");
        decision.put("actionDetail", "继续" + cur);
        decision.put("reasoning", "AI 决策不可用，按程序化兜底继续当前行为");
        decision.put("priority", 1);
        decision.put("expectedDurationMinutes", 30);
        decision.put("target", "");
        decision.put("type", "custom");
        decision.put("action", "继续" + cur);
        decision.put("reason", "AI 决策不可用，按程序化兜底继续当前行为");
        decision.put("urgency", 1);
        decision.put("duration", 30);
        decision.put("params", Map.of());
        return decision;
    }

    // ==================== 空间候选 → 内部规范决策 Map（下沉） ====================

    /** 「继续手头的事」候选键（与 {@code SpaceDecisionCandidates.KEY_CONTINUE} 同值）。 */
    public static final String KEY_CONTINUE = "continue_current";

    /** 「歇一歇」候选键（优先级 1；与 {@code SpaceDecisionCandidates.KEY_REST} 同值）。 */
    public static final String KEY_REST = "rest";

    /** 「找人说话」候选键（优先级 2；与 {@code SpaceDecisionCandidates.KEY_CHAT} 同值）。 */
    public static final String KEY_CHAT = "chat";

    /** 地点动词前缀（行动文本以任一开头 → move_to）。 */
    private static final String[] MOVE_PREFIXES = {"去", "前往", "到", "回", "上", "进", "赶", "奔赴"};

    /**
     * 空间候选 → 内部规范决策 Map。
     *
     * <p><b>为什么在 shared 而不是 growth</b>：调用方有两侧——growth 的空间决策链（{@code
     * SpaceChoiceMapper}）与 agent 的生理危险直出（{@code PhysioDangerDecisions}）。同一份映射
     * 在两处各写一遍就会出现「同样一个候选，两条链路给出不同 decision」，而这正是本仓
     * §8.1.6（单一判定入口不得复制）要防的事故。映射本身只依赖候选的五个字段 + 当前活动文本，
     * 没有任何 growth 领域类型，所以下沉到 shared 是零代价的。</p>
     *
     * <p><b>键口径</b>：新键（{@code actionType} 系）是权威契约，旧键（{@code type}/{@code action}/
     * {@code reason} 系）与 {@link #continueDecision} 同构，喂尚未迁完的旁路执行链。</p>
     *
     * @param key 候选键（{@code continue_current} 走「继续当前行为」分支）
     *
     * @param action 候选行动原文（可空）
     *
     * @param target 候选目标地点（可空）
     *
     * @param generic 是否通用候选（仅影响 rest/chat 的优先级取值）
     *
     * @param currentActivity 当前行动文本（continue 的描述背景；可空）
     *
     * @param considered 本次考虑的候选行动原文表（可空；写入 {@code foresightCandidates}）
     *
     * @return 内部规范决策 Map（永不 {@code null}；候选是否为空的判定留给调用方）
     */
    public static Map<String, Object> spaceDecision(String key, String action, String target, boolean generic,
                                                    String currentActivity, List<String> considered) {
        Map<String, Object> decision;
        if (KEY_CONTINUE.equals(key)) {
            decision = continueDecision(currentActivity);
        } else {
            String act = action == null || action.isBlank() ? "忙于日常事务" : action.trim();
            String tgt = target == null ? "" : target.trim();
            String actionType = inferActionType(act, tgt);
            // A programmatic candidate carries no stated motive. The old value was
            // "此刻想" + action, which reads as a reason while only repeating the action
            // (「清理水渠 理由：此刻想清理水渠」), so only the generic candidates that do have
            // a driver keep a motive; everything else leaves it empty and the display layer
            // simply omits it.
            String reasoning = KEY_REST.equals(key) ? "手头的事告一段落，先歇口气"
                    : KEY_CHAT.equals(key) ? "想找个熟人搭两句话" : "";
            int priority = generic && KEY_REST.equals(key) ? 1 : (generic && KEY_CHAT.equals(key) ? 2 : 3);
            int duration = 30;
            decision = new LinkedHashMap<>();
            // —— 新契约键（权威） ——
            decision.put("actionType", actionType);
            decision.put("actionDetail", act);
            decision.put("reasoning", reasoning);
            decision.put("priority", priority);
            decision.put("expectedDurationMinutes", duration);
            decision.put("target", tgt);
            // —— 映射旧键（下游执行链兼容，与 continueDecision 同构） ——
            decision.put("type", legacyType(actionType, act));
            decision.put("action", act);
            decision.put("reason", reasoning);
            decision.put("urgency", priority);
            decision.put("duration", duration);
            Map<String, Object> params = new LinkedHashMap<>();
            if ("move_to".equals(actionType) && !tgt.isBlank()) {
                params.put("move", Map.of("to", tgt));
            }
            decision.put("params", params);
        }
        // 前瞻/调试候选（可选）
        if (considered != null && !considered.isEmpty()) {
            List<Map<String, String>> candList = new ArrayList<>();
            for (String c : considered) {
                if (c == null || c.isBlank()) {
                    continue;
                }
                Map<String, String> one = new LinkedHashMap<>();
                one.put("action", c.trim());
                one.put("consequence", "");
                candList.add(one);
            }
            if (!candList.isEmpty()) {
                decision.put("foresightCandidates", candList);
            }
        }
        return decision;
    }

    /**
     * 行动类型推断（含目标地点或地点动词前缀 → move_to；否则 start_action）。
     *
     * @param action 行动文本（可空）
     *
     * @param target 目标地点（可空）
     *
     * @return {@code move_to} / {@code start_action}
     */
    public static String inferActionType(String action, String target) {
        if (target != null && !target.isBlank()) {
            return "move_to";
        }
        if (action != null) {
            for (String p : MOVE_PREFIXES) {
                if (action.startsWith(p)) {
                    return "move_to";
                }
            }
        }
        return "start_action";
    }
}

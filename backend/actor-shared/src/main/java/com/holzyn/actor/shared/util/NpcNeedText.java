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

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * NPC 需求数值 → 中文档位文案（唯一分档口径）。
 *
 * <p><b>为什么下沉到 shared</b>：这段分档表原先住在 {@code NpcStateService.needDescriptor}，
 * 而它的读者不止一个大类——npc 侧拿它渲染 AI 可读的状态段（{@code 饥饿 42/100（欠佳）}），
 * 调试台的「NPC 全息详情」拿它给需求条配文字。两个模块如果各写一份阈值，
 * 「≥40 叫欠佳」这种改动就会一边改一边忘，页面与提示词从此说两套话——
 * 这与 {@code ActionTexts}（行动黑名单）、{@code TokenEstimator}（token 估算）下沉是同一来由：
 * <b>纯 JDK、无状态、多个模块必须同源</b>。</p>
 *
 * <p><b>为什么不放进 {@link NpcRefs}</b>：那个类是「身份引用」的唯一口径（拼接/解析/归属判定），
 * 需求文案是另一件事。一个类只回答一个问题。</p>
 *
 * <p><b>分档表</b>：≥80 正向 / 60-79 尚可 / 40-59 比较欠（{@code 精力} 特判为「比较疲惫」）/
 * 20-39 轻度负面 / &lt;20 强烈负面；未知需求名回退通用分档。</p>
 */
public final class NpcNeedText {

    private NpcNeedText() {
    }

    /**
     * 需求数值 → 派生描述。
     *
     * @param need 需求名（{@code 饥饿}/{@code 口渴}/{@code 精力}/{@code 膀胱}/{@code 健康}/
     *             {@code 清洁}/{@code 社交}/{@code 趣味}/{@code 舒适}；其它名字走通用分档）
     *
     * @param value 数值 0-100
     *
     * @return 派生描述（如「有点饿」「很疲惫」）
     */
    public static String descriptor(String need, int value) {
        String key = need == null ? "" : need;
        String positive;
        String mild;
        String strong;
        switch (key) {
            case "饥饿" -> {
                positive = "饱腹";
                mild = "有点饿";
                strong = "非常饥饿";
            }
            case "口渴" -> {
                positive = "不渴";
                mild = "有些渴";
                strong = "非常口渴";
            }
            case "精力" -> {
                positive = "精力充沛";
                mild = "有点疲惫";
                strong = "非常疲惫";
            }
            case "膀胱" -> {
                positive = "无尿意";
                mild = "有些尿急";
                strong = "尿意很强";
            }
            case "健康" -> {
                positive = "健康";
                mild = "微恙";
                strong = "身体不适";
            }
            case "清洁" -> {
                positive = "干净清爽";
                mild = "有些邋遢";
                strong = "很邋遢";
            }
            case "社交" -> {
                positive = "满足";
                mild = "有些孤单";
                strong = "非常孤独";
            }
            case "趣味" -> {
                positive = "尽兴";
                mild = "有些无聊";
                strong = "非常无聊";
            }
            case "舒适" -> {
                positive = "舒适";
                mild = "将就";
                strong = "很不舒适";
            }
            default -> {
                positive = "良好";
                mild = "一般";
                strong = "很差";
            }
        }
        if (value >= 80) {
            return positive;
        }
        if (value >= 60) {
            return "尚可";
        }
        if (value >= 40) {
            return "精力".equals(key) ? "比较疲惫" : "欠佳";
        }
        if (value >= 20) {
            return mild;
        }
        return strong;
    }

    /**
     * 八项需求的一次性档位表（{@code 需求名 → 文案}），保持 SCUM 式固定顺序。
     *
     * <p>给「把状态行摊开给人看」的页面用：顺序稳定，前端不必自己排序。
     * 值为 {@code null} 的需求不出现在表里（「没有值」不渲染成 0）。</p>
     *
     * @param hunger 饥饿（可空）
     *
     * @param thirst 口渴（可空）
     *
     * @param energy 精力（可空）
     *
     * @param bladder 排泄（可空）
     *
     * @param hygiene 清洁（可空）
     *
     * @param social 社交（可空）
     *
     * @param fun 趣味（可空）
     *
     * @param comfort 舒适（可空）
     *
     * @return 有序档位表（值为 {@code null} 的条目已跳过；永不为 {@code null}）
     */
    public static Map<String, String> labels(Integer hunger, Integer thirst, Integer energy, Integer bladder,
                                             Integer hygiene, Integer social, Integer fun, Integer comfort) {
        Map<String, String> out = new LinkedHashMap<>();
        put(out, "饥饿", hunger);
        put(out, "口渴", thirst);
        put(out, "精力", energy);
        put(out, "膀胱", bladder);
        put(out, "清洁", hygiene);
        put(out, "社交", social);
        put(out, "趣味", fun);
        put(out, "舒适", comfort);
        return out;
    }

    private static void put(Map<String, String> out, String name, Integer value) {
        if (value != null) {
            out.put(name, descriptor(name, value));
        }
    }
}

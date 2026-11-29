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

/**
 * 地点类型归一：把「一句地形描述」收敛成「一个类型词」。
 *
 * <p><b>为什么需要它</b>：世界生成的空间维度里 {@code key_locations[].terrain} 是地形描述
 * （「南岸深水湾，三面环山，港内水浅处有珊瑚礁」），它被直接写进
 * {@code actor_world_location.type} 后，任何按类型取值的逻辑（地图资产语义、类型筛选、
 * 地点卡片）都拿不到一个词——实跑里 4 个地点全是描述句，{@code region_desc} 也只剩拼接。</p>
 *
 * <p><b>口径</b>：类型列只存「港口 / 山脉 / 盐田」这类不超过 {@value #MAX_LENGTH} 字的词；
 * 完整地形描述属于简介与区域描述，不属于类型。识别不出时回退 {@code 地区}，
 * 不把整句原样塞回去（那等于没有归一）。</p>
 */
public final class LocationTypes {

    /** 类型词长度上限（再长在 UI 里必然被截断，等于没有类型） */
    public static final int MAX_LENGTH = 8;

    /** 识别不出类型时的兜底词 */
    public static final String FALLBACK = "地区";

    /** 句子标点：出现任意一个就说明这是描述句，不是类型词 */
    private static final String SENTENCE_MARKS = "，。；、,.;!?！？";

    /**
     * 关键词 → 类型（按顺序匹配；地名与描述都参与匹配，先命中先得）。
     *
     * <p>顺序有讲究：先长词（山脉）再短词（山），否则「中央山脉」会被「山」抢先判成「山地」。</p>
     */
    private static final String[][] KEYWORDS = {
            {"港", "港口"}, {"码头", "码头"},
            {"盐田", "盐田"}, {"盐池", "盐田"}, {"盐场", "盐田"},
            {"粮仓", "粮仓"}, {"平原", "平原"}, {"稻田", "平原"}, {"农田", "平原"},
            {"山脉", "山脉"}, {"山脊", "山脉"}, {"火山", "山脉"}, {"山地", "山地"},
            {"村", "村落"}, {"寨", "村落"}, {"屯", "村落"},
            {"王都", "城市"}, {"城镇", "城镇"}, {"城", "城市"},
            {"湖", "湖泊"}, {"河", "河流"}, {"溪", "河流"}, {"江", "河流"},
            {"森林", "林地"}, {"林", "林地"},
            {"矿", "矿点"}, {"塔", "地标"}, {"庙", "地标"}, {"寺", "地标"}, {"祠", "地标"},
            {"关隘", "关隘"}, {"岛", "岛屿"}, {"海湾", "海湾"}, {"海", "海湾"},
            {"集市", "集市"}, {"市场", "集市"}, {"学院", "学府"}, {"学府", "学府"},
            {"遗迹", "遗迹"}, {"废墟", "遗迹"}, {"湿地", "湿地"},
    };

    private LocationTypes() {
    }

    /**
     * 归一地点类型。
     *
     * @param name 地点名（可空；参与关键词识别，例如「半月港」→ 港口）
     *
     * @param rawType 原始类型文本（可空；可能是短类型词，也可能是一整句地形描述）
     *
     * @return 不超过 {@link #MAX_LENGTH} 字的类型词（永不 {@code null}/空白）
     */
    public static String normalize(String name, String rawType) {
        String raw = rawType == null ? "" : rawType.trim();
        if (!raw.isEmpty() && raw.length() <= MAX_LENGTH && !containsSentenceMark(raw)) {
            return raw;
        }
        String scope = (name == null ? "" : name) + " " + raw;
        for (String[] pair : KEYWORDS) {
            if (scope.contains(pair[0])) {
                return pair[1];
            }
        }
        // 短句但没命中关键词：取第一个分句，仍超长就回退兜底词
        if (!raw.isEmpty()) {
            String first = stripSentenceMarks(raw.split("[，,；;、。.]")[0]);
            if (!first.isEmpty() && first.length() <= MAX_LENGTH) {
                return first;
            }
        }
        return FALLBACK;
    }

    /**
     * 是否已经是可用的类型词（短、无句读）。
     *
     * @param type 待判定文本
     *
     * @return true=可直接入库
     */
    public static boolean isTypeWord(String type) {
        if (type == null) {
            return false;
        }
        String t = type.trim();
        return !t.isEmpty() && t.length() <= MAX_LENGTH && !containsSentenceMark(t);
    }

    private static boolean containsSentenceMark(String text) {
        for (int i = 0; i < SENTENCE_MARKS.length(); i++) {
            if (text.indexOf(SENTENCE_MARKS.charAt(i)) >= 0) {
                return true;
            }
        }
        return false;
    }

    private static String stripSentenceMarks(String text) {
        String t = text == null ? "" : text.trim();
        while (!t.isEmpty() && SENTENCE_MARKS.indexOf(t.charAt(t.length() - 1)) >= 0) {
            t = t.substring(0, t.length() - 1).trim();
        }
        return t;
    }
}

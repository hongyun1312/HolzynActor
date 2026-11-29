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
 * 用量口径的纯文本工具。
 *
 * <p><b>为什么从 {@code UsageService} 下沉到这里</b>：{@code sceneName} 与 {@code effectiveMiss}
 * 是纯函数（输入场景码/三个计数，输出中文名/未命中数），原先挂在 {@code domain.usage} 的统计服务上，
 * 于是 {@code ops} 的调试页为了一个 switch 也要 import platform 的具体类。纯函数放在 shared 后，
 * 两个构件的口径自动同源，也不再需要一条编译期依赖。</p>
 *
 * <p><b>为什么 {@code effectiveMiss} 要「推算」</b>：部分网关只回传命中量、不回传未命中量，
 * 此时 {@code prompt = hit + miss} 是唯一的自洽口径；不推算会让命中率恒等于 100%
 * （历史事故：缓存命中率曲线在换网关后变成一条 100% 直线）。</p>
 */
public final class AiUsageTexts {

    private AiUsageTexts() {
    }

    /**
     * 场景码 → 中文名（未登记的场景原样返回；{@code null} 返回 {@code unknown}）。
     *
     * @param scene 场景码
     *
     * @return 中文显示名
     */
    public static String sceneName(String scene) {
        if (scene == null) {
            return "unknown";
        }
        return switch (scene) {
            case "card_gen" -> "角色卡生成";
            case "dialog" -> "对话";
            case "action" -> "行动";
            case "crowd" -> "人群";
            case "title_gen" -> "标题生成";
            case "location_extract" -> "地点提取";
            case "memory" -> "记忆抽取";
            case "import" -> "导入解析";
            case "embedding" -> "向量化（RAG）";
            case "semantic_cache_embedding" -> "向量化（语义缓存查询）";
            case "relation_gen" -> "关系生成";
            case "crowd_category_gen" -> "字段字典拟定";
            case "ordinary_npc_gen" -> "居民批量生成";
            case "crowd_ai" -> "居民AI调度";
            case "world_segment" -> "世界观分段";
            case "world_segment_characters" -> "角色分离";
            case "world_time_infer" -> "世界时间推断";
            case "world_event" -> "世界事件生成";
            case "world_event_polish" -> "跨日事件润色";
            default -> scene;
        };
    }

    /**
     * 推算未命中缓存的输入 token 数。
     *
     * @param tokenIn 输入 token（可空）
     *
     * @param hit 命中缓存的 token（可空）
     *
     * @param miss 未命中缓存的 token（可空；{@code >0} 时以它为准）
     *
     * @return 未命中数（非负）
     */
    public static int effectiveMiss(Integer tokenIn, Integer hit, Integer miss) {
        int h = hit == null ? 0 : hit;
        int m = miss == null ? 0 : miss;
        if (m > 0 || h <= 0) {
            return m;
        }
        int in = tokenIn == null ? 0 : tokenIn;
        return in > h ? in - h : 0;
    }
}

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

package com.holzyn.actor.domain.agent.brain.strategy;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 发育阶段行为骨架的「近期已说」台账（D26：同角色 24 游戏时内不复读）。
 *
 * <p><b>要解决什么</b>：{@link StageBehaviorTemplates} 按时段每阶段只有 3~7 条骨架，
 * 角色一天决策十几次。原来只把「上一条」传给 {@code pick(avoidText)}，排除集只有一个元素——
 * 于是 A→B→A→B 这种两句话的循环就是必然结果（实测林秀娘「闭目养神」一天 9 次）。
 * 把最近 24 游戏小时说过的话全部作为排除集，同一句话在一天里最多出现一次。</p>
 *
 * <p><b>为什么是「游戏时间窗」而不是「墙钟时间窗」或「最近 N 条」</b>：
 * <ul>
 *   <li>世界可以暂停、可以加速，「昨天说过」在玩家感知里是游戏时间内的事；</li>
 *   <li>按条数截断在时间上是不均匀的（密集决策 10 分钟就滑出窗口），
 *       而「一天之内别重复」是内容口径，只能由游戏时长度量；</li>
 *   <li>跨日自然遗忘：窗口一过，老话回到候选池——这才有生活感，而不是永久黑名单。</li>
 * </ul>
 * 注意窗口滑动只在<b>有读取或写入</b>时发生（没有后台线程），这是刻意的：
 * 一个角色的台账只有它自己被决策时才会看，定时清理等于给每个角色开一条空转线程。</p>
 *
 * <p><b>容量与线程</b>：每角色最多 {@value #MAX_PER_CHARACTER} 条（一天里骨架池也就几十条，
 * 超出的都是「池子已耗尽」的降级重复，没有保留价值）；角色键超过
 * {@value #MAX_CHARACTERS} 时整体清空——这是内存兜底，不清空也不会错，只是不再省内存。
 * 决策在虚拟线程/多线程下并发，用 {@link ConcurrentHashMap} + 每桶内部加锁。</p>
 *
 * <p>所属模块：domain/agent（brain/strategy）</p>
 */
final class StageBehaviorRepeatHistory {

    /** 不复读窗口：24 游戏小时（游戏秒）。 */
    static final long WINDOW_GAME_SECONDS = 86400L;

    /** 每角色保留的最大条数（内存上限）。 */
    static final int MAX_PER_CHARACTER = 32;

    /** 角色键上限（超过则整体清空，见类注释）。 */
    static final int MAX_CHARACTERS = 1024;

    /** 一条记录：发生时的游戏秒 + 行为文本。 */
    private record Entry(long gameSecond, String text) {
    }

    /** 角色键 → 近期条目（最新在前）。 */
    private final Map<String, Deque<Entry>> byCharacter = new ConcurrentHashMap<>();

    /** 观测：累计记录数（测试与排查用）。 */
    private long recorded;

    /**
     * 取该角色窗口内已说过的行为文本（最新在前；首项即「最近一条」，供降级用）。
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 角色引用
     *
     * @param gameSecond 当前游戏秒（≤0 视为时间未起步：只按条数截断，不做时间滑窗）
     *
     * @return 文本列表（恒非 null；空表示窗口内没有记录）
     */
    List<String> recentTexts(Long projectId, String npcRef, Long gameSecond) {
        Deque<Entry> bucket = bucketOf(projectId, npcRef);
        if (bucket == null) {
            return List.of();
        }
        long now = gameSecond == null ? 0L : gameSecond;
        List<String> out = new ArrayList<>();
        synchronized (bucket) {
            prune(bucket, now);
            for (Entry e : bucket) {
                out.add(e.text());
            }
        }
        return out;
    }

    /**
     * 记一条「说过了」。
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 角色引用
     *
     * @param gameSecond 发生时的游戏秒（可空 → 0）
     *
     * @param text 行为文本（空/空白忽略）
     */
    void record(Long projectId, String npcRef, Long gameSecond, String text) {
        if (text == null || text.isBlank()) {
            return;
        }
        Deque<Entry> bucket = bucketOf(projectId, npcRef);
        if (bucket == null) {
            return;
        }
        long now = gameSecond == null ? 0L : gameSecond;
        synchronized (bucket) {
            prune(bucket, now);
            if (!bucket.isEmpty() && bucket.peekFirst().text().equals(text)) {
                return; // 同一条连续重复（降级路径）不再堆一份
            }
            bucket.addFirst(new Entry(now, text));
            while (bucket.size() > MAX_PER_CHARACTER) {
                bucket.removeLast();
            }
        }
        synchronized (this) {
            recorded++;
        }
    }

    /** 累计记录条数（测试用）。 */
    synchronized long recordedCount() {
        return recorded;
    }

    /** 清空（测试用）。 */
    void clear() {
        byCharacter.clear();
    }

    /** 当前角色键数（测试用）。 */
    int characterCount() {
        return byCharacter.size();
    }

    /** 角色键（项目内唯一；空引用返回 null = 不记账）。 */
    private Deque<Entry> bucketOf(Long projectId, String npcRef) {
        if (npcRef == null || npcRef.isBlank()) {
            return null;
        }
        String key = (projectId == null ? "?" : projectId) + "|" + npcRef;
        if (byCharacter.size() >= MAX_CHARACTERS) {
            byCharacter.clear();
        }
        return byCharacter.computeIfAbsent(key, k -> new ArrayDeque<>());
    }

    /** 时间滑窗：丢掉窗口外的条目（时间未起步时只按条数截断，见类注释）。 */
    private static void prune(Deque<Entry> bucket, long now) {
        if (now <= 0) {
            return;
        }
        long floor = now - WINDOW_GAME_SECONDS;
        while (!bucket.isEmpty() && bucket.peekLast().gameSecond() < floor) {
            bucket.removeLast();
        }
    }
}

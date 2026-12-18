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

package com.holzyn.actor.domain.world.service;

import com.holzyn.actor.domain.world.entity.ActorWorldEntity;
import com.holzyn.actor.domain.world.entity.ActorWorldMacroEvent;
import com.holzyn.actor.domain.world.repository.ActorWorldEntityRepository;
import com.holzyn.actor.domain.world.repository.ActorWorldMacroEventRepository;
import com.holzyn.actor.shared.port.world.WorldLocalityPort;
import com.holzyn.actor.shared.util.NpcRefs;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * 「所处之地」段渲染（段 2F + 单行版）—— 从 {@code AiContextInjector} 原样搬入 world。
 *
 * <p><b>为什么搬</b>：这段文本的每一行都来自世界实体状态表与宏观事件表，去重键是
 * {@code provenance:provenanceRef}（世界事件的来源标识），「更旧的变化不再注入」的口径来自
 * 编年史的时间窗。这些规则只有 world 能解释；留在 agent 侧就变成了「agent 里有一份世界语义」，
 * 也正是 要清掉的耦合。搬运后 agent 只剩一次调用。</p>
 *
 * <p><b>行为等价性</b>：整段逻辑逐行搬运，唯一的接口变化是把「角色事实」由构造参数传入
 * （{@code selfCharacterId}/{@code selfName}/{@code locationName}）——原先这些值由
 * {@code AiContextInjector} 从 {@code actor_profile} 行取，现在仍由它取，只是传进来。
 * 段落字符预算同理，由调用方传 {@code budgetChars}。</p>
 *
 * <p><b>fail-open</b>：任何异常都记 debug 并返回空串。这两段是上下文增强，
 * 读失败绝不能阻断决策主流程（迁移前的 {@code catch → ""} 语义原样保留）。</p>
 *
 * <p><b>事务边界</b>：只读，本类不开事务（§5.4 T2）。</p>
 */
@Slf4j
@Service
public class WorldLocalityService implements WorldLocalityPort {

    /** 地点状态行 / 变化行的字符上限（整行截断） */
    private static final int LOCALITY_LINE_MAX = 90;

    /** 「四下里的动静」「镇上的大动静」的字符上限 */
    private static final int LOCALITY_SIDE_MAX = 60;

    /** 段落默认字符预算（调用方传 {@code <=0} 时兜底） */
    private static final int DEFAULT_BUDGET_CHARS = 320;

    /** 「四下里的动静」最多几条 */
    private static final int MAX_SIDE_LINES = 2;

    /** 实体状态表仓储（可空：纯单测可缺席） */
    private final ActorWorldEntityRepository worldEntityRepository;

    /** 宏观事件仓储（可空：纯单测可缺席） */
    private final ActorWorldMacroEventRepository macroEventRepository;

    /**
     * 构造。
     *
     * @param worldEntityRepository 实体状态表仓储（可空）
     *
     * @param macroEventRepository 宏观事件仓储（可空）
     */
    public WorldLocalityService(@Autowired(required = false) ActorWorldEntityRepository worldEntityRepository,
                                @Autowired(required = false) ActorWorldMacroEventRepository macroEventRepository) {
        this.worldEntityRepository = worldEntityRepository;
        this.macroEventRepository = macroEventRepository;
    }

    @Override
    public String localitySegment(long projectId, String locationName, Long selfCharacterId,
                                  String selfName, Long gameSecond, int budgetChars) {
        if (worldEntityRepository == null) {
            return "";
        }
        try {
            long day = gameSecond == null || gameSecond <= 0 ? -1L : Math.floorDiv(gameSecond, 86400L);
            List<String> lines = new ArrayList<>();
            String hereName = locationName;
            ActorWorldEntity here = locationEntity(projectId, hereName);
            if (here != null) {
                if (here.getName() != null && !here.getName().isBlank()) {
                    hereName = here.getName();
                }
                addLocalityLine(lines, "这里眼下", clip(here.getCurrentState(), LOCALITY_LINE_MAX));
                addLocalityLine(lines, "刚刚的变化", clip(here.getRecentChange(), LOCALITY_LINE_MAX));
            }
            // 四下里的动静：其它实体的近期变化（排除脚下的地点、角色本人与同源事件，最多 2 条）
            boolean sideAdded = false;
            for (ActorWorldEntity e : nearbyChanges(projectId, here, selfCharacterId, selfName, day)) {
                addLocalityLine(lines, sideAdded ? "" : "四下里的动静",
                        entityLabel(e) + "：" + clip(e.getRecentChange(), LOCALITY_SIDE_MAX));
                sideAdded = true;
                if (lines.size() >= 4) {
                    break;
                }
            }
            // 镇上的大动静：最近一次重要度 ≥3 的宏观事件（旱/歉收/黑船这类全镇级消息）
            String macroLine = latestMacroLine(projectId, day);
            if (!macroLine.isBlank()) {
                addLocalityLine(lines, "镇上的大动静", macroLine);
            }
            if (lines.isEmpty()) {
                return "";
            }
            StringBuilder sb = new StringBuilder(SEGMENT_HEADER);
            if (hereName != null && !hereName.isBlank()) {
                sb.append(hereName);
            }
            int budget = budgetChars > 0 ? budgetChars : DEFAULT_BUDGET_CHARS;
            int used = sb.length();
            for (String line : lines) {
                if (used + line.length() + 1 > budget) {
                    break;
                }
                sb.append('\n').append(line);
                used += line.length() + 1;
            }
            if (sb.length() <= SEGMENT_HEADER.length()) {
                return "";
            }
            // 有「当场的动静」才加一句行动提示（纯背景时不给，避免每轮都催角色找事做）
            boolean hasLiveChange = sideAdded
                    || (here != null && here.getRecentChange() != null && !here.getRecentChange().isBlank());
            if (hasLiveChange) {
                sb.append("\n（这些动静也许与你有关，也许无关；要不要理会、怎么理会，你自己掂量）");
            }
            return sb.toString();
        } catch (Exception e) {
            log.debug("[所处之地] 段渲染失败（跳过）: project={} : {}", projectId, e.getMessage());
            return "";
        }
    }

    @Override
    public String localityHint(long projectId, String locationName, Long selfCharacterId,
                               String selfName, Long gameSecond) {
        if (worldEntityRepository == null) {
            return "";
        }
        try {
            long day = gameSecond == null || gameSecond <= 0 ? -1L : Math.floorDiv(gameSecond, 86400L);
            ActorWorldEntity here = locationEntity(projectId, locationName);
            if (here != null && here.getRecentChange() != null && !here.getRecentChange().isBlank()) {
                return "此地刚有变化：" + clip(here.getRecentChange(), LOCALITY_SIDE_MAX);
            }
            String macroLine = latestMacroLine(projectId, day);
            return macroLine.isBlank() ? "" : "镇上近来的动静：" + clip(macroLine, LOCALITY_SIDE_MAX);
        } catch (Exception e) {
            log.debug("[所处之地] 单行版渲染失败（跳过）: project={} : {}", projectId, e.getMessage());
            return "";
        }
    }

    /**
     * 地点当前有效实体行：先按规范键 {@code location:地点名} 精确取，未命中再按显示名在地点域兜底。
     *
     * @param projectId 项目 ID
     *
     * @param locationName 地点名（可空）
     *
     * @return 实体行（null=无此地点状态）
     */
    private ActorWorldEntity locationEntity(long projectId, String locationName) {
        if (worldEntityRepository == null || locationName == null || locationName.isBlank()) {
            return null;
        }
        String key = ActorWorldEntity.TYPE_LOCATION + ":" + locationName.trim();
        Optional<ActorWorldEntity> exact = worldEntityRepository
                .findTopByProjectIdAndEntityKeyAndValidToGameDayIsNullOrderByIdDesc(projectId, key);
        if (exact.isPresent()) {
            return exact.get();
        }
        for (ActorWorldEntity e : worldEntityRepository
                .findByProjectIdAndEntityTypeAndValidToGameDayIsNullOrderByIdDesc(
                        projectId, ActorWorldEntity.TYPE_LOCATION)) {
            if (e.getName() != null && locationName.trim().equals(e.getName().trim())) {
                return e;
            }
        }
        return null;
    }

    /**
     * 其它实体的近期变化（排除指定实体 / 角色本人 / <b>与脚下地点同源的事件</b>；按更新时间倒序，最多 2 条）。
     *
     * <p><b>为什么要按事件源去重</b>：P0 复验里出现「同一件事说两遍」——地点行（{@code recent_change}）
     * 与人物行（该事件同时刷了参与者的实体状态）都写了「河神庙夜聚，众人信任加深」，
     * 于是「刚刚的变化」和「四下里的动静」各说一遍。读起来像是两件独立的事，
     * 实际只有一件，反而稀释了真正的新消息。这里按
     * {@code (provenance, provenance_ref)} 与变化文本双重去重：同一条事件只留脚下地点那一行。</p>
     *
     * @param projectId 项目 ID
     *
     * @param here      脚下的地点实体（可空=无地点视角，不做同源去重）
     *
     * @param selfCharacterId 角色表主键（可空）
     *
     * @param selfName  角色姓名（可空）
     *
     * @param day       当前游戏日（&lt;=0 不按日筛）
     *
     * @return 其它实体（最多 2 条）
     */
    private List<ActorWorldEntity> nearbyChanges(long projectId, ActorWorldEntity here,
                                                 Long selfCharacterId, String selfName, long day) {
        List<ActorWorldEntity> out = new ArrayList<>();
        if (worldEntityRepository == null) {
            return out;
        }
        String excludeKey = here == null ? null : here.getEntityKey();
        String hereSource = here == null ? null : sourceKeyOf(here);
        Set<String> seenChanges = new HashSet<>();
        if (here != null && here.getRecentChange() != null && !here.getRecentChange().isBlank()) {
            seenChanges.add(normalizeChange(here.getRecentChange()));
        }
        String selfKey = null;
        if (selfCharacterId != null) {
            selfKey = ActorWorldEntity.TYPE_PERSON + ":" + NpcRefs.of(selfCharacterId);
        }
        for (ActorWorldEntity e : worldEntityRepository
                .findTop20ByProjectIdAndValidToGameDayIsNullAndRecentChangeIsNotNullOrderByUpdatedAtDescIdDesc(projectId)) {
            if (e.getEntityKey() == null || e.getEntityKey().equals(excludeKey)) {
                continue;
            }
            if (selfKey != null && e.getEntityKey().equals(selfKey)) {
                continue;
            }
            // 人物实体也可能按姓名建键（person:姓名）：同名一律不当作「四下里的动静」
            if (selfName != null && !selfName.isBlank() && selfName.equals(e.getName())) {
                continue;
            }
            if (e.getRecentChange() == null || e.getRecentChange().isBlank()) {
                continue;
            }
            // 与脚下地点同源（同一条事件同时刷新了地点与人物/势力）→ 已经说过，不再重复
            String source = sourceKeyOf(e);
            if (hereSource != null && hereSource.equals(source)) {
                continue;
            }
            // 同一句变化文本（不同实体被同一事件刷成同一句话）→ 只说一次
            if (!seenChanges.add(normalizeChange(e.getRecentChange()))) {
                continue;
            }
            // 只留「近一两日」的变化：更旧的已经在编年史里，重复注入等于稀释当下
            if (day > 0 && e.getValidFromGameDay() != null && e.getValidFromGameDay() < day - 1) {
                continue;
            }
            out.add(e);
            if (out.size() >= MAX_SIDE_LINES) {
                break;
            }
        }
        return out;
    }

    /**
     * 实体状态行的来源标识（{@code provenance:provenanceRef}；无 ref 返回 null=不参与同源去重）。
     *
     * @param e 实体行（可空）
     *
     * @return 来源标识（null=无事件来源，无法判同源）
     */
    private static String sourceKeyOf(ActorWorldEntity e) {
        if (e == null || e.getProvenanceRef() == null) {
            return null;
        }
        return (e.getProvenance() == null ? "" : e.getProvenance()) + ":" + e.getProvenanceRef();
    }

    /**
     * 变化文本归一（去空白/去标点差异，用于「同一句话」判定）。
     *
     * @param change 变化描述（可空）
     *
     * @return 归一文本（可空）
     */
    private static String normalizeChange(String change) {
        if (change == null) {
            return "";
        }
        return change.replaceAll("[\\s，。、；：！？,. ;:!?]", "");
    }

    /** 最近一次重要度 ≥3 的宏观事件标题行（当天优先，回退前一日；无事件返回空串）。 */
    private String latestMacroLine(long projectId, long day) {
        if (macroEventRepository == null || day <= 0) {
            return "";
        }
        try {
            List<ActorWorldMacroEvent> events = macroEventRepository
                    .findByProjectIdAndGameDayBetweenAndSeverityGreaterThanEqualOrderByGameDayAsc(
                            projectId, day - 1, day, 3);
            if (events == null || events.isEmpty()) {
                return "";
            }
            ActorWorldMacroEvent latest = events.get(events.size() - 1);
            String title = latest.getTitle() == null || latest.getTitle().isBlank()
                    ? latest.getEventType() : latest.getTitle().trim();
            StringBuilder sb = new StringBuilder(title);
            // 叙事只在「能整句装下」时才带：截半句会出现「阿珍的菜摊上，（重要度 4）」这种断头话，
            // 反而把一条有用的时局读成噪声；装不下就只给标题。
            String narrative = latest.getNarrative() == null ? "" : latest.getNarrative().trim();
            if (!narrative.isEmpty() && narrative.length() <= LOCALITY_SIDE_MAX) {
                sb.append("——").append(narrative);
            }
            if (latest.getSeverity() != null) {
                sb.append("（重要度 ").append(latest.getSeverity()).append("）");
            }
            return sb.toString();
        } catch (Exception e) {
            log.debug("[所处之地] 宏观事件行失败（跳过）: project={} : {}", projectId, e.getMessage());
            return "";
        }
    }

    /** 实体显示名（name 优先，缺失回退 entity_key 冒号后的部分）。 */
    private static String entityLabel(ActorWorldEntity e) {
        if (e.getName() != null && !e.getName().isBlank()) {
            return e.getName().trim();
        }
        String key = e.getEntityKey() == null ? "" : e.getEntityKey();
        int idx = key.indexOf(':');
        return idx >= 0 && idx + 1 < key.length() ? key.substring(idx + 1) : key;
    }

    /** 段 2F 行追加（label 空=续行，缩进对齐；value 空=整行跳过）。 */
    private static void addLocalityLine(List<String> lines, String label, String value) {
        if (value == null || value.isBlank()) {
            return;
        }
        if (label == null || label.isBlank()) {
            lines.add("  · " + value.trim());
        } else {
            lines.add("- " + label + "：" + value.trim());
        }
    }

    /**
     * 截断（优先在标点处收口，避免半句）。
     *
     * @param text 原文（可空）
     *
     * @param max  字符上限（&lt;=0 直接返回原文）
     *
     * @return 截断后文本
     */
    private static String clip(String text, int max) {
        if (text == null) {
            return "";
        }
        if (max <= 0 || text.length() <= max) {
            return text;
        }
        String head = text.substring(0, max);
        int cut = Math.max(Math.max(head.lastIndexOf('；'), head.lastIndexOf('，')),
                Math.max(head.lastIndexOf('、'), head.lastIndexOf('。')));
        return cut >= max / 2 ? head.substring(0, cut + 1) : head;
    }
}

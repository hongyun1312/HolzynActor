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

import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.util.ActionTexts;
import com.holzyn.actor.shared.util.JsonUtil;
import com.holzyn.actor.shared.dto.character.ActionLogView;
import com.holzyn.actor.shared.dto.agent.ActionPlanView;
import com.holzyn.actor.shared.dto.character.CharacterProfileView;
import com.holzyn.actor.shared.port.character.ActionLogPort;
import com.holzyn.actor.shared.port.agent.ActionPlanPort;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.util.WorldEventCommands;
import com.holzyn.actor.shared.dto.world.WorldEventView;
import com.holzyn.actor.shared.port.world.WorldEventPublishPort;
import com.holzyn.actor.domain.world.entity.ActorEvent;
import com.holzyn.actor.domain.world.entity.ActorWorldClock;
import com.holzyn.actor.domain.world.repository.ActorEventRepository;
import com.holzyn.actor.domain.world.repository.ActorWorldClockRepository;
import com.holzyn.actor.domain.world.repository.ActorWorldSettingRepository;
import com.holzyn.actor.shared.dto.ai.AiChatRequest;
import com.holzyn.actor.shared.dto.ai.AiChatResult;
import com.holzyn.actor.shared.dto.dialogue.DialogueTurnView;
import com.holzyn.actor.shared.dto.ai.AiUsageRecord;
import com.holzyn.actor.shared.port.AiGateway;
import com.holzyn.actor.shared.port.dialogue.DialoguePort;
import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.shared.port.PromptCatalog;
import com.holzyn.actor.shared.port.TraceContextPort;
import com.holzyn.actor.shared.port.UsageMeter;
import com.holzyn.actor.shared.dto.platform.PromptVars;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 时间线聚合服务。
 * <p>职责：统一项目「编年史」视图——聚合 actor_event（手动/AI/演化/系统 + 行动 action / 居民活动
 * crowd / 引擎世界事件 world）+ 角色行动（行动决策 plan / 执行日志 log）+ 世界事件消息（type=event）+
 * 长期记忆摘要（memory summary）为统一时间线节点；并提供手动新增事件、AI 从世界观识别生成事件。</p>
 * <p><b>（世界事件总线，修）</b>：事件节点 kind 透传（action/crowd/world/evolution/manual/
 * event/system 多类节点）；节点统一 game_hour 排序（事件带 game_hour 用其值，其余由真实时间经时钟换算）；
 * 手动/AI 事件改经 {@link WorldEventPublishPort#publish} 发布（落库 + 广播，开关关闭时直写兜底）；
 * type=event 消息与已发布 actor_event 同内容去重（注入事件不再双节点）。</p>
 * <p>数据来源：actor_event、actor_action_plan/log、actor_message（event）、actor_memory（summary）。</p>
 * <p>；经事件发布接口回调 agent 域）</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TimelineService {

    /** AI 生成事件输出最大 token */
    private static final int EVENT_MAX_TOKENS = 1024;

    /**
     * 时间线分页默认条数（前端首屏一批）。
     *
     * <p>为什么是 100 而不是 25：25 条一批意味着用户要不停下滑才看到「世界最近发生了什么」，
     * 实测（本项目时间线页）首屏 25 条时滚到底要连滑 4 次才够一天的历史；100 条在 1440×900 下
     * 约等于「一屏 3 张卡片 × 33 屏」，足够覆盖近期事件且首屏渲染仍在 100ms 量级。</p>
     */
    private static final int PAGE_DEFAULT_LIMIT = 100;

    /**
     * 时间线单次请求条数上限。
     *
     * <p>防 {@code limit=100000} 把整本编年史塞进一次响应（前端若一次性要全量，也应该由
     * 「滚到底续加载」一批批取，而不是一个请求打爆内存与首屏渲染）。</p>
     */
    private static final int PAGE_MAX_LIMIT = 500;

    /**
     * 只对内部有用的节点类别（不进用户编年史）。
     *
     * <p>关系数值是学习层的账本：一次行动会同时改双方好感/信任，一条能带出十几行
     * 「好感 100→100（Δ0）」；编年史要回答的是「发生过什么」，不是数值怎么变。</p>
     */
    private static final Set<String> INTERNAL_ONLY_KINDS = Set.of("relation");

    /**
     * 引擎内部执行阶段的计划触发类型（不进用户编年史）。
     *
     * <p>一次行动被打断后重排，库里会依次落 {@code stimulus}（刺激触发的新计划）、
     * {@code stimulus_resume}（被打断的行动恢复）、{@code effect}（结算派生计划）——
     * 加上最终落成的 {@code action} 事件，同一个动作在时间线上会出现四次，标签还分别是
     * 「刺激/刺激恢复」。那是运行时内部阶段，编年史只需要「最后做成了什么」。</p>
     */
    private static final Set<String> INTERNAL_TRIGGER_TYPES = Set.of("stimulus", "stimulus_resume", "effect");

    /**
     * 「同一个人 + 同一句话」两条记录之间的时间窗。
     *
     * <p>一次行动先写计划（{@code actor_action_plan}）再发布事件（{@code actor_event}），
     * 两者相隔通常只有几十毫秒；两分钟窗口足够吸收重试与排程延迟，又不会把同一角色
     * 一小时后的同名重复行动（如「觅食充饥」）误合并成一条。</p>
     */
    private static final Duration SAME_ACTION_WINDOW = Duration.ofSeconds(120);

    /**
     * 「同一件事」的标题前缀长度（见 {@link #foldRepeatedActions}）。
     *
     * <p>取 12 个字：角色名通常 2–4 字，剩下 8–10 字足够覆盖动作的主谓宾开头
     * （「迎上潮生和阿蘅，先问…」），而「觅食充饥」这种短句本身就短于 12 字，
     * 不同短句不会互相折叠。</p>
     */
    private static final int ACTION_FOLD_PREFIX = 12;

    private final ActorEventRepository eventRepository;
    private final com.holzyn.actor.shared.port.project.ProjectPort projectRepository;
    private final CharacterQueryPort characterQueryPort;
    private final DialoguePort dialoguePort;
    private final ActionPlanPort actionPlanPort;
    private final ActionLogPort actionLogPort;
    private final com.holzyn.actor.shared.port.memory.MemoryPort memoryRepository;
    private final ActorWorldClockRepository clockRepository;
    private final ActorWorldSettingRepository worldSettingRepository;
    private final PromptCatalog promptCatalog;
    private final ObjectProvider<com.holzyn.actor.shared.port.agent.AgentContextPort> agentContextPortProvider;
    private final AiGateway aiChatGateway;
    private final UsageMeter usageLogService;
    private final TraceContextPort traceContextPort;
    private final IdentityPort currentUserProvider;
    private final WorldEventPublishPort worldEventPublishPort;
    private final ObjectMapper objectMapper;

    /**
     * 世界时钟服务（时间口径统一：真实时刻→世界时间统一换算走 WorldClockService.gameSecondAt；
     * 字段注入避免改构造器签名）
     */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private WorldClockService worldClockService;

    /**
     * 聚合项目时间线（统一节点，时间倒序）。
     *
     * @param projectId 项目 ID
     *
     * @param types 类型过滤（event/action/memory，空=全部）
     *
     * @param characterId 角色过滤（可空）
     *
     * @param startDate 起始日期（可空）
     *
     * @param endDate 结束日期（可空）
     *
     * @return 统一时间线节点列表
     */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> aggregate(Long projectId, Set<String> types, Long characterId,
                                               String startDate, String endDate) {
        requireProject(projectId);
        LocalDateTime start = parseDate(startDate, true);
        LocalDateTime end = parseDate(endDate, false);
        boolean withEvent = types == null || types.isEmpty() || types.contains("event");
        boolean withAction = types == null || types.isEmpty() || types.contains("action");
        boolean withMemory = types == null || types.isEmpty() || types.contains("memory");

        List<Map<String, Object>> nodes = new ArrayList<>();

        // ① 事件节点：actor_event + 世界事件消息
        if (withEvent) {
            List<ActorEvent> events = eventRepository.findByProjectIdOrderByIdDesc(projectId);
            // 已发布 actor_event 的内容集合——用于对 type=event 消息去重（注入事件已走 publish，
            // 同内容消息不再重复上时间线，避免「世界事件」双节点）
            Set<String> eventContents = events.stream()
                    .map(ActorEvent::getContent)
                    .filter(c -> c != null && !c.isBlank())
                    .collect(Collectors.toCollection(HashSet::new));
            events.forEach(e -> {
                String kind = e.getKind() == null || e.getKind().isBlank() ? "event" : e.getKind();
                // 关系数值是内部账本：一条行动会带出十几条「好感 100→100（Δ0）」，
                // 铺进编年史会把真正发生的事整个淹没，界面上也没有任何可读信息。
                if (INTERNAL_ONLY_KINDS.contains(kind)) {
                    return;
                }
                if (inRange(e.getCreatedAt(), start, end) && (characterId == null || characterId.equals(e.getCharacterId()))) {
                    Map<String, Object> n = new LinkedHashMap<>();
                    n.put("key", "event-" + e.getId());
                    // 节点 kind 透传事件真实类别（action/crowd/world/evolution/manual/event/system 多类节点）
                    n.put("kind", kind);
                    n.put("time", e.getCreatedAt());
                    n.put("title", e.getTitle() == null || e.getTitle().isBlank() ? "项目事件" : e.getTitle());
                    n.put("text", e.getContent());
                    n.put("source", e.getSource());
                    n.put("characterId", e.getCharacterId());
                    n.put("characterName", e.getCharacterId() == null ? null : charName(e.getCharacterId()));
                    n.put("sceneId", e.getSceneId());
                    n.put("evolutionId", e.getEvolutionId());
                    // 事件节点带 game_hour（统一排序口径，修）
                    n.put("gameHour", e.getGameHour());
                    // 秒级时刻优先用落库值（见 syncGameSecond）：缺列的历史行才回退整点/反推
                    n.put("gameSecond", e.getGameSecond());
                    nodes.add(n);
                }
            });
            // 世界事件消息（type=event 的会话消息；与已发布 actor_event 同内容去重）
            List<DialogueTurnView> eventTurns = dialoguePort == null ? List.of()
                    : dialoguePort.eventTurnsOf(projectId, currentUserProvider.currentUserId());
            for (DialogueTurnView msg : eventTurns) {
                if (inRange(msg.createdAt(), start, end) && !eventContents.contains(msg.content())) {
                    Map<String, Object> n = new LinkedHashMap<>();
                    n.put("key", "event-msg-" + msg.id());
                    n.put("kind", "event");
                    n.put("time", msg.createdAt());
                    n.put("title", "世界事件");
                    n.put("text", msg.content());
                    n.put("source", "dialog");
                    n.put("characterId", null);
                    n.put("characterName", null);
                    nodes.add(n);
                }
            }
        }

        // ①.5 已上轴的行动事件索引：同一个人 + 同一句话（+ 时间窗）= 同一件事。
        // 后面计划节点、执行日志节点都先来这里查一遍，避免一次动作被写成两三个节点。
        Map<String, List<LocalDateTime>> chronicledActions = new HashMap<>();
        for (Map<String, Object> n : nodes) {
            if ("action".equals(n.get("kind"))) {
                rememberAction(chronicledActions, (Long) n.get("characterId"),
                        (String) n.get("title"), (LocalDateTime) n.get("time"));
            }
        }

        // ② 行动节点：行动决策 + 执行日志（按项目角色）
        if (withAction) {
            List<CharacterProfileView> chars = characterQueryPort.profilesOfProject(projectId);
            List<Long> ids = chars.stream().map(CharacterProfileView::characterId).toList();
            if (characterId != null) {
                ids = ids.stream().filter(id -> id.equals(characterId)).toList();
            }
            if (!ids.isEmpty()) {
                // 已经以「谁做了什么」上过编年史的决策：执行日志不再重复成节点。
                // 一次行动在后端留下两条记录（决策 plan + 执行日志 log），对读者是同一件事；
                // 更糟的是被打断重规划时同一个动作会连着落三四条，标签还分别是执行/刺激/刺激恢复——
                // 那是引擎的内部阶段，编年史只需要「最后做成了什么」。
                // 因此这里先把范围内所有计划都记成「已上过轴」，再逐个判断要不要真渲染：
                // 被跳过的那条计划，它的执行日志同样不该顶上来占一个位置。
                Set<Long> chronicledPlans = new HashSet<>();
                actionPlanPort.plansOfCharacters(ids).forEach(p -> {
                    if (!inRange(p.createdAt(), start, end)) {
                        return;
                    }
                    chronicledPlans.add(p.planId());
                    String trigger = p.triggerType() == null ? "" : p.triggerType();
                    if (INTERNAL_TRIGGER_TYPES.contains(trigger)) {
                        return;
                    }
                    String title = charName(p.characterId()) + "：" + planActionText(p.actionJson());
                    LocalDateTime at = p.plannedTime() != null ? p.plannedTime() : p.createdAt();
                    if (alreadyChronicled(chronicledActions, p.characterId(), title, at)) {
                        return;
                    }
                    rememberAction(chronicledActions, p.characterId(), title, at);
                    Map<String, Object> n = new LinkedHashMap<>();
                    n.put("key", "plan-" + p.planId());
                    n.put("kind", "action");
                    n.put("time", at);
                    n.put("title", title);
                    n.put("text", actionText(p.actionJson(), "reason"));
                    n.put("source", p.triggerType());
                    n.put("characterId", p.characterId());
                    n.put("characterName", charName(p.characterId()));
                    // 计划行自带原定游戏秒：优先用它（决策发生在哪一刻就显示哪一刻）
                    n.put("gameSecond", p.plannedGameSecond());
                    nodes.add(n);
                });
                actionLogPort.logsOfCharacters(ids).forEach(l -> {
                    if (l.planId() != null && chronicledPlans.contains(l.planId())) {
                        return;
                    }
                    if (inRange(l.logTime(), start, end)) {
                        Map<String, Object> n = new LinkedHashMap<>();
                        n.put("key", "log-" + l.logId());
                        n.put("kind", "action");
                        n.put("time", l.logTime());
                        n.put("title", charName(l.characterId()) + "：行动执行");
                        n.put("text", l.summary() == null ? l.detail() : l.summary());
                        n.put("source", "execution");
                        n.put("characterId", l.characterId());
                        n.put("characterName", charName(l.characterId()));
                        nodes.add(n);
                    }
                });
            }
        }

        // ③ 记忆里程碑：长期记忆（summary 摘要，全角色可见 + 项目级）
        if (withMemory) {
            java.util.List<com.holzyn.actor.shared.dto.memory.MemoryBriefView> memories =
                    memoryRepository.summariesOf(projectId);
            memories.stream()
                    .filter(m -> characterId == null || characterId.equals(m.characterId()))
                    .filter(m -> inRange(m.createdAt(), start, end))
                    .forEach(m -> {
                        Map<String, Object> n = new LinkedHashMap<>();
                        n.put("key", "memory-" + m.id());
                        n.put("kind", "memory");
                        n.put("time", m.createdAt());
                        n.put("title", m.characterId() == null ? "记忆里程碑（项目）" : "记忆里程碑（" + charName(m.characterId()) + "）");
                        n.put("text", m.content());
                        n.put("source", "dialog");
                        n.put("characterId", m.characterId());
                        n.put("characterName", m.characterId() == null ? null : charName(m.characterId()));
                        nodes.add(n);
                    });
        }

        // （修）：统一 game_hour 排序——事件节点带 game_hour 用其值；其余节点（行动/记忆/
        // 消息）由真实时间经世界时钟换算补 game_hour；均无 game_hour 回退真实时间倒序（null 排最后）。
        for (Map<String, Object> n : nodes) {
            syncGameSecond(projectId, n);
        }
        // 同一角色同一游戏小时的重排折叠成一条（见 foldRepeatedActions），必须在 gameHour 补齐之后做。
        // 折叠返回新列表而不是原地改 nodes：上面的 lambda 闭包捕获了 nodes，重新赋值会编译不过。
        List<Map<String, Object>> merged = foldRepeatedActions(nodes);
        merged.sort((a, b) -> {
            Long ga = (Long) a.get("gameSecond");
            Long gb = (Long) b.get("gameSecond");
            if (ga != null && gb != null && !ga.equals(gb)) {
                return Long.compare(gb, ga);
            }
            LocalDateTime ta = (LocalDateTime) a.get("time");
            LocalDateTime tb = (LocalDateTime) b.get("time");
            if (ta == null && tb == null) return 0;
            if (ta == null) return 1;
            if (tb == null) return -1;
            return tb.compareTo(ta);
        });
        // ：统一为每个节点附加「项目世界时间」（到分，含历法前缀）——事件/行动/记忆都带现实+世界双时间
        String calendar = worldCalendarName(projectId);
        for (Map<String, Object> n : merged) {
            Long gameSecond = (Long) n.get("gameSecond");
            n.put("calendarName", calendar);
            n.put("gameHour", gameSecond == null ? null : gameSecond / 3600L);
            n.put("gameTime", gameSecond == null || gameSecond <= 0 ? null
                    : WorldClockService.formatWorldTimeMinute(gameSecond, calendar));
        }
        return merged;
    }

    /**
     * 节点时刻归一：一条节点只认<b>一个</b>游戏秒。
     *
     * <p><b>为什么必须归一</b>（实测缺陷「同一事件两个时刻 / 时间线不单调」）：事件行自带落库的
     * {@code game_second}，而行动、记忆、消息三类节点没有，只能按真实时刻经
     * {@code WorldClockService.gameSecondAt} 反推。两套口径同时参与排序时，反推值与落库值
     * 会互相穿插：同一页里出现「11:03 → 12:02」这样的倒序，同一个事件在两次请求里显示成
     * 不同的分钟（反推依赖查询时刻的时钟状态）。归一口径按可信度从高到低：</p>
     * <ol>
     *   <li>行自带 {@code game_second}（事件/计划落库值）——世界走到哪一秒写的，就是哪一秒；</li>
     *   <li>行自带 {@code game_hour}（存量行只有整点）——按整点对齐，宁可少显示分钟，也不抖动；</li>
     *   <li>由真实时刻反推（无任何世界时间列的老行/消息/记忆）——最后手段。</li>
     * </ol>
     *
     * @param projectId 项目 ID
     *
     * @param node 时间线节点（原地写 {@code gameSecond}）
     */
    private void syncGameSecond(Long projectId, Map<String, Object> node) {
        Object raw = node.get("gameSecond");
        Long second = raw instanceof Number number ? number.longValue() : null;
        if (second == null || second <= 0) {
            Object hour = node.get("gameHour");
            Long storedHour = hour instanceof Number number ? number.longValue() : null;
            // 三元两端必须都是 Long：一端写成 `storedHour * 3600L`（long）会把整个条件表达式
            // 提升为基本类型，另一端的 null（世界时钟不可用时反推不到）会在拆箱时 NPE。
            second = storedHour != null && storedHour > 0
                    ? Long.valueOf(storedHour * 3600L)
                    : unifiedGameSecondOf(projectId, (LocalDateTime) node.get("time"));
        }
        node.put("gameSecond", second);
    }

    /**
     * 分页聚合项目时间线（统一节点，新→旧）。
     *
     * <p>为什么要分页而不是继续一次性返回：编年史只增不减（世界跑一周就是几千条行动/事件/记忆），
     * 一次全量既让首屏等 JSON 传完，也让 {@code v-for} 一次建几千张卡片。分页后首屏只取
     * {@value #PAGE_DEFAULT_LIMIT} 条，滚到底再取下一批。</p>
     *
     * <p>返回结构：{@code {nodes, total, limit, offset, hasMore}}——{@code total} 是过滤后的
     * <b>总条数</b>（不是本批条数），前端靠它显示「已显示 X / 共 Y 条」；{@code hasMore}
     * 是 {@code offset + nodes.size() < total}，前端据此停止续拉。</p>
     *
     * <p>排序语义与 {@link #aggregate} 完全一致（gameHour 优先、真实时间兜底，新→旧）：
     * 分页只是切片，不改顺序，所以「第 2 批」必然接在第 1 批之后，不会跳条。</p>
     *
     * @param projectId 项目 ID
     *
     * @param types 类型过滤（event/action/memory，空=全部）
     *
     * @param characterId 角色过滤（可空）
     *
     * @param startDate 起始日期（可空）
     *
     * @param endDate 结束日期（可空）
     *
     * @param limit 本批条数（空/≤0=默认 100，超上限按 500 截断）
     *
     * @param offset 起始偏移（空/负数=0，超总数按总数收口）
     *
     * @return 分页结果（nodes/total/limit/offset/hasMore）
     */
    @Transactional(readOnly = true)
    public Map<String, Object> aggregatePage(Long projectId, Set<String> types, Long characterId,
                                            String startDate, String endDate, Integer limit, Integer offset) {
        List<Map<String, Object>> all = aggregate(projectId, types, characterId, startDate, endDate);
        int total = all.size();
        int size = clampLimit(limit);
        int from = offset == null || offset < 0 ? 0 : Math.min(offset, total);
        int to = Math.min(from + size, total);
        Map<String, Object> page = new LinkedHashMap<>();
        page.put("nodes", new ArrayList<>(all.subList(from, to)));
        page.put("total", total);
        page.put("limit", size);
        page.put("offset", from);
        page.put("hasMore", to < total);
        return page;
    }

    /**
     * 归一化分页条数：空/非正数回落默认 100，超过上限按 500 截断。
     *
     * <p>包级可见（非 private）是为了让单测能直接钉住这两个边界——它们是「一次别拉太多」的
     * 唯一闸门，改成 0 或负数必须被看见。</p>
     *
     * @param limit 请求条数（可空）
     *
     * @return 生效条数（1..500）
     */
    public static int clampLimit(Integer limit) {
        if (limit == null || limit <= 0) {
            return PAGE_DEFAULT_LIMIT;
        }
        return Math.min(limit, PAGE_MAX_LIMIT);
    }

    /**
     * 行动去重键：角色 + 归一化后的一句行动描述。
     *
     * <p>归一化只做两件事：压缩空白、剥掉结尾的「（未成）」——事件标题带成败后缀，
     * 计划标题不带，不剥掉就会把同一次行动判成两件不同的事。</p>
     *
     * @param characterId 角色 ID
     *
     * @param title 节点标题（形如「铁叔：去码头领泊位号」）
     *
     * @return 去重键（角色为空时返回空串，表示不参与去重）
     */
    static String actionKey(Long characterId, String title) {
        if (characterId == null) {
            return "";
        }
        String text = title == null ? "" : title.replaceAll("\\s+", " ")
                .replaceAll("[（(]未成[)）]\\s*$", "").trim();
        return characterId + "|" + text;
    }

    /**
     * 这条行动是否已经在时间线上出现过（同一个人 + 同一句话 + 时间窗内）。
     *
     * @param chronicled 已上轴行动的索引（{@link #actionKey} → 各条时刻）
     *
     * @param characterId 角色 ID
     *
     * @param title 标题
     *
     * @param at 本条记录的时刻（可空：空则不判重）
     *
     * @return true 表示已有同一件事的节点，本条应跳过
     */
    static boolean alreadyChronicled(Map<String, List<LocalDateTime>> chronicled, Long characterId,
                                     String title, LocalDateTime at) {
        String key = actionKey(characterId, title);
        if (key.isEmpty() || at == null) {
            return false;
        }
        List<LocalDateTime> times = chronicled.get(key);
        if (times == null) {
            return false;
        }
        for (LocalDateTime t : times) {
            if (t != null && Math.abs(Duration.between(t, at).abs().getSeconds()) <= SAME_ACTION_WINDOW.getSeconds()) {
                return true;
            }
        }
        return false;
    }

    /**
     * 把一条已上轴的行动登记进去重索引。
     *
     * @param chronicled 索引（{@link #actionKey} → 各条时刻）
     *
     * @param characterId 角色 ID（为空则不登记：没有主体就无法判断是不是同一件事）
     *
     * @param title 标题
     *
     * @param at 时刻（可空）
     */
    static void rememberAction(Map<String, List<LocalDateTime>> chronicled, Long characterId,
                               String title, LocalDateTime at) {
        String key = actionKey(characterId, title);
        if (key.isEmpty() || at == null) {
            return;
        }
        chronicled.computeIfAbsent(key, k -> new ArrayList<>()).add(at);
    }

    /**
     * 把「同一角色 + 同一游戏小时 + 同一句话开头」的行动折叠成一条（保留最终态）。
     *
     * <p>为什么要折叠：世界按游戏小时决策，但一小时里角色可能被重排两三次——前瞻预热先下发一次、
     * 到了边界又补发一次、中途被打断再恢复一次，每次都落一条行动事件。实测同一个人同一小时会有
     * 2–3 条，内容往往只差「顺带打听」→「再打听」这种换词；读者看到的是「同一件事写了两三遍」，
     * 反而分不清哪些是真发生的不同行动。</p>
     *
     * <p>折叠口径只看<b>标题前 {@value #ACTION_FOLD_PREFIX} 字</b>：前 12 字相同才认为是同一次行动的重排，
     * 「觅食充饥」与「寻水饮用」这类真的不同行动仍各自保留。保留时间最晚的那条（最终态），
     * 并在正文末尾注明同小时还重排过几次——信息不减，噪音去掉。
     * 数据库里的原始事件一条都不删，诊断视图（按角色查行动流水）读到的仍是全量。</p>
     *
     * @param nodes 现有节点（此时 gameHour 已补齐）
     *
     * @return 折叠后的节点（顺序未排，由调用方统一排序）
     */
    private static List<Map<String, Object>> foldRepeatedActions(List<Map<String, Object>> nodes) {
        Map<String, Map<String, Object>> kept = new LinkedHashMap<>();
        Map<String, Integer> folded = new HashMap<>();
        List<Map<String, Object>> others = new ArrayList<>();
        for (Map<String, Object> n : nodes) {
            Long characterId = (Long) n.get("characterId");
            Long gameHour = (Long) n.get("gameHour");
            if (!"action".equals(n.get("kind")) || characterId == null || gameHour == null) {
                others.add(n);
                continue;
            }
            String key = characterId + "|" + gameHour + "|"
                    + titlePrefix(String.valueOf(n.get("title")), ACTION_FOLD_PREFIX);
            Map<String, Object> prev = kept.get(key);
            if (prev == null) {
                kept.put(key, n);
                folded.put(key, 0);
                continue;
            }
            folded.merge(key, 1, Integer::sum);
            LocalDateTime prevTime = (LocalDateTime) prev.get("time");
            LocalDateTime thisTime = (LocalDateTime) n.get("time");
            if (thisTime != null && (prevTime == null || thisTime.isAfter(prevTime))) {
                kept.put(key, n);
            }
        }
        for (Map.Entry<String, Map<String, Object>> e : kept.entrySet()) {
            Map<String, Object> n = e.getValue();
            int more = folded.getOrDefault(e.getKey(), 0);
            if (more > 0) {
                Object text = n.get("text");
                String suffix = "（本小时另有 " + more + " 次重排，只保留最终这一条）";
                n.put("text", text == null || String.valueOf(text).isBlank() ? suffix : text + "\n" + suffix);
            }
            others.add(n);
        }
        return others;
    }

    /**
     * 取标题前 n 个非空白字符（用于判断两条行动是不是同一件事的重排）。
     *
     * @param title 标题
     *
     * @param n 字数
     *
     * @return 前缀（标题短于 n 时返回全文）
     */
    private static String titlePrefix(String title, int n) {
        String compact = title == null ? "" : title.replaceAll("\\s+", "");
        return compact.length() <= n ? compact : compact.substring(0, n);
    }

    /**
     * 真实时刻 → 世界时间（游戏秒）统一换算：优先走世界时钟服务的统一口径
     * （引擎位置基准反推）；服务未装配（纯数据单测）时返回 null（调用方按「不可换算」处理）。
     *
     * <p><b>只在节点没有任何世界时间列时使用</b>，见 {@link #syncGameSecond}：反推值依赖查询时刻的
     * 时钟状态，两次查询可能得到不同的分钟，不能覆盖落库值。</p>
     *
     * @param projectId 项目 ID
     *
     * @param realTime 真实时刻（可空）
     *
     * @return 世界时间（游戏秒）；不可换算返回 null
     */
    private Long unifiedGameSecondOf(Long projectId, LocalDateTime realTime) {
        if (realTime == null || worldClockService == null) {
            return null;
        }
        try {
            return worldClockService.gameSecondAt(projectId, realTime);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 项目历法名（世界观名+历，缺省「世界历」）。
     *
     * @param projectId 项目 ID
     *
     * @return 历法名
     */
    private String worldCalendarName(Long projectId) {
        return worldSettingRepository.findTopByProjectIdOrderByVersionDesc(projectId)
                .map(s -> s.getName() == null || s.getName().isBlank() ? "世界历" : s.getName().trim() + "历")
                .orElse("世界历");
    }

    /**
     * 手动新增事件（持久化到 actor_event，source=manual）。
     *
     * @param projectId 项目 ID
     *
     * @param body 入参：{title?, content 必填, kind?, characterId?}
     *
     * @return 新增的事件视图
     */
    @Transactional
    public Map<String, Object> createEvent(Long projectId, Map<String, Object> body) {
        requireProject(projectId);
        String content = body == null ? null : str(body.get("content"));
        if (content == null || content.isBlank()) {
            throw new BizException(400, "事件内容不能为空");
        }
        String kind = str(body.get("kind"));
        if (kind == null || kind.isBlank()) {
            kind = "manual";
        }
        Long userId = currentUserProvider.currentUserId();
        // 手动新增事件统一经事件总线发布（落库 + 广播 + 幂等）；
        // 发布开关关闭时 publish 返回 null → 直写落库兜底（手动事件必须持久化，不依赖开关）
        WorldEventView published = worldEventPublishPort.publish(userId, projectId, WorldEventCommands.builder()
                .kind(kind)
                .source("manual")
                .characterId(asLong(body.get("characterId")))
                .visibility("global")
                .title(str(body.get("title")))
                .content(content.trim())
                .build());
        ActorEvent event = published == null ? null : eventRepository.findById(published.id()).orElse(null);
        if (event == null) {
            event = new ActorEvent();
            event.setProjectId(projectId);
            // 收口：兜底直写也必须走总线同一份口径（kind 白名单归一 + title 按列宽截断），
            // 否则用户传入的非法/超长 kind 会绕过总线校验直接落库（列宽 30，超长抛 Value too long）。
            event.setKind(com.holzyn.actor.domain.world.event.ActorEventFields.normalizeKind(kind));
            event.setTitle(com.holzyn.actor.domain.world.event.ActorEventFields.truncate(str(body.get("title")),
                    com.holzyn.actor.domain.world.event.ActorEventFields.TITLE_MAX));
            event.setContent(content.trim());
            event.setCharacterId(asLong(body.get("characterId")));
            event.setSource("manual");
            event.setVisibility("global");
            event = eventRepository.save(event);
        }
        log.info("[时间线] 手动新增事件：项目={} 事件={}", projectId, event.getId());
        return eventVO(event);
    }

    /**
     * AI 从世界观/项目概况识别生成事件（source=ai）。
     *
     * @param userId 归属用户 ID
     *
     * @param projectId 项目 ID
     *
     * @return 生成的事件视图
     */
    /**
     * 世界事件生成的用户提示词（{@code world_event} 模板 + 世界视角前缀）。
     *
     * <p><b>为什么不直接调 {@code PromptService}</b>：那个类属于 npc 构件（{@code domain.character}），
     * 世界侧需要的只是「按模板码渲染 + 加世界视角前缀」，走 {@link PromptCatalog} 即可。
     * 同一套装配在对话侧另有一份实现（{@code PromptService#buildWorldEventPrompt}），
     * 两处都只是「渲染 + 前缀」，不构成判定复制。</p>
     *
     * <p><b>为什么前缀走 {@code ObjectProvider}</b>：装配器依赖世界时钟/地点，直接构造注入
     * 会与时间线服务有启动期成环风险；取不到时按原样返回（fail-open 零阻断）。</p>
     */
    private String worldEventPrompt(Long userId, Long projectId, String worldSetting, String context) {
        Map<String, Object> vars = new LinkedHashMap<>();
        vars.put("world_setting", worldSetting == null || worldSetting.isBlank() ? "（未提供）" : worldSetting);
        vars.put("context", context == null ? "" : context);
        String rendered = promptCatalog.render(userId, projectId, PromptCatalog.CODE_WORLD_EVENT,
                PromptVars.fromMap(vars));
        var injector = agentContextPortProvider.getIfAvailable();
        String prefix = injector == null ? "" : injector.worldContextPrefix(projectId, null);
        return prefix == null || prefix.isBlank() ? rendered : prefix + "\n\n" + rendered;
    }

    @Transactional
    public Map<String, Object> aiGenerateEvent(Long userId, Long projectId) {
        requireProject(projectId);
        String worldSetting = worldSettingRepository.findTopByProjectIdOrderByVersionDesc(projectId)
                .map(s -> s.getFreeText()).orElse("");
        String context = buildProjectContext(projectId);
        String prompt = worldEventPrompt(userId, projectId, worldSetting, context);
        AiChatRequest req = new AiChatRequest(null, List.of(
                new AiChatRequest.ChatMessage("system", "Output the JSON object only. DO NOT OUTPUT ANYTHING OTHER THAN VALID JSON."),
                new AiChatRequest.ChatMessage("user", prompt)), 0.8, EVENT_MAX_TOKENS, true);
        long startMs = System.currentTimeMillis();
        // AI 调用埋点（调试前端）：scene=world_event（时间线事件生成）
        AiChatResult result = traceContextPort.traceAiCall("world_event", null, () ->
                aiChatGateway.chatCompletion(userId, projectId, null, req));
        // A4 修复：用量 scene 与 trace scene（world_event）对齐——此前用 "dialog" 导致
        // 用量页「对话」类目混入事件生成消耗、与 AI Trace 场景分裂；规矩：trace scene 与用量 scene 同字符串
        usageLogService.record(new AiUsageRecord(userId, projectId, null, result.providerId(),
                result.model(), "world_event", result.promptTokens(), result.completionTokens(),
                result.cacheHitTokens(), result.cacheMissTokens(),
                (int) (System.currentTimeMillis() - startMs)));

        String json = JsonUtil.extractJson(result.content());
        if (json == null) {
            throw new BizException(400, "AI 事件生成失败：输出无法解析，请重试或手动新增");
        }
        try {
            JsonNode node = objectMapper.readTree(json);
            String title = node.path("title").asText("世界事件");
            String content = node.path("content").asText("");
            if (content.isBlank()) {
                throw new BizException(400, "AI 生成的事件内容为空");
            }
            // AI 生成事件统一经事件总线发布（落库 + 广播 + 幂等）；
            // 发布开关关闭时 publish 返回 null → 直写落库兜底（AI 生成事件必须持久化）
            WorldEventView published = worldEventPublishPort.publish(userId, projectId, WorldEventCommands.builder()
                    .kind("event")
                    .source("ai")
                    .visibility("global")
                    .title(title)
                    .content(content.trim())
                    .build());
            ActorEvent event = published == null ? null
                    : eventRepository.findById(published.id()).orElse(null);
            if (event == null) {
                event = new ActorEvent();
                event.setProjectId(projectId);
                event.setKind("event");
                // 收口：AI 输出的标题长度不可控，兜底直写按列宽截断（总线路径已截断）
                event.setTitle(com.holzyn.actor.domain.world.event.ActorEventFields.truncate(
                        title, com.holzyn.actor.domain.world.event.ActorEventFields.TITLE_MAX));
                event.setContent(content.trim());
                event.setSource("ai");
                event.setVisibility("global");
                event = eventRepository.save(event);
            }
            log.info("[时间线] AI 生成事件：项目={} 事件={}", projectId, event.getId());
            return eventVO(event);
        } catch (BizException be) {
            throw be;
        } catch (Exception e) {
            throw new BizException(400, "AI 事件生成失败：输出无法解析，请重试或手动新增");
        }
    }

    /**
     * 事件实体 → 视图 Map。
     *
     * @param e 事件实体
     *
     * @return 视图 Map
     */
    private Map<String, Object> eventVO(ActorEvent e) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", e.getId());
        m.put("projectId", e.getProjectId());
        m.put("kind", e.getKind());
        m.put("title", e.getTitle());
        m.put("content", e.getContent());
        m.put("characterId", e.getCharacterId());
        m.put("characterName", e.getCharacterId() == null ? null : charName(e.getCharacterId()));
        m.put("sceneId", e.getSceneId());
        m.put("evolutionId", e.getEvolutionId());
        m.put("source", e.getSource());
        m.put("locationId", e.getLocationId());
        m.put("locationName", e.getLocationName());
        m.put("visibility", e.getVisibility());
        m.put("gameHour", e.getGameHour());
        m.put("createdAt", e.getCreatedAt());
        return m;
    }

    /**
     * 组装项目概况（AI 事件识别输入：角色/最近事件/会话数）。
     *
     * @param projectId 项目 ID
     *
     * @return 概况文本
     */
    private String buildProjectContext(Long projectId) {
        StringBuilder sb = new StringBuilder();
        List<CharacterProfileView> chars = characterQueryPort.profilesOfProject(projectId);
        sb.append("角色（").append(chars.size()).append("）：\n");
        chars.forEach(c -> sb.append("- ").append(c.name())
                .append(c.title() == null ? "" : "（" + c.title() + "）")
                .append("\n"));
        List<ActorEvent> events = eventRepository.findByProjectIdOrderByIdDesc(projectId);
        if (!events.isEmpty()) {
            sb.append("最近事件（").append(Math.min(events.size(), 5)).append(" 条）：\n");
            events.stream().limit(5).forEach(e ->
                    sb.append("- ").append(e.getTitle() == null ? "事件" : e.getTitle()).append("\n"));
        }
        return sb.toString();
    }

    /**
     * 角色名解析。
     *
     * @param characterId 角色 ID
     *
     * @return 角色名
     */
    private String charName(Long characterId) {
        if (characterId == null) {
            return null;
        }
        CharacterProfileView profile = characterQueryPort.profileOf(characterId);
        return profile == null ? null : profile.name();
    }

    /**
     * 从 action_json 提取字段文本。
     *
     * @param actionJson action_json 文本
     *
     * @param field 字段名（action/reason）
     *
     * @return 字段文本（解析失败返回空串）
     */
    private String actionText(String actionJson, String field) {
        if (actionJson == null || actionJson.isBlank()) return "";
        try {
            return objectMapper.readTree(actionJson).path(field).asText("");
        } catch (Exception e) {
            return "";
        }
    }

    /**
     * 计划行的人话动作（时间线标题用）。
     *
     * <p><b>为什么要解包</b>：模型的 {@code action} 字段偶尔本身就是一段 JSON
     * （{@code { "action": "我蹲在田埂上…" }}），直接拼进标题就成了「陈杏儿：{ "action": … }」——
     * 实测时间线上有 4 条这样的节点，读者看到的是原始 JSON。解包规则只认
     * {@link ActionTexts#unwrap}（全仓唯一入口），不在本类另写一份。</p>
     *
     * @param actionJson action_json 文本
     *
     * @return 可直接展示的动作文本（取不到返回空串）
     */
    private String planActionText(String actionJson) {
        String text = ActionTexts.unwrap(actionText(actionJson, "action"));
        if (text == null || text.isBlank()) {
            text = ActionTexts.unwrap(actionText(actionJson, "actionDetail"));
        }
        return text == null ? "" : text;
    }

    /**
     * 时间范围判断。
     *
     * @param t 时间
     *
     * @param start 起始（可空）
     *
     * @param end 结束（可空）
     *
     * @return 是否在范围内
     */
    private boolean inRange(LocalDateTime t, LocalDateTime start, LocalDateTime end) {
        if (t == null) return true;
        return (start == null || !t.isBefore(start)) && (end == null || !t.isAfter(end));
    }

    /**
     * 解析日期范围。
     *
     * @param raw 原始日期（yyyy-MM-dd）
     *
     * @param isStart 是否为起始
     *
     * @return 时间（可空）
     */
    private LocalDateTime parseDate(String raw, boolean isStart) {
        if (raw == null || raw.isBlank()) return null;
        try {
            java.time.LocalDate d = java.time.LocalDate.parse(raw.trim());
            return isStart ? d.atStartOfDay() : d.atStartOfDay().plusDays(1).minusNanos(1);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 校验项目归属当前用户。
     *
     * @param projectId 项目 ID
     */
    private void requireProject(Long projectId) {
        Long userId = currentUserProvider.currentUserId();
        if (projectId == null || userId == null || !projectRepository.existsForUser(projectId, userId)) {
            throw new BizException(404, "项目不存在或无权访问");
        }
    }

    /**
     * 取值辅助。
     */
    private String str(Object v) {
        return v == null ? null : String.valueOf(v);
    }

    /**
     * Long 取值辅助。
     */
    private Long asLong(Object v) {
        if (v == null) return null;
        try {
            return Long.parseLong(String.valueOf(v));
        } catch (Exception e) {
            return null;
        }
    }
}

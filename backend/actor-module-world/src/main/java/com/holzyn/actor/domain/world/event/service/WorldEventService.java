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

package com.holzyn.actor.domain.world.event.service;

import com.holzyn.actor.domain.world.config.WorldLoopProperties;
import com.holzyn.actor.domain.world.entity.ActorEvent;
import com.holzyn.actor.domain.world.entity.ActorEventArchive;
import com.holzyn.actor.domain.world.repository.ActorEventArchiveRepository;
import com.holzyn.actor.domain.world.repository.ActorEventRepository;
import com.holzyn.actor.domain.world.service.TimelineService;
import com.holzyn.actor.domain.world.service.WorldClockService;
import com.holzyn.actor.shared.dto.world.WorldEventCommand;
import com.holzyn.actor.shared.dto.world.WorldEventQuery;
import com.holzyn.actor.shared.dto.world.WorldEventView;
import com.holzyn.actor.shared.port.world.WorldEventPublishPort;
import com.holzyn.actor.shared.port.world.WorldEventQueryPort;
import com.holzyn.actor.shared.port.world.WorldEventListener;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import com.holzyn.actor.domain.world.event.ActorEventFields;
import com.holzyn.actor.domain.world.event.WorldEventSseHub;
import com.holzyn.actor.domain.world.event.WorldEventWsHub;

/**
 * 世界事件总线实现（剩余次批：从 {@code agent.event.WorldEventBusImpl} 整域迁入世界域）。
 *
 * <p>职责（原样保留，行为零变化）：<ul>
 * <li><b>publish</b>：统一落 {@code actor_event}（project_id+source_key 幂等去重）→
 * 滚动保护（每项目最近 {@code events-max-per-project} 条，超限先归档再删除）→
 * 广播（前端 SSE + 引擎 WS 预留 + 订阅者）；</li>
 * <li><b>query</b>：按项目 + 类别/来源/地点/角色 ref（可见性过滤 global/location/private）+
 * 游戏时间窗过滤——感知/时间线/前端/引擎共用同一口径；</li>
 * <li><b>subscribe</b>：订阅者登记（旁路消费，异常隔离）。</li></ul></p>
 *
 * <p><b>为什么搬进世界域</b>：{@code actor_event} 是本构件的表（§8.1.4 单一写入口），
 * 事件总线的落库、滚动、归档、因果链推导全部围绕这张表；留在 legacy 意味着「世界表的写入口
 * 住在别的模块里」，而 agent 侧只剩一个纯翻译门面（{@code WorldEventBus}）。搬完之后
 * legacy 对 {@code domain.world.*} 的编译依赖从这条链上消失，插件也可独立装配。</p>
 *
 * <p><b>为什么订阅方不再由本类 {@code @Lazy} 字段直连</b>：原实现为破
 * {@code worldEventBus → cognitiveAttentionService → … → worldEventBus} 的 Bean 环，
 * 用两个 {@code @Lazy} 字段直连成长/演化的两个服务。搬进世界域后这条环会变成
 * 「世界构件反向依赖 legacy」，因此改为<b>订阅者自注册</b>：注意力与意外判定实现
 * {@link WorldEventListener}，在各自 {@code @PostConstruct} 里调
 * {@link #subscribe}——方向反转成「消费方依赖契约」，环消失且不再需要 {@code @Lazy}。</p>
 *
 * <p><b>事务语义</b>：{@code publish} 需要与滚动清理/归档同事务（否则「删了没归档」会丢数据），
 * 因此本类带 {@code @Transactional}；端口契约要求的「实现不自行开事务」指的是<b>不得在调用方
 * 事务之外另起长事务</b>（§5.4 T2），本方法只做短事务内的行级读写，不跨任何 AI 调用。
 * 订阅者回调在事务内同步执行，但订阅方自己负责把耗时/AI 工作切到异步线程（注意力与意外判定
 * 都是这么做的）。</p>
 *
 * <p><b>Bean 名为什么显式写成 {@code worldEventBusService}</b>：legacy 会话域还有一个同简单名的
 * {@code com.holzyn.actor.domain.conversation.service.WorldEventService}（事件注入服务），
 * 两个 {@code @Service} 的默认 Bean 名都是 {@code worldEventService}，Spring 组件扫描会直接
 * 抛 {@code ConflictingBeanDefinitionException}——编译与单测都不会发现，只有
 * {@code ApplicationContextSmokeTest} 会。显式命名只改装配标识，不改类名/构造器/行为。</p>
 */
@Slf4j
@Service("worldEventBusService")
@RequiredArgsConstructor
public class WorldEventService implements WorldEventPublishPort, WorldEventQueryPort {

    /** 查询默认条数上限 */
    private static final int DEFAULT_QUERY_LIMIT = 100;

    /** 查询条数上限（防单次拉爆） */
    private static final int MAX_QUERY_LIMIT = 500;

    /** 单次滚动清理条数上限（防大事务） */
    private static final int MAX_RETENTION_DELETE_PER_RUN = 1000;

    /** 滚动保护开事务的最大尝试次数（瞬时连接不可用会自己恢复，重试比跳过划算） */
    private static final int RETENTION_MAX_ATTEMPTS = 3;

    /** 滚动保护重试的退避基数（毫秒；第 n 次等待 n × 基数） */
    private static final long RETENTION_RETRY_BACKOFF_MS = 120L;

    /** 因果链缺省最大深度（V1.2 I6：depth ≤ 6；配置项 holzyn.actor.world-loop.causal.max-depth 可覆盖） */
    private static final int DEFAULT_MAX_CAUSAL_DEPTH = 6;

    /** 世界事件仓储（本构件唯一写入口） */
    private final ActorEventRepository eventRepository;

    /** 世界时钟（事件时刻缺省解析） */
    private final WorldClockService worldClockService;

    /** 前端 SSE 广播中心 */
    private final WorldEventSseHub sseHub;

    /** 引擎 WS 预留通道 */
    private final WorldEventWsHub wsHub;

    /**
     * 时间线服务提供者（手动事件入口；装配期不取值）。
     *
     * <p>{@code TimelineService} 的构造链绕回本服务（{@code TimelineService → DialoguePort →
     * ConversationService → … → WorldEventPublishPort}），装配期取值会把这条链拉直成硬环。
     * 手动事件只在用户点「追加事件」时才需要时间线，运行期取一次即可。</p>
     */
    private final org.springframework.beans.factory.ObjectProvider<TimelineService> timelineServiceProvider;

    /**
     * 订阅者发现器（装配期不解析，发布时按类型取全部 {@link WorldEventListener} Bean）。
     *
     * <p><b>为什么除了显式 {@code subscribe} 还要自动发现</b>：显式注册要求订阅方持有本服务的
     * 端口引用并在 {@code @PostConstruct} 里调一次；legacy 里两个「事件钩子」（注意力评估、
     * 意外判定）是<b>字段注入</b>风格、没有构造器可加端口，硬加就是给冻结库添一条
     * {@code @Autowired} 违规。按类型发现让「实现接口」本身成为订阅动作，零注册代码。</p>
     *
     * <p><b>为什么不会双发</b>：广播前用 {@link java.util.LinkedHashSet} 合并
     * 「显式注册列表 + 发现的 Bean」，Spring 单例是同一实例，去重后每个订阅者只回调一次。</p>
     */
    private final org.springframework.beans.factory.ObjectProvider<WorldEventListener> listenerProvider;

    /**
 * 模拟账本（世界事件双写；施工图 §6.3）。
     *
     * <p><b>为什么是构造依赖而不是 {@code @Autowired(required=false)} 字段</b>：本类构造点只有
     * 一个（本构件的 {@code WorldEventServiceTest}），AGENTS §8.1.2 的判定顺序是「构造点 ≤ 2 个
     * → 改构造器注入」；而字段注入会被 ArchUnit R03 记成<b>新增</b>违规，冻结库只减不增。
     * 账本实现（{@code EventJournalService}）是 world 的常驻 {@code @Service}，开关在实现内部判，
     * 所以这里不存在「可能没有实现」的装配形态。</p>
     */
    private final com.holzyn.actor.shared.kernel.EventJournal eventJournal;

    /**
     * 世界时间只读契约（账本行的 {@code game_second} 唯一来源）。
     *
     * <p><b>为什么不用本类已有的 {@code worldClockService} 自算</b>：契约 §8.1.10 要求
     * 「读时间只经 {@code SimClock}」。本类虽然在 world 内部（有权用 {@code WorldClockService}），
     * 但 {@code gameHour × 3600} 是小时截断，账本按秒回放会出现「同一游戏小时内的多条事实
     * 时间戳完全相同」，回放顺序只能靠 id 兜底。秒级权威列在 {@code SimClock} 上，就用它。</p>
     */
    private final com.holzyn.actor.shared.kernel.SimClock simClock;

    /**
     * 事务管理器（滚动淘汰单独开事务用）。
     *
     * <p><b>为什么淘汰必须另开事务</b>：淘汰会删行。它原先跑在「发布事件」的同一个事务里，
     * 一旦删除命中 0 行（两个发布线程同时判定同一批最旧事件、其中一个已经删掉了），
     * Hibernate 在提交时抛 {@code Unexpected row count (expected row count 1 but was 0)}，
     * <b>把本次事件写入一起回滚</b>——实跑里表现为「关系变迁事件发布失败」，50 分钟丢掉约 300 条
     * {@code kind=relation} 事件。淘汰是维护动作，失败只该让它自己回滚。</p>
     *
     * <p>{@code ObjectProvider} 而不是直接注入：单元测试直接 {@code new} 本类（构造点 3 个），
     * 取不到事务管理器时退化为「就地淘汰」，行为与既有断言一致。</p>
     */
    private final org.springframework.beans.factory.ObjectProvider<org.springframework.transaction.PlatformTransactionManager>
            transactionManagerProvider;

    /** 滚动淘汰互斥（同一时刻只允许一轮淘汰，避免两轮抢同一批最旧事件）。 */
    private final java.util.concurrent.locks.ReentrantLock retentionLock =
            new java.util.concurrent.locks.ReentrantLock();

    /** 订阅者集合（旁路消费，并发安全） */
    private final List<WorldEventListener> subscribers = new CopyOnWriteArrayList<>();

    /** 事件发布总开关（默认 true；false=回到 前行为） */
    @Value("${holzyn.actor.agent.events-enabled:true}")
    private boolean eventsEnabled;

    /** 每项目事件保留上限（默认 5000；0=不限制） */
    @Value("${holzyn.actor.agent.events-max-per-project:5000}")
    private int eventsMaxPerProject;

    /**
     * 世界闭环配置：只用于读取因果链最大深度。
     * <p>字段注入保持既有构造器签名不变（AGENTS §8.1.2）；未装配时回退常量 6。</p>
     */
    @Autowired(required = false)
    private WorldLoopProperties worldLoopProperties;

    /**
     * 事件冷存储（滚动淘汰前把最旧事件搬进 {@code actor_event_archive}）。
     * <p>字段注入保持既有构造器签名不变（AGENTS §8.1.2）；未装配时退化为「只删不归档」并 WARN，
     * 不阻断发布主流程。</p>
     */
    @Autowired(required = false)
    private ActorEventArchiveRepository eventArchiveRepository;

    /** JSON 序列化（把手动事件的界面视图 Map 变成契约允许的文本）。 */
    private static final ObjectMapper MAPPER = new ObjectMapper();

    // ==================== 写侧（WorldEventPublishPort） ====================

    @Override
    @Transactional
    public WorldEventView publish(Long userId, long projectId, WorldEventCommand command) {
        ActorEvent event = publishEvent(userId, projectId, command);
        return event == null ? null : event.toView();
    }

    @Override
    public void subscribe(WorldEventListener listener) {
        if (listener != null && !subscribers.contains(listener)) {
            subscribers.add(listener);
        }
    }

    @Override
    public String appendManualEventJson(long userId, long projectId, String kind, String title,
                                        String content, Long characterId) {
        TimelineService timelineService = timelineServiceProvider.getIfAvailable();
        if (timelineService == null) {
            throw new IllegalStateException("时间线服务未装配，手动事件不可用");
        }
        // 复用 TimelineService 的既有口径：kind 白名单归一、title 截断、发布开关关闭时直写兜底，
        // 以及 characterName 这类展示字段——沙盘不重写其中任何一条。
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("kind", kind);
        body.put("title", title);
        body.put("content", content);
        body.put("characterId", characterId);
        return MAPPER.writeValueAsString(timelineService.createEvent(projectId, body));
    }

    // ==================== 读侧（WorldEventQueryPort） ====================

    @Override
    @Transactional(readOnly = true)
    public List<WorldEventView> query(long projectId, WorldEventQuery query) {
        WorldEventQuery q = query == null ? WorldEventQuery.recent(DEFAULT_QUERY_LIMIT) : query;
        int limit = q.limit() > 0 ? Math.min(q.limit(), MAX_QUERY_LIMIT) : DEFAULT_QUERY_LIMIT;
        return eventRepository.findByProjectIdOrderByIdDesc(projectId).stream()
                .filter(e -> matchKind(e, q.kind()))
                .filter(e -> matchSource(e, q.source()))
                .filter(e -> matchCharacter(e, q))
                .filter(e -> matchLocation(e, q))
                .filter(e -> matchGameHour(e, q.fromGameHour(), q.toGameHour()))
                .limit(limit)
                .map(ActorEvent::toView)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<WorldEventView> recentAcrossProjects(int limit) {
        // 仓储只提供固定 50 条窗口（调试事件流的补发量就是 50）：契约不承诺更大的跨项目扫描，
        // 因为那会随项目数线性变慢，而唯一的消费方只需要「页面一开有内容」。
        int capped = limit > 0 ? Math.min(limit, 50) : 50;
        return eventRepository.findTop50ByOrderByIdDesc().stream()
                .limit(capped)
                .map(ActorEvent::toView)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public WorldEventView bySourceKey(long projectId, String sourceKey) {
        if (sourceKey == null || sourceKey.isBlank()) {
            return null;
        }
        return eventRepository.findTopByProjectIdAndSourceKey(projectId, sourceKey)
                .map(ActorEvent::toView)
                .orElse(null);
    }

    @Override
    @Transactional(readOnly = true)
    public List<WorldEventView> byCharacterRef(long projectId, long characterId, String characterRef) {
        return eventRepository.findByProjectIdAndCharacterRef(projectId, characterId, characterRef).stream()
                .map(ActorEvent::toView)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public long countByCharacterRef(long projectId, long characterId, String characterRef) {
        return eventRepository.countByProjectIdAndCharacterRef(projectId, characterId, characterRef);
    }

    @Override
    @Transactional(readOnly = true)
    public List<WorldEventView> search(long projectId, String keyword, int limit) {
        if (keyword == null || keyword.isBlank()) {
            return List.of();
        }
        int capped = limit > 0 ? Math.min(limit, MAX_QUERY_LIMIT) : DEFAULT_QUERY_LIMIT;
        return eventRepository.searchByKeyword(projectId, keyword.trim(),
                        org.springframework.data.domain.PageRequest.of(0, capped)).stream()
                .map(ActorEvent::toView)
                .toList();
    }

    // ==================== 发布实现 ====================
    /**
     * 发布一条世界事件（落库 + 滚动保护 + 广播），返回落库后的实体。
     *
     * @param userId 归属用户 ID（可为 {@code null}，仅透传）
     *
     * @param projectId 项目 ID
     *
     * @param command 事件内容
     *
     * @return 已发布（或幂等命中）的事件实体；开关关闭/入参非法返回 {@code null}
     */
    protected ActorEvent publishEvent(Long userId, long projectId, WorldEventCommand command) {
        if (!eventsEnabled) {
            log.debug("[事件总线] 发布开关关闭（events-enabled=false），跳过：project={} kind={}",
                    projectId, command == null ? null : command.kind());
            return null;
        }
        if (command == null) {
            return null;
        }
        // ① 幂等：project_id + source_key 已存在 → 返回已有事件，不重复发布（同事务校验）
        String sourceKey = command.sourceKey();
        if (sourceKey != null && !sourceKey.isBlank()) {
            Optional<ActorEvent> existing = eventRepository.findTopByProjectIdAndSourceKey(projectId, sourceKey);
            if (existing.isPresent()) {
                log.debug("[事件总线] 幂等命中，跳过重复发布：project={} sourceKey={}", projectId, sourceKey);
                return existing.get();
            }
        }

        // ② 组装并落库
        ActorEvent event = new ActorEvent();
        event.setProjectId(projectId);
        event.setKind(normalizeKind(command.kind()));
        event.setSource(normalizeSource(command.source()));
        event.setCharacterId(command.characterId());
        event.setCharacterIds(joinRefs(command.characterRefs(), command.characterId()));
        event.setSceneId(command.sceneId());
        event.setEvolutionId(command.evolutionId());
        event.setLocationId(command.locationId());
        event.setLocationName(truncate(command.locationName(), 100));
        event.setVisibility(normalizeVisibility(command.visibility()));
        event.setTitle(truncate(command.title(), 200));
        event.setContent(command.content());
        event.setPayloadJson(command.payloadJson());
        event.setImportance(normalizeImportance(command.importance()));
        event.setGameHour(resolveGameHour(projectId, command.gameHour()));
        // 事件时刻（秒级）：与 game_hour 一并落库。时间线/直播/编年史若各自按真实时刻回推，
        // 同一个事件会在不同页面显示成不同时刻，且排序会随查询时刻抖动——落库才是唯一事实。
        event.setGameSecond(resolveGameSecond(projectId, command.gameHour()));
        // P0-03 决策源可追溯：行动事件透传决策来源（白名单校验由调用方完成，见 WorldEventCommand）
        event.setDecisionSource(truncate(command.decisionSource(), 32));
        event.setSourceKey(truncate(sourceKey, 100));
        // 因果链（V1.2）：根事件 depth=0、correlation 由落库后的自身 id 回填；
        // 子事件从父事件继承 correlation 并 depth+1。
        applyCausality(projectId, event, command);
        event.setCreatedAt(LocalDateTime.now());
        event.setUpdatedAt(LocalDateTime.now());
        event = eventRepository.save(event);
        // 根事件的自引用 correlation：IDENTITY 主键要在 insert 后才知道，故落库后用自身 id 回填
        // （事件不变量 I1 只允许 updated_at 例外，本次回填同一事务、不改变事件语义）。
        if (event != null && event.getCorrelationId() == null && event.getId() != null) {
            event.setCorrelationId(String.valueOf(event.getId()));
            event = eventRepository.save(event);
        }

        // ③ 账本双写：与业务同事务的追加式事实行（一次事实一行；幂等分支已在 ① 返回）
        appendJournal(event);

        // ④ 滚动保护：每项目事件数超限清理最旧（路线图风险表「每项目最近 5000 条」保护）
        enforceRetention(projectId);

        // ⑤ 广播（SSE + WS 预留 + 订阅者）
        broadcast(event);
        return event;
    }

    // ==================== 账本双写 ====================

    /**
     * 把已落库的世界事件追加进账本（同事务；一次事实一行）。
     *
     * <p><b>为什么在 {@code enforceRetention} 之前</b>：滚动保护会物理删除超限的旧事件行，
     * 而账本是「事实的线性序列」——它记录的是「这条事件发生过」，不随后续淘汰而消失。
     * 顺序反过来（先删再记）也不会错，但「先记账、再动数据」是更安全的写法。</p>
     *
     * <p><b>为什么这里还套一层 try/catch，明明 {@code append} 承诺不抛</b>：账本实现是
     * world 自己的类，但调用的是一条<b>契约</b>。契约的失败策略不该由调用方假设——
     * 一次账本故障把「世界事件发布」整体打断，代价远大于少一行账（§4.4 fail-open）。</p>
     *
     * @param event 已落库事件（{@code id} 必然已回填）
     */
    private void appendJournal(ActorEvent event) {
        if (event == null || event.getId() == null) {
            return;
        }
        try {
            eventJournal.append(new com.holzyn.actor.shared.kernel.JournalEntry(
                    event.getProjectId() == null ? 0L : event.getProjectId(),
                    journalGameSecond(event),
                    com.holzyn.actor.shared.kernel.EventJournal.SOURCE_WORLD,
                    event.getKind() == null ? "event" : event.getKind(),
                    journalAggregateRef(event),
                    event.getCorrelationId(),
                    journalPayload(event),
                    String.valueOf(event.getId()),
                    "W:" + event.getId()));
        } catch (RuntimeException e) {
            log.warn("[事件总线] 账本追加失败（不影响事件发布）：event={} : {}", event.getId(), e.toString());
        }
    }

    /**
     * 账本行的世界时刻（游戏秒）。
     *
     * <p><b>为什么失败时回退 {@code gameHour × 3600}</b>：{@code SimClock} 在「世界没有时钟行」时
     * 按设计抛异常（§8.1.10 不允许静默返回 0）。而账本行是观测事实，少一行比写一个错时刻更糟——
     * 回退值来自事件自己的 {@code game_hour} 列，与 {@code actor_event} 完全同源，
     * 因此账本与事件表在那个世界仍然一致（只是精度到小时）。</p>
     *
     * @param event 已落库事件
     *
     * @return 游戏秒（读不到时钟时为小时级回退，再读不到为 0）
     */
    private long journalGameSecond(ActorEvent event) {
        Long projectId = event.getProjectId();
        if (projectId != null) {
            try {
                return simClock.gameSecond(projectId);
            } catch (RuntimeException e) {
                log.debug("[事件总线] 账本时刻读时钟失败，按事件 game_hour 回退：project={} : {}",
                        projectId, e.getMessage());
            }
        }
        Long gameHour = event.getGameHour();
        return gameHour == null ? 0L : gameHour * 3600L;
    }

    /**
     * 账本行的聚合引用（{@code npc:12}；没有主角色时为 {@code null}）。
     *
     * @param event 已落库事件
     *
     * @return 聚合引用
     */
    private static String journalAggregateRef(ActorEvent event) {
        return event.getCharacterId() == null ? null
                : com.holzyn.actor.shared.util.NpcRefs.of(event.getCharacterId());
    }

    /**
     * 账本行的载荷（裁剪字段，不存整行）。
     *
     * <p><b>为什么只存这七个字段</b>：账本要能回答「那一刻发生了什么」，而 {@code content} 里可能
     * 有角色对话摘要。整行搬运会把 {@code payload_json}（AI 载荷）、地点坐标这类与事实无关的
     * 调试信息一起写进长期存储；{@code content} 截断到 500 字既保留可读性，又避免单行撑爆账本
     * （施工图 §6.7 的信息面约束）。</p>
     *
     * @param event 已落库事件
     *
     * @return 载荷 JSON 文本
     */
    private String journalPayload(ActorEvent event) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("id", event.getId());
        payload.put("kind", event.getKind());
        payload.put("source", event.getSource());
        payload.put("title", event.getTitle());
        payload.put("content", truncate(event.getContent(), 500));
        payload.put("importance", event.getImportance());
        payload.put("characterIds", event.getCharacterIds());
        return MAPPER.writeValueAsString(payload);
    }

    // ==================== 广播 ====================

    /**
     * 广播：前端 SSE（项目级）+ 引擎 WS 预留 + 订阅者（异常隔离，不影响落库）。
     *
     * @param event 已落库事件
     */
    private void broadcast(ActorEvent event) {
        WorldEventView view = event.toView();
        try {
            Map<String, Object> payload = com.holzyn.actor.shared.util.WorldEventMaps.toMap(view, worldClockService);
            sseHub.broadcast(event.getProjectId(), payload);
        } catch (Exception e) {
            log.warn("[事件总线] SSE 广播失败：event={} : {}", event.getId(), e.getMessage());
        }
        try {
            wsHub.publishWorldEvent(view);
        } catch (Exception e) {
            log.warn("[事件总线] WS 预留推送失败：event={} : {}", event.getId(), e.getMessage());
        }
        for (WorldEventListener sub : listeners()) {
            try {
                sub.onEvent(view);
            } catch (Exception ignored) {
                // 订阅者异常不影响主广播
            }
        }
    }

    /**
     * 本次广播的订阅者集合：显式注册列表 ∪ 按类型发现的 Bean（同一实例去重）。
     *
     * @return 订阅者集合（顺序稳定：先注册、后发现）
     */
    private java.util.Set<WorldEventListener> listeners() {
        java.util.Set<WorldEventListener> targets = new java.util.LinkedHashSet<>(subscribers);
        try {
            listenerProvider.orderedStream().forEach(targets::add);
        } catch (Exception e) {
            // 发现失败不阻断主广播：显式注册的订阅者仍然要收到
            log.debug("[事件总线] 订阅者发现失败（仅用显式注册）：{}", e.getMessage());
        }
        return targets;
    }

    // ==================== 过滤与归一（静态纯逻辑，可单测） ====================

    /**
     * 类别过滤。
     *
     * @param e 事件实体
     *
     * @param kind 类别（可空=不过滤）
     *
     * @return true=命中
     */
    static boolean matchKind(ActorEvent e, String kind) {
        if (kind == null || kind.isBlank()) {
            return true;
        }
        return normalizeKind(e.getKind()).equals(normalizeKind(kind));
    }

    /**
     * 来源过滤。
     *
     * @param e 事件实体
     *
     * @param source 来源（可空=不过滤）
     *
     * @return true=命中
     */
    static boolean matchSource(ActorEvent e, String source) {
        if (source == null || source.isBlank()) {
            return true;
        }
        return normalizeSource(e.getSource()).equals(normalizeSource(source));
    }

    /**
     * 地点过滤：<ul>
     * <li>角色视角查询（带 characterRef）时，locationId 仅作为「location 可见性在场匹配」的输入
     * （在 {@link #matchCharacter} 内处理），不做严格过滤——global/private 事件不受地点限制；</li>
     * <li>无角色视角时，locationId 为严格过滤：仅命中同地点事件（locationId 为 null 的事件视为不可定位，不命中）。</li></ul>
     *
     * @param e 事件实体
     *
     * @param q 查询条件
     *
     * @return true=命中
     */
    static boolean matchLocation(ActorEvent e, WorldEventQuery q) {
        if (q == null || q.locationId() == null) {
            return true;
        }
        if (q.characterRef() != null && !q.characterRef().isBlank()) {
            return true; // 角色视角：location 匹配交给 matchCharacter
        }
        return e.getLocationId() != null && e.getLocationId().equals(q.locationId());
    }

    /**
     * 角色视角可见性过滤：
     * 不传 characterRef 全部可见；global 全可见；private 仅当事人；location 对当事人或（带 locationId 时）同地点在场者可见。
     *
     * @param e 事件实体
     *
     * @param q 查询条件
     *
     * @return true=命中
     */
    static boolean matchCharacter(ActorEvent e, WorldEventQuery q) {
        if (q == null || q.characterRef() == null || q.characterRef().isBlank()) {
            return true;
        }
        String vis = normalizeVisibility(e.getVisibility());
        if ("global".equals(vis)) {
            return true;
        }
        boolean participant = e.getCharacterIds() != null && containsRef(e.getCharacterIds(), q.characterRef());
        if ("private".equals(vis)) {
            return participant;
        }
        // location：当事人 或 同地点在场者
        if (participant) {
            return true;
        }
        return q.locationId() != null && e.getLocationId() != null && e.getLocationId().equals(q.locationId());
    }

    /**
     * 游戏时间窗过滤（时间线/事件统一 game_hour 口径）。
     *
     * @param e 事件实体
     *
     * @param fromGameHour 起始小时（可空）
     *
     * @param toGameHour 结束小时（可空）
     *
     * @return true=命中
     */
    static boolean matchGameHour(ActorEvent e, Long fromGameHour, Long toGameHour) {
        if (e.getGameHour() == null) {
            return true;
        }
        if (fromGameHour != null && e.getGameHour() < fromGameHour) {
            return false;
        }
        return toGameHour == null || e.getGameHour() <= toGameHour;
    }

    /**
     * kind 归一化：空白/非法回退 event（口径见 {@link ActorEventFields}）。
     *
     * @param kind 原始类别
     *
     * @return 归一后的类别
     */
    public static String normalizeKind(String kind) {
        return ActorEventFields.normalizeKind(kind);
    }

    /**
     * source 归一化：空白/非法回退 manual（口径见 {@link ActorEventFields}）。
     *
     * @param source 原始来源
     *
     * @return 归一后的来源
     */
    public static String normalizeSource(String source) {
        return ActorEventFields.normalizeSource(source);
    }

    /**
     * visibility 归一化：空白/非法回退 location（缺省）。
     *
     * @param visibility 原始可见性
     *
     * @return 归一后的可见性
     */
    public static String normalizeVisibility(String visibility) {
        return ActorEventFields.normalizeVisibility(visibility);
    }

    /**
     * 事件重要度归一化：非法/空回退 3；越界钳制到 1~5。
     *
     * @param importance 原始重要度
     *
     * @return 归一后的重要度
     */
    static Integer normalizeImportance(Integer importance) {
        return ActorEventFields.normalizeImportance(importance);
    }

    /**
     * 参与角色 ref 拼接：characterRefs + characterId（special:{id}）去重合并，逗号分隔写入 character_ids。
     *
     * @param refs 参与角色 ref 列表
     *
     * @param characterId 主角色 ID
     *
     * @return 逗号分隔串；空返回 {@code null}
     */
    public static String joinRefs(List<String> refs, Long characterId) {
        List<String> all = new ArrayList<>();
        if (refs != null) {
            for (String r : refs) {
                if (r != null && !r.isBlank() && !all.contains(r.trim())) {
                    all.add(r.trim());
                }
            }
        }
        if (characterId != null) {
            String single = com.holzyn.actor.shared.util.NpcRefs.of(characterId);
            if (!all.contains(single)) {
                all.add(single);
            }
        }
        return all.isEmpty() ? null : String.join(",", all);
    }

    /**
     * character_ids 文本是否包含指定 ref。
     *
     * @param characterIds 逗号分隔串
     *
     * @param ref 目标 ref
     *
     * @return true=包含
     */
    static boolean containsRef(String characterIds, String ref) {
        if (characterIds == null || ref == null) {
            return false;
        }
        String target = ref.trim();
        for (String part : characterIds.split(",")) {
            if (part != null && part.trim().equals(target)) {
                return true;
            }
        }
        return false;
    }

    /**
 * 计算并写入因果字段（V1.2）。
     *
     * <p>根事件（无 causeEventId）：depth=0，correlation 由 publish 在落库后回填自身 id。</p>
     * <p>子事件：读父事件的 depth 与 correlation，深度 +1、链标识继承；父事件不存在时降级为根事件
     * 并 WARN（世界不能因为一条因果引用写错就停摆）。</p>
     *
     * @param projectId 项目/世界 ID
     *
     * @param event 待落库事件
     *
     * @param command 发布命令
     */
    private void applyCausality(Long projectId, ActorEvent event, WorldEventCommand command) {
        Long causeId = command.causeEventId();
        Long resolvedCauseId = null;
        int depth = 0;
        String correlation = null;
        if (causeId != null) {
            ActorEvent parent = eventRepository.findById(causeId).orElse(null);
            if (parent != null && (parent.getProjectId() == null || parent.getProjectId().equals(projectId))) {
                resolvedCauseId = causeId;
                int parentDepth = parent.getDepth() == null ? 0 : parent.getDepth();
                depth = parentDepth + 1;
                if (parent.getCorrelationId() != null) {
                    correlation = parent.getCorrelationId();
                } else if (parent.getId() != null) {
                    correlation = String.valueOf(parent.getId());
                }
            } else {
                log.warn("[事件总线] 父事件不存在，降级为根事件：project={} causeEventId={}", projectId, causeId);
            }
        }
        int maxDepth = maxCausalDepth();
        if (depth > maxDepth) {
            log.warn("[事件总线] 因果链超深，钳制到 {}：project={} 原始 depth={}", maxDepth, projectId, depth);
            depth = maxDepth;
        }
        // 父事件缺失时不保留悬空引用（前端按 cause_event_id 展开，悬空会画出一根断链）
        event.setCauseEventId(resolvedCauseId);
        event.setCorrelationId(truncate(correlation, 40));
        event.setDepth(depth);
    }

    /**
     * 当前允许的最大因果深度（配置缺失时回退 6）。
     *
     * @return 最大深度（≥1）
     */
    private int maxCausalDepth() {
        if (worldLoopProperties != null && worldLoopProperties.getCausal() != null) {
            return Math.max(1, worldLoopProperties.getCausal().getMaxDepth());
        }
        return DEFAULT_MAX_CAUSAL_DEPTH;
    }

    /**
     * 游戏时刻解析：显式 gameHour 优先，缺省从世界时钟解析（统一时间口径）。
     * <p>缺省回退<b>引擎推进位置</b>（currentEngineGameHour=last_game_hour）而非实时流动时钟
     * （currentGameHour）——流动时钟按速率×真实流逝插值，引擎停止/慢速时远超模拟位置
     * （24h 压测实证事件时刻被推到 87 游戏天），经决策链流入 actor_state 造成状态冻结；
     * 引擎不可读时再回退流动时钟（最后手段，仅时间戳展示场景）。</p>
     *
     * @param projectId 项目 ID
     *
     * @param gameHour 显式游戏小时（可空）
     *
     * @return 事件游戏小时（可空）
     */
    private Long resolveGameHour(Long projectId, Long gameHour) {
        if (gameHour != null) {
            return gameHour;
        }
        Long engine = worldClockService.currentEngineGameHour(projectId);
        if (engine != null) {
            return engine;
        }
        return worldClockService.currentGameHour(projectId);
    }

    /**
     * 事件时刻解析（秒级）：显式 gameHour 优先（对齐为整点），缺省取引擎推进位置。
     *
     * <p><b>为什么要落秒</b>：{@code game_hour} 只有整点精度，时间线要显示到分就只能按真实时刻
     * 反推——而反推依赖「查询这一刻的时钟状态」，同一个事件在两次查询里会算出不同分钟
     * （实测同一节点先显示 12:43、后显示 12:30），翻页时还会看起来倒序。落库的秒是唯一事实。</p>
     *
     * @param projectId 项目 ID
     *
     * @param gameHour 显式游戏小时（可空；非空时表示调用方已确定时段，按整点对齐不猜分钟）
     *
     * @return 事件游戏秒（可空）
     */
    private Long resolveGameSecond(Long projectId, Long gameHour) {
        if (gameHour != null) {
            return gameHour * 3600L;
        }
        Long second = worldClockService.currentEngineGameSecond(projectId);
        if (second != null) {
            return second;
        }
        Long hour = resolveGameHour(projectId, null);
        return hour == null ? null : hour * 3600L;
    }

    /**
     * 滚动保护：每项目事件数超限时<b>先归档再清理</b>最旧（P1-7）。
     *
     * <p><b>为什么先归档</b>：二日实跑里 {@code actor_event} 全程恒为 5000——每来一条新事件
     * 就把最旧的一条物理删掉，叙事原料（编年史提炼、时间线回放、角色经历）与审计证据
     * 两天就被冲刷一遍。热表继续按上限滚动（查询快），但被淘汰的行逐行搬进冷表
     * {@code actor_event_archive}（同事务，{@code event_id}/{@code game_day} 可回捞）。</p>
     *
     * <p><b>失败即不删</b>：归档写失败时本轮放弃删除并 WARN——宁可热表胀一轮，
     * 也不让「存档失败」变成「数据消失」。</p>
     *
     * @param projectId 项目 ID
     */
    private void enforceRetention(Long projectId) {
        if (eventsMaxPerProject <= 0) {
            return;
        }
        // 同一时刻只允许一轮淘汰：两轮并发会选中同一批最旧事件，后到的删除命中 0 行。
        if (!retentionLock.tryLock()) {
            return;
        }
        try {
            org.springframework.transaction.PlatformTransactionManager tm =
                    transactionManagerProvider == null ? null : transactionManagerProvider.getIfAvailable();
            if (tm == null) {
                // 单测直造场景：没有事务管理器，就地淘汰（语义与既有断言一致）
                trimOverflow(projectId);
                return;
            }
            org.springframework.transaction.support.TransactionTemplate template =
                    new org.springframework.transaction.support.TransactionTemplate(tm);
            template.setPropagationBehavior(
                    org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
            // 独立事务的开销在「开事务」这一步：连接池被长时间占满时，H2/JPA 会瞬时抛
            // 「Could not open JPA EntityManager for transaction」。那不是数据问题，下一瞬就恢复了；
            // 但淘汰一旦被这一下打断，本轮就整个跳过，热表继续长（实测超限到 5,002 才被下一轮抓到）。
            // 因此这里做有限次退避重试，只对「开事务失败」这种瞬时错误有效，永久性错误照样放弃。
            Exception last = null;
            for (int attempt = 1; attempt <= RETENTION_MAX_ATTEMPTS; attempt++) {
                try {
                    template.executeWithoutResult(status -> trimOverflow(projectId));
                    return;
                } catch (Exception e) {
                    last = e;
                    if (attempt < RETENTION_MAX_ATTEMPTS) {
                        sleepQuietly(RETENTION_RETRY_BACKOFF_MS * attempt);
                    }
                }
            }
            throw last == null ? new IllegalStateException("滚动保护失败") : last;
        } catch (Exception e) {
            // 淘汰失败只回滚它自己：宁可热表胀一轮，也不能让维护动作带走已经写好的事件
            log.warn("[事件总线] 滚动保护跳过本轮（不影响事件写入）：project={} : {}", projectId, e.getMessage());
        } finally {
            retentionLock.unlock();
        }
    }

    /**
     * 退避等待（被中断时恢复中断位并立即返回：维护动作不该因为中断而卡住调用方）。
     *
     * @param millis 等待毫秒
     */
    private static void sleepQuietly(long millis) {
        if (millis <= 0) {
            return;
        }
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * 超限淘汰一轮（调用方已保证互斥与独立事务）。
     *
     * @param projectId 项目 ID
     */
    private void trimOverflow(Long projectId) {        long count = eventRepository.countByProjectId(projectId);
        if (count <= eventsMaxPerProject) {
            return;
        }
        long excess = count - eventsMaxPerProject;
        int toDelete = (int) Math.min(excess, MAX_RETENTION_DELETE_PER_RUN);
        if (toDelete <= 0) {
            return;
        }
        // 只取本轮真要删的那几条：全量正序会把整个热表读进内存，只为删掉最旧的 1 行
        List<ActorEvent> victims = eventRepository.findByProjectIdOrderByIdAsc(projectId,
                org.springframework.data.domain.PageRequest.of(0, toDelete));
        if (victims.isEmpty()) {
            return;
        }
        if (!archiveBeforeDelete(projectId, victims)) {
            log.warn("[事件总线] 归档失败，本轮不淘汰（宁可胀不丢）：project={} 待归档 {} 条",
                    projectId, victims.size());
            return;
        }
        eventRepository.deleteAll(victims);
        log.info("[事件总线] 滚动保护：project={} 超限 {} 条，归档并清理最旧 {} 条",
                projectId, excess, victims.size());
    }

    /**
     * 把待淘汰事件搬进冷表（同事务；空/未装配/异常返回 false=调用方不删除）。
     *
     * @param projectId 项目 ID
     *
     * @param victims 待淘汰事件（按时间升序）
     *
     * @return true=已全部归档（可以安全删除）
     */
    private boolean archiveBeforeDelete(Long projectId, List<ActorEvent> victims) {
        if (victims == null || victims.isEmpty()) {
            return true;
        }
        if (eventArchiveRepository == null) {
            log.warn("[事件总线] 未装配事件冷存储仓库，淘汰事件将不可回捞：project={} 条数={}",
                    projectId, victims.size());
            return true;
        }
        try {
            LocalDateTime now = LocalDateTime.now();
            Long currentDay = resolveGameDay(projectId);
            List<ActorEventArchive> rows = new ArrayList<>(victims.size());
            for (ActorEvent e : victims) {
                // 归档游戏日以「事件自己发生的日子」为准（game_hour 推导），未知才回退当前游戏日。
                // 用归档时刻统一打标会把十年前的事件记到今天，按游戏日回捞就散了。
                Long eventDay = e.getGameHour() == null ? currentDay
                        : Math.floorDiv(e.getGameHour() * 3600L, 86400L);
                ActorEventArchive row = ActorEventArchive.of(e, eventDay, now);
                if (row != null) {
                    rows.add(row);
                }
            }
            eventArchiveRepository.saveAll(rows);
            return true;
        } catch (Exception e) {
            log.warn("[事件总线] 事件归档写入失败（本轮不删除）：project={} 条数={} : {}",
                    projectId, victims.size(), e.getMessage());
            return false;
        }
    }

    /**
     * 归档时的游戏日（取引擎推进位置；读不到返回 null，不影响归档）。
     *
     * @param projectId 项目 ID
     *
     * @return 游戏日（可空）
     */
    private Long resolveGameDay(Long projectId) {
        try {
            Long gs = worldClockService.currentEngineGameSecond(projectId);
            return gs == null || gs <= 0 ? null : Math.floorDiv(gs, 86400L);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 字符串截断（标题/地点/幂等键字段长度约束；null/空白返回 null）。
     * <p>实现委托 {@link com.holzyn.actor.shared.util.Texts#truncate}，
     * 与导入/时间线路径共用同一份列宽口径（如 {@code ActorEventFields.TITLE_MAX=200}）。</p>
     *
     * @param s 原串
     *
     * @param max 最大长度
     *
     * @return 截断后的串
     */
    private String truncate(String s, int max) {
        return com.holzyn.actor.shared.util.Texts.truncate(s, max);
    }
}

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

package com.holzyn.actor.domain.world.journal.service;

import com.holzyn.actor.domain.world.journal.entity.ActorSimJournal;
import com.holzyn.actor.domain.world.journal.repository.ActorSimJournalRepository;
import com.holzyn.actor.shared.kernel.EventJournal;
import com.holzyn.actor.shared.kernel.JournalEntry;
import com.holzyn.actor.shared.kernel.JournalStats;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/**
 * 模拟账本实现（R4a-A3；施工图 §4.4 / §6.2 / §6.5）——{@code actor_sim_journal} 的<b>唯一写入口</b>。
 *
 * <p><b>它做什么</b>：两个来源（{@code WORLD} 世界事件 / {@code DOMAIN} 域事件旁路）往同一张表追加行，
 * 按时间窗回放，按真实时间保留，按单世界上限削峰。写入唯一入口是 {@link #append}——
 * 仓储没有别的写方法，别处也不许 {@code save}（AGENTS §8.1.4）。</p>
 *
 * <p><b>fail-open 的真实边界（务必读完再改）</b>：契约要求 {@code append} 不把异常抛给业务方。
 * 本实现做到了「吞异常 + 记 ERROR + 置降级位」，但有一条物理事实无法靠 try/catch 绕开：
 * 当 {@code append} 运行在<b>调用方的事务</b>里（世界事件就是这样），一次真正的 SQL 失败
 * 会把事务标记成 rollback-only，业务方的提交仍会在最后失败——JPA 不提供「部分回滚」。
 * 所以本实现的诚实口径是：</p>
 * <ul>
 * <li><b>写入前可判定的问题</b>（空去重键、超长载荷、开关关闭）→ 完全 fail-open，一行都不插；</li>
 * <li><b>无事务上下文</b>（域事件从裸调用发出）→ {@code save} 自开事务，失败被真正吞掉；</li>
 * <li><b>有事务上下文 + DB 层失败</b> → 仍吞异常并降级，但调用方事务会在提交时才报错。
 * 这是「同事务落账」的代价，不是实现缺陷——把它换成「账本单独提交」，回放就会读到
 * 业务没发生过的事实（这正是本契约存在的理由）。</li>
 * </ul>
 *
 * <p><b>为什么 {@code enabled} 默认 false</b>：默认开着会让所有存量世界的每条事件多一次 insert，
 * 而 R4a 还没有回放消费方——无收益成本。运维显式打开前应先确认 {@code V219} 已在世界库执行
 * （否则每条写入都降级，日志会刷 ERROR，这一点在 {@code /actuator/modules} 的
 * {@code journalStatus=DEGRADED} 上也看得见）。</p>
 *
 * <p><b>为什么开关读构造参数而不是字段</b>：字段注入会让「测试里 {@code new} 出来的实例」
 * 与「Spring 装配的实例」行为不同（字段默认 {@code false} → 测试里 append 静默 no-op，
 * 断言全绿却什么都没测），这是 A2 在调度器上踩过的同一个坑。</p>
 */
@Slf4j
@Service
public class EventJournalService implements EventJournal {

    /** 单次回放的硬上限（配置 {@code replay-max-rows} 之上再兜一层，防调用方传 {@code Integer.MAX_VALUE}）。 */
    private static final int REPLAY_HARD_LIMIT = 50_000;

    /** 载荷超限时保留的前缀字节数上限（截断后的 JSON 只用于取证，不参与解析）。 */
    private static final int TRUNCATED_PREFIX_BYTES = 4_096;

    /** 回放标记：线程内可见（回放只读账本行，不切全局只读，Q2-A）。 */
    private static final ThreadLocal<Boolean> REPLAYING = ThreadLocal.withInitial(() -> Boolean.FALSE);

    /** JSON 序列化（载荷超限时的截断信封；与 {@code WorldEventService} 同款静态 MAPPER 口径）。 */
    private static final tools.jackson.databind.ObjectMapper MAPPER =
            new tools.jackson.databind.ObjectMapper();

    /** 账本仓储（只读查询 + 保留删除）。 */
    private final ActorSimJournalRepository repository;

    /** 总开关（false=append 零开销返回）。 */
    private final boolean enabled;

    /** 保留天数（按真实时间；{@code <=0} 表示不限）。 */
    private final int retentionDays;

    /** 单世界行数上限（{@code <=0} 表示不限）。 */
    private final int maxRowsPerProject;

    /** 单行载荷字节上限（超限截断并 WARN）。 */
    private final int payloadMaxBytes;

    /** 回放条数上限（配置 {@code replay-max-rows}）。 */
    private final int replayMaxRows;

    /** 本进程吞掉的写入失败次数。 */
    private final AtomicLong failedAppends = new AtomicLong();

    /** 本进程是否已降级（一旦为 true 不再回落，直到重启——失败过就是失败过）。 */
    private volatile boolean degraded;

    /** 最近一次失败的真实时刻（运维看「还在报错吗」）。 */
    private volatile LocalDateTime lastFailureAt;

    /**
     * 构造器注入（R03：禁止字段注入）。
     *
     * @param repository 账本仓储
     *
     * @param enabled 总开关
     *
     * @param retentionDays 保留天数
     *
     * @param maxRowsPerProject 单世界行数上限
     *
     * @param payloadMaxBytes 载荷字节上限
     *
     * @param replayMaxRows 回放条数上限
     */
    public EventJournalService(ActorSimJournalRepository repository,
                               @Value("${holzyn.actor.journal.enabled:false}") boolean enabled,
                               @Value("${holzyn.actor.journal.retention-days:30}") int retentionDays,
                               @Value("${holzyn.actor.journal.max-rows-per-project:200000}") int maxRowsPerProject,
                               @Value("${holzyn.actor.journal.payload-max-bytes:32768}") int payloadMaxBytes,
                               @Value("${holzyn.actor.journal.replay-max-rows:5000}") int replayMaxRows) {
        this.repository = repository;
        this.enabled = enabled;
        this.retentionDays = retentionDays;
        this.maxRowsPerProject = maxRowsPerProject;
        this.payloadMaxBytes = payloadMaxBytes;
        this.replayMaxRows = replayMaxRows;
    }

    // ==================== 写 ====================

    /**
     * {@inheritDoc}
     *
     * <p><b>本方法不加 {@code @Transactional}</b>：它必须落在调用方的事务里（同事务落账）。
     * 加了注解就会「在没有事务时自己开一个」，于是世界事件那条路径的账本行与业务行分属两个事务，
     * 回滚时只回一半。</p>
     */
    @Override
    public void append(JournalEntry entry) {
        if (!enabled || entry == null) {
            return;
        }
        if (entry.dedupeKey() == null || entry.dedupeKey().isBlank()) {
            // 空键无法去重（库上是 not null），插进去只会得到一堆重复行；这是写入方 bug，属实打实的问题
            log.warn("[账本] 去重键为空，跳过落账：source={} type={} project={}",
                    entry.source(), entry.eventType(), entry.projectId());
            return;
        }
        try {
            repository.save(toEntity(entry));
        } catch (DataIntegrityViolationException duplicate) {
            // 命中 unique(project_id, dedupe_key)：幂等重发，不是故障（§6.1 去重键规则）
            if (isDuplicateKey(duplicate)) {
                log.debug("[账本] 去重命中，跳过重复落账：dedupe={}", entry.dedupeKey());
                return;
            }
            degrade(entry, duplicate);
        } catch (RuntimeException e) {
            degrade(entry, e);
        }
    }

    /**
     * 一次失败的处理：记 ERROR + 置降级位 + 计数，<b>不向业务方抛出</b>（见类注释的边界说明）。
     *
     * @param entry 写入失败的账本行
     *
     * @param e 失败原因
     */
    private void degrade(JournalEntry entry, RuntimeException e) {
        failedAppends.incrementAndGet();
        degraded = true;
        lastFailureAt = LocalDateTime.now();
        log.error("[账本] 追加失败（fail-open，业务继续）：source={} type={} project={} dedupe={} : {}",
                entry.source(), entry.eventType(), entry.projectId(), entry.dedupeKey(), e.toString());
    }

    /**
     * 是否为「去重键冲突」这一种完整性violation（其余完整性错误仍是真故障）。
     *
     * <p><b>为什么按约束名/关键字判断而不是一律当重复</b>：{@code not null} 违约也是
     * {@link DataIntegrityViolationException}，把它当成「幂等命中」会把真实的写入缺陷
     * 变成静默丢行。</p>
     *
     * @param e 完整性异常
     *
     * @return true=唯一键冲突
     */
    private static boolean isDuplicateKey(DataIntegrityViolationException e) {
        String message = String.valueOf(e.getMostSpecificCause().getMessage()).toLowerCase(Locale.ROOT);
        return message.contains("uk_sim_journal_dedupe") || message.contains("unique");
    }

    // ==================== 读（回放 / 水位） ====================

    @Override
    @Transactional(readOnly = true)
    public void replay(long projectId, long fromGameSecond, long toGameSecond, int limit,
                       Consumer<JournalEntry> consumer) {
        if (consumer == null || toGameSecond < fromGameSecond) {
            return;
        }
        int capped = clampLimit(limit);
        if (capped <= 0) {
            return;
        }
        List<ActorSimJournal> rows = repository
                .findByProjectIdAndGameSecondBetweenOrderByGameSecondAscIdAsc(
                        projectId, fromGameSecond, toGameSecond, PageRequest.of(0, capped));
        boolean previous = Boolean.TRUE.equals(REPLAYING.get());
        REPLAYING.set(Boolean.TRUE);
        try {
            for (ActorSimJournal row : rows) {
                consumer.accept(toEntry(row));
            }
        } finally {
            REPLAYING.set(previous);
        }
    }

    @Override
    public boolean replaying() {
        return Boolean.TRUE.equals(REPLAYING.get());
    }

    @Override
    @Transactional(readOnly = true)
    public JournalStats stats(long projectId) {
        try {
            return new JournalStats(
                    repository.countByProjectId(projectId),
                    repository.findFirstByProjectIdOrderByGameSecondAscIdAsc(projectId)
                            .map(ActorSimJournal::getGameSecond).orElse(null),
                    repository.findFirstByProjectIdOrderByGameSecondDescIdDesc(projectId)
                            .map(ActorSimJournal::getGameSecond).orElse(null),
                    degraded,
                    failedAppends.get());
        } catch (RuntimeException e) {
            // 表还没建（V219 未执行）时这里会失败：如实回报降级，不让运维端点 500
            log.warn("[账本] 水位读取失败（按空账本回报）：project={} : {}", projectId, e.toString());
            return JournalStats.empty(degraded, failedAppends.get());
        }
    }

    // ==================== 保留（容器第三个 @Scheduled 的入口） ====================

    @Override
    @Transactional
    public int maintain() {
        if (!enabled) {
            return 0;
        }
        int deleted = 0;
        if (retentionDays > 0) {
            LocalDateTime cutoff = LocalDateTime.now().minusDays(retentionDays);
            try {
                deleted += repository.deleteCreatedBefore(cutoff);
            } catch (RuntimeException e) {
                log.warn("[账本] 超期清理失败（保留其余维护）：{}", e.toString());
            }
        }
        if (maxRowsPerProject > 0) {
            List<Long> projectIds;
            try {
                projectIds = repository.distinctProjectIds();
            } catch (RuntimeException e) {
                log.warn("[账本] 削峰扫描失败（保留其余维护）：{}", e.toString());
                return deleted;
            }
            for (Long projectId : projectIds) {
                deleted += trim(projectId);
            }
        }
        if (deleted > 0) {
            log.info("[账本] 保留维护完成：删除 {} 行（retention-days={} max-rows-per-project={}）",
                    deleted, retentionDays, maxRowsPerProject);
        }
        return deleted;
    }

    /**
     * 单世界削峰：超限时按 {@code (game_second, id)} 删最旧一批（上限 10%，避免一次大事务）。
     *
     * @param projectId 项目 ID
     *
     * @return 删除行数
     */
    private int trim(Long projectId) {
        try {
            long count = repository.countByProjectId(projectId);
            if (count <= maxRowsPerProject) {
                return 0;
            }
            int batch = Math.max(1, maxRowsPerProject / 10);
            int toDelete = (int) Math.min(count - maxRowsPerProject, batch);
            List<ActorSimJournal> victims = repository.findByProjectIdOrderByGameSecondAscIdAsc(
                    projectId, PageRequest.of(0, toDelete));
            if (victims.isEmpty()) {
                return 0;
            }
            repository.deleteAllInBatch(victims);
            log.info("[账本] 单世界削峰：project={} 行数 {} 超上限 {}，删除最旧 {} 行",
                    projectId, count, maxRowsPerProject, victims.size());
            return victims.size();
        } catch (RuntimeException e) {
            log.warn("[账本] 削峰失败（隔离继续）：project={} : {}", projectId, e.toString());
            return 0;
        }
    }

    // ==================== 映射与工具 ====================

    /**
     * 契约行 → 实体。
     *
     * @param entry 账本行
     *
     * @return 实体（{@code createdAt} 取当前真实时刻）
     */
    private ActorSimJournal toEntity(JournalEntry entry) {
        ActorSimJournal row = new ActorSimJournal();
        row.setProjectId(entry.projectId());
        row.setGameSecond(entry.gameSecond());
        row.setSource(entry.source());
        row.setEventType(limit(entry.eventType(), 64));
        row.setAggregateRef(limit(entry.aggregateRef(), 64));
        row.setCorrelationId(limit(entry.correlationId(), 64));
        row.setPayloadJson(capPayload(entry.payloadJson()));
        row.setSourceRef(limit(entry.sourceRef(), 64));
        row.setDedupeKey(limit(entry.dedupeKey(), 160));
        row.setCreatedAt(LocalDateTime.now());
        return row;
    }

    /**
     * 实体 → 契约行（回放专用；{@code id}/{@code createdAt} 不出这一层，见 {@link JournalEntry}）。
     *
     * @param row 实体
     *
     * @return 账本行
     */
    private static JournalEntry toEntry(ActorSimJournal row) {
        return new JournalEntry(
                row.getProjectId() == null ? 0L : row.getProjectId(),
                row.getGameSecond() == null ? 0L : row.getGameSecond(),
                row.getSource(),
                row.getEventType(),
                row.getAggregateRef(),
                row.getCorrelationId(),
                row.getPayloadJson(),
                row.getSourceRef(),
                row.getDedupeKey());
    }

    /**
     * 载荷字节上限：超限时换成「合法 JSON 的截断信封」，而不是把 JSON 从中间切断。
     *
     * <p><b>为什么不用「直接截前 32KB」</b>：截断点几乎必然落在字符串或对象中间，产出的
     * 文本<b>不是 JSON</b>——回放方一 {@code readTree} 就抛异常，于是「一行坏账」会变成
     * 「整段回放失败」。换成 {@code {"truncated":true,"originalBytes":…,"prefix":"…"}}
     * 之后，超限行仍然是可解析的 JSON，且足够取证（前 4KB 已包含标题与正文开头）。</p>
     *
     * @param json 原始载荷
     *
     * @return 原载荷或截断信封（永不为空）
     */
    private String capPayload(String json) {
        String payload = json == null || json.isBlank() ? "{}" : json;
        if (payloadMaxBytes <= 0) {
            return payload;
        }
        byte[] bytes = payload.getBytes(StandardCharsets.UTF_8);
        if (bytes.length <= payloadMaxBytes) {
            return payload;
        }
        String prefix = truncateToBytes(payload, Math.min(payloadMaxBytes, TRUNCATED_PREFIX_BYTES));
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("truncated", true);
        envelope.put("originalBytes", bytes.length);
        envelope.put("prefix", prefix);
        log.warn("[账本] 载荷超限截断：original={}B limit={}B，改为截断信封（保留前 {}B）",
                bytes.length, payloadMaxBytes, Math.min(payloadMaxBytes, TRUNCATED_PREFIX_BYTES));
        return MAPPER.writeValueAsString(envelope);
    }

    /**
     * 按字节数截断且不切碎多字节字符。
     *
     * @param text 原串
     *
     * @param maxBytes 上限字节数
     *
     * @return 截断后的串
     */
    private static String truncateToBytes(String text, int maxBytes) {
        if (maxBytes <= 0) {
            return "";
        }
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        if (bytes.length <= maxBytes) {
            return text;
        }
        int end = maxBytes;
        // 回退到 UTF-8 字符边界（续字节形如 10xxxxxx）
        while (end > 0 && (bytes[end] & 0xC0) == 0x80) {
            end--;
        }
        return new String(bytes, 0, end, StandardCharsets.UTF_8);
    }

    /**
     * 列宽截断（{@code null} → {@code null}；空白 → {@code null}）。
     *
     * @param text 原串
     *
     * @param max 最大长度
     *
     * @return 截断后的串
     */
    private static String limit(String text, int max) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String trimmed = text.trim();
        return trimmed.length() <= max ? trimmed : trimmed.substring(0, max);
    }

    /**
     * 回放条数钳制：调用方给的值与配置上限取小，并夹到硬上限。
     *
     * @param limit 调用方请求条数
     *
     * @return 实际条数（≥0）
     */
    private int clampLimit(int limit) {
        int configured = replayMaxRows > 0 ? replayMaxRows : REPLAY_HARD_LIMIT;
        int capped = Math.min(configured, REPLAY_HARD_LIMIT);
        if (limit <= 0) {
            return Math.min(1, capped);
        }
        return Math.max(0, Math.min(limit, capped));
    }

    /** 本进程是否已降级（容器端点用）。 */
    public boolean degraded() {
        return degraded;
    }

    /** 最近一次失败的真实时刻（诊断用；未失败过为 {@code null}）。 */
    public LocalDateTime lastFailureAt() {
        return lastFailureAt;
    }
}

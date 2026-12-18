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

package com.holzyn.actor.runtime.journal;

import com.holzyn.actor.shared.kernel.DomainEventListener;
import com.holzyn.actor.shared.kernel.EventJournal;
import com.holzyn.actor.shared.kernel.JournalEntry;
import com.holzyn.actor.shared.port.project.WorldGatePort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import com.holzyn.actor.shared.event.DomainEvent;

/**
 * 域事件 → 账本旁路（施工图 §6.3 的 {@code JournalSink}）。
 *
 * <p><b>它是什么</b>：一个 {@link DomainEventListener}——订阅总线上的每一个域事件，把它折算成
 * 一行账本。用「实现订阅接口」而不是「总线里写死一次调用」，是因为 A1 已经把「实现即注册」
 * 做成了机制；总线不需要知道账本存在，账本关掉时总线一行代码都不用改。</p>
 *
 * <p><b>为什么排在最前（{@link Ordered#HIGHEST_PRECEDENCE}）</b>：账本是「事实的第一读者」。
 * 若某个订阅方先跑并把业务状态改掉，账本记下的就是改后的样子——回放时再也看不出「改之前是什么」。
 * 排序把这件事变成声明，而不是靠「谁恰好先被扫描到」。</p>
 *
 * <p><b>为什么写入前必须过世界闸门</b>：未挂载世界时默认数据源是<b>目录库</b>，而
 * {@code actor_sim_journal} 只在世界库里存在。不判闸门就往目录库插，结果是
 * 「表不存在」的 ERROR 刷屏（或被 H2 按建表脚本当成另一张表），而回放永远找不到这些行——
 * 这与 {@code WorldScheduledGateTest} 守的 AC12 是同一条规矩。</p>
 *
 * <p><b>为什么容器级事件不落账</b>（D7）：{@code PluginLoaded}/{@code PluginFailed} 发生在启动期、
 * 世界尚未挂载，没有可写的库；硬塞 {@code project_id=0} 会造出「不属于任何世界」的行，
 * 回放时无法定位。容器事件留在 {@code /actuator/modules} 与日志里。</p>
 */
@Component
public class JournalSinkAdapter implements DomainEventListener, Ordered {

    private static final Logger log = LoggerFactory.getLogger(JournalSinkAdapter.class);

    /** 闸门任务名（日志里与其它维护任务区分）。 */
    private static final String TASK = "JournalSinkAdapter.domain";

    /** 聚合引用占位（域事件没有通用聚合，见 {@link #toEntry}）。 */
    private static final String NO_AGGREGATE = "-";

    private final EventJournal journal;

    private final WorldGatePort worldGate;

    private final JournalHealth health;

    private final boolean enabled;

    /**
     * 构造器注入（R03：禁止字段注入）。
     *
     * @param journal 账本契约（world 提供）
     *
     * @param worldGate 世界闸门（未挂载时不得落账）
     *
     * @param health 旁路健康位（容器端点可见）
     *
     * @param enabled 账本总开关（关闭时连序列化都不做）
     */
    public JournalSinkAdapter(EventJournal journal,
                              WorldGatePort worldGate,
                              JournalHealth health,
                              @Value("${holzyn.actor.journal.enabled:false}") boolean enabled) {
        this.journal = journal;
        this.worldGate = worldGate;
        this.health = health;
        this.enabled = enabled;
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE;
    }

    @Override
    public boolean supports(DomainEvent event) {
        return enabled && event != null && event.projectId() != DomainEvent.CONTAINER_SCOPE;
    }

    @Override
    public void onEvent(DomainEvent event) {
        if (!supports(event)) {
            return;
        }
        JournalEntry entry;
        try {
            entry = toEntry(event);
        } catch (RuntimeException e) {
            // 序列化失败是「这条事件不适合进账本」，不是世界的问题：降级 + ERROR，别抛给总线
            health.degrade(event.type(), e);
            return;
        }
        try {
            boolean mounted = worldGate.tryMaintenance(TASK, () -> appendQuietly(entry, event));
            if (!mounted) {
                log.warn("[journal] 世界未挂载，域事件不落账：type={} projectId={}",
                        event.type(), event.projectId());
            }
        } catch (RuntimeException e) {
            health.degrade(event.type(), e);
        }
    }

    /**
     * 真正写一行（异常在这里收口，避免污染闸门的维护体语义）。
     *
     * @param entry 账本行
     *
     * @param event 源事件（日志用）
     */
    private void appendQuietly(JournalEntry entry, DomainEvent event) {
        try {
            journal.append(entry);
        } catch (RuntimeException e) {
            health.degrade(event.type(), e);
        }
    }

    /**
     * 域事件 → 账本行。
     *
     * <p><b>{@code aggregateRef} 为什么是 {@code null} 而不是反射找 {@code characterRef}</b>：
     * 「哪个分量是聚合」每类事件都不一样（{@code characterRef} / {@code speakerRef} /
     * {@code itemKey}），靠字段名猜会在新增事件时静默猜错，而猜错的表现是「去重键碰撞、
     * 两条不同事实被当成一条」。宁可留空——去重键里用载荷哈希兜住唯一性。</p>
     *
     * <p><b>去重键格式</b>：{@code D:<type>:<projectId>:<gameSecond>:-:<payloadHash16>}
     * （施工图 §6.1）。同一秒、同一类型、同一载荷视为同一事实；幂等重发因此不会产生第二行。</p>
     *
     * @param event 域事件
     *
     * @return 账本行
     */
    private JournalEntry toEntry(DomainEvent event) {
        String payload = DomainEventJson.toJson(event);
        String dedupeKey = "D:" + event.type() + ':' + event.projectId() + ':' + event.gameSecond()
                + ':' + NO_AGGREGATE + ':' + payloadHash16(payload);
        return new JournalEntry(
                event.projectId(),
                event.gameSecond(),
                EventJournal.SOURCE_DOMAIN,
                event.type(),
                null,
                null,
                payload,
                null,
                dedupeKey);
    }

    /**
     * 载荷的短哈希（SHA-256 前 16 个十六进制字符）。
     *
     * @param payload 载荷 JSON
     *
     * @return 16 位十六进制串
     */
    private static String payloadHash16(String payload) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(payload.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest, 0, 8);
        } catch (NoSuchAlgorithmException e) {
            // JDK 必须提供 SHA-256；真缺了说明运行环境坏了，抛出去比静默降级更安全
            throw new IllegalStateException("JDK 缺少 SHA-256", e);
        }
    }
}

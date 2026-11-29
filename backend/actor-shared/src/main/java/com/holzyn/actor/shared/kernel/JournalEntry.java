package com.holzyn.actor.shared.kernel;

import com.holzyn.actor.shared.contract.FrozenApi;
import com.holzyn.actor.shared.event.DomainEvent;
import com.holzyn.actor.shared.contract.FrozenApi.Status;


/**
 * 账本的一行（追加式，一次事实一行）。
 *
 * <p>形状只描述「发生了什么」，不描述「存在哪」：主键 {@code id} 与写入时刻 {@code created_at}
 * 由世界库生成，不进记录。这样调用方无法自造主键，也无法把「记账时刻」伪装成「事实时刻」。
 *
 * @param projectId 世界（项目）标识；账本按世界分表，但仍是同一张表里的列
 * @param gameSecond 事实发生时的世界时刻（{@code SimClock} 的唯一读口径，不是真实时间）
 * @param source 来源：{@link EventJournal#SOURCE_WORLD}（世界事件）/{@link EventJournal#SOURCE_DOMAIN}（域事件旁路）
 * @param eventType WORLD 取 {@code actor_event.kind}；DOMAIN 取 {@code DomainEvent} 的 record 简单名
 * @param aggregateRef 聚合引用（{@code npc:12} / {@code plan:88}）；无法确定时为 null
 * @param correlationId 因果链；世界事件透传 {@code actor_event.correlation_id}，域事件侧为 null
 * @param payloadJson 载荷 JSON（世界事件=裁剪后的视图；域事件=record 分量展开），空值归一成 {@code {}}
 * @param sourceRef 来源引用（WORLD={@code actor_event.id}；DOMAIN=null）
 * @param dedupeKey 去重键；库上的 {@code unique (project_id, dedupe_key)} 是最后一道防线
 */
@FrozenApi(since = "1.2.0", owner = "world", status = Status.DRAFT,
        note = "R4a-A3：账本写入方的唯一入参形状；不含主键与写入时刻（库生成）")
public record JournalEntry(
        long projectId,
        long gameSecond,
        String source,
        String eventType,
        String aggregateRef,
        String correlationId,
        String payloadJson,
        String sourceRef,
        String dedupeKey) {

    /**
     * 归一化构造：拒绝空白 {@code source} / {@code eventType}，空载荷归一成 {@code {}}。
     *
     * <p>判空放在构造器而不是写入方，是因为写入方有两个（世界事件、域事件旁路），
     * 而「非法行进不了账本」只需要一个地方保证。
     */
    public JournalEntry {
        if (source == null || source.isBlank()) {
            throw new IllegalArgumentException("JournalEntry.source 不能为空（WORLD / DOMAIN）");
        }
        if (eventType == null || eventType.isBlank()) {
            throw new IllegalArgumentException("JournalEntry.eventType 不能为空");
        }
        if (payloadJson == null || payloadJson.isBlank()) {
            payloadJson = "{}";
        }
    }
}

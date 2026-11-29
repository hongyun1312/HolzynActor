package com.holzyn.actor.shared.kernel;

import java.util.function.Consumer;
import com.holzyn.actor.shared.contract.FrozenApi;
import com.holzyn.actor.shared.event.DomainEvent;
import com.holzyn.actor.shared.contract.FrozenApi.Status;

/**
 * 追加式模拟账本（P149）。一次事实一行，与业务同事务落账，按 {@code (game_second, id)} 升序可回放。
 *
 * <p>为什么住 {@code shared.kernel} 而不是 {@code shared.port}：账本是**容器的旁路机制**，
 * 不是「某个模块提供的能力」。最典型的证据是域事件侧的写入口 {@code JournalSinkAdapter} 在 runtime——
 * npc / memory / agent 发出 {@code DomainEvent} 时根本不知道自己在被记账。它与
 * {@link DomainEventBus} / {@link DomainEventListener} 并列，是承认「事件的出口」是三件一体：
 * 发（bus）、收（listener）、留痕（journal）。
 *
 * <p>写入语义：{@link #append} **不开事务**（不标 {@code @Transactional}）。有调用方事务就加入它，
 * 没有就自动提交。这是「同事务账本」的全部实现——业务回滚则账本回滚，两者不会各说一套。
 * 但这也意味着：调用方事务里数据库报错仍会 poison 该事务（rollback-only），账本的 fail-open
 * 只覆盖「写之前」的问题（未启用、表缺失、载荷过大、去重命中），不覆盖「写进去之后」的失败。
 */
@FrozenApi(since = "1.2.0", owner = "world", status = Status.DRAFT,
        note = "R4a-A3：append/replay/replaying/stats + maintain（容器第三个 @Scheduled 的入口）")
public interface EventJournal {

    /** 世界事件来源（{@code actor_event}）。 */
    String SOURCE_WORLD = "WORLD";

    /** 域事件旁路来源（{@code DomainEvent}）。 */
    String SOURCE_DOMAIN = "DOMAIN";

    /**
     * 追加一行。
     *
     * <p>幂等：同一 {@code (project_id, dedupe_key)} 重复写入被库的唯一约束拒绝，实现按「去重命中」
     * 吞掉异常（不是失败）。写入失败不抛给调用方（fail-open），但要计入
     * {@link JournalStats#failedAppends()}。
     */
    void append(JournalEntry entry);

    /**
     * 按世界时刻升序回放窗口内的行。
     *
     * <p>{@code limit} 由实现钳到配置上限（硬上限 50 000）。回放期间 {@link #replaying()} 为 true，
     * 便于消费方识别「这次执行不是真实推进」。消费方异常照常向外抛（回放是读，不吸收编程错误）。
     */
    void replay(long projectId, long fromGameSecond, long toGameSecond, int limit, Consumer<JournalEntry> consumer);

    /** 当前线程是否处于 {@link #replay} 内（ThreadLocal，不跨线程继承）。 */
    boolean replaying();

    /** 统计快照；读不到（表缺失/库不可用）时降级为零行 + 降级标记，而不是抛异常。 */
    JournalStats stats(long projectId);

    /**
     * 保留维护：删超期行 + 按世界上限裁剪，返回本次删除行数。
     *
     * <p>它挂在这个契约上而不是另开 {@code JournalMaintenancePort}：保留策略是账本的**属性**
     * （同一张配置表），拆两个 port 会出现「写入口和清理入口各读一份配置」的第二处真相。
     * 调用方是容器的第三个 {@code @Scheduled}，同样受 {@code WorldGatePort} 闸门约束。
     */
    int maintain();
}

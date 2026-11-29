package com.holzyn.actor.shared.kernel;

import com.holzyn.actor.shared.contract.FrozenApi;
import com.holzyn.actor.shared.contract.FrozenApi.Status;


/**
 * 账本的统计快照（只读）。
 *
 * <p>它回答三个问题：这个世界的账本有多长、覆盖了哪段时间、有没有在掉行。
 * {@code degraded} 与 {@code failedAppends} 是**失败可见化**的出口——账本故意 fail-open
 * （记不上账不阻断业务），代价就是必须有一条能被查到的计数，否则「静默丢账」比「记账失败」更糟。
 *
 * @param totalRows 该世界的行数
 * @param minGameSecond 最早的世界时刻（空账本为 null）
 * @param maxGameSecond 最晚的世界时刻（空账本为 null）
 * @param degraded 是否处于降级状态（有过写入失败且尚未恢复）
 * @param failedAppends 累计写入失败次数（进程内计数，不落库）
 */
@FrozenApi(since = "1.2.0", owner = "world", status = Status.DRAFT,
        note = "R4a-A3：ops 的 /api/ops/journal/stats 直接序列化本记录")
public record JournalStats(
        long totalRows,
        Long minGameSecond,
        Long maxGameSecond,
        boolean degraded,
        long failedAppends) {

    /** 空账本口径：0 行、无时间水位，但降级状态与失败计数照实带上。 */
    public static JournalStats empty(boolean degraded, long failedAppends) {
        return new JournalStats(0L, null, null, degraded, failedAppends);
    }
}

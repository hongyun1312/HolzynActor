package com.holzyn.actor.domain.agent.runtime;

import com.holzyn.actor.shared.port.map.NpcMovementPort;

/**
 * 作息睡眠判定（日程口径的唯一读法）。
 *
 * <p><b>为什么要有这个类</b>：{@code spc.npc_routine} 的作息段归 mapnav 所有，
 * 「此刻是否在睡觉」这件事在判定层有两处要用——周期决策的作息门控（{@link AgentRuntime}）
 * 与链式反应的观察者过滤（{@link ChainReactionService}）。两处各写一遍 {@code "sleep".equalsIgnoreCase}
 * 就会在作息编码变化时只改一处：一处按睡眠跳过、另一处照旧触发，世界就会同时出现
 * 「整夜不动」与「半夜还在凑热闹」两种口径。</p>
 *
 * <p>读不到日程（端口未装配、世界时钟缺失、查询异常）一律按<b>不在睡觉</b>处理：
 * 宁可多跑一次决策，也不要因为一次读失败让整轮停摆。</p>
 */
final class NpcSleepSchedule {

    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(NpcSleepSchedule.class);

    /** 作息活动编码：睡觉（与 mapnav 的 {@code spc.npc_routine.activity} 取值一致） */
    static final String SLEEP_ACTIVITY = "sleep";

    private NpcSleepSchedule() {
    }

    /**
     * 该活动编码是否表示「睡觉」。
     *
     * @param activity 作息活动编码（可空）
     *
     * @return true=睡眠段
     */
    static boolean isSleepActivity(String activity) {
        return activity != null && SLEEP_ACTIVITY.equalsIgnoreCase(activity.trim());
    }

    /**
     * 某角色在某游戏时刻是否处于日程睡眠段。
     *
     * @param port       作息读取端口（可空=未装配，直接返回 false）
     *
     * @param projectId  项目 ID
     *
     * @param characterRef 角色引用
     *
     * @param gameSecond 世界游戏秒（可空=不判定）
     *
     * @return true=正在睡觉
     */
    static boolean sleeping(NpcMovementPort port, Long projectId, String characterRef, Long gameSecond) {
        if (port == null || gameSecond == null || characterRef == null || characterRef.isBlank()) {
            return false;
        }
        try {
            return isSleepActivity(port.scheduledActivityAt(projectId, characterRef, gameSecond).orElse(null));
        } catch (Exception e) {
            // 读不到日程就按「不在睡觉」处理：不让一次读失败静默吞掉整轮行为
            log.debug("[作息] 日程读取失败（按不在睡觉处理）: ref={} : {}", characterRef, e.getMessage());
            return false;
        }
    }
}

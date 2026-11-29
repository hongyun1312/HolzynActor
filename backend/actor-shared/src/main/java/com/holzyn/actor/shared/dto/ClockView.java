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

package com.holzyn.actor.shared.dto;

/**
 * 世界时钟视图（P36 的只读投影）。
 *
 * <p><b>谁提供</b>：{@code world} 插件（{@code WorldClockService.toVO}）。
 * <b>谁消费</b>：unity（{@code /unity/init} 的 {@code clock} 段）、后续任何需要「世界时间全貌」的模块。</p>
 *
 * <p><b>为什么不是直接给 {@code WorldClockVO}</b>：那个 VO 有 31 个字段（含 {@code worldStartAt}、
 * {@code authorizedTargetSecond} 这类引擎内部口径）。Unity 初始化只读其中 8 个，且字段名要与
 * 客户端 JSON 一一对应（{@code day} 在这里叫 {@code gameDay}）。把 31 个字段搬进契约，
 * 等于把「世界时钟的行结构」钉进冻结面——每加一个引擎字段都是一次契约变更。</p>
 *
 * <p><b>可空语义</b>：时钟行尚未创建时全部字段可为 {@code null}（与既有 VO 同口径）；
 * 消费方必须按「缺省即 unknown」渲染，不能用 {@code 0} 冒充「游戏第 0 秒」。</p>
 *
 * @param rate 时间流速倍率
 *
 * @param paused 是否暂停（{@code 1}/{@code 0}，沿用数据库列口径）
 *
 * @param worldRunning 是否常驻运行（{@code 1}/{@code 0}）
 *
 * @param lastGameSecond 世界时钟最后结算到的游戏秒
 *
 * @param engineGameSecond 引擎推进位置（世界实际时间口径）
 *
 * @param gameDay 游戏日（第几天）
 *
 * @param gameHour 游戏小时（当天第几小时）
 *
 * @param gameTimeText 人读时间文本（如「星历 1050 年 3 月 12 日」）
 *
 * @param gameMinute 游戏分钟（当天第几分钟； 补，沙盘时钟条插值用）
 *
 * @param gameDayMinute 当天已过的分钟数（沙盘时钟条插值用）
 *
 * @param refRealTime 流动时钟锚点（真实毫秒时间戳；前端按 {@code rate} 本地插值跳动）
 *
 * @param engineRefRealTime 引擎推进锚点（真实毫秒时间戳；「世界时钟」显示引擎实际时间用）
 *
 * @param engineTickGameSeconds 引擎单次 tick 推进的游戏秒（前端插值钳制用）
 *
 * @param lastGameHour 时钟最后结算到的游戏小时（剩余次批：引擎台账与运维面板要用的列；
 *                     与 {@code lastGameSecond} 同时给，是因为「小时」是事件表 {@code game_hour}
 *                     与外键口径，调用方再除一次 3600 会出现两套取整）
 *
 * @param periodText 时段文本（晨/午/夜…， 剩余次批：运维概览直接展示）
 *
 * @param lastSimTime 上次模拟推进的真实时刻（引擎回补基准）
 *
 * @param lastEngineRunAt 上次引擎运行的真实时刻（诊断「引擎是不是停了」的唯一证据列）
 *
 * @param lastSummary 上次推进的一句话摘要（调试面板回显）
 *
 * @param worldStartAt 世界起点锚（真实时刻；运维快照里「这个世界从什么时候开始跑」的唯一证据）
 *
 * @param worldStartGameHour 世界起点对应的游戏小时（与 {@code worldStartAt} 成对，缺一不可）
 *
 * @param authorizedTargetSecond 已授权的队列前沿（游戏秒；{@code null}=尚未授权，视为无积压）
 *
 * @param droppedGameSeconds 显式丢弃的游戏秒累计（预算耗尽/队列溢出；{@code null}=0）
 */
public record ClockView(
        Integer rate,
        Integer paused,
        Integer worldRunning,
        Long lastGameSecond,
        Long engineGameSecond,
        Long gameDay,
        Long gameHour,
        String gameTimeText,
        Integer gameMinute,
        Integer gameDayMinute,
        Long refRealTime,
        Long engineRefRealTime,
        Integer engineTickGameSeconds,
        Long lastGameHour,
        String periodText,
        java.time.LocalDateTime lastSimTime,
        java.time.LocalDateTime lastEngineRunAt,
        String lastSummary,
        java.time.LocalDateTime worldStartAt,
        Long worldStartGameHour,
        Long authorizedTargetSecond,
        Long droppedGameSeconds
) {

    /**
     * 实体访问器兼容别名（剩余次批；R7 无调用方即删）。
     *
     * <p>为什么给：这批调用方原先直接拿 {@code ActorWorldClock} 实体读列，逐个改成记录访问器
     * 会把「改数据来源」和「改字段名」混在一次提交里——评审时看不出哪处是语义变化。
     * 保留 {@code getXxx()} 与实体同名，改动只剩「类型 + 来源」两件事。</p>
     *
     * @return 时间流速倍率
     */
    public Integer getRate() {
        return rate;
    }

    /**
     * 实体访问器兼容别名。
     *
     * @return 是否暂停（1/0）
     */
    public Integer getPaused() {
        return paused;
    }

    /**
     * 实体访问器兼容别名。
     *
     * @return 是否常驻运行（1/0）
     */
    public Integer getWorldRunning() {
        return worldRunning;
    }

    /**
     * 实体访问器兼容别名。
     *
     * @return 时钟最后结算到的游戏秒
     */
    public Long getLastGameSecond() {
        return lastGameSecond;
    }

    /**
     * 实体访问器兼容别名。
     *
     * @return 时钟最后结算到的游戏小时
     */
    public Long getLastGameHour() {
        return lastGameHour;
    }

    /**
     * 实体访问器兼容别名。
     *
     * @return 上次引擎运行的真实时刻
     */
    public java.time.LocalDateTime getLastEngineRunAt() {
        return lastEngineRunAt;
    }

    /**
     * 实体访问器兼容别名。
     *
     * @return 上次模拟推进的真实时刻
     */
    public java.time.LocalDateTime getLastSimTime() {
        return lastSimTime;
    }

    /**
     * 实体访问器兼容别名。
     *
     * @return 上次推进摘要
     */
    public String getLastSummary() {
        return lastSummary;
    }

    /**
     * 时段文本访问器（与 {@code WorldClockVO#getPeriodText} 同名，便于运维面板零改写）。
     *
     * @return 时段文本
     */
    public String getPeriodText() {
        return periodText;
    }

    /**
     * 实体访问器兼容别名。
     *
     * @return 世界起点锚（真实时刻）
     */
    public java.time.LocalDateTime getWorldStartAt() {
        return worldStartAt;
    }

    /**
     * 实体访问器兼容别名。
     *
     * @return 世界起点对应的游戏小时
     */
    public Long getWorldStartGameHour() {
        return worldStartGameHour;
    }

    /**
     * 实体/VO 访问器兼容别名。
     *
     * @return 人读时间文本
     */
    public String getGameTimeText() {
        return gameTimeText;
    }

    /**
     * 实体/VO 访问器兼容别名。
     *
     * @return 引擎推进位置（游戏秒）
     */
    public Long getEngineGameSecond() {
        return engineGameSecond;
    }

    /**
     * VO 访问器兼容别名（{@code WorldClockVO#getGameHour} 表示「当天第几小时」）。
     *
     * @return 游戏小时
     */
    public Long getGameHour() {
        return gameHour;
    }

    /**
     * VO 访问器兼容别名。
     *
     * @return 游戏日
     */
    public Long getDay() {
        return gameDay;
    }

    /**
     * 实体/VO 访问器兼容别名（引擎队列前沿）。
     *
     * @return 已授权的队列前沿（游戏秒；可空）
     */
    public Long getAuthorizedTargetSecond() {
        return authorizedTargetSecond;
    }

    /**
     * 实体/VO 访问器兼容别名（引擎丢弃账目）。
     *
     * @return 显式丢弃的游戏秒累计（可空）
     */
    public Long getDroppedGameSeconds() {
        return droppedGameSeconds;
    }
}

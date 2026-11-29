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

package com.holzyn.actor.shared.port;

import com.holzyn.actor.shared.contract.FrozenApi;

import java.time.LocalDate;

/**
 * 真实时间口径（P172）——陪伴域<b>唯一</b>的时间来源，与 {@code SimClock} 物理隔离。
 *
 * <p><b>为什么不能借用 {@code SimClock}</b>：{@code SimClock} 读的是世界秒（会被倍率、暂停、重定基影响），
 * 而陪伴角色的作息、心情回归、主动间隔、日记跨日全部建立在<b>真实流逝</b>上。两者一旦混用，
 * 会出现「世界冻结 8 小时，她的心情一点没变」和「世界快进 3 天，她写了 3 篇日记」两种荒谬结果。
 * 隔离不能只靠纪律：陪伴构件被禁止依赖 {@code SimClock}（架构守卫逐类拦），
 * 而本接口就是它「应该用的那一个」，一正一反两条规则才把口径钉死。</p>
 *
 * <p><b>为什么「哪一天」要由本接口回答</b>：过日子不是按 0 点切的——凌晨 2 点还属于"昨晚"，
 * 睡前写的日记应该记在昨天那一页，凌晨 4 点发的消息也不该算"新的一天刚开始"。所以"本地日"
 * 需要一个<b>换日时刻</b>（默认凌晨 5 点）参与计算。把这条规则放进接口而不是散在各处的
 * {@code now.minusHours(5)}，是为了让日记、对话线程、作息三处永远切在同一天——它们各自算一份，
 * 就会出现"日记写在前一天、消息落进后一天"的错位。</p>
 *
 * <p><b>为什么带时区参数而不是带角色 ID</b>：换日规则只依赖「时区 + 换日时刻」，与角色是谁无关。
 * 若签名收成 {@code localDayOf(companionId)}，提供方就得自己去查角色主档拿时区——那条查询属于
 * 陪伴域自己的数据，塞进时钟会让一个纯粹的时间契约反向依赖业务表；调用方本来就持有角色记录，
 * 把时区传进来是零成本。</p>
 */
@FrozenApi(since = "1.2.0", owner = "companion", status = FrozenApi.Status.DRAFT,
        note = "陪伴域禁止读 SimClock；本接口返回毫秒，秒级换算只允许出现在实现里")
public interface PresenceClockPort {

    /**
     * 当前真实时间（Unix 毫秒）。
     *
     * <p>陪伴域一切「过了多久」的判断都从这里取起点。返回毫秒而不是秒：秒级精度会把
     * 「1.9 秒前的消息」和「0.1 秒前的消息」压成同一个值，而节奏器要按毫秒抖动。</p>
     *
     * @return Unix 毫秒时间戳（非负）
     */
    long nowEpochMilli();

    /**
     * 某个时刻属于「哪一天」（按换日时刻切分，凌晨换日前的时刻归前一天）。
     *
     * @param timeZoneId 时区 ID（如 {@code Asia/Shanghai}）；为空时按应用默认时区
     *
     * @param epochMilli Unix 毫秒时间戳
     *
     * @return 该时刻所属的本地日（非空）
     *
     * @throws IllegalArgumentException 时区 ID 无法识别
     */
    LocalDate localDayOf(String timeZoneId, long epochMilli);
}

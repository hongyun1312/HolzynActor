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

package com.holzyn.actor.domain.companion.life;

import com.holzyn.actor.domain.companion.chat.CompanionChatService;
import com.holzyn.actor.domain.companion.entity.CompanionCommitment;
import com.holzyn.actor.domain.companion.entity.CompanionMessage;
import com.holzyn.actor.domain.companion.entity.CompanionProfile;
import com.holzyn.actor.domain.companion.space.CompanionProfileService;
import com.holzyn.actor.shared.util.CompanionPhase;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;

/**
 * 一次个人层节拍要做的事：先把状态推进一步，再按顺序处理惦记、主动搭话、日记、自己的时间。
 *
 * <p><b>顺序为什么固定</b>：主动评估依赖刚算出来的相位与心情（睡着不找、心情影响概率）；
 * 日记依赖当天的消息与心情；惦记的 {@code care} 类还要看安静时段与今日额度。把顺序打乱会出现
 * 「刚躺下就开始找你」或「天已经亮了才写昨天的日记」。</p>
 *
 * <p><b>为什么每一步各自兜异常</b>：节拍是后台循环，任何一步抛异常都会让"今天剩下的时间"完全停摆，
 * 而且没有人在看日志。每一步各自捕获、各自记一行，节拍永远走完全流程。</p>
 *
 * <p><b>为什么不在这里开事务</b>：本类串起了模型调用（主动消息、日记、笔记）。事务留在各个短事务
 * 写入口里，否则一次模型往返会把 H2 行锁持有到超时。</p>
 */
@Service
public class CompanionLifeTicker {

    private static final Logger log = LoggerFactory.getLogger(CompanionLifeTicker.class);

    /** care 类被安静时段推迟后的落点：第二天早上这个点之后。 */
    private static final int MORNING_OFFSET_MINUTES = 30;

    private final CompanionProfileService profiles;
    private final CompanionLifeService life;
    private final CompanionCommitmentService commitments;
    private final CompanionProactiveService proactive;
    private final CompanionDiaryService diaries;
    private final CompanionNoteService notes;
    private final CompanionChatService chat;
    private final CompanionProactiveSettings proactiveSettings;

    public CompanionLifeTicker(CompanionProfileService profiles,
                               CompanionLifeService life,
                               CompanionCommitmentService commitments,
                               CompanionProactiveService proactive,
                               CompanionDiaryService diaries,
                               CompanionNoteService notes,
                               CompanionChatService chat,
                               CompanionProactiveSettings proactiveSettings) {
        this.profiles = profiles;
        this.life = life;
        this.commitments = commitments;
        this.proactive = proactive;
        this.diaries = diaries;
        this.notes = notes;
        this.chat = chat;
        this.proactiveSettings = proactiveSettings;
    }

    /**
     * 推进一次节拍（幂等：同一毫秒重复调用只生效一次，由状态行的 {@code lastTickEpochMs} 保证）。
     *
     * @param companionId 角色 ID
     *
     * @param nowEpochMs 本次节拍的真实时刻（Unix 毫秒）
     */
    public void tick(long companionId, long nowEpochMs) {
        CompanionProfile profile;
        try {
            profile = profiles.require(companionId);
            life.tick(companionId, nowEpochMs);
        } catch (RuntimeException e) {
            log.warn("[companion] 节拍推进失败：companion={} : {}", companionId, e.getMessage());
            return;
        }
        ZoneId zone = ZoneId.of(profile.getTimezone() == null ? "Asia/Shanghai" : profile.getTimezone());
        ZonedDateTime now = ZonedDateTime.ofInstant(java.time.Instant.ofEpochMilli(nowEpochMs), zone);
        LocalDateTime nowLocal = now.toLocalDateTime();

        fireCommitments(profile, now, nowLocal);
        try {
            proactive.maybeNudge(profile, nowEpochMs);
        } catch (RuntimeException e) {
            log.warn("[companion] 主动评估失败（忽略）：companion={} : {}", companionId, e.getMessage());
        }
        try {
            diaries.writeIfDue(profile, nowEpochMs);
        } catch (RuntimeException e) {
            log.warn("[companion] 日记生成失败（忽略）：companion={} : {}", companionId, e.getMessage());
        }
        try {
            notes.maybeWrite(profile, nowEpochMs);
        } catch (RuntimeException e) {
            log.warn("[companion] 自己的时间失败（忽略）：companion={} : {}", companionId, e.getMessage());
        }
    }

    /**
     * 结算到点的惦记。
     *
     * <p>{@code owner} 直接说（深夜也说，是用户自己定的）；{@code care} 遇到安静时段或额度用尽
     * 顺延到第二天早上——她可以惦记，但不该在半夜把人吵醒。</p>
     */
    private void fireCommitments(CompanionProfile profile, ZonedDateTime now, LocalDateTime nowLocal) {
        for (CompanionCommitment item : commitments.due(profile.getId(), nowLocal)) {
            try {
                boolean care = CompanionCommitment.KIND_CARE.equals(item.getKind());
                if (care && (asleep(profile, now) || proactiveSettings.quietAt(now.getHour()))) {
                    commitments.postpone(item.getId(), nextMorning(now), nowLocal);
                    continue;
                }
                if (care && dailyCapReached(profile, nowLocal)) {
                    commitments.postpone(item.getId(), nextMorning(now), nowLocal);
                    continue;
                }
                String nudge = care
                        ? "我惦记着一件事：" + item.getContent() + "。现在问问他，自然一点，像想起来随口一问；"
                        + "如果觉得现在不合适就写（不回）。"
                        : "到点了：" + item.getContent() + "（这是用户让我到这个时间提醒他的）。现在就提醒他，"
                        + "写要发给他的话；如果实在没什么可说的就写（不回）。";
                String kind = care ? CompanionMessage.PROACTIVE_CARE : CompanionMessage.PROACTIVE_OWNER;
                CompanionChatService.CompanionTurn turn = chat.proactive(profile.getId(), nudge, kind);
                commitments.markDone(item.getId(), nowLocal);
                if (turn.silent()) {
                    notes.monologue(profile, "到点了该说的事（" + item.getContent() + "），但没开口。",
                            now.toInstant().toEpochMilli());
                }
            } catch (RuntimeException e) {
                log.warn("[companion] 惦记触发失败：companion={} commitment={} : {}",
                        profile.getId(), item.getId(), e.getMessage());
            }
        }
    }

    private boolean asleep(CompanionProfile profile, ZonedDateTime now) {
        return life.presenceOf(profile.getId(), now.toInstant().toEpochMilli()).phase() == CompanionPhase.ASLEEP;
    }

    private boolean dailyCapReached(CompanionProfile profile, LocalDateTime nowLocal) {
        long used = chat.proactiveCountToday(profile.getId(), nowLocal);
        return used >= proactiveSettings.dailyCap();
    }

    private static LocalDateTime nextMorning(ZonedDateTime now) {
        return now.toLocalDate().plusDays(1).atStartOfDay().plusMinutes(MORNING_OFFSET_MINUTES);
    }
}

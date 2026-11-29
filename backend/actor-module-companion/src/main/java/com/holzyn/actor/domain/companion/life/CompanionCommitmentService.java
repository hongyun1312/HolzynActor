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

import com.holzyn.actor.domain.companion.entity.CompanionCommitment;
import com.holzyn.actor.domain.companion.entity.CompanionProfile;
import com.holzyn.actor.domain.companion.repository.CompanionCommitmentRepository;
import com.holzyn.actor.shared.error.BizException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;

/**
 * 惦记与提醒的唯一写入口。
 *
 * <p><b>为什么会话换了提醒还在</b>：惦记挂在角色上，不挂在对话线程上。用户说「明早八点叫我」之后
 * 换了四五个会话，这句话依然成立——把提醒挂在线程上是"按页面记忆"的思路，人不是那样记事的。</p>
 *
 * <p><b>为什么取消是改状态而不是删除</b>：用户需要能回看"她答应过什么、后来为什么没提"。
 * 删除之后，"她是不是忘了"就变成无法回答的问题。</p>
 */
@Service
public class CompanionCommitmentService {

    /** 单条惦记正文上限（与表宽一致）。 */
    private static final int CONTENT_MAX = 500;

    private final CompanionCommitmentRepository commitments;

    public CompanionCommitmentService(CompanionCommitmentRepository commitments) {
        this.commitments = commitments;
    }

    /**
     * 新增一条惦记。
     *
     * @param companionId 角色 ID
     *
     * @param kind 类型（owner / care）
     *
     * @param content 要说的那件事
     *
     * @param dueAt 到点时刻（她的本地时间；可空表示"没有具体时间"）
     *
     * @param now 当前时刻（她的本地时间）
     *
     * @param sourceMessageId 从哪条消息认出来的（可空）
     *
     * @return 落库后的惦记（非空）
     *
     * @throws BizException 正文为空
     */
    @Transactional
    public CompanionCommitment add(long companionId, String kind, String content, LocalDateTime dueAt,
                                   LocalDateTime now, Long sourceMessageId) {
        String text = content == null ? "" : content.trim();
        if (text.isEmpty()) {
            throw new BizException(400, "惦记的内容不能为空");
        }
        CompanionCommitment row = new CompanionCommitment();
        row.setCompanionId(companionId);
        row.setKind(CompanionCommitment.KIND_OWNER.equals(kind)
                ? CompanionCommitment.KIND_OWNER : CompanionCommitment.KIND_CARE);
        row.setContent(text.length() > CONTENT_MAX ? text.substring(0, CONTENT_MAX) : text);
        row.setDueAt(dueAt);
        row.setStatus(CompanionCommitment.STATUS_PENDING);
        row.setSourceMessageId(sourceMessageId);
        row.setPostponeCount(0);
        row.setCreatedAt(now);
        row.setUpdatedAt(now);
        return commitments.save(row);
    }

    /**
     * 把一句话里认出来的惦记落库（去重：同内容同到点时刻不重复记）。
     *
     * @param profile 角色主档（非空）
     *
     * @param text 用户原话
     *
     * @param now 当前时刻（她的本地时间）
     *
     * @param sourceMessageId 消息 ID（可空）
     *
     * @return 新写入的条数
     */
    @Transactional
    public int detectAndStore(CompanionProfile profile, String text, LocalDateTime now, Long sourceMessageId) {
        int written = 0;
        for (CompanionCommitmentExtractor.Detected detected
                : CompanionCommitmentExtractor.detect(text, ZonedDateTime.of(now, zoneOf(profile)))) {
            boolean duplicate = commitments.findByCompanionIdAndStatusOrderByDueAtAscIdAsc(
                            profile.getId(), CompanionCommitment.STATUS_PENDING).stream()
                    .anyMatch(row -> row.getContent() != null && row.getContent().equals(detected.content().trim())
                            && row.getDueAt() != null && row.getDueAt().equals(detected.dueAt()));
            if (!duplicate) {
                add(profile.getId(), detected.kind(), detected.content(), detected.dueAt(), now, sourceMessageId);
                written++;
            }
        }
        return written;
    }

    /**
     * 到点的惦记。
     *
     * @param companionId 角色 ID
     *
     * @param now 当前时刻（她的本地时间）
     *
     * @return 惦记列表（按到点时刻正序）
     */
    public List<CompanionCommitment> due(long companionId, LocalDateTime now) {
        return commitments.findByCompanionIdAndStatusAndDueAtLessThanEqualOrderByDueAtAscIdAsc(
                companionId, CompanionCommitment.STATUS_PENDING, now);
    }

    /**
     * 待触发的全部惦记。
     *
     * @param companionId 角色 ID
     *
     * @return 惦记列表
     */
    public List<CompanionCommitment> pending(long companionId) {
        return commitments.findByCompanionIdAndStatusOrderByDueAtAscIdAsc(
                companionId, CompanionCommitment.STATUS_PENDING);
    }

    /**
     * 某角色的全部惦记（界面展示用）。
     *
     * @param companionId 角色 ID
     *
     * @return 惦记列表（按 ID 倒序）
     */
    public List<CompanionCommitment> all(long companionId) {
        return commitments.findByCompanionIdOrderByIdDesc(companionId);
    }

    /**
     * 标记已说。
     *
     * @param commitmentId 惦记 ID
     *
     * @param now 当前时刻（她的本地时间）
     *
     * @return 惦记；不存在时为空
     */
    @Transactional
    public CompanionCommitment markDone(long commitmentId, LocalDateTime now) {
        return commitments.findById(commitmentId).map(row -> {
            row.setStatus(CompanionCommitment.STATUS_DONE);
            row.setUpdatedAt(now);
            return commitments.save(row);
        }).orElse(null);
    }

    /**
     * 取消一条待触发的惦记。
     *
     * @param commitmentId 惦记 ID
     *
     * @param now 当前时刻（她的本地时间）
     *
     * @return 取消后的惦记；不存在或已结束时为空
     */
    @Transactional
    public CompanionCommitment cancel(long commitmentId, LocalDateTime now) {
        return commitments.findById(commitmentId).map(row -> {
            if (!CompanionCommitment.STATUS_PENDING.equals(row.getStatus())) {
                return null;
            }
            row.setStatus(CompanionCommitment.STATUS_CANCELLED);
            row.setUpdatedAt(now);
            return commitments.save(row);
        }).orElse(null);
    }

    /**
     * 推迟（care 类遇到安静时段或当日额度用尽时）。
     *
     * @param commitmentId 惦记 ID
     *
     * @param dueAt 新的到点时刻
     *
     * @param now 当前时刻（她的本地时间）
     *
     * @return 推迟后的惦记；不存在时为空
     */
    @Transactional
    public CompanionCommitment postpone(long commitmentId, LocalDateTime dueAt, LocalDateTime now) {
        return commitments.findById(commitmentId).map(row -> {
            row.setDueAt(dueAt);
            row.setPostponeCount((row.getPostponeCount() == null ? 0 : row.getPostponeCount()) + 1);
            row.setUpdatedAt(now);
            return commitments.save(row);
        }).orElse(null);
    }

    /**
     * 待触发条数（界面角标与诊断用）。
     *
     * @param companionId 角色 ID
     *
     * @return 条数
     */
    public long pendingCount(long companionId) {
        return commitments.countByCompanionIdAndStatus(companionId, CompanionCommitment.STATUS_PENDING);
    }

    private static ZoneId zoneOf(CompanionProfile profile) {
        return ZoneId.of(profile.getTimezone() == null ? "Asia/Shanghai" : profile.getTimezone());
    }
}

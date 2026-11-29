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

package com.holzyn.actor.domain.companion.repository;

import com.holzyn.actor.domain.companion.entity.CompanionMessage;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * 陪伴消息仓储。
 */
public interface CompanionMessageRepository extends JpaRepository<CompanionMessage, Long> {

    /**
     * 某角色最近一条消息（列表预览与「上次聊到哪」）。
     *
     * @param companionId 角色 ID
     *
     * @return 最近一条消息；从未对话时为空
     */
    Optional<CompanionMessage> findFirstByCompanionIdOrderByIdDesc(Long companionId);

    /**
     * 线程序号消息（按时间正序）。
     *
     * @param threadId 线程 ID
     *
     * @return 消息列表
     */
    List<CompanionMessage> findByThreadIdOrderByIdAsc(Long threadId);

    /**
     * 线程序号消息里 ID 大于给定值的部分（按时间正序）。
     *
     * <p>用于「压缩水位之后还有哪些消息要原样带上」：摘要覆盖到哪一条，由线程上的
     * {@code summary_upto_message_id} 记着，这里按它取尾巴，不按条数猜。</p>
     *
     * @param threadId 线程 ID
     *
     * @param afterId 只取这条之后的消息
     *
     * @return 消息列表（正序）
     */
    List<CompanionMessage> findByThreadIdAndIdGreaterThanOrderByIdAsc(Long threadId, Long afterId);

    /**
     * 线程序号消息的最后一页（按 ID 倒序，前端向上翻历史）。
     *
     * @param threadId 线程 ID
     *
     * @param pageable 分页（按 ID 倒序取）
     *
     * @return 消息列表（倒序）
     */
    List<CompanionMessage> findByThreadIdOrderByIdDesc(Long threadId, Pageable pageable);

    /**
     * 线程序号消息的最后一页（只看某条之前的）。
     *
     * @param threadId 线程 ID
     *
     * @param beforeId 只看这条之前的消息
     *
     * @param pageable 分页（按 ID 倒序取）
     *
     * @return 消息列表（倒序）
     */
    List<CompanionMessage> findByThreadIdAndIdLessThanOrderByIdDesc(Long threadId, Long beforeId, Pageable pageable);

    /**
     * 某角色未读的她发来的消息条数。
     *
     * @param companionId 角色 ID
     *
     * @param role 方向（companion）
     *
     * @return 未读条数
     */
    long countByCompanionIdAndRoleAndReadAtIsNull(Long companionId, String role);

    /**
     * 某角色某个时间段内的消息（按时间正序，时间线用）。
     *
     * @param companionId 角色 ID
     *
     * @param from 起始时刻（含）
     *
     * @param to 结束时刻（不含）
     *
     * @return 消息列表
     */
    List<CompanionMessage> findByCompanionIdAndCreatedAtGreaterThanEqualAndCreatedAtLessThanOrderByIdAsc(
            Long companionId, LocalDateTime from, LocalDateTime to);

    /**
     * 某角色某时间之后主动发出的消息条数（每日主动上限用）。
     *
     * <p>只数 {@code proactive=true} 且类型不是 {@code owner} 的行：用户先开的口不算她主动，
     * 用户让她提醒的事也不占她自己的额度。</p>
     *
     * @param companionId 角色 ID
     *
     * @param excludedKind 不计入额度的主动类型
     *
     * @param from 起始时刻（含）
     *
     * @return 条数
     */
    long countByCompanionIdAndProactiveTrueAndProactiveKindNotAndCreatedAtGreaterThanEqual(
            Long companionId, String excludedKind, LocalDateTime from);

    /**
     * 某线程里最后一条她发出的消息（重说时定位被替换的那条）。
     *
     * @param threadId 线程 ID
     *
     * @param role 方向（companion）
     *
     * @return 消息；没有时为空
     */
    Optional<CompanionMessage> findFirstByThreadIdAndRoleOrderByIdDesc(Long threadId, String role);

    /**
     * 某角色最近若干条消息（按时间正序，拼上下文用）。
     *
     * @param companionId 角色 ID
     *
     * @param pageable 分页（按 ID 倒序取）
     *
     * @return 消息列表（倒序）
     */
    List<CompanionMessage> findByCompanionIdOrderByIdDesc(Long companionId, Pageable pageable);

    /**
     * 某角色的全部消息（按 ID 正序；档案导出按发生顺序写出）。
     *
     * @param companionId 角色 ID
     *
     * @return 消息列表（正序）
     */
    List<CompanionMessage> findByCompanionIdOrderByIdAsc(Long companionId);

    /**
     * 按主键游标分页取某角色的消息（档案导出用：大档案不能一次全读进内存）。
     *
     * @param companionId 角色 ID
     *
     * @param afterId     只取 ID 大于该值的行（首页传 0）
     *
     * @param pageable     分页（按 ID 正序取一页）
     *
     * @return 消息列表（正序）
     */
    List<CompanionMessage> findByCompanionIdAndIdGreaterThanOrderByIdAsc(
            Long companionId, Long afterId, Pageable pageable);

    /**
     * 删除某角色的全部消息（档案覆盖导入：先清空再按包内容重建）。
     *
     * @param companionId 角色 ID
     */
    void deleteByCompanionId(Long companionId);
}

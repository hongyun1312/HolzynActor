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

import com.holzyn.actor.domain.companion.entity.CompanionThread;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * 陪伴对话线程仓储。
 *
 * <p><b>为什么按日期取的是"最新且未关闭"的一条</b>：一天里可以手动换新会话，于是同一天可能有多条线程。
 * 生效中的永远是最后开、且没有被关闭的那条；按日期取第一条会让"换过会话之后接着往旧会话里写"。</p>
 */
public interface CompanionThreadRepository extends JpaRepository<CompanionThread, Long> {

    /**
     * 取某角色某天仍开着的最后一条线程。
     *
     * @param companionId 角色 ID
     *
     * @param localDate 本地日
     *
     * @return 线程；当天尚未开过或已全部关闭时为空
     */
    Optional<CompanionThread> findFirstByCompanionIdAndLocalDateAndClosedAtIsNullOrderByIdDesc(
            Long companionId, LocalDate localDate);

    /**
     * 取某角色某天的全部线程（按 ID 倒序）。
     *
     * @param companionId 角色 ID
     *
     * @param localDate 本地日
     *
     * @return 线程列表
     */
    List<CompanionThread> findByCompanionIdAndLocalDateOrderByIdDesc(Long companionId, LocalDate localDate);

    /**
     * 某角色最近的线程（跨日切分的依据）。
     *
     * @param companionId 角色 ID
     *
     * @return 最近一条线程；没有线程时为空
     */
    Optional<CompanionThread> findFirstByCompanionIdOrderByIdDesc(Long companionId);

    /**
     * 某角色的线程列表（按日期倒序，供时间线使用）。
     *
     * @param companionId 角色 ID
     *
     * @return 线程列表
     */
    List<CompanionThread> findByCompanionIdOrderByLocalDateDesc(Long companionId);

    /**
     * 只更新压缩水位两列（不碰线程的其它状态）。
     *
     * <p><b>为什么用一条 update 而不是读-改-写</b>：水位是"每轮都会变、又不属于业务语义"的计数，
     * 走实体合并会把它卷进整行的脏检查与版本号竞争；一条定向 update 既不受线程其它字段影响，
     * 也能在"线程对象是别处取来的旧快照"时照样落库。</p>
     *
     * @param id 线程 ID
     *
     * @param tokens 输入 token 数
     *
     * @param at 采样时刻
     *
     * @return 受影响行数（0=线程不存在）
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update CompanionThread t set t.lastPromptTokens = :tokens, t.lastPromptTokensAt = :at where t.id = :id")
    int updatePromptTokens(@Param("id") long id, @Param("tokens") int tokens, @Param("at") LocalDateTime at);

    /**
     * 追加一条消息后的计数与时间（只碰这两列）。
     *
     * <p><b>为什么不是 save 整个线程</b>：调用方手里常常是"这一轮开始时取到的旧快照"，
     * 整行合并会把它没读到的列（压缩水位就是其一）一并写回旧值——表现为水位刚记下就没了。
     * 计数这类"只增不改"的列用定向 update，谁也覆盖不了谁。</p>
     *
     * @param id 线程 ID
     *
     * @param at 这条消息的时刻
     *
     * @return 受影响行数（0=线程不存在）
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update CompanionThread t set t.messageCount = coalesce(t.messageCount, 0) + 1, "
            + "t.lastMessageAt = :at where t.id = :id")
    int touchMessage(@Param("id") long id, @Param("at") LocalDateTime at);

    /**
     * 某角色的全部线程（按 ID 正序，档案导出用）。
     *
     * @param companionId 角色 ID
     *
     * @return 线程列表
     */
    List<CompanionThread> findByCompanionIdOrderByIdAsc(Long companionId);

    /**
     * 删除某角色的全部线程（档案覆盖导入用）。
     *
     * @param companionId 角色 ID
     */
    void deleteByCompanionId(Long companionId);
}

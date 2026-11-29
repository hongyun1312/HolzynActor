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

import com.holzyn.actor.domain.companion.entity.CompanionProfile;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * 陪伴角色主档仓储。
 *
 * <p>只被 {@code CompanionProfileService} 调用——「一张表只有一个模块能写」在这张表上的含义是
 * 「只有一个服务能 save」，其余模块拿的是 {@code CompanionPort} 的视图。</p>
 */
public interface CompanionProfileRepository extends JpaRepository<CompanionProfile, Long> {

    /**
     * 按 ID 取在读角色。
     *
     * @param id 角色 ID
     *
     * @return 角色；不存在或已软删时为空
     */
    Optional<CompanionProfile> findByIdAndStatus(Long id, Integer status);

    /**
     * 按跨设备稳定身份取角色（档案导入判断"本机是否已有她"用）。
     *
     * @param companionUid 稳定身份
     *
     * @return 角色；不存在时为空（含已软删的角色，导入时据此提示用户）
     */
    Optional<CompanionProfile> findByCompanionUid(String companionUid);

    /**
     * 按跨设备稳定身份取在读角色。
     *
     * @param companionUid 稳定身份
     *
     * @param status       状态（1=在读）
     *
     * @return 角色；不存在或已软删时为空
     */
    Optional<CompanionProfile> findByCompanionUidAndStatus(String companionUid, Integer status);

    /**
     * 全部在读角色，按最近修改倒序。
     *
     * @param status 状态（1=在读）
     *
     * @return 角色列表
     */
    List<CompanionProfile> findByStatusOrderByUpdatedAtDesc(Integer status);
}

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

package com.holzyn.actor.domain.platform.plugin;

import com.holzyn.actor.domain.account.CurrentUserProvider;
import com.holzyn.actor.shared.port.IdentityPort;

/**
 * {@link IdentityPort} 的遗留实现桥接（前置）。
 *
 * <p><b>为什么它住在 legacy</b>：{@code CurrentUserProvider} 属 {@code platform} 构件的账户域。
 * R7 删 legacy 后，本类由 {@code actor-module-platform} 里的真实实现取代。</p>
 *
 * <p><b>{@code currentUser()} 不进端口</b>：它返回 {@code SysUser} 实体（JPA 映射 + 密码字段），
 * 进契约面等于把账户表钉进冻结集合。业务侧真正需要的只有 ID，昵称/管理员位等真有第二个调用方再加。</p>
 *
 * <p><b>为什么 null 变异常而不是变 1</b>：单用户模式恒有当前用户，「解析不出」只能是装配错误。
 * 悄悄回落成 1 会让「数据全记到 1 号用户名下」这种事故在线上静默发生——宁可启动期/首调就炸，
 * 也不要把错误数据写进库（与 {@code SimClock} 读不到时钟抛异常同一条纪律）。</p>
 */
public class IdentityPortAdapter implements IdentityPort {

    private final CurrentUserProvider currentUserProvider;

    /** 本地账户仓库（可空：无账户域的上下文里昵称一律为 null） */
    private final com.holzyn.actor.domain.account.repository.LocalAccountRepository localAccountRepository;

    /** 本地账户服务（玩家档案文本；可空=降级为空串） */
    private final com.holzyn.actor.domain.account.service.LocalAccountService localAccountService;

    /**
     * 构造适配器。
     *
     * @param currentUserProvider 当前用户解析器
     *
     * @param localAccountRepository 本地账户仓库（可空）
     *
     * @param localAccountService 本地账户服务（可空）
     */
    public IdentityPortAdapter(CurrentUserProvider currentUserProvider,
                               com.holzyn.actor.domain.account.repository.LocalAccountRepository localAccountRepository,
                               com.holzyn.actor.domain.account.service.LocalAccountService localAccountService) {
        this.currentUserProvider = currentUserProvider;
        this.localAccountRepository = localAccountRepository;
        this.localAccountService = localAccountService;
    }

    /**
     * 当前用户 ID（本地单用户模式恒为 1）。
     *
     * @return 当前用户 ID
     */
    @Override
    public long currentUserId() {
        Long userId = currentUserProvider.currentUserId();
        if (userId == null) {
            throw new IllegalStateException("当前用户未解析：CurrentUserProvider.currentUserId() 返回 null");
        }
        return userId;
    }

    /**
     * 指定用户的账户昵称（无账户/昵称为空返回 {@code null}，调用方自行兜底）。
     *
     * @param userId 用户 ID
     *
     * @return 昵称或 {@code null}
     */
    @Override
    public String nicknameOf(long userId) {
        if (localAccountRepository == null) {
            return null;
        }
        try {
            String nickname = localAccountRepository.findByUserId(userId)
                    .map(com.holzyn.actor.domain.account.entity.LocalAccount::getNickname)
                    .orElse(null);
            return nickname == null || nickname.isBlank() ? null : nickname.trim();
        } catch (Exception e) {
            // 昵称是展示性数据：读不到就留空，绝不能让它把调用方（玩家档案惰性建行）打死。
            return null;
        }
    }

    /**
     * 玩家档案文本（NPC 对话注入的「【你对用户的了解】」段）。
     *
     * @return 档案文本；服务缺失/为空/异常时返回空串
     */
    @Override
    public String playerProfileText() {
        if (localAccountService == null) {
            return "";
        }
        try {
            String text = localAccountService.renderNpcProfile();
            return text == null ? "" : text;
        } catch (Exception e) {
            // 档案是提示词的增强段：读不到就不注入，不能让对话因此失败。
            return "";
        }
    }
}

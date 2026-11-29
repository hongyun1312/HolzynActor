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


/**
 * 当前身份契约（设计文档 §5.1 P16 的后半，与 {@link UsageMeter} 同属 platform）。
 *
 * <p><b>谁提供</b>：{@code platform} 插件（本地账户）。<b>谁消费</b>：全模块——凡是要「这条数据算谁的」
 * 的地方（记忆归属、用量落账、项目归属、Unity 会话）。</p>
 *
 * <p><b>为什么只有一个方法</b>：契约按「真实调用方」推进（S4）。眼下业务侧需要的全部事实就是一个
 * 用户 ID：本地单用户模式恒为 {@code 1}。{@code CurrentUserProvider} 另外三个方法
 * （{@code currentUser()} 返回 {@code SysUser} 实体、{@code resolveUserId(param)} 忽略入参、
 * {@code isAdmin()} 恒 true）在业务侧的调用点，全是「拿 ID 之前/之后」的同一件事——
 * 等真有第二个调用方需要昵称或管理员位，再按其形状加方法，不提前冻结实体形状。</p>
 *
 * <p><b>为什么不是 {@code Optional}</b>：本地模式永远有当前用户；「没有用户」不是世界的一种状态，
 * 而是装配错误。返回 {@code long} 让装配错误在启动时就暴露（无 Bean 无法注入），
 * 而不是把 {@code null} 顺着 200 处调用点传下去。</p>
 */
@FrozenApi(since = "1.2.0", owner = "platform", status = FrozenApi.Status.DRAFT,
        note = "P16 后半；单用户模式恒返回 1，多用户化时再加 currentUserUid()")
public interface IdentityPort {

    /**
     * 当前用户 ID。
     *
     * @return 当前用户 ID（本地单用户模式恒为 {@code 1}）
     */
    long currentUserId();

    /**
     * 指定用户的账户昵称（新增：{@code PlayerProfileService} 惰性建行时用昵称当默认玩家名）。
     *
     * <p><b>为什么按 userId 取而不是取「当前用户昵称」</b>：调用方手里的 {@code userId} 是业务行上
     * 记的归属人（可能来自线程外捕获、也可能是历史行为 1），与「此刻的当前用户」不必相同；
     * 按入参取才不会出现「给历史用户建档案时套用了当前用户的昵称」。</p>
     *
     * <p><b>为什么返回可空 {@code String} 而不是 {@code Optional} 或抛异常</b>：昵称是<b>展示性</b>
     * 数据，账户不存在/未设置昵称都是正常状态——调用方一律有「解析兜底『你』」的后路。
     * 这与 {@link #currentUserId()} 不同：ID 缺失是装配错误，昵称缺失只是没填。</p>
     *
     * @param userId 用户 ID
     *
     * @return 账户昵称；无账户/昵称为空时返回 {@code null}
     */
    String nicknameOf(long userId);

    /**
     * 玩家档案文本（{@code LocalAccountService.renderNpcProfile()} 的契约面）。
     *
     * <p><b>内容</b>：本地账户里用户自己填写的身份 / 职业 / 喜好 / 禁忌 / 个人档案，
     * 已由实现侧拼成「【你对用户的了解】」一段（NPC 对话注入用）。</p>
     *
     * <p><b>为什么空档案返回空串而不是 {@code null}</b>：调用方一律是「拼进 system prompt」，
     * 空串可直接拼接；{@code null} 会让每个调用点各写一次判空。与 {@link #nicknameOf} 的区别是
     * 语义：昵称是<b>可缺失的展示值</b>（无值=null），档案是<b>一段可空文本段</b>（无值=""）。</p>
     *
     * @return 档案文本；未填写时为空串
     */
    String playerProfileText();
}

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

package com.holzyn.actor.shared.port.character;

import com.holzyn.actor.shared.contract.FrozenApi;


/**
 * 生理危险判定契约。
 *
 * <p><b>为什么参数是 characterId 而不是角色实体</b>：legacy 签名是
 * {@code dangerDecision(projectId, ActorCharacter)}——它把「先查角色、再判需求」两件事塞进一个
 * 需要实体作参数的接口，于是每个调用方都得先持有 {@code ActorCharacterRepository}。
 * 收窄成 id 后，「查角色」这一步回到提供方（它本来就持有那张表），调用方只需要一个 ID。</p>
 *
 * <p><b>为什么返回 boolean 而不是「危险决策」对象</b>：记忆路由只问「现在这个人是不是处在
 * 生理危险区」——它不需要知道是哪个需求、低于哪个阈值。返回整个决策对象会让调用方开始读阈值，
 * 于是阈值判定出现第二处实现。</p>
 */
@FrozenApi(since = "1.2.0", owner = "npc", status = FrozenApi.Status.DRAFT,
        note = "R3-B2b；只回答「是否危险」，不投影需求与阈值")
public interface PhysioPort {

    /**
     * 判定角色是否处于生理危险区（任一需求低于危险阈值）。
     *
     * @param projectId 项目 ID
     *
     * @param characterId 角色 ID
     *
     * @return true=处于危险区；角色不存在/无需求数据=false
     */
    boolean inDanger(long projectId, long characterId);

    /**
     * 生理危险候选（空间候选集里「该去吃饭/睡觉/如厕」那几条）。
     *
     * <p><b>为什么给候选而不是给阈值</b>：阈值与「哪个需求算急」是 npc 侧的判定
     * （{@code PhysioNeedService}），消费方（决策层的需求注入）要的是已经算好的候选行。
     * 把阈值交给消费方，等于让同一个判定在两处各写一份。</p>
     *
     * @param projectId 项目 ID
     *
     * @param characterId 角色 ID
     *
     * @return 候选列表（无危险需求时为空列表，永不 {@code null}）
     */
    java.util.List<com.holzyn.actor.shared.dto.agent.SpaceCandidateView> dangerCandidates(long projectId,
                                                                                    long characterId);

    /**
     * 生理可注入候选（需求已低但尚未危险时的「顺手」候选）。
     *
     * @param projectId 项目 ID
     *
     * @param characterId 角色 ID
     *
     * @return 候选列表（空时为空列表）
     */
    java.util.List<com.holzyn.actor.shared.dto.agent.SpaceCandidateView> injectableCandidates(long projectId,
                                                                                        long characterId);

    /**
     * 是否应压制「光照/白天」类刺激（睡眠需求极低时）。
     *
     * @param projectId 项目 ID
     *
     * @param characterId 角色 ID
     *
     * @return true=压制
     */
    boolean suppressLight(long projectId, long characterId);
}

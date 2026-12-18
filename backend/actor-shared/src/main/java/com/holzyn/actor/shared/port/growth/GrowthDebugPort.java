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

package com.holzyn.actor.shared.port.growth;

import com.holzyn.actor.shared.dto.growth.OffspringBrief;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 成长域「调试触发」契约（入边批次；P109）。
 *
 * <p><b>谁提供</b>：{@code growth} 插件（{@code MarriageService} / {@code LegacyService} /
 * {@code OffspringGenerator}）。 <b>谁消费</b>：{@code ops} 的开发者控制台
 * （{@code GrowthDebugController} 的测试操作端点，受 {@code holzyn.actor.evaluation.test-enabled} 门控）。</p>
 *
 * <p><b>为什么这不是「给调试开后门」</b>：这三个动作（办婚礼 / 身故遗产转移 / 强制分娩）
 * 本来就是成长域的<b>真实业务入口</b>——控制台只是把它们提前触发。原先控制台直接拿
 * {@code ActorCharacter} 实体当参数传给成长服务，于是「调试台」编译期依赖了角色表；
 * 换成契约后，成长域自己把「按引用找人」这一步做完，控制台不再需要看见角色行。</p>
 *
 * <p><b>为什么入参是引用而不是 ID</b>：控制台的入参本来就是 {@code npc:{id}} 字符串
 * （前端传的），而 {@code shared.util.NpcRefs} 是解析的唯一口径。让控制台先解析成 ID 再传回来，
 * 等于把解析规则复制到调用方。</p>
 *
 * <p><b>为什么返回值只有 {@code OffspringBrief} 一个</b>：婚礼与遗产转移的产出属于成长域内部
 * （谱系边、事件、里程碑、叙事），控制台只需要「成功/失败」——它们本身是 {@code void}
 * 或由调用方再查谱系。分娩要回一句「生了谁」，所以只翻译那两列。</p>
 */
@FrozenApi(since = "1.2.0", owner = "growth", status = FrozenApi.Status.DRAFT,
        note = "P109；开发者控制台的成长域测试操作入口，按引用寻人")
public interface GrowthDebugPort {

    /**
     * 立即为两个角色举办婚礼（谱系婚姻边 + 事件 + 里程碑 + 叙事全链路）。
     *
     * @param projectId 项目 ID
     *
     * @param firstRef 甲方角色引用
     *
     * @param secondRef 乙方角色引用
     *
     * @param gameSecond 当前游戏时刻；{@code null} 表示由提供方取当前时刻
     *
     * @throws com.holzyn.actor.shared.error.BizException 任一角色不存在或不属于该项目时
     */
    void performWedding(long projectId, String firstRef, String secondRef, Long gameSecond);

    /**
     * 立即对指定角色执行身故遗产转移（供 {@code death} 开关关闭态验证）。
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 角色引用
     *
     * @param gameSecond 当前游戏时刻；{@code null} 表示由提供方取当前时刻
     *
     * @throws com.holzyn.actor.shared.error.BizException 角色不存在或不属于该项目时
     */
    void transferLegacyOnDeath(long projectId, String npcRef, Long gameSecond);

    /**
     * 立即生成一个新生儿（绕过孕期：父母谱系边 + 档案 + 运行态 + 广播全链路）。
     *
     * @param projectId 项目 ID
     *
     * @param motherRef 母亲角色引用
     *
     * @param fatherRef 父亲角色引用（可空）
     *
     * @param gameSecond 当前游戏时刻；{@code null} 表示由提供方取当前时刻
     *
     * @return 新生儿摘要；生成失败返回 {@code null}
     */
    OffspringBrief createOffspring(long projectId, String motherRef, String fatherRef, Long gameSecond);
}

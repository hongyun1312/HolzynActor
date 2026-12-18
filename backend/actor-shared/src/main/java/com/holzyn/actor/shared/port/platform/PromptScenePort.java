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

package com.holzyn.actor.shared.port.platform;

import com.holzyn.actor.shared.contract.FrozenApi;
import com.holzyn.actor.shared.port.PromptCatalog;


/**
 * 场景级提示词组装契约（P129）。
 *
 * <p><b>谁提供</b>：{@code platform} 插件（{@code PromptService}：模板资产 + 段落顺序 + 占位符填充）。
 * <b>谁消费</b>：{@code agent} 的四个服务（决策 / 扮演 / 打断恢复 / 世界事件），
 * 以及对话域的世界事件编排。</p>
 *
 * <p><b>与 {@link PromptCatalog} 的分工</b>：P15 只管「模板目录 + 三层回退渲染」（给什么码渲染什么），
 * 而这里管的是<b>六个场景的整段拼装</b>：每个场景要按固定顺序塞进人物摘要、情境、ToM 段、
 * 主动记忆、策略偏好、世界展望等段落，段落顺序本身就是提示词工程的一部分。调用方只提供业务输入，
 * 不重复实现「第几段放什么」——那是 platform 的模板资产知识，不是调用方的。</p>
 *
 * <p><b>为什么返回 String 而不是拆成段落</b>：调用方拿到的就是一条 user 消息原文，
 * 拆成 record 等于把段落顺序变成契约（改一次顺序就要动六个模块）。</p>
 *
 * <p><b>为什么所有可变段都允许 {@code null}</b>：这六个场景的历史调用点里，
 * 「没有主动记忆 / 没有策略偏好 / 没有世界展望」都是正常状态，实现侧按空串处理；
 * 契约要求抛异常只会把「可选段缺失」变成「决策失败」。</p>
 */
@FrozenApi(since = "1.2.0", owner = "platform", status = FrozenApi.Status.DRAFT,
        note = "P129；{@code PromptService} 的六个场景组装面。与 P15 同源（模板资产在 platform）")
public interface PromptScenePort {

    /**
     * 行动生成提示词（{@code action_gen} 模板：人物摘要 + 情境 + ToM 段 + 主动记忆 + 策略偏好 + 世界展望）。
     *
     * @param userId 归属用户 ID（模板覆盖解析）
     *
     * @param projectId 项目 ID（可空）
     *
     * @param personaSummary 人物摘要
     *
     * @param situation 决策情境
     *
     * @param tomSection 心智理论段（可空）
     *
     * @param proactiveMemory 主动记忆段（可空）
     *
     * @param strategyPreference 策略偏好段（可空）
     *
     * @param worldOutlook 世界展望段（可空）
     *
     * @return 组装后的用户提示词（非空）
     */
    String actionGen(Long userId, Long projectId, String personaSummary, String situation, String tomSection,
                     String proactiveMemory, String strategyPreference, String worldOutlook);

    /**
     * 群聊编排提示词（{@code group_orchestrator} 模板：成员摘要 + 本场背景 + 最近上下文）。
     *
     * @param userId 归属用户 ID
     *
     * @param projectId 项目 ID（可空）
     *
     * @param membersSummary 全体成员摘要
     *
     * @param context 最近对话上下文
     *
     * @param background 本场背景（可空=日常自发交谈兜底文案）
     *
     * @return 组装后的用户提示词（非空）
     */
    String groupOrchestrator(Long userId, Long projectId, String membersSummary, String context, String background);

    /**
     * 打断恢复提示词（{@code interrupt_resume} 模板：角色信息 + 刺激 + 被打断的任务 + 当前状态 + ToM 段）。
     *
     * @param userId 归属用户 ID
     *
     * @param projectId 项目 ID（可空）
     *
     * @param characterInfo 角色信息
     *
     * @param stimulus 刺激文本
     *
     * @param interruptedTask 被打断的任务
     *
     * @param currentState 当前状态
     *
     * @param tomSection ToM 段（可空）
     *
     * @return 组装后的用户提示词（非空）
     */
    String interruptResume(Long userId, Long projectId, String characterInfo, String stimulus,
                           String interruptedTask, String currentState, String tomSection);

    /**
     * 打断探测提示词（{@code interrupt_probe} 模板：角色信息 + 当前活动 + 刺激）。
     *
     * @param userId 归属用户 ID
     *
     * @param projectId 项目 ID（可空）
     *
     * @param characterInfo 角色信息
     *
     * @param currentActivity 当前活动
     *
     * @param stimulus 刺激文本
     *
     * @return 组装后的用户提示词（非空）
     */
    String interruptProbe(Long userId, Long projectId, String characterInfo, String currentActivity, String stimulus);

    /**
     * 世界事件生成提示词（{@code world_event} 模板：世界观 + 情境）。
     *
     * @param userId 归属用户 ID
     *
     * @param projectId 项目 ID（可空）
     *
     * @param worldSetting 世界观自由文本（可空）
     *
     * @param context 情境
     *
     * @return 组装后的用户提示词（非空）
     */
    String worldEvent(Long userId, Long projectId, String worldSetting, String context);

    /**
     * 世界事件润色提示词（{@code world_event_polish} 模板：世界观 + 草稿 + 情境 + 氛围）。
     *
     * @param userId 归属用户 ID
     *
     * @param projectId 项目 ID（可空）
     *
     * @param worldSetting 世界观自由文本（可空）
     *
     * @param draft 原始事件草稿
     *
     * @param context 情境
     *
     * @param atmosphere 氛围（可空）
     *
     * @return 组装后的用户提示词（非空）
     */
    String worldEventPolish(Long userId, Long projectId, String worldSetting, String draft, String context,
                            String atmosphere);
}

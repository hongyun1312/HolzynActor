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

package com.holzyn.actor.shared.port.world;

import com.holzyn.actor.shared.view.ContentLanguage;
import com.holzyn.actor.shared.view.WorldMode;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 世界设定域门面契约（剩余次批：project 的世界初始化/状态不再直连三个世界服务）。
 *
 * <p><b>谁提供</b>：{@code world} 插件（{@code WorldModeService} / {@code WorldCommonKnowledgeService} /
 * {@code MacroStateService}）。<b>谁消费</b>：project 的世界初始化编排（{@code WorldInitService}）、
 * 初始化状态快照（{@code WorldInitStatusService}）、项目保存后的失效联动（{@code ProjectService}）。</p>
 *
 * <p><b>为什么把「读模式 / 失效缓存 / 生成常识 / 建宏观态」放在同一个端口</b>：它们围绕同一份
 * <b>世界设定</b>——模式（{@link WorldMode}）决定宏观层跑不跑、常识库要不要生成、宏观模板要不要跳过。
 * 初始化编排的每一步都在问同一个问题「这个世界按什么模式建」，拆成四个端口后，
 * 编排方要注入四个 Bean，还得自己保证「读到的是同一次设定」。世界设定只有一份，端口也只该有一个。</p>
 *
 * <p><b>为什么 {@code WorldMode} 在 {@code shared.view}</b>：它是<b>跨模块的世界模式词表</b>
 * （project 的初始化列表、状态快照、world 的宏观调度、worldgen 的工作流选择共用同一套两档），
 * 既不是命令载荷也不是事件，放 {@code dto} 会把「枚举」伪装成「值对象」。</p>
 *
 * <p><b>写操作的事务边界</b>：{@link #generateCommonKnowledge} 内部含 AI 调用，
 * 实现<b>不得</b>包在事务里（§8.1.1）；本端口不要求调用方开事务。</p>
 */
@FrozenApi(since = "1.2.0", owner = "world", status = FrozenApi.Status.DRAFT,
        note = "project 的世界初始化/失效联动收口；WorldMode 取代原四档 WorldTone")
public interface WorldSettingPort {

    /**
     * 项目当前的世界模式。
     *
     * @param projectId 项目 ID
     *
     * @return 世界模式（未设置/实现缺席时返回 {@link WorldMode#NORMAL}）
     */
    WorldMode worldMode(long projectId);

    /**
     * Output language of the world.
     *
     * <p>The authority for every text this backend renders for that world: init console lines,
     * archive labels, clock text and engine summaries follow it instead of assuming Chinese.</p>
     *
     * @param projectId project ID
     *
     * @return resolved language; a world without a stored value returns the default one
     */
    ContentLanguage contentLanguage(long projectId);

    /**
     * 世界模式对应的「叙事边界」句（拼在世界观简介后面，约束模型不越界）。
     *
     * <p><b>为什么边界句由 world 出</b>：措辞是模式语义的一部分（日常一套否定式边界、
     * 正常为空串）。让 agent 侧自己按模式拼句子，就会出现「两处各有一套边界话术」，
     * 而 prompt 里最怕的就是两套口径。</p>
     *
     * @param projectId 项目 ID
     *
     * @return 边界句；实现缺席/正常模式时返回空串（永不 {@code null}）
     */
    String modeBoundary(long projectId);

    /**
     * 失效模式缓存（设定变更后调用，下一次读取重新解析）。
     *
     * @param projectId 项目 ID
     */
    void invalidateWorldMode(long projectId);

    /**
     * 该模式是否跳过宏观模板初始化（日常世界不跑宏观层）。
     *
     * @param projectId 项目 ID
     *
     * @return true=跳过
     */
    boolean macroTemplateSkipped(long projectId);

    /**
     * 宏观模板名称（初始化进度文案用）。
     *
     * @param projectId 项目 ID
     *
     * @return 模板名（无模板/实现缺席时返回空串）
     */
    String macroTemplateName(long projectId);

    /**
     * 确保宏观状态已初始化（幂等；初始化编排的宏观步骤调用）。
     *
     * @param projectId 项目 ID
     */
    void ensureMacroState(long projectId);

    /**
     * 生成世界常识库（含 AI 调用；实现必须异步或快速返回，不得阻塞初始化主流程）。
     *
     * @param userId 归属用户 ID
     *
     * @param projectId 项目 ID
     */
    void generateCommonKnowledge(long userId, long projectId);
}

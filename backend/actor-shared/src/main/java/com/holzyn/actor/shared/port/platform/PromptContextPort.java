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


import com.holzyn.actor.shared.port.character.CrowdRuntimePort;
import com.holzyn.actor.shared.port.memory.CharacterKnowledgePort;
import com.holzyn.actor.shared.port.memory.MemoryQueryPort;
import java.util.List;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 对话上下文注入片段契约（P126； 落地）。
 *
 * <p><b>谁提供</b>：{@code dialogue} 插件（原 {@code ConversationContextService}）。
 * <b>谁消费</b>：agent 的回复管线（单聊/群聊各一次）、dialogue 自己的冻结快照组装器。</p>
 *
 * <p><b>为什么它不是「记忆契约」的一部分</b>：这一段的输入是三种来源拼起来的——
 * 长期记忆（{@link MemoryQueryPort}）、RAG 知识（{@link CharacterKnowledgePort}）、
 * 人群环境（{@link CrowdRuntimePort}），输出是一段带小标题的 prompt 文本。
 * 把它塞进记忆契约，会让「记忆怎么检索」与「对话段落怎么排版」纠缠在一起；
 * 把它留在对话域、只暴露成一段文本，agent 就不必知道这段话是由几个系统拼出来的。</p>
 *
 * <p><b>为什么有两个方法而不是一个</b>：认人方式有两代——按 {@code characterId}（特殊角色）
 * 与按 {@code character_ref}（普通型 NPC 也在内的统一引用）。哪一个更合适由调用方决定
 * （它知道自己手上的对象是什么），而不是让实现去猜。</p>
 *
 * <p><b>异常语义</b>：取不到内容一律返回空串，绝不抛异常——上下文注入是增强链路，
 * 任何一段缺席都只该让 prompt 少一段，不该让整轮对话失败。</p>
 */
@FrozenApi(since = "1.2.0", owner = "dialogue", status = FrozenApi.Status.DRAFT,
        note = "R3-B9 新增：对话 prompt 上下文片段（记忆 + RAG 知识 + 人群环境），"
                + "原 ConversationContextService 的跨域读面")
public interface PromptContextPort {

    /**
     * 按角色 ID 生成上下文片段。
     *
     * @param userId 归属用户 ID（AI/embedding 凭据归属）
     *
     * @param projectId 项目 ID
     *
     * @param characterId 当前角色 ID（可空=仅项目级记忆/知识）
     *
     * @param lastUserText 最近一条用户消息（作检索 query；可空=不检索知识）
     *
     * @param excludeTexts 需要剔除的历史文本（去重用；可空）
     *
     * @return 上下文文本（无可用内容返回空串，永不 {@code null}）
     */
    String promptContextOf(long userId, long projectId, Long characterId, String lastUserText,
                           List<String> excludeTexts);

    /**
     * 按统一角色引用生成上下文片段（普通型 NPC 走 ref 版记忆注入）。
     *
     * @param userId 归属用户 ID
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 统一角色引用（{@code npc:{id}}；可空=仅项目级）
     *
     * @param lastUserText 最近一条用户消息（可空）
     *
     * @param excludeTexts 需要剔除的历史文本（可空）
     *
     * @return 上下文文本（无可用内容返回空串，永不 {@code null}）
     */
    String promptContextByRef(long userId, long projectId, String characterRef, String lastUserText,
                              List<String> excludeTexts);
}

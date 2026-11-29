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
import com.holzyn.actor.shared.dto.CompanionBriefView;
import com.holzyn.actor.shared.dto.CompanionDraft;
import com.holzyn.actor.shared.dto.CompanionPatch;
import com.holzyn.actor.shared.dto.CompanionView;

import java.util.List;
import java.util.Optional;

/**
 * 陪伴角色的主档读写入口（P169）。
 *
 * <p><b>陪伴角色不属于任何世界</b>：它可以完全没有项目（陪伴空间），也可以被挂到某个项目下，
 * 甚至跨世界入场。因此主档住在目录库而不是世界库——放进世界库会让「同一个角色在两个世界是两条记录」，
 * 记忆、日记、心情随之各自分叉，用户看到的就不再是"同一个她"。{@link #list()} 之所以不接收项目参数，
 * 也是这条事实的直接结论：陪伴空间的角色与某项目的角色必须能被同一张列表读出来。</p>
 *
 * <p><b>为什么人设以 JSON 文本进出</b>：人设是 11 维同构档案（与世界侧角色卡共用同一套结构），
 * 把它展开成 Java 类型会让「档案加一维」变成一次冻结契约的变更，而档案本身还在演进。
 * 契约只承诺「这是一份可解析的 JSON」，解析与校验留在提供方——这也是
 * {@code ActionPlanPort} 只返回 {@code actionJson} 的同一裁定。</p>
 *
 * <p><b>为什么列表用另一份视图</b>：{@link #list()} 要的是「她最近说了什么、有没有未读」，
 * 而 {@link #find(long)} 要的是「她的整份人设与系统提示词」。用同一个 record 兼服务两者，
 * 会让列表接口把每个角色的整段提示词都读进内存——那是几千字乘以角色数，而列表一刷新就会跑一次。</p>
 */
@FrozenApi(since = "1.2.0", owner = "companion", status = FrozenApi.Status.DRAFT,
        note = "主档在目录库；删除为软删，对话与记忆不随之物理删除")
public interface CompanionPort {

    /**
     * 创建陪伴角色。
     *
     * <p>创建只做「建档」：人设与系统提示词按 {@code templateKey} 套默认模板（缺省即鲸鲸式模板），
     * 不在这里调 AI 生成人设——建角色是本地动作，用户等不起一次模型往返。</p>
     *
     * @param draft 创建请求（{@code name} 必填；{@code projectId} 为空表示陪伴空间）
     *
     * @return 新角色主档（非空）
     *
     * @throws IllegalArgumentException 必填项缺失或引用不存在的模板
     */
    CompanionView create(CompanionDraft draft);

    /**
     * 按 ID 读取主档。
     *
     * @param companionId 陪伴角色 ID
     *
     * @return 主档；不存在或已软删时为空
     */
    Optional<CompanionView> find(long companionId);

    /**
     * 列出全部在读的陪伴角色（含陪伴空间与挂在项目下的），按最近活跃倒序。
     *
     * <p>「最近活跃」用最后一条消息时间，没有消息时退回创建时间：列表的第一屏应该是"刚聊过的她"，
     * 而不是按 ID 排序。</p>
     *
     * @return 列表（非空；无角色时为空列表）
     */
    List<CompanionBriefView> list();

    /**
     * 更新主档的可编辑字段。
     *
     * <p>补丁语义：字段为 {@code null} 表示「本次不改」，而不是「清空」。这样前端只提交改动过的
     * 字段就够了，也不会因为漏传一项而把用户的设定抹掉——「保存后称呼没了」这类事故，根因都是
     * 把部分更新当成了整体替换。</p>
     *
     * @param companionId 陪伴角色 ID
     *
     * @param patch 补丁（各字段可空）
     *
     * @return 更新后的主档（非空）
     *
     * @throws IllegalArgumentException 角色不存在，或补丁里的时区/模板无法识别
     */
    CompanionView update(long companionId, CompanionPatch patch);

    /**
     * 软删陪伴角色。
     *
     * <p>软删只影响「还能不能出现在列表里、还能不能对话」；历史消息、日记、记忆保留，
     * 因为它们是用户已经发生过的经历，误删后无法重建。重复删除按幂等处理，不抛异常。</p>
     *
     * @param companionId 陪伴角色 ID
     */
    void delete(long companionId);
}

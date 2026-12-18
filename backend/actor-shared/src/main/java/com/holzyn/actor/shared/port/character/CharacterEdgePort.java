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

import com.holzyn.actor.shared.dto.character.CharacterEdgeDraft;
import com.holzyn.actor.shared.contract.FrozenApi;
import com.holzyn.actor.shared.port.CharacterQueryPort;

/**
 * 角色关系边写入契约（入边批次 · growth 段；P111）。
 *
 * <p><b>谁提供</b>：{@code npc} 插件（{@code actor_character_relation} 一行）。
 * <b>谁消费</b>：{@code growth} 的生育（亲子/同胞边）、婚配（恋爱/婚姻边）、死亡链路（婚姻边终止）。</p>
 *
 * <p><b>为什么不复用 {@link CharacterRelationPort}</b>：那个端口是 {@code agent} 的「好感/信任增量」面
 * ——它只改两列数值、且要求关系行已经存在。成长域写的是<b>结构性边</b>：建边（恋爱成立、孩子出生）、
 * 升级边（恋爱 → 婚姻）、终止边（丧偶）。两类写入的幂等规则与触发时机完全不同：
 * 增量面怕并发覆盖，结构面怕重复建边。合成一个端口只会让「谁在建边」这个问题失去唯一答案。</p>
 *
 * <p><b>为什么读不在这里</b>：关系行的读面已经是 {@link CharacterQueryPort#relationsOfProject} →
 * {@code CharacterRelationView}（含 id、类型、状态、描述、好感、信任），足够画谱系、算面具情境、
 * 选求婚对象。再开一个读方法就是同一张表的第二份投影。</p>
 *
 * <p><b>为什么没有 {@code deleteById}</b>：死亡链路终止婚姻的语义是「这个人相关的婚姻边不再存在」，
 * 而不是「删掉第 42 行」。按 id 删会把「哪些行该删」的判断推回调用方——那正是
 * 刚刚收掉的 {@code findByProjectId().stream().filter(...).deleteAll(...)}。这里用
 * {@link #removeEdgesOf} 按「角色 + 类型」表达意图。</p>
 *
 * <p><b>为什么实现方不自己开事务</b>：与其余端口一致（§5.4 T2）——仓储的单次 {@code save}/{@code delete}
 * 自带短事务，端口层不再包一层，避免与调用方（引擎 tick）的事务边界打架。</p>
 */
@FrozenApi(since = "1.2.0", owner = "npc", status = FrozenApi.Status.DRAFT,
        note = "P111；growth 的关系结构写面（建边/升级/终止）")
public interface CharacterEdgePort {

    /**
     * 建立或刷新一条有向关系边（同 {@code (projectId, fromId, toId, relationType)} 幂等）。
     *
     * <p><b>为什么是「有向」</b>：库里的关系表是有向的（{@code from_character_id}/{@code to_character_id}），
     * 婚配写双向两行、亲子写父→子/母→子、恋爱写单向或双向都由调用方决定——
     * 那是各业务的语义，端口只负责「把你要的这一行写成这样」。</p>
     *
     * <p><b>为什么已存在时是「刷新」而不是「跳过」</b>：同一条恋爱边在「心动 → 求婚 → 成婚」过程中
     * 会被反复写（状态从 {@code intimate} 到 {@code married}），跳过会让状态停在第一次写入的值。</p>
     *
     * @param draft 关系边草稿
     */
    void upsertEdge(CharacterEdgeDraft draft);

    /**
     * 删除项目内与某角色相关、指定类型的全部关系边（{@code null} 类型=不限类型）。
     *
     * <p>用于「丧偶」与「角色离世」：婚姻边必须消失（否则再婚判定会看到两个配偶），
     * 而亲属边与恋爱边保留（历史与记忆仍然成立）。</p>
     *
     * @param projectId 项目 ID
     *
     * @param npcRef 角色引用（{@code npc:{id}}）
     *
     * @param relationType 关系类型（{@code null}=不限类型）
     */
    void removeEdgesOf(long projectId, String npcRef, String relationType);

    /**
     * 把一条边的类型<b>改写</b>成草稿声明的类型（同 {@code (fromId, toId)} 的第一条边；无则新建）。
     *
     * <p><b>为什么 {@link #upsertEdge} 不够</b>：那是「按 {@code (from,to,type)} 定位一行再刷新」，
     * 类型是<b>定位键</b>，所以它建不出「相识 → 心动」这种类型迁移——旧行是
     * {@code ACQUAINTANCE}，新类型 {@code ROMANTIC} 在库里找不到，于是又建了一行，
     * 同一对角色之间出现两条边（前端图谱把两条边并成一条，看上去像「关系类型随机」）。
     * 婚配链路（心动 {@code ROMANTIC} → 成婚 {@code MARRIAGE}）与恋爱登记都属于这一类，
     * 它们要的是「这一对之间现在算什么关系」，而不是「这一对之间多了一条新关系」。</p>
     *
     * <p><b>为什么仍由调用方给齐描述/状态/数值</b>：类型迁移总是伴随语义迁移
     * （恋爱写入 {@code courting} 元数据、成婚写入 {@code married} 元数据并抬高好感/信任），
     * 端口不该替业务决定「升格后的默认值」。可空字段=不动。</p>
     *
     * @param draft 关系边草稿（{@code relationType} 必填）
     */
    void promoteEdge(CharacterEdgeDraft draft);

    /**
     * 写入「这一对角色<b>当前</b>的关系数值」：好感 / 信任 / 状态 / 最近互动时间；行不存在则建行。
     *
     * <p><b>为什么要与 {@link #upsertEdge} 分成两个动词</b>：<b>定位键不同</b>。
     * {@code upsertEdge} 按 {@code (from, to, relationType)} 定位——同一对角色之间允许并存
     * 「师徒」与「亲缘」两条结构边，类型是身份的一部分。而动态关系是「每一对角色只有一条当前关系」：
     * 类型会迁移（相识 → 心动 → 婚配），若也按类型定位，迁移那一刻就会新建一行，
     * 同一对角色出现两条边（v1.0 实测：前端图谱把两条并成一条，看起来像「类型随机」）。
     * 一个按类型定位、一个按角色对定位，合成一个方法就必然要一个 boolean 开关——
     * 而「这个开关该传什么」正是调用方最容易传错的地方。</p>
     *
     * <p><b>为什么草稿里只有 id 没有引用/姓名</b>：与 {@link #upsertEdge} 同一条纪律——
     * {@code from_ref}/{@code from_name} 是 id 的派生快照，由提供方反查，
     * 调用方（动态关系）不需要知道这三件套怎么拼。</p>
     *
     * <p><b>为什么返回主键而不是 {@code void} 或整行</b>：调用方紧接着要发一条 {@code kind=relation}
     * 世界事件，事件正文与幂等键都要关系行主键（{@code learning:rel:{id}:{nano}}）。
     * 返回整行则要在提供方再复制一份 {@code CharacterRelationView} 映射——同一张表的第二份投影；
     * 而写入的数值本来就是调用方算出来的，它不需要读回来。</p>
     *
     * <p><b>为什么 {@code lastInteractionAt} 可空</b>：群聊双向互动的「先建两边、再加 delta」
     * 需要只建基线、不刷新互动时间（否则一次群聊会被记成两次互动）。</p>
     *
     * @param draft 关系边草稿（{@code affinity}/{@code trust}/{@code relationState} 一般非空）
     *
     * @return 写入后的关系行主键；未写入返回 {@code null}
     */
    Long applyCurrentState(CharacterEdgeDraft draft);
}

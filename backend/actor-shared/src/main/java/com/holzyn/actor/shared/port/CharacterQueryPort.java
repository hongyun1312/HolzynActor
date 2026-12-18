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

import com.holzyn.actor.shared.dto.character.CharacterBrainView;
import com.holzyn.actor.shared.dto.character.CharacterGoalView;
import com.holzyn.actor.shared.dto.character.CharacterProfileView;
import com.holzyn.actor.shared.dto.character.CharacterRefView;
import com.holzyn.actor.shared.dto.character.CharacterRelationView;
import com.holzyn.actor.shared.dto.character.CharacterView;

import com.holzyn.actor.shared.port.character.CharacterCommandPort;
import java.util.List;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 角色只读查询契约（P01； 先落记忆侧用到的六条查询）。
 *
 * <p><b>为什么是一个「组合端口」而不是五个小端口</b>：这六条查询全部指向同一批表
 * （{@code actor_profile} / {@code actor_agent_profile} / {@code actor_character_goal} /
 * {@code actor_character_relation}），且都由 npc 构件提供。拆成五个端口只是让消费者多注入五次，
 * 提供方多写五个适配器——«按表的归属划分端口»，不是按查询划分。</p>
 *
 * <p><b>为什么视图里没有实体方法名</b>：视图是<b>投影</b>，不是实体的别名。调用方拿到
 * {@link CharacterView} 后不能 {@code save}、不能懒加载关系——这正是「插件不许碰别人的表」的落地方式。</p>
 *
 * <p><b>为什么 id 参数是原始类型而返回值可空</b>：调用方永远先有 id 才发问（没有 id 时它自己提前返回），
 * 而「查不到」是正常业务态（角色可能已被删）。所以参数不可空、返回 {@code null} 表示不存在。</p>
 */
@FrozenApi(since = "1.2.0", owner = "npc", status = FrozenApi.Status.DRAFT,
        note = "P01 的只读子集；写侧（CharacterCommandPort）等真实调用方迁移时再拆")
public interface CharacterQueryPort {

    /**
     * 按 ID 查角色档案。
     *
     * @param characterId 角色 ID
     *
     * @return 视图；不存在返回 {@code null}
     */
    CharacterView characterOf(long characterId);

    /**
     * 按「ID + 项目」查角色档案（归属校验用）。
     *
     * @param characterId 角色 ID
     *
     * @param projectId 项目 ID
     *
     * @return 视图；不存在或不属于该项目返回 {@code null}
     */
    CharacterView characterInProject(long characterId, long projectId);

    /**
     * 特殊 NPC 的脑力档位。
     *
     * @param characterId 角色 ID
     *
     * @return 视图；无档案行返回 {@code null}
     */
    CharacterBrainView brainOf(long characterId);

    /**
     * 角色的 active 长期目标（按创建时间倒序）。
     *
     * @param projectId 项目 ID
     *
     * @param agentRef 角色引用
     *
     * @return 目标视图列表（永不 {@code null}）
     */
    List<CharacterGoalView> activeGoals(long projectId, String agentRef);

    /**
     * 项目内全部角色关系（关键关系渲染用）。
     *
     * <p>不做「按角色过滤」：过滤规则（双向 id 匹配 + 双向 ref 匹配）是渲染方的语义，
     * 且换了渲染角度就是另一套规则。提供方只给全量，调用方自己挑。</p>
     *
     * @param projectId 项目 ID
     *
     * @return 关系视图列表（永不 {@code null}）
     */
    List<CharacterRelationView> relationsOfProject(long projectId);

    /**
     * 查「这一对角色之间<u>当前</u>的那条关系行」（有向：from → to）。
     *
     * <p><b>为什么需要这个「按角色对取一行」的读法</b>：关系动力学要在写入前读到当前数值
     * （好感/信任是增量累加，必须先有旧值才能算新值并做饱和整形），而「哪一行是这一对的」
     * 这条匹配规则不能复制到调用方——存量行有 {@code from_character_id=0} 只填了 ref 的老数据，
     * 也有两端都只填了姓名快照的幽灵行。规则一旦在调用方重写一遍，
     * 就会出现「写进 A 行、读的是 B 行」的双行漂移（v1.0 实测：同一对角色出现「一边 55、一边 0」）。</p>
     *
     * <p><b>为什么参数是「id + ref」而不是解析好的端点对象</b>：{@code shared} 里没有端点类型，
     * 而有向关系的定位只需要这两个值。{@code ref} 可空（只按 id 匹配），
     * {@code id} 恒为正——调用方必须先解析成功才有 id。</p>
     *
     * <p><b>为什么同一对之间有多个类型时只返回一条</b>：这个方法的语义是「当前关系」，
     * 而动态关系按纪律每对只有一条；结构边（师徒/亲缘）不走这个读法。</p>
     *
     * @param projectId 项目 ID
     *
     * @param fromCharacterId 起点角色 ID（正数）
     *
     * @param fromRef 起点角色引用（{@code npc:{id}}；可空=只按 id 匹配）
     *
     * @param toCharacterId 终点角色 ID（正数）
     *
     * @param toRef 终点角色引用（同上）
     *
     * @return 关系视图；不存在返回 {@code null}
     */
    CharacterRelationView relationBetween(long projectId, long fromCharacterId, String fromRef,
                                          long toCharacterId, String toRef);

    /**
     * 是否普通型 NPC（{@code actor_profile.type=common}）。
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用
     *
     * @return true=普通型
     */
    boolean isCommonNpc(long projectId, String characterRef);

    /**
     * 是否特殊型 NPC（{@code actor_profile.type=special}）。
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用
     *
     * @return true=特殊型
     */
    boolean isSpecialNpc(long projectId, String characterRef);

    /**
     * 项目内未删除角色的极简引用（id + name）。
     *
     * <p><b>为什么和 {@link #profilesOfProject} 并存</b>：worldgen 的角色落库要先做「同项目同名跳过」
     * 的幂等索引，只需要两列；而 story-plan 的角色摘要要 11 列。用一个方法同时服务两者，
     * 会让幂等判定白白多读 9 列 × N 个角色（40 人世界就是 400 次列读取）。</p>
     *
     * @param projectId 项目 ID
     *
     * @return 引用列表（无角色时为空列表，永不 {@code null}）
     */
    List<CharacterRefView> refsOfProject(long projectId);

    /**
     * 项目内未删除角色的档案摘要（按 ID 升序）。
     *
     * @param projectId 项目 ID
     *
     * @return 摘要列表（无角色时为空列表，永不 {@code null}）
     */
    List<CharacterProfileView> profilesOfProject(long projectId);

    /**
     * 单个角色的档案摘要（按 ID 直取）。
     *
     * <p>与 {@link #profilesOfProject} 区别只有形状：这里是「已知 ID 取一行」，不存在返回
     * {@code null}；那里是「一个项目的全部」。世界侧 17 处调用属于前者（拿到 ref 反查档案）。</p>
     *
     * @param characterId 角色 ID
     *
     * @return 摘要；不存在（含已软删）返回 {@code null}
     */
    CharacterProfileView profileOf(long characterId);

    /**
     * 单个角色的名字（<b>含软删行</b>）。
     *
     * <p><b>为什么不让调用方写 {@code profileOf(id).name()}</b>：对话链路每次组装上下文/落消息都要
     * 把 {@code npc:{id}} 翻译成名字（8 处调用点），而它们只需要一列。{@link #profileOf} 会顺带
     * 构造 21 个组件的 record，更要紧的是它的口径是「<b>未</b>软删」——角色被软删之后，
     * 历史消息里的名字不该跟着消失（那里是已发生的事实，不是当前名册）。两处差异都在细节里，
     * 用一个同名方法表达「就要名字、且历史照给」比在消费方写注释更可靠。</p>
     *
     * @param characterId 角色 ID
     *
     * @return 角色名；不存在（连行都没有）返回 {@code null}
     */
    String nameOf(long characterId);

    /**
     * 角色所属项目 ID（；只回答「这个角色属于哪个世界」，不做归属校验）。
     *
     * <p><b>为什么不复用 {@link #profileOf}</b>：调用方（定时器/调度壳）拿到这个值只为
     * 判断「该世界暂停了没」「该项目的实时决策激活了没」——它不需要那一整行档案。
     * 为此拉一行档案会让人误以为「这里可以顺便读点别的」，而真正需要的只是这一个量。</p>
     *
     * @param characterId 角色 ID
     *
     * @return 项目 ID；角色不存在返回 {@code null}
     */
    Long projectIdOf(long characterId);

    /**
     * 按「ID + 项目」取档案摘要（归属校验用）。
     *
     * @param characterId 角色 ID
     *
     * @param projectId 项目 ID
     *
     * @return 摘要；不存在或不属于该项目返回 {@code null}
     */
    CharacterProfileView profileInProject(long characterId, long projectId);

    /**
     * 项目内指定类型、且（可选）落在指定地点的未删除角色（按 ID 升序）。
     *
     * <p><b>为什么两个过滤条件合并成一个方法</b>：世界图谱有 3 个调用分支（只按地点 / 只按类型 /
     * 全量），但三者指向同一条 SQL 骨架，差别只在 {@code where} 多不多一个条件。拆成三个方法会让
     * 「过滤条件写错一半」变成三种可能；一个方法 + 可空参数只有一种错法。</p>
     *
     * @param projectId 项目 ID
     *
     * @param locationId 地点 ID（{@code null}=不按地点过滤）
     *
     * @param type 角色类型（{@code null}=不按类型过滤）
     *
     * @return 摘要列表（空时为空列表）
     */
    List<CharacterProfileView> profilesOfProject(long projectId, Long locationId, String type);

    /**
     * 按一批 ID 取档案摘要（缺失的 ID 直接跳过）。
     *
     * @param characterIds 角色 ID 列表（{@code null}/空返回空列表）
     *
     * @return 摘要列表（顺序不保证，调用方按需索引）
     */
    List<CharacterProfileView> profilesOf(List<Long> characterIds);

    /**
     * 全局未删除角色（跨项目，按 ID 升序）。
     *
     * <p>只服务「后台补齐」这类遍历：没有项目范围时按项目拆循环会漏掉无项目归属的行。</p>
     *
     * @return 摘要列表（空时为空列表）
     */
    List<CharacterProfileView> profilesNotDeleted();

    /**
     * 项目内角色档案（<b>含软删行</b>，按 ID 升序）。
     *
     * <p><b>为什么不合并进 {@link #profilesOfProject(long)}</b>：那个方法的语义是「当前角色」，
     * 这个方法要的是「这个项目曾经有过谁」。中观轮派与信息扩散点名都要看到已软删的行——
     * 少读它们会让「昨天还在的邻居」今天从扩散名单里消失，而库里的历史记录并没有删。</p>
     *
     * @param projectId 项目 ID
     *
     * @return 摘要列表（空时为空列表）
     */
    List<CharacterProfileView> profilesOfProjectIncludingDeleted(long projectId);

    /**
     * 全局角色档案（<b>含软删行</b>，跨项目，按 ID 升序）。
     *
     * <p><b>为什么需要「含软删」的全量遍历</b>：启动期的存量补齐（位置归一）必须覆盖每一行——
     * 已软删的角色可能被恢复，缺了 {@code location_id} 恢复后就成了「位置未知」。
     * 这与 {@link #profilesNotDeleted()} 是两种口径：那个服务「当前世界的遍历」，
     * 这个服务「库里的历史行」，合并会让其中一方悄悄变成另一个。</p>
     *
     * @return 摘要列表（空时为空列表）
     */
    List<CharacterProfileView> profilesIncludingDeleted();

    /**
     * 按「项目 + 名称」取档案摘要（同名多行时取 ID 最小的一条）。
     *
     * @param projectId 项目 ID
     *
     * @param name 角色名（精确匹配）
     *
     * @return 摘要；不存在返回 {@code null}
     */
    CharacterProfileView profileByName(long projectId, String name);

    /**
     * 项目内未删除角色数。
     *
     * @param projectId 项目 ID
     *
     * @return 角色数（无角色为 0）
     */
    long countOfProject(long projectId);

    /**
     * 项目内指定类型的角色数（<b>含软删</b>）。
     *
     * <p><b>为什么这个不排除软删</b>：调用方（宏观涌现）问的是「这个世界里曾经有过多少个特殊 NPC」，
     * 用来决定是否还值得为它生成涌现叙事——被软删的角色仍然是这个世界的历史。
     * 这不是漏写过滤条件，是既有 {@code countByProjectIdAndType} 的口径，原样保留。</p>
     *
     * @param projectId 项目 ID
     *
     * @param type 角色类型
     *
     * @return 角色数
     */
    long countOfProject(long projectId, String type);

    /**
     * 项目内指定类型、且未软删的角色数。
     *
     * <p><b>为什么不能复用上面那两个同名重载</b>：那两个的口径故意不同——
     * {@link #countOfProject(long)} 未软删、{@link #countOfProject(long, String)} <b>含</b>软删
     * （宏观涌现要数「这个世界曾经有过多少特殊 NPC」）。世界初始化的「角色/居民这一步做过没有」
     * 问的是「现在还在的角色有没有」，两个旧方法都给不出正确答案：用前者会把普通居民算成特殊角色，
     * 用后者会把已删除的角色当成已完成。第三种口径只能有第三个名字——
     * 再加一个 {@code countOfProject} 重载，读代码的人就再也猜不到哪个是哪个了。</p>
     *
     * @param projectId 项目 ID
     *
     * @param type 角色类型（{@code special}/{@code common}/{@code crowd}…）
     *
     * @return 角色数（无匹配为 0）
     */
    long countActiveOfProject(long projectId, String type);

    /**
     * 角色是否存在、属于该项目且未被软删（一次判定，不返回实体/视图）。
     *
     * <p><b>为什么单开一个布尔方法</b>：干预链路（assistant 的「点名某个 NPC」）需要的是
     * 三条同时成立的<b>校验</b>——存在、归属、未软删——而不是一份档案。让调用方拿
     * {@link #profileInProject} 再自己补一句「deleted 呢」，就必须把软删列加进视图，
     * 而那会一次性改掉十几个消费者的构造点（视图是 record，加一个组件就全断）。
     * 判定留在提供方，消费方只问一个是非题。</p>
     *
     * @param characterId 角色 ID
     *
     * @param projectId 项目 ID
     *
     * @return true=存在、属于该项目且未软删
     */
    boolean existsActive(long characterId, long projectId);

    /**
     * 角色的归一类型（{@code special}/{@code common}/{@code crowd}…）。
     *
     * <p><b>为什么不复用 {@code isSpecialNpc}</b>：沙盘要按类型写 {@code actor_sandbox_state.npc_type}
     * 并决定同步哪张表（角色档案 / 人群运行时）。只给一个是非题，调用方就会在「不是特殊」时
     * 自己猜成 {@code common}——而实际还有人群这一档。</p>
     *
     * <p><b>为什么入参是 ref 而不是 id</b>：沙盘与干预链路的入口都是 {@code npc:{id}} 字符串，
     * 让调用方先解析 ID 再传回来，等于把 {@code NpcRefs} 的解析规则复制到每个模块
     * （{@code shared.util.NpcRefs} 是唯一口径）。</p>
     *
     * @param projectId 项目 ID
     *
     * @param characterRef 角色引用
     *
     * @return 归一类型；角色不存在/不属于该项目时返回 {@code null}
     */
    String typeOf(long projectId, String characterRef);

    /**
     * 按引用解析 NPC 类型，<b>不做项目校验</b>。
     *
     * <p><b>为什么需要这个「宽松」变体</b>：脑力配置的解析入口只拿到角色引用，没有项目上下文
     * （引用本身就是 {@code npc:{id}}，全局唯一）。若强行套用 {@link #typeOf(long, String)}
     * 就必须编一个 {@code projectId}——而编出来的 ID 会让「项目归属校验」恒假，
     * 普通 NPC 被解析成特殊型，于是给每个居民都建一套 full 档脑子（AI 成本直接失控）。</p>
     *
     * @param characterRef 角色引用（{@code npc:{id}}；兼容历史前缀）
     *
     * @return {@code special}/{@code common}；解析器未装配或引用不合法返回 {@code null}
     */
    String typeOfLenient(String characterRef);

    /**
     * 取角色档案并校验「未被软删」（不属于任何用户；控制台/内部接口用）。
     *
     * <p><b>为什么端口来抛异常</b>：这是<b>已有行为</b>的搬运——{@code CharacterService.requireOwned}
     * 在角色不存在或已软删时抛 {@code BizException(404)}，那条错误信息是接口契约的一部分
     * （前端据此显示「角色不存在」）。让调用方各自判空再抛，等于把 404 的文案复制到 N 个控制器里，
     * 而且第一个漏写的地方会把 500 抛给用户。</p>
     *
     * @param characterId 角色 ID
     *
     * @return 档案摘要（非空）
     *
     * @throws com.holzyn.actor.shared.error.BizException 404：角色不存在或已软删
     */
    CharacterProfileView requireOwned(long characterId);

    /**
     * 取角色档案并校验「未被软删 + 属于该用户」（用户态接口用）。
     *
     * @param characterId 角色 ID
     *
     * @param userId 用户 ID（{@code null}=不校验归属）
     *
     * @return 档案摘要（非空）
     *
     * @throws com.holzyn.actor.shared.error.BizException 404：角色不存在/已软删/不属于该用户
     */
    CharacterProfileView requireOwned(long characterId, Long userId);
}

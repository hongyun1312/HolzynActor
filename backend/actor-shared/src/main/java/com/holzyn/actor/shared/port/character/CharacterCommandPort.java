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

import com.holzyn.actor.shared.dto.character.CardGenerationSummary;
import com.holzyn.actor.shared.dto.character.CharacterDraft;
import com.holzyn.actor.shared.dto.character.NewbornDraft;
import com.holzyn.actor.shared.contract.FrozenApi;
import com.holzyn.actor.shared.port.CharacterQueryPort;

/**
 * 角色写入契约（P04）。
 *
 * <p><b>为什么不给 {@link CharacterQueryPort} 加写方法</b>：那个端口的六个消费模块
 * （记忆/对话/世界）都只读，给只读端口加一个 {@code ensurePlayerCharacter} 会让「谁可以创建角色」
 * 这个问题在每个消费模块的编译期都变成「可以」。读写分开之后，只有真的需要建行的模块
 * 才注入这个端口——目前是对话回写一处。</p>
 *
 * <p><b>为什么只暴露「玩家角色」这一件事</b>：{@code actor_profile} 的其余写入路径
 * （worldgen 批量落库、成长建档、地点回填）各有各的入口与幂等规则，硬塞进一个端口只会让
 * 「这个端口能写什么」失去边界。这里是按<b>真实调用方</b>开的第一个口子，不是按表开的。</p>
 *
 * <p><b>再开两个口子</b>：{@link #createCharacter}（project 的两条建档链
 * 原本直连 {@code CharacterService}）与 {@link #generateCards}（世界初始化的角色卡步骤原本直连
 * {@code CharacterCardService}）。两者都是「建/补 {@code actor_profile} 的行」，与既有两条同属本表；
 * 不开新端口是因为一张表两个写入口正是 §8.1.4 要禁止的形态。</p>
 *
 * <p><b>再开四个口子</b>：{@link #applyPersona} / {@link #applyStage} /
 * {@link #applyBrainTier} / {@link #registerNewborn}。成长域的四个服务原本各自
 * {@code findById → setXxx → save}，直写 {@code actor_profile} 的 {@code persona_json} /
 * {@code stage} / {@code age} / {@code birth_game_second} / {@code brain_tier} 五列。
 * <b>为什么仍是「加方法」而不是「给新端口」</b>：这张表已经有四个写入口了（玩家行、地点补齐、
 * 建档、角色卡），再开第五个只会让「谁能写这一行」更模糊；<b>为什么按动词而不是按列</b>：
 * 成长域的每次写入都是一个有名字的生命事件（人格修订 / 阶段跨越 / 脑力定档 / 出生登记），
 * 把它们压成一个 {@code patch(characterId, 一堆可空列)} 会把「谁在什么时候改了哪一列」这条
 * 审计线索埋掉——而成长日志（{@code actor_growth_shift_log}）恰恰要靠它对齐。</p>
 */
@FrozenApi(since = "1.2.0", owner = "npc", status = FrozenApi.Status.DRAFT,
        note = "第 141 次；第 146 次扩 createCharacter/generateCards；第 148 次扩成长域四个写入动词")
public interface CharacterCommandPort {

    /**
     * 确保项目内存在「玩家同构角色」行（幂等：已有则复用）。
     *
     * <p><b>为什么返回 ID 而不是角色档案</b>：调用方（对话回写）只需要一个 {@code npc:{id}} 引用
     * 拼进参与者列表；把整行搬过去会让它开始读 {@code stage}/{@code persona_json} 等它不用的列。
     * 视图要读就再走 {@link CharacterQueryPort}，两件事不混。</p>
     *
     * <p><b>为什么参数是 {@code Long} 可为空</b>：开关关闭或入参缺失时该方法<b>按业务返回 null</b>
     * （而不是抛异常），调用方据此「事件不含玩家」继续走——用原始类型会把「不给玩家」变成
     * 调用方的 NPE。</p>
     *
     * @param projectId 项目 ID（可空）
     *
     * @param userId 玩家账号 ID（可空）
     *
     * @return 玩家角色 ID；未开启/入参缺失/创建失败返回 {@code null}
     */
    Long ensurePlayerCharacter(Long projectId, Long userId);

    /**
     * 把玩家角色行在世界内的称呼改成化身的名字（化身入场时同步一次）。
     *
     * <p><b>为什么以化身名为准</b>：NPC 的感知、关系、记忆都按「他在这世界里叫什么」写的，
     * 而 {@code 账号昵称} 是账号侧的事实。玩家以「旅人」入场、档案里却叫「行脚客」时，
     * 关系表、记忆摘要与 NPC 嘴里的称呼会长期对不上（同一具身体两个身份）。
     * 这里只改名字一列，不动 {@code player_user_id} 等账号归属。</p>
     *
     * @param projectId 项目 ID（可空=不做事）
     *
     * @param name 世界内称呼（可空/空白=不做事；超长按列宽截断）
     */
    void syncPlayerName(Long projectId, String name);

    /**
     * 把角色的常用地点归一到地点表（{@code actor_profile.location_id}）。
     *
     * <p><b>只补空、不覆盖</b>：地点表改名后旧引用保留快照语义（既有 {@code location_id}
     * 代表「当时归一到了哪个地点」），覆盖它会让历史位置在改名后整体漂移。
     * 因此这不是通用的 {@code updateLocation}，而是「补齐缺失」——名字即约束。</p>
     *
     * <p><b>为什么由世界侧的启动补齐调用</b>：存量数据的归一逻辑（文本 → 地点行）在世界侧
     * （{@code LocationNormalizationService}），而 {@code location_id} 列属于 npc 表；
     * 世界算出该填什么，npc 决定怎么填。</p>
     *
     * @param characterId 角色 ID
     *
     * @param locationId 地点 ID（归一结果）
     */
    void assignLocationIfAbsent(long characterId, long locationId);

    /**
     * 按草稿新建一个角色（单行写入；不做去重，去重是调用方的幂等规则）。
     *
     * <p><b>为什么返回 ID 而不是档案</b>：两个真实调用方（导入 / 世界解析）都只做计数，
     * 拿 ID 是为了让「要不要顺手记一行日志」由调用方决定；返回视图会让 project 侧又开始读
     * {@code persona_json} 等它不用的列。</p>
     *
     * <p><b>为什么去重不在这里</b>：导入链路按「同名跳过」幂等，世界解析按「本次分段里的名字」
     * 建——两套规则不同，且都属于调用方自己的编排语义。端口只负责「给我一份草稿，建一行」，
     * 把两套规则合并进来就会出现第三个「什么是重复角色」的判定。</p>
     *
     * @param projectId 项目 ID
     *
     * @param draft 建档草稿（{@code name} 必填）
     *
     * @return 新角色 ID
     */
    Long createCharacter(long projectId, CharacterDraft draft);

    /**
     * 为项目内角色批量生成角色卡（{@code actor_profile.persona_json}，含 AI 调用）。
     *
     * <p><b>为什么按「全量 / 只补缺」两档而不是传角色列表</b>：挑选逻辑不是参数，是两种业务语义——
     * 全量重生成（用户在设置页点「全部重做」）与只补未建档（新建世界的幂等步骤）。
     * 传一个 {@code List<Long>} 会让调用方去查「谁还没建档」，那正是提供方的判断。</p>
     *
     * <p><b>为什么返回计数而不是每角色结果</b>：世界初始化的日志只需要「新生成几张、跳过几张」；
     * 逐角色明细属于角色页的一键生成端点（它直接调 {@code CharacterCardService}，不经本端口）。</p>
     *
     * @param projectId 项目 ID
     *
     * @param regenerateAll true=全量重生成；false=只补未建档的角色
     *
     * @return 生成/跳过计数
     */
    CardGenerationSummary generateCards(long projectId, boolean regenerateAll);

    /**
     * 人格修订落库（{@code persona_json} + {@code persona_version} 两列，同一行同一次写入）。
     *
     * <p><b>为什么两列必须一起给</b>：{@code persona_version} 是「档案修订到第几版」的版本号，
     * 与 {@code persona_json} 分离写入会出现「新档案配旧版本号」——下游的系数重算与角色卡缓存
     * 都以版本号为失效依据，配错一次就会用旧系数跑一整天。</p>
     *
     * <p><b>为什么不让调用方传整行</b>：成长域只改这两列；把实体交出去等于把
     * {@code stage}/{@code location_id} 等它不该动的列一起开放。</p>
     *
     * @param characterId 角色 ID
     *
     * @param personaJson 结构化人格 JSON 原文（非空）
     *
     * @param personaVersion 新的版本号（调用方保证单调递增）
     */
    void applyPersona(long characterId, String personaJson, int personaVersion);

    /**
     * 成长阶段落库（{@code stage} + {@code age} + {@code birth_game_second} 三列）。
     *
     * <p><b>为什么把 {@code age} 与 {@code birthGameSecond} 一起给</b>：阶段跨越的同一时刻，
     * 年龄按世界时刻重算、出生时刻可能首次补齐（历史行 {@code birth_game_second} 为空，
     * 阶段机用「当前时刻 − 年龄」反推后写回）。三列分开写会出现「阶段成年但年龄仍 3 岁」
     * 这种只在画面上能看出来的错。</p>
     *
     * @param characterId 角色 ID
     *
     * @param stage 成长阶段（{@code infant}/{@code child}/… ；非空）
     *
     * @param age 年龄（{@code null}=不改）
     *
     * @param birthGameSecond 出生游戏时刻（秒；{@code null}=不改）
     */
    void applyStage(long characterId, String stage, Integer age, Long birthGameSecond);

    /**
     * 脑力档位落库（{@code brain_tier}）。
     *
     * <p>档位决定该角色走完整 AI 还是人群调度，是「省不省得起这次调用」的唯一开关；
     * 单独一个动词而不是并进 {@link #applyStage}：定档的触发条件（重要度 + 阶段 +
     * 关系密度）与阶段机无关，两者的调用时刻也不同。</p>
     *
     * @param characterId 角色 ID
     *
     * @param brainTier 档位（{@code null}=不改）
     */
    void applyBrainTier(long characterId, String brainTier);

    /**
     * 新生角色登记（出生即建行，一次写入）。
     *
     * <p><b>为什么与 {@link #createCharacter} 分开</b>：建档草稿没有「出生时刻 / 阶段 / 年龄」，
     * 而新生儿的这几列必须一次写对（{@code stage=infant} + {@code age=0} + 世界时刻），
     * 否则阶段机会把它当成立即要跨越的老角色。两条动词各自对应一个真实调用方家族：
     * 建档 = 导入/世界解析（没有出生概念），登记 = 生育/世代（出生就是它的定义）。</p>
     *
     * @param draft 新生儿草稿
     *
     * @return 新角色 ID
     */
    Long registerNewborn(NewbornDraft draft);

    /**
     * 行踪与在场展示一次写（{@code location} + {@code location_id} + {@code current_activity} 三列）。
     *
     * <p><b>为什么三列一起</b>：小时级的编排出的是「此刻他在哪、在做什么」这一件事。
     * 分三次写会让读的人（前端角色卡、世界日志、Unity 场景）在两次写之间看到
     * 「人在甲地、活动是乙地的事」——那是真实的错位，不是中间态。</p>
     *
     * <p><b>为什么 {@code location_id} 允许 {@code null}</b>：婴儿跟随母亲时，母亲可能还没有
     * 归一化地点（{@code location_id} 为空）。此时要把婴儿的旧 {@code location_id} 一起清掉，
     * 否则会出现「名字换了、归一 ID 还指着老地点」的脏行。</p>
     *
     * @param characterId 角色 ID
     *
     * @param location 地点显示名（可空=清空）
     *
     * @param locationId 归一化地点 ID（可空=清空）
     *
     * @param currentActivity 当前行动描述（可空=清空）
     */
    void applyWhereabouts(long characterId, String location, Long locationId, String currentActivity);

    /**
     * 身份四件套补齐（{@code gender} + {@code age} + {@code birth_game_second} + {@code stage} 一次写）。
     *
     * <p><b>为什么不是四次 {@code applyStage}/别的动词</b>：这四列是「这个人多大、什么时候生的、
     * 现在处于哪一段」的同一件事的四个侧面。分批写会让阶段机在两次写之间看到
     * 「性别补齐了但年龄还是空」的行——而 {@code MarriageService.romanceEligible()} 恰好按
     * 「{@code age == null ? 0 : age}」判断婚龄，中间态就是「明明 28 岁却永远不够婚龄」，
     * 那条链路的上一版 bug 正是这么来的（档案补齐服务的设计文档开头就记着这件事）。</p>
     *
     * <p><b>为什么每个参数都可空</b>：补齐是「只填空白」的业务，调用方只写它这次算出来的列；
     * {@code null} 表示「这一列本就不该动」，实现方不得用默认值补齐。</p>
     *
     * @param characterId 角色 ID
     *
     * @param gender 性别（{@code 男}/{@code 女}；{@code null}=不改）
     *
     * @param age 年龄（{@code null}=不改）
     *
     * @param birthGameSecond 出生游戏时刻（秒；{@code null}=不改；允许为负=世界 0 时刻之前出生）
     *
     * @param stage 成长阶段码（{@code null}=不改）
     */
    void applyIdentity(long characterId, String gender, Integer age, Long birthGameSecond, String stage);
}

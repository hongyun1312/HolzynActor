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

import com.holzyn.actor.shared.dto.growth.AbilityView;
import com.holzyn.actor.shared.dto.growth.PersonaBootstrapView;
import com.holzyn.actor.shared.dto.growth.PersonaBriefView;
import com.holzyn.actor.shared.dto.growth.PersonaMetaView;
import com.holzyn.actor.shared.dto.growth.PersonaRevisionView;
import com.holzyn.actor.shared.dto.growth.PersonaValidationView;
import com.holzyn.actor.shared.dto.character.PhysioDimsView;
import com.holzyn.actor.shared.dto.growth.SelfEfficacyEntryView;

import java.util.List;
import java.util.Optional;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 人格档案契约（P06； 落三条只读， 按 npc 的真实调用方加宽）。
 *
 * <p><b>它是什么</b>：11 维人格档案的<b>唯一写入口</b>与渲染入口。档案落在 {@code actor_profile}
 * 的两个列（{@code persona_json} / {@code persona_version}）加一张版本表里，③ 生理基线、⑤ 目标、
 * ⑥ 知识三个模块权威维由 {@code savePersona} 按分维来源分派出去——「谁能写档案」只有一个答案。</p>
 *
 * <p><b>为什么 要把它从 3 个方法加宽到 14 个</b>：npc 的角色卡与居民入库是档案的<b>主要消费者</b>
 * （建档、补维、编辑、回滚、版本历史五条链路），以前直接注入 {@code PersonaService} +
 * {@code PersonaBootstrapService} + {@code PersonaRevisionService} + {@code PersonaSchemaValidator}
 * 四个服务。契约只收「这四条链路真正用到的动作」，不暴露 growth 内部的 11 维结构、
 * 校验器实现与快照仓储。</p>
 *
 * <p><b>为什么档案内容一律以 JSON 文本过界</b>：{@code shared} 零第三方依赖，装不下
 * {@code PersonaProfile}（Jackson 注解 + 可变 setter）；而编辑/回滚的语义本来就是「把一段原文
 * 存回去」。文本过界、解析发生在提供方，与本仓 ADR-0005 对裁决结果的裁定同源。代价是调用方
 * 不再能在保存前改字段——因此 {@link #savePersona} 显式收 {@code generatedBy}/{@code generatedScene}
 * 两个来源位，这正是 legacy {@code editCard}/{@code restoreVersion} 唯一改过的两处。</p>
 *
 * <p><b>异常语义</b>：档案读失败（脏 JSON）不抛异常，返回 {@code null}/空串/
 * {@code parseable=false}——「零阻断」是这段代码的既有契约，脏数据绝不能把只读接口打挂。</p>
 *
 * <p><b>为什么 {@code scene} 是字符串</b>：场景名是装配器的词汇（{@code action_gen} / {@code dialogue}…），
 * 枚举化会迫使 growth 每加一个使用场景就改契约、改所有实现。空串/未知场景由实现回退到默认分片集。</p>
 */
@FrozenApi(since = "1.2.0", owner = "growth", status = FrozenApi.Status.DRAFT,
        note = "P06；B2b 落三条只读，B7 按 npc 的建档/编辑/回滚/版本历史加宽到 14 条")
public interface PersonaPort {

    /**
     * 角色档案 JSON（最新一版）。
     *
     * @param characterId 角色 ID（{@code actor_profile.id}）
     *
     * @return 档案 JSON；无档案返回 {@code Optional.empty()}
     */
    Optional<String> latestPersonaJson(Long characterId);

    /**
     * 角色档案 JSON（可空口径；与 {@link #latestPersonaJson} 同源，只是空值表达更弱）。
     *
     * @param characterId 角色 ID
     *
     * @return 档案 JSON；无档案返回 {@code null}
     */
    String personaJsonOf(long characterId);

    /**
     * 按场景渲染档案分片（S1 身份锚定 / S2 人格与价值观 / S4 身体与生理 / S6 习惯与日常 / S8 社会面具）。
     *
     * @param characterId 角色 ID
     *
     * @param scene 场景名（{@code action_gen} / {@code dialogue}…；空串或未知场景走默认分片集）
     *
     * @return 分片文本；无档案或无可用分片返回空串（永不 {@code null}）
     */
    String renderShardsForScene(Long characterId, String scene);

    /**
 * 按 v2 档案路径取「词条列表」（补：agent 侧 6 处短位元拼接不再自己解析档案 JSON）。
     *
     * <p><b>为什么是「路径 + 词条」而不是「给我档案对象」</b>：调用方要的从来不是整个档案，
     * 而是「性格特质三项」「人生目标两段」这种短词条。把档案模型（{@code PersonaProfile}）搬进
     * shared 会破「shared 只依赖 JDK」（它带 Jackson 注解），而让每个调用方自己 {@code readTree}
     * 再写一套「数组/对象/文本」三形态归一，就是把这套口径复制 6 份——这正是本仓
     * {@code PersonaBits} 当初存在的理由。</p>
     *
     * <p><b>路径形态</b>：{@code dims.personality.traits_summary} 这类，逐段下钻；
     * 三种值形态（数组 / 对象取键名 / 文本单元素）统一成字符串列表。</p>
     *
     * @param characterId 角色 ID
     *
     * @param path 字段路径（如 {@code "dims","personality","traits_summary"}）
     *
     * @return 词条列表（无档案/路径缺失返回空列表，永不 {@code null}）
     */
    List<String> textsOf(long characterId, String... path);

    /**
 * 按 v2 档案路径取单个文本；缺失/空白时返回兜底文案（补）。
     *
     * @param characterId 角色 ID
     *
     * @param fallback 兜底文案（缺失时使用）
     *
     * @param path 字段路径
     *
     * @return 文本或兜底文案（永不 {@code null}）
     */
    String textOf(long characterId, String fallback, String... path);

    /**
 * 按 v2 档案路径取词条，滤掉已存在于 {@code existing} 的，最多返回 {@code max} 条（补）。
     *
     * <p><b>为什么要「去重 + 上限」在提供方做</b>：这两件事的语义是「别让同一句话在一个段落里
     * 出现两次、也别让摘要段膨胀」，属于档案短位元的既有读法；留给调用方写循环，6 处各写一遍，
     * 就会有一处忘了去重、一处没封顶。</p>
     *
     * @param characterId 角色 ID
     *
     * @param existing 已拼进目标列表的词条（可空）
     *
     * @param max 最多返回条数（≤0 视为 1）
     *
     * @param path 字段路径
     *
     * @return 待追加词条（不修改 {@code existing}；无新增返回空列表）
     */
    List<String> newTextsOf(long characterId, List<String> existing, int max, String... path);

    /**
 * 能力子结构的扁平读面（技能熟练度 / 能力自评 / 整体自评； 补）。
     *
     * <p><b>为什么独立成一个动词</b>：这三项在提示词里是独立的「【能力自评】」段，
     * 也是决策链判断「敢不敢接这件事」的输入；按路径取词（{@link #textsOf}）取不出
     * 「领域→数值」的二元结构。开一个专用动词，比让调用方拿 {@link #personaJsonOf} 自己解析更省。</p>
     *
     * @param characterId 角色 ID
     *
     * @return 能力视图（无档案/无 ability 返回 {@link AbilityView#EMPTY}，永不 {@code null}）
     */
    AbilityView abilityOf(long characterId);

    /**
 * 合并写入能力自评（补：反思后的自我认知微调）。
     *
     * <p><b>合并而不是覆盖</b>：AI 每次只给出有变化的领域，其余领域必须原样保留——
     * 覆盖会让「这次没提到的领域」凭空清零。这条口径与 {@code SelfEfficacyService} 的既有实现一致。</p>
     *
     * <p><b>为什么返回版本号而不是 {@code void}</b>：写回可能因「档案被并发修改」而不生效，
     * 调用方需要区分「写进去了（version>0）」与「没写（0）」来记 trace；吞掉返回值，
     * 线上就只剩「以为写了」。</p>
     *
     * @param characterId 角色 ID
     *
     * @param updates 自评增量（领域 → 1-5；空列表表示只更新整体自评）
     *
     * @param selfComment 一句话整体自评（可空：空则保留原值）
     *
     * @param source 写回来源标记（对齐 {@code generated}/{@code manual}/{@code edited} 口径）
     *
     * @return 新档案版本号；未写回返回 0
     */
    int applySelfEfficacy(long characterId, List<SelfEfficacyEntryView> updates, String selfComment, String source);

    /**
     * 全量 11 维渲染文本（含模块权威维的投影补齐，如 ③ 生理基线来自 {@code actor_state}）。
     *
     * @param characterId 角色 ID
     *
     * @return 渲染文本（无档案为空串，永不 {@code null}）
     */
    String renderFull(long characterId);

    /**
     * 按给定档案原文渲染全量文本（版本历史回看用：内容取旧版，模块维取当前态）。
     *
     * @param personaJson 档案 JSON 原文（可空）
     *
     * @param characterId 角色 ID
     *
     * @return 渲染文本（空原文返回空串）
     */
    String renderFullOf(String personaJson, long characterId);

    /**
     * 档案里两列展示元数据（版本号 + 生成来源）。
     *
     * @param personaJson 档案 JSON 原文（可空）
     *
     * @return 元数据；原文为空/不可解析时各字段为 {@code null}
     */
    PersonaMetaView metaOf(String personaJson);

    /**
     * 档案原文是否至少有一维有内容（居民入库前的「空档案」判定；不判 MODULE/DER 维）。
     *
     * @param personaJson 档案 JSON 原文（可空）
     *
     * @return true=至少一维有内容
     */
    boolean hasAnyDimContent(String personaJson);

    /**
     * 两段式（段 A + 段 B）AI 建档。
     *
     * <p><b>零阻断</b>：AI 未产出有效档案时返回 {@link PersonaBootstrapView#skipped()}，不抛异常——
     * 建档失败不得阻断角色卡生成之外的任何链路。</p>
     *
     * @param projectId 项目 ID
     *
     * @param characterId 角色 ID
     *
     * @param anchorText 建档锚点（角色简介/详述，可空）
     *
     * @param force true=强制重跑（无视幂等开关）
     *
     * @return 建档结果摘要
     */
    PersonaBootstrapView bootstrap(long projectId, long characterId, String anchorText, boolean force);

    /**
     * AI 补全缺失维度。
     *
     * @param projectId 项目 ID
     *
     * @param characterId 角色 ID
     *
     * @return 补全结果摘要
     */
    PersonaBootstrapView completeMissingDims(long projectId, long characterId);

    /**
     * AI 补全指定维度（只填缺，不动其它维）。
     *
     * <p>与 {@link #completeMissingDims} 的区别是<b>可限定维集</b>：调用方只关心某一维是否成立时，
     * 不必为一个空维付整段建档的钱。典型用法是居民建档后补语言指纹
     * （{@code List.of("voice")}，维键见 {@code PersonaSchema.Dims}）。</p>
     *
     * <p><b>幂等</b>：目标维已覆盖时零 AI 调用，直接返回当前档案；
     * <b>零阻断</b>：失败返回 {@link PersonaBootstrapView#skipped()}，不抛异常。</p>
     *
     * @param projectId 项目 ID
     *
     * @param characterId 角色 ID
     *
     * @param dims 本次允许补全的维键集（空/null = 不处理）
     *
     * @return 补全结果摘要
     */
    PersonaBootstrapView completeDims(long projectId, long characterId, List<String> dims);

    /**
     * 保存一份档案原文（唯一写入口；③⑤⑥ 按分维来源分派到各权威模块）。
     *
     * @param characterId 角色 ID
     *
     * @param personaJson 档案 JSON 原文
     *
     * @param source 落库来源（{@code generated} / {@code edited} / {@code restored} …）
     *
     * @param generatedBy 覆盖档案内 {@code generated_by}（{@code null}=不改）
     *
     * @param generatedScene 覆盖档案内 {@code generated_scene}（{@code null}=不改）
     *
     * @return 新版本号；未落库（原文不可解析）返回 0
     */
    int savePersona(long characterId, String personaJson, String source,
                    String generatedBy, String generatedScene);

    /**
     * 11 维结构化校验（用户主动提交的编辑路径用）。
     *
     * @param personaJson 档案 JSON 原文
     *
     * @return 校验结果（原文不可解析时 {@code parseable=false}）
     */
    PersonaValidationView validate(String personaJson);

    /**
     * 档案版本历史（升序）。
     *
     * @param characterId 角色 ID
     *
     * @return 版本列表（无快照返回空列表，永不 {@code null}）
     */
    List<PersonaRevisionView> revisionsOf(long characterId);

    /**
     * 指定版本快照。
     *
     * @param characterId 角色 ID
     *
     * @param version 版本号
     *
     * @return 快照；不存在返回 {@code null}
     */
    PersonaRevisionView revisionOf(long characterId, int version);

    /**
     * 人设卡投影（身份/阶层/性格/目标/说话风格五个短位元，一次读库）。
     *
     * <p><b>为什么单开一个方法，而不是让调用方按路径取字</b>：{@code persona_json} 的 v2 路径
     * （{@code dims.identity.identity_title} 等）是 growth 的档案结构知识。让调用方自己解析，
     * 等于把「v1 平铺键 → v2 嵌套键」那次迁移的坑复制给每个模块。</p>
     *
     * @param characterId 角色 ID
     *
     * @return 人设卡；无档案/档案不可解析时 {@code null}
     */
    PersonaBriefView personaBrief(Long characterId);

    /**
     * 档案 ③ 维（生理基线）的投影。
     *
     * <p><b>为什么在这里而不是让消费方解析 JSON</b>：③ 维的键名是 growth 的 schema
     * （{@code actor_state.physio_json}），而消费方（生理需求换算）需要的是系数输入。
     * v1→v2 那次键名迁移已经证明「结构知识复制到消费方」的代价：一次改名，每个模块都要跟着改。</p>
     *
     * @param physioJson ③ 维 JSON 原文（可空）
     *
     * @return 投影；原文为空/不可解析时返回 {@link PhysioDimsView#empty()}
     */
    PhysioDimsView physioDimsOf(String physioJson);
}

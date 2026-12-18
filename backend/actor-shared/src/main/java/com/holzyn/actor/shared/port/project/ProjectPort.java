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

package com.holzyn.actor.shared.port.project;

import com.holzyn.actor.shared.dto.project.ProjectDetailView;
import com.holzyn.actor.shared.dto.project.ProjectView;
import com.holzyn.actor.shared.dto.project.WorldIndexView;

import java.util.List;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 项目查询契约（设计文档 §5.1 P17 的前半）。
 *
 * <p><b>谁提供</b>：{@code project} 插件。<b>谁消费</b>：memory（归属校验 + 全项目维护扫描）、
 * unity（握手/桥接前校验项目是否还在）、以及后续 world/ops/worldgen（同一条边）。</p>
 *
 * <p><b>为什么只有「读」</b>：P17 在清单里是 {@code ProjectPort / WorldLifecyclePort} 两半，
 * 建世界/存档/归档那一半（{@code WorldStoreService}）属于世界生命周期，随 的 world 构件落地；
 * 这里只收口「这个项目在不在、属于谁、一共有哪些」——记忆维护、Unity 握手需要的全部事实，
 * 没有一件需要写项目。</p>
 *
 * <p><b>为什么返回 {@code long} 而不是项目实体</b>：消费方真正用到的只有 ID。传实体等于把
 * {@code actor_project} 的 30 多个列（含 summary/code/config_json）搬进契约面，任何一次加列都会
 * 变成契约变更；而记忆侧那 6 处 {@code findAll()} 循环全都只读 {@code getId()}。</p>
 *
 * <p><b>{@link #allProjectIds()} 为什么不去掉软删除</b>：它与既有 {@code findAll()} 同口径（含
 * {@code deleted=1}）——记忆维护扫的是「库里还有没有这行数据」，不是「项目还活不活」；
 * 软删项目的记忆行仍在世界库里，跳过它们只会留下无人清理的孤儿。改成只扫活项目是一次
 * <b>行为变化</b>，不能藏在「顺手优化」里。</p>
 */
@FrozenApi(since = "1.2.0", owner = "project", status = FrozenApi.Status.DRAFT,
        note = "P17 前半；WorldLifecyclePort（ensureWorld/archive）随 B5 world 构件落地")
public interface ProjectPort {

    /**
     * 项目是否存在且未被软删除。
     *
     * @param projectId 项目 ID
     *
     * @return true=存在且 {@code deleted=0}
     */
    boolean exists(long projectId);

    /**
     * 项目是否存在、未软删除，且归属该用户。
     *
     * <p>这是「越权访问」的唯一判据面：调用方拿到 false 后自行决定 404 文案，
     * 端口不抛业务异常——同样的判定在不同入口要的语义不同（REST 404 / WS 拒绝连接 /
     * 后台任务跳过），把状态码钉进契约就等于钉死了所有调用方。</p>
     *
     * @param projectId 项目 ID
     * @param userId 归属用户 ID
     *
     * @return true=存在、未删除且属于该用户
     */
    boolean existsForUser(long projectId, long userId);

    /**
 * 当前上下文是否处于「已挂载的具体世界」（新增）。
     *
     * <p><b>谁需要</b>：{@code dialogue} 的玩家档案惰性建行——世界上下文里
     * {@code actor_talk_player_profile} 是全局镜像表，写它会被
     * {@code GlobalMirrorWriteGuard} 拒绝并把当前事务标成 rollback-only；调用方必须提前知道
     * 「这次只读、不建行」才不会把整轮对谈沉淀打死。</p>
     *
     * <p><b>为什么不给 {@code MountedWorld} 实体</b>：消费方只需要这一个布尔事实。
     * 把挂载态实体（含路由数据源、注册表句柄）搬进契约面，等于让任何模块都能自己切库——
     * 那是比「多一条边」严重得多的越权。</p>
     *
     * @return true=已挂载具体世界（全局镜像只读）；false=全局上下文或未挂载
     */
    boolean worldContextMounted();

    /**
     * 全部项目 ID（按 ID 升序，便于稳定遍历与可复现的后台批处理）。
     *
     * <p>口径见类注释：<b>不过滤软删除</b>，与既有 {@code findAll()} 一致；元素永不为 {@code null}。</p>
     *
     * @return 项目 ID 列表（可能为空，永不 {@code null}）
     */
    List<Long> allProjectIds();

    /**
     * 项目名（展示用）。
     *
     * <p><b>为什么需要它</b>：worldgen 的预览要拼「未命名项目」的兜底名，而它此前直接读
     * {@code ActorProjectRepository}——一条只为 {@code getName()} 的跨域依赖。项目名属于项目域，
     * 但不是「列表/详情」级能力，所以不放进 {@code ProjectVO}，只给一个只读投影。</p>
     *
     * @param projectId 项目 ID
     *
     * @return 项目名；项目不存在（或已软删除）时 {@code null}（调用方自己决定兜底文案）
     */
    String nameOf(long projectId);

    /**
     * 项目基础信息（归属用户 + 名称 + 创建时间，一次查询）。
     *
     * <p><b>为什么不是再加三个单列方法</b>：世界时钟要「创建时刻」当起算点、AI 归属要「owner」，
     * 两者在同一条链路上（建时钟时还要判归属）。一次取回视图让调用方只查一次库，也避免
     * 「先查 owner 再查创建时间」之间项目被改/删的窗口。</p>
     *
     * <p><b>不过滤软删除</b>：与 {@link #nameOf} 不同——时钟起算点用的是历史事实（这个项目什么时候
     * 建的），软删不影响它；而「能不能访问」由 {@link #existsForUser} 单独判。</p>
     *
     * @param projectId 项目 ID
     *
     * @return 项目视图；不存在时 {@code null}
     */
    ProjectView projectOf(long projectId);

    /**
     * 世界目录条目（题材 + 程度，来自目录库索引）。
     *
     * <p><b>为什么在项目端口</b>：目录库（{@code world_index}）是「世界列表」的索引数据，属 project
     * 构件的 registry 库；世界侧只在「世界库还没有设定」时读它做兜底档，这仍是「读项目目录」。</p>
     *
     * @param projectId 项目 ID
     *
     * @return 目录条目；目录行不存在时 {@code null}
     */
    WorldIndexView worldIndexOf(long projectId);

    /**
     * 项目简介（{@code actor_project.summary}，可空）。
     *
 * <p><b> 加宽</b>：agent 的规划/扮演把简介当世界观兜底档——原来直接读实体。
     * 简介是项目域的一列，不是「项目列表」级能力，所以只给一个只读投影。</p>
     *
     * @param projectId 项目 ID
     *
     * @return 简介；项目不存在或为空时 {@code null}
     */
    String summaryOf(long projectId);

    /**
     * 全部「未软删除」项目 ID（按 ID 升序）。
     *
     * <p><b>与 {@link #allProjectIds()} 的区别</b>：那个是「库里还有没有这行」（含 deleted=1，
     * 记忆维护用）；这个是「还活着的项目」（世界引擎逐项目推进用）。两个口径都不能少，
     * 合一个会让某一侧的行为变化。</p>
     *
     * @return 项目 ID 列表（可能为空，永不 {@code null}）
     */
    List<Long> activeProjectIds();

    /**
     * 某用户的项目 ID（未软删除，按更新时间倒序）。
     *
 * <p><b> 加宽</b>：用量统计要按「当前用户可以看的项目」聚合；原来直连
     * {@code ActorProjectRepository.findByUserIdAndDeletedOrderByUpdatedAtDesc}。</p>
     *
     * @param userId 用户 ID
     *
     * @return 项目 ID 列表（可能为空，永不 {@code null}）
     */
    List<Long> projectIdsOf(long userId);

    /**
     * 当前是否处于「已打开的世界会话」（{@code WorldSessionService.isOpen()}）。
     *
     * <p><b>为什么与 {@link #worldContextMounted()} 分开</b>：那个还要求「不是全局上下文」；
     * 用量统计问的是「有没有世界库可读」，全局入口里挂载态为真也算——两个问题不是一个问题。</p>
     *
     * @return true=世界会话已打开
     */
    boolean worldSessionOpen();

    /**
     * 项目详情投影（调试总览/引擎快照的「项目卡片」）。
     *
 * <p><b> 加宽</b>：ops 的两个调试总览此前直接读 {@code ActorProject} 的
     * code/status/createdAt/updatedAt 拼卡片——那是 project 的实体，不是调试域的读模型。</p>
     *
     * <p><b>口径</b>：不过滤软删除（调试页要能看见「这行还在但已软删」），项目不存在返回
     * {@code null}。</p>
     *
     * @param projectId 项目 ID
     *
     * @return 详情投影；不存在时 {@code null}
     */
    ProjectDetailView detailOf(long projectId);

    /**
     * 某用户全部未软删项目的详情投影（按更新时间倒序，与既有仓储查询同口径）。
     *
     * @param userId 用户 ID
     *
     * @return 详情列表（可能为空，永不 {@code null}）
     */
    List<ProjectDetailView> detailsOf(long userId);

    /**
     * 项目本体关键词检索（name / summary / code，仅当前项目，只读）。
     *
 * <p><b> 加宽</b>：观测域全局搜索要「搜项目名回到项目入口」，原来直连仓储
     * {@code searchByKeyword}；契约只保留「关键词 + 条数上限 → 命中条目」这一面，分页类型不越界。</p>
     *
     * @param projectId 项目 ID
     *
     * @param keyword 关键词（调用方已 trim；空串返回空列表）
     *
     * @param limit 条数上限（≥1）
     *
     * @return 命中条目（可能为空，永不 {@code null}）
     */
    List<ProjectDetailView> searchByKeyword(long projectId, String keyword, int limit);
}

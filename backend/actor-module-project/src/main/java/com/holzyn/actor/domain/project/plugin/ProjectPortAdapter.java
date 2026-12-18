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

package com.holzyn.actor.domain.project.plugin;

import com.holzyn.actor.domain.project.entity.ActorProject;
import com.holzyn.actor.domain.project.repository.ActorProjectRepository;
import com.holzyn.actor.domain.worldstore.WorldIndexDao;
import com.holzyn.actor.shared.dto.project.ProjectView;
import com.holzyn.actor.shared.dto.project.WorldIndexView;
import com.holzyn.actor.shared.port.project.ProjectPort;

import java.util.List;
import java.util.Objects;

/**
 * {@link ProjectPort} 的遗留实现桥接（前置）。
 *
 * <p><b>为什么它住在 legacy</b>：{@code ActorProjectRepository} 是 JPA 仓库，属 {@code project} 构件；
 * 插件不允许依赖 legacy，所以「port → 仓库」这段胶水只能暂时放这边，随 / 逐文件迁移，
 * 删 legacy 时本包必须清空（与 {@code transition.clock} / {@code transition.memory} 同形态）。</p>
 *
 * <p><b>行为等价性</b>：三个方法都是 1:1 直调既有查询，唯一加工是
 * {@link #allProjectIds()} 排除了 {@code null} 主键并按 ID 升序——未落库实体不可能出现在
 * {@code findAll()} 结果里，因此该过滤在真实数据上恒为恒等；排序把「数据库返回顺序」变成契约承诺的
 * 稳定顺序，让后台批处理可复现（每项各自 try/catch，顺序不影响结果）。</p>
 *
 * <p><b>事务</b>：本类不开事务（T2）。只读查询由调用方/仓库的默认语义决定，与迁移前一致。</p>
 */
public class ProjectPortAdapter implements ProjectPort {

    private final ActorProjectRepository projectRepository;

    /** 世界目录库（可空：单测/未建目录库的上下文） */
    private final WorldIndexDao worldIndexDao;

    /** 世界挂载态（可空：无 worldstore 的上下文里恒为「未挂载」） */
    private final com.holzyn.actor.domain.worldstore.MountedWorld mountedWorld;

    /**
     * 构造适配器。
     *
     * @param projectRepository 项目仓库（只读使用）
     *
     * @param worldIndexDao 世界目录库（可空）
     *
     * @param mountedWorld 世界挂载态（可空）
     */
    public ProjectPortAdapter(ActorProjectRepository projectRepository, WorldIndexDao worldIndexDao,
                              com.holzyn.actor.domain.worldstore.MountedWorld mountedWorld) {
        this.projectRepository = projectRepository;
        this.worldIndexDao = worldIndexDao;
        this.mountedWorld = mountedWorld;
    }

    /**
     * 当前是否处于「已挂载的具体世界」上下文（全局镜像只读）。
     *
     * <p>语义与 legacy 的 {@code mountedWorld.isMounted() && !WorldContext.isGlobal()} 逐字一致；
     * 两个条件缺一不可：只判 {@code isMounted} 会在全局入口（建档/导入）里误判成「世界上下文」，
     * 让首次建档不写行。</p>
     *
     * @return true=已挂载具体世界
     */
    @Override
    public boolean worldContextMounted() {
        return mountedWorld != null && mountedWorld.isMounted()
                && !com.holzyn.actor.domain.worldstore.WorldContext.isGlobal();
    }

    /**
     * 项目是否存在且未被软删除。
     *
     * @param projectId 项目 ID
     *
     * @return true=存在且 {@code deleted=0}
     */
    @Override
    public boolean exists(long projectId) {
        return projectRepository.findById(projectId)
                .filter(p -> Integer.valueOf(0).equals(p.getDeleted()))
                .isPresent();
    }

    /**
     * 项目是否存在、未软删除且归属该用户。
     *
     * @param projectId 项目 ID
     * @param userId 归属用户 ID
     *
     * @return true=存在、未删除且属于该用户
     */
    @Override
    public boolean existsForUser(long projectId, long userId) {
        return projectRepository.findByIdAndUserIdAndDeleted(projectId, userId, 0).isPresent();
    }

    /**
     * 全部项目 ID（按 ID 升序，含软删除，与既有 {@code findAll()} 同口径）。
     *
     * @return 项目 ID 列表（永不 {@code null}）
     */
    @Override
    public List<Long> allProjectIds() {
        return projectRepository.findAll().stream()
                .map(ActorProject::getId)
                .filter(Objects::nonNull)
                .sorted()
                .toList();
    }

    /**
     * 项目名（未软删除时返回；否则 {@code null}）。
     *
     * <p>与 {@link #exists} 同口径过滤软删除：worldgen 的预览不该给一个已删除项目拼名字。</p>
     *
     * @param projectId 项目 ID
     *
     * @return 项目名或 {@code null}
     */
    @Override
    public String nameOf(long projectId) {
        return projectRepository.findById(projectId)
                .filter(p -> Integer.valueOf(0).equals(p.getDeleted()))
                .map(ActorProject::getName)
                .orElse(null);
    }

    @Override
    public ProjectView projectOf(long projectId) {
        return projectRepository.findById(projectId)
                .map(p -> new ProjectView(p.getId(), p.getUserId(), p.getName(), p.getCreatedAt()))
                .orElse(null);
    }

    @Override
    public WorldIndexView worldIndexOf(long projectId) {
        if (worldIndexDao == null) {
            return null;
        }
        return worldIndexDao.readById(projectId)
                .map(row -> new WorldIndexView(row.genre(), row.worldMode()))
                .orElse(null);
    }

    @Override
    public String summaryOf(long projectId) {
        return projectRepository.findById(projectId)
                .map(ActorProject::getSummary)
                .orElse(null);
    }

    @Override
    public List<Long> activeProjectIds() {
        return projectRepository.findByDeletedOrderByIdAsc(0).stream()
                .map(ActorProject::getId)
                .filter(Objects::nonNull)
                .sorted()
                .toList();
    }

    @Override
    public List<Long> projectIdsOf(long userId) {
        return projectRepository.findByUserIdAndDeletedOrderByUpdatedAtDesc(userId, 0).stream()
                .map(ActorProject::getId)
                .filter(Objects::nonNull)
                .toList();
    }

    @Override
    public boolean worldSessionOpen() {
        return mountedWorld != null && mountedWorld.isMounted();
    }

    @Override
    public com.holzyn.actor.shared.dto.project.ProjectDetailView detailOf(long projectId) {
        return projectRepository.findById(projectId).map(ProjectPortAdapter::toDetail).orElse(null);
    }

    @Override
    public List<com.holzyn.actor.shared.dto.project.ProjectDetailView> detailsOf(long userId) {
        return projectRepository.findByUserIdAndDeletedOrderByUpdatedAtDesc(userId, 0).stream()
                .map(ProjectPortAdapter::toDetail)
                .toList();
    }

    @Override
    public List<com.holzyn.actor.shared.dto.project.ProjectDetailView> searchByKeyword(long projectId, String keyword,
                                                                               int limit) {
        if (keyword == null || keyword.isBlank() || limit <= 0) {
            return List.of();
        }
        return projectRepository.searchByKeyword(projectId, keyword.trim(),
                        org.springframework.data.domain.PageRequest.of(0, limit)).stream()
                .map(ProjectPortAdapter::toDetail)
                .toList();
    }

    /** 实体 → 详情投影（保留空值语义，不把「没有」抹成默认值）。 */
    private static com.holzyn.actor.shared.dto.project.ProjectDetailView toDetail(ActorProject p) {
        return new com.holzyn.actor.shared.dto.project.ProjectDetailView(p.getId(), p.getUserId(), p.getName(),
                p.getCode(), p.getStatus(), p.getSummary(), p.getCreatedAt(), p.getUpdatedAt());
    }
}

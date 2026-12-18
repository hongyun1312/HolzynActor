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

package com.holzyn.actor.domain.project.service;

import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.domain.project.dto.ProjectDTO;
import com.holzyn.actor.domain.project.dto.WorldSettingRequest;
import com.holzyn.actor.shared.port.memory.KnowledgeIngestPort;
import com.holzyn.actor.domain.project.entity.ActorProject;
import com.holzyn.actor.shared.dto.world.WorldSettingCommand;
import com.holzyn.actor.shared.dto.world.WorldSettingView;
import com.holzyn.actor.shared.error.PageResult;
import com.holzyn.actor.domain.project.vo.ProjectVO;
import jakarta.annotation.PreDestroy;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.domain.project.repository.ActorProjectRepository;
import com.holzyn.actor.shared.port.worldgen.WorldSeedPort;
import com.holzyn.actor.domain.worldstore.WorldIndexDao;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 项目与世界观业务服务（A-）。
 * <p>职责：提供项目（作品）的增删改查与世界观设定的覆盖更新保存/读取（不产生新版本）。
 * 所有归属均以当前登录用户为准（CurrentUserProvider），越权访问返回 404。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProjectService {

    private final ActorProjectRepository projectRepository;
    private final WorldSeedPort worldSeedPort;
    /** 角色只读查询端口（入边批次：原直连 {@code ActorCharacterRepository}，只为数人头）。 */
    private final CharacterQueryPort characterRepository;
    private final IdentityPort identityPort;
    /** 知识库写入端口（P128；：世界设定保存提交后 → 项目级知识文档幂等同步 + 向量化） */
    private final KnowledgeIngestPort knowledgeIngestPort;
    /** 世界设定域门面（程度缓存失效 + 世界常识摘要生成； 收口到契约端口） */
    @org.springframework.context.annotation.Lazy
    @org.springframework.beans.factory.annotation.Autowired
    private com.holzyn.actor.shared.port.world.WorldSettingPort worldSettingPort;

    /**
     * 世界观保存后的「知识同步 + 世界常识生成」专用执行器（虚拟线程，随服务关闭）。
     *
     * <p><b>为什么需要独立线程</b>：这两步里含 embedding / 大模型调用，实测 7KB 设定一次 78.9 秒；
     * 若在保存请求线程上（含 {@code afterCommit} 回调）同步执行，HTTP 响应要等它跑完才发，
     * 前端 axios 全局 10 秒超时直接判失败，后续「写世界名/简介」「进第三步」全部不执行。</p>
     *
     * <p>字段已初始化 → 不进 Lombok {@code @RequiredArgsConstructor}，构造器签名不变。</p>
     */
    private final ExecutorService knowledgeSyncExecutor = Executors.newVirtualThreadPerTaskExecutor();

    /**
     * 每个项目「还有一轮保存等待处理」的标记（true = 需要再跑一轮）。
     *
     * <p>为什么需要：{@link KnowledgeIngestPort#syncWorldSetting} 按标题 upsert 做到幂等，
     * 但两条并发跑会各自读到「标题不存在」→ 各插一份重复文档（实测两个并发任务插出 2 份
     * 「世界设定·地理」）。串行化 + 合并排队既能去重，也能保证合并后读到的总是最新设定。</p>
     */
    private final Map<Long, AtomicBoolean> knowledgeSyncPending = new ConcurrentHashMap<>();

    /** 正在执行知识同步的项目集合（保证同项目串行）。 */
    private final Set<Long> knowledgeSyncRunning = ConcurrentHashMap.newKeySet();

    /**
     * 目录库索引 DAO（{@code actor_project} 展示列的唯一写入口）。
     *
     * <p>为什么字段注入 {@code required=false}：单元测试与"目录库未迁移"场景装配不到它，
     * 此时世界名只落到世界观表，不抛异常。</p>
     *
     * <p>为什么必须 {@code @Lazy}：ProjectService 在会话/引擎依赖链上（世界打开时会回写项目），
     * 而 WorldIndexDao 又挂在目录库数据源上——直接注入会形成 Bean 环，实测启动即报
     * "WorldGate 需要 WorldSessionService，找不到 Bean"（环被 Spring 断在了别处）。</p>
     */
    @org.springframework.context.annotation.Lazy
    @Autowired(required = false)
    private WorldIndexDao worldIndexDao;

    /**
     * 查询当前用户的项目列表（分页，按更新时间倒序）。
     *
     * @param page 页码（从 1 开始）
     *
     * @param size 每页条数
     *
     * @return 分页结果（含每个项目的角色数）
     */
    @Transactional(readOnly = true)
    public PageResult<ProjectVO> list(int page, int size) {
        Long userId = identityPort.currentUserId();
        List<ActorProject> all = projectRepository.findByUserIdAndDeletedOrderByUpdatedAtDesc(userId, 0);
        List<ProjectVO> vos = all.stream().map(p -> ProjectVO.of(p, characterCount(p.getId()))).toList();
        // 内存分页（本地项目数量有限，后续数据量大可改 SQL 分页）
        int total = vos.size();
        int from = Math.max(0, (page - 1) * size);
        int to = Math.min(total, from + size);
        List<ProjectVO> pageList = from >= total ? List.of() : vos.subList(from, to);
        return PageResult.of(pageList, total, page, size);
    }

    /**
     * 创建项目。
     *
     * <p>世界模式在创建时定下：先落到目录库索引列（世界库此刻可能还没建表），
     * 之后世界观落库一律沿用这个值——{@code WorldSeedPortAdapter.saveSetting} 是唯一闸门，
     * 已存在的模式不会被后续保存覆盖。</p>
     *
     * @param dto 项目入参
     *
     * @return 创建后的项目 VO
     */
    @Transactional
    public ProjectVO create(ProjectDTO dto) {
        ActorProject p = new ActorProject();
        p.setUserId(identityPort.currentUserId());
        apply(dto, p);
        p.setStatus(0);
        ActorProject saved = projectRepository.save(p);
        String mode = com.holzyn.actor.shared.view.WorldMode.ofCode(dto.worldMode()).code();
        if (worldIndexDao != null) {
            try {
                worldIndexDao.updateClassification(saved.getId(), null, mode);
            } catch (Exception e) {
                // 索引快照写失败不影响建世界：世界观首次保存时会再同步一次
                log.warn("[项目] 世界模式快照写入失败（保存世界观时会补）project={}：{}", saved.getId(), e.toString());
            }
        }
        return ProjectVO.of(saved, 0L, mode);
    }

    /**
     * 查询项目详情（归属校验）。
     *
     * @param id 项目主键
     *
     * @return 项目 VO
     */
    @Transactional(readOnly = true)
    public ProjectVO detail(Long id) {
        ActorProject p = requireOwned(id);
        return ProjectVO.of(p, characterCount(p.getId()), worldModeOf(p.getId()));
    }

    /**
     * 编辑项目（归属校验）。
     *
     * @param id 项目主键
     *
     * @param dto 项目入参
     *
     * @return 更新后的项目 VO
     */
    @Transactional
    public ProjectVO update(Long id, ProjectDTO dto) {
        ActorProject p = requireOwned(id);
        apply(dto, p);
        return ProjectVO.of(projectRepository.save(p), characterCount(p.getId()));
    }

    /**
     * 删除项目（软删除，归属校验）。
     *
     * @param id 项目主键
     */
    @Transactional
    public void delete(Long id) {
        ActorProject p = requireOwned(id);
        p.setDeleted(1);
        projectRepository.save(p);
    }

    /**
     * 读取项目最新版本世界观设定（归属校验）。
     *
     * @param projectId 项目 ID
     *
     * @return 世界观 VO（无则返回 null）
     */
    @Transactional(readOnly = true)
    public WorldSettingView getWorldSetting(Long projectId) {
        requireOwned(projectId);
        return worldSeedPort.latestSetting(projectId);
    }

    /**
     * 保存世界观设定（版本化：内容有变化才新增版本，保留历史）。
     *
     * @param projectId 项目 ID
     *
     * @param dto 世界观入参
     *
     * @return 保存后的世界观 VO（当前版本）
     */
    @Transactional
    public WorldSettingView saveWorldSetting(Long projectId, WorldSettingRequest dto) {
        // ：手动/解析/导入保存不携带 worldgen 来源 → 清空来源标记（当前版本不再由 worldgen 生成）
        return saveWorldSetting(projectId, dto, null);
    }

    /**
     * 保存世界观设定。
     *
     * @param projectId 项目 ID
     *
     * @param dto 世界观入参
     *
     * @param worldgenTaskId 来源 worldgen 任务 ID（非 worldgen 保存传 null，会清空标记）
     *
     * @return 保存后的世界观 VO（当前版本）
     */
    @Transactional
    public WorldSettingView saveWorldSetting(Long projectId, WorldSettingRequest dto, Long worldgenTaskId) {
        requireOwned(projectId);
        requireModeUnchanged(projectId, dto.worldMode());
        requireValidLanguage(dto.contentLanguage());
        // 写入语义（版本化覆盖、题材归一、程度缺省、状态置位）全部在 world 侧的单写入口里；
        // 项目模块只负责归属校验与「保存后动作」（分类快照 + 知识同步）。
        WorldSettingView saved = worldSeedPort.saveSetting(new WorldSettingCommand(
                projectId, dto.name(), dto.genre(), dto.worldMode(), dto.contentLanguage(), dto.era(),
                dto.geography(), dto.factions(), dto.magicSystem(), dto.culture(), dto.history(),
                dto.freeText(), worldgenTaskId));
        // 分类/模式的展示快照写目录库（画廊卡片上的「仙侠 · 日常」）；模式还影响宏观调度与提示词，
        // 缓存必须立刻失效，否则创建后 2 秒内仍按旧的默认值跑
        try {
            if (worldIndexDao != null) {
                worldIndexDao.updateClassification(projectId, saved.genre(), saved.worldMode());
            }
            worldSettingPort.invalidateWorldMode(projectId);
        } catch (Exception e) {
            log.warn("[世界观] 同步分类快照失败（不影响保存本身）project={}：{}", projectId, e.toString());
        }
        // RAG 适配：世界设定已变 → 事务提交后把最新设定同步为项目级知识文档（AI 调用在事务外，不持 H2 锁）
        // userId 在事务内取好传入（afterCommit 回调执行时请求上下文可能已清理）
        scheduleWorldKnowledgeSync(identityPort.currentUserId(), projectId);
        return saved;
    }

    /**
     * 保存世界名与世界简介（新建世界向导「世界名与简介」步的落库入口）。
     *
     * <p><b>为什么不能直接 save 项目行</b>：进入某个世界后当前数据源就是世界库，而
     * {@code actor_project} 在世界库里只是**只读镜像**（重开世界时会被目录库覆盖），
     * 直接 {@code projectRepository.save} 会被全局配置写保护拦下并 400。所以这里：
     * 目录库{@code actor_project}（画廊真正读的那份）走 {@link WorldIndexDao#updateMeta}
     * 这个 index 列唯一写入口；世界库只更新 {@code actor_world_setting.name}（详情页标题）。
     * 世界库镜像由关世界时的 mirror sync 自然对齐，不需要在这里写。</p>
     *
     * <p>不含 AI 调用，可以 {@code @Transactional}。</p>
     *
     * @param projectId 项目 ID
     *
     * @param name      世界名（非空）
     *
     * @param summary   世界简介（可空）
     *
     * @return 更新后的项目 VO（name/summary 为本次写入值）
     */
    @Transactional
    public ProjectVO applyWorldMeta(Long projectId, String name, String summary) {
        ActorProject p = requireOwned(projectId);
        if (worldIndexDao != null) {
            worldIndexDao.updateMeta(projectId, name, summary, null, LocalDateTime.now());
        }
        worldSeedPort.renameSetting(projectId, name);
        // 返回新值的 VO 但不改托管实体：改托管实体会在提交时把它 flush 回镜像表
        return new ProjectVO(p.getId(), p.getProjectUid(), p.getUserId(), name, p.getCode(), p.getCoverUrl(),
                summary, p.getStatus(), characterCount(projectId), p.getCreatedAt(), p.getUpdatedAt(),
                worldModeOf(projectId));
    }

    /**
     * Change only the world's output language, leaving every other section untouched.
     *
     * <p>The world setting row is the single authority for the content language, so the change has
     * to go through {@code WorldSeedPort.saveSetting} like any other setting write (one write
     * entry point per table). Reading the current row and writing it back with one field replaced
     * keeps that contract without inventing a second update path.</p>
     *
     * <p>No AI call happens here and none is triggered: the language only affects calls made after
     * the change, and existing content is never rewritten.</p>
     *
     * @param projectId    project id (must belong to the current user)
     * @param languageCode {@code zh-CN} or {@code en-US}
     *
     * @return the saved setting (with the new language)
     *
     * @throws BizException 400 for an unknown language, 404 when the world has no setting yet
     */
    @Transactional
    public WorldSettingView updateContentLanguage(Long projectId, String languageCode) {
        requireOwned(projectId);
        if (!com.holzyn.actor.shared.view.ContentLanguage.isValid(languageCode)) {
            throw new BizException(400, "世界输出语言取值非法：" + languageCode + "（只接受 zh-CN / en-US）");
        }
        WorldSettingView current = worldSeedPort.latestSetting(projectId);
        if (current == null) {
            throw new BizException(404, "这个世界还没有世界观设定，无法设置输出语言");
        }
        return worldSeedPort.saveSetting(new WorldSettingCommand(
                projectId, current.name(), current.genre(), current.worldMode(),
                com.holzyn.actor.shared.view.ContentLanguage.ofCode(languageCode).code(),
                current.era(), current.geography(), current.factions(), current.magicSystem(),
                current.culture(), current.history(), current.freeText(), current.worldgenTaskId()));
    }

    /**
     * Reject an unknown output language at the HTTP boundary instead of silently falling back.
     *
     * <p>A silently ignored language keeps generating content in the wrong language with no error
     * anywhere, which is the failure mode this project has been burned by before.</p>
     *
     * @param languageCode requested language (null/blank = keep the stored value)
     *
     * @throws BizException 400 when the value is not a known language
     */
    private void requireValidLanguage(String languageCode) {
        if (languageCode == null || languageCode.isBlank()) {
            return;
        }
        if (!com.holzyn.actor.shared.view.ContentLanguage.isValid(languageCode)) {
            throw new BizException(400, "世界输出语言取值非法：" + languageCode + "（只接受 zh-CN / en-US）");
        }
    }

    /**
     * 世界模式创建时定死：请求带来的模式与已定下的不一致 → 409。
     *
     * <p>为什么在项目模块就拒：{@code WorldSeedPortAdapter} 里那道「已有值优先」的闸门只保证
     * 库里不被改，调用方仍会拿到 200 并以为改成功了；模式决定宏观层、初始化步骤和页面形态，
     * 静默忽略是比报错更糟的反馈。</p>
     *
     * <p><b>库里的值为空 = 还没定下</b>：新建世界现在会在创建时写入模式（{@code POST /api/worlds}
     * 带 {@code worldMode}），空值只剩两种来源——本功能上线前建的老世界，与旧导出包导入的世界。
     * 这两种世界都从没表过态，第一次保存设定就是它的表态，不该被判成「改模式」；
     * 一旦定下（含 {@code normal}），后续任何改动仍然 409。</p>
     *
     * @param projectId     项目 ID
     *
     * @param requestedMode 请求携带的模式（可空=不表态，不校验）
     *
     * @throws BizException 试图修改已定下的世界模式（409）
     */
    private void requireModeUnchanged(Long projectId, String requestedMode) {
        if (requestedMode == null || requestedMode.isBlank()) {
            return;
        }
        String stored = rawWorldModeOf(projectId);
        if (stored == null || stored.isBlank()) {
            return;
        }
        com.holzyn.actor.shared.view.WorldMode requested =
                com.holzyn.actor.shared.view.WorldMode.ofCode(requestedMode);
        com.holzyn.actor.shared.view.WorldMode current =
                com.holzyn.actor.shared.view.WorldMode.ofCode(stored);
        if (requested != current) {
            throw new BizException(409, "世界模式在创建时已定下（当前：" + current.label()
                    + "），不能改成「" + requested.label() + "」");
        }
    }

    /**
     * 目录库里的原始模式值（可能是空——老世界没表过态）。
     *
     * <p>为什么要单独一个方法：{@link #worldModeOf} 会把空值归一成 {@code normal}，
     * 那是给前端展示用的「读不到按正常」；不可变闸门必须能区分「定成了正常」与「没定」，
     * 否则老世界永远无法完成第一次表态。</p>
     *
     * @param projectId 项目 ID
     *
     * @return 原始编码（读不到返回 null）
     */
    private String rawWorldModeOf(Long projectId) {
        try {
            if (worldIndexDao != null) {
                return worldIndexDao.readById(projectId).map(row -> row.worldMode()).orElse(null);
            }
        } catch (Exception e) {
            log.debug("[项目] 世界模式原始值读取失败 project={}：{}", projectId, e.toString());
        }
        return null;
    }

    /**
     * 项目当前的世界模式（读目录库快照；读不到按正常模式处理）。
     *
     * @param projectId 项目 ID
     *
     * @return 世界模式编码（daily/normal，非空）
     */
    private String worldModeOf(Long projectId) {
        try {
            if (worldIndexDao != null) {
                return worldIndexDao.readById(projectId)
                        .map(row -> com.holzyn.actor.shared.view.WorldMode.ofCode(row.worldMode()).code())
                        .orElse(com.holzyn.actor.shared.view.WorldMode.NORMAL.code());
            }
        } catch (Exception e) {
            log.debug("[项目] 世界模式读取失败（按正常模式）project={}：{}", projectId, e.toString());
        }
        return com.holzyn.actor.shared.view.WorldMode.NORMAL.code();
    }

    /**
     * 事务提交后触发世界设定 → 知识文档同步（RAG 适配）+ 世界常识摘要生成（V2.0 段 1A）。
     * <p>saveWorldSetting 为 @Transactional，而向量化/常识生成含 embedding/AI 调用——若在事务内直接调用，
     * H2 行锁持有时间 = 调用耗时，违背「AI 在事务外、写阶段短事务」架构约束；故经
     * {@link TransactionSynchronization#afterCommit} 注册，提交后再执行；无事务上下文（防御）直接执行。</p>
     *
     * @param userId 归属用户 ID（事务内取出，afterCommit 时不再依赖请求上下文）
     *
     * @param projectId 项目 ID
     */
    private void scheduleWorldKnowledgeSync(Long userId, Long projectId) {
        try {
            if (TransactionSynchronizationManager.isSynchronizationActive()) {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        submitKnowledgeSync(userId, projectId);
                    }
                });
            } else {
                // 无事务上下文（防御）：同样走异步，保证保存接口不被 AI 调用拖住
                submitKnowledgeSync(userId, projectId);
            }
        } catch (Exception e) {
            log.warn("[世界设定同步] 注册提交后同步失败（跳过，可手动补建）: 项目={} : {}", projectId, e.getMessage());
        }
    }

    /**
     * 把「世界设定知识同步 + 世界常识生成」投递到独立虚拟线程执行，保存请求立即返回。
     *
     * <p><b>为什么不在 afterCommit 里直接跑</b>：{@code afterCommit} 仍在请求线程上，
     * HTTP 响应要等回调返回才发出；实测 7KB 设定触发世界常识生成耗时 78.9 秒，
     * 而前端 axios 全局超时 10 秒 → 保存被判超时，向导里「写世界名/简介」「进第三步」被整段丢弃，
 * 表现为「第二步点下一步没反应、也进不去项目页」（用户实测）。</p>
     *
     * <p><b>为什么换线程还能顺带修掉 {@code No active transaction}</b>：{@code afterCommit} 执行时
     * 当前线程仍绑定着已提交完毕的 {@code EntityManager}，此时任何 Repository 写都会复用这个
     * 「无活跃事务」的实例并抛 {@code No active transaction}；换到独立线程后由 Spring Data 自己
     * 开短事务，同步与常识生成不再静默失败。</p>
     *
     * @param userId    归属用户 ID（事务内已取出，异步线程不依赖请求上下文）
     *
     * @param projectId 项目 ID
     */
    private void submitKnowledgeSync(Long userId, Long projectId) {
        try {
            // 合并排队：同项目已有任务在跑时只置「还有一轮」标记，绝不再起一条并发任务
            knowledgeSyncPending.computeIfAbsent(projectId, k -> new AtomicBoolean()).set(true);
            if (!knowledgeSyncRunning.add(projectId)) {
                return;
            }
            knowledgeSyncExecutor.execute(() -> drainKnowledgeSync(userId, projectId));
        } catch (Exception e) {
            log.warn("[世界设定同步] 异步任务投递失败（跳过，可手动补建）: 项目={} : {}", projectId, e.getMessage());
        }
    }

    /**
     * 串行消费同项目的「待跑」标记，直到没有新的保存进来为止。
     *
     * <p>为什么串行：知识文档同步按标题 upsert 才是幂等的，两条并发会各自判定标题不存在而各插一份。
     * 合并后每一轮都重新读最新设定，快速连点保存也只落一份、且内容是最新的。</p>
     */
    private void drainKnowledgeSync(Long userId, Long projectId) {
        try {
            AtomicBoolean pending = knowledgeSyncPending.get(projectId);
            while (pending != null && pending.getAndSet(false)) {
                runKnowledgeSync(userId, projectId);
                pending = knowledgeSyncPending.get(projectId);
            }
        } finally {
            knowledgeSyncRunning.remove(projectId);
            // 竞态兜底：本轮清理前又来了新保存（它当时看到「正在跑」直接返回）→ 补投一轮
            AtomicBoolean pending = knowledgeSyncPending.get(projectId);
            if (pending != null && pending.get()) {
                submitKnowledgeSync(userId, projectId);
            }
        }
    }

    /** 单轮：世界设定 → 项目级知识文档同步 + 世界常识摘要生成（含 embedding / 大模型调用）。 */
    private void runKnowledgeSync(Long userId, Long projectId) {
        try {
            knowledgeIngestPort.syncWorldSetting(userId, projectId);
        } catch (Exception e) {
            log.warn("[世界设定同步] 提交后同步失败（可手动补建）: 项目={} : {}", projectId, e.getMessage());
        }
        // 世界常识摘要（V2.0 段 1A）：依最新世界观生成/更新 300-500 字精炼常识
        try {
            worldSettingPort.generateCommonKnowledge(userId, projectId);
        } catch (Exception e) {
            log.warn("[世界常识] 提交后生成失败（注入回退截断拼装）: 项目={} : {}", projectId, e.getMessage());
        }
    }

    /** 应用关闭时释放知识同步线程池。 */
    @PreDestroy
    public void shutdownKnowledgeSyncExecutor() {
        knowledgeSyncExecutor.shutdown();
    }

    /**
     * 统计项目下未删除角色数。
     *
     * @param projectId 项目 ID
     *
     * @return 角色数量
     */
    private long characterCount(Long projectId) {
        return characterRepository.countOfProject(projectId);
    }

    /**
     * 按 id + 当前用户归属查询项目（不存在或越权时抛 404）。
     *
     * @param id 项目主键
     *
     * @return 项目实体
     */
    private ActorProject requireOwned(Long id) {
        Long userId = identityPort.currentUserId();
        return projectRepository.findByIdAndUserIdAndDeleted(id, userId, 0)
                .orElseThrow(() -> new BizException(404, "项目不存在或无权访问"));
    }

    /**
     * 将 DTO 字段应用到项目实体（创建/更新共用）。
     *
     * @param dto 项目入参
     *
     * @param p 项目实体
     */
    private void apply(ProjectDTO dto, ActorProject p) {
        p.setName(dto.name());
        p.setCode(dto.code());
        p.setSummary(dto.summary());
        p.setCoverUrl(dto.coverUrl());
    }
}

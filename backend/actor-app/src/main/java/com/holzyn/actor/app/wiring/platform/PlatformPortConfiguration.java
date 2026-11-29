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

package com.holzyn.actor.app.wiring.platform;

import com.holzyn.actor.app.wiring.AfterCommitPortAdapter;
import com.holzyn.actor.domain.platform.plugin.ConfigInspectAdapter;
import com.holzyn.actor.domain.platform.plugin.IdentityPortAdapter;
import com.holzyn.actor.domain.project.plugin.ProjectPortAdapter;
import com.holzyn.actor.app.wiring.PromptCatalogAdapter;
import com.holzyn.actor.domain.platform.plugin.PromptSceneAdapter;
import com.holzyn.actor.domain.platform.plugin.SettingsStorePortAdapter;
import com.holzyn.actor.domain.ops.plugin.TraceContextPortAdapter;
import com.holzyn.actor.domain.platform.plugin.UsageQueryAdapter;

import com.holzyn.actor.domain.account.CurrentUserProvider;
import com.holzyn.actor.domain.project.repository.ActorProjectRepository;
import com.holzyn.actor.domain.settings.repository.ActorSettingRepository;
import com.holzyn.actor.domain.settings.service.PromptTemplateService;
import com.holzyn.actor.domain.worldstore.WorldIndexDao;
import com.holzyn.actor.shared.port.AfterCommitPort;
import com.holzyn.actor.shared.port.ConfigInspectPort;
import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.shared.port.ProjectPort;
import com.holzyn.actor.shared.port.PromptCatalog;
import com.holzyn.actor.shared.port.PromptScenePort;
import com.holzyn.actor.shared.port.SettingsStorePort;
import com.holzyn.actor.shared.port.TraceContextPort;
import com.holzyn.actor.shared.port.UsageQueryPort;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 平台/项目/追踪三侧过渡适配器的装配（前置）。
 *
 * <p>三个 {@code @Bean} 是 memory/unity 两个模块与 legacy 之间的新接缝：服务只认
 * {@code shared.port}，真实实现（账户域当前用户、项目仓库、调用追踪）仍住在各自领域里，由这里接线。</p>
 *
 * <p><b>{@link #projectPort} 为什么不加 {@code @Transactional}</b>：端口实现禁止自己开事务（T2）。
 * {@code existsForUser} 会被 {@code @Transactional} 的调用方包住，事务边界由调用方决定；
 * 适配器自己开事务只会让「同一次业务动作里的多次查询」各自成事务。</p>
 *
 * <p>全部标 {@link ConditionalOnMissingBean}：哪个模块以后自带真实实现（例如 project 构件自己实现
 * {@code ProjectPort}），本适配器自动让位，不需要改 app 装配。</p>
 */
@Configuration
public class PlatformPortConfiguration {

    /**
     * 当前身份端口。
     *
     * @param currentUserProvider 当前用户解析器
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(IdentityPort.class)
    public IdentityPort identityPort(CurrentUserProvider currentUserProvider,
                                     ObjectProvider<com.holzyn.actor.domain.account.repository.LocalAccountRepository>
                                             localAccountRepositoryProvider,
                                     ObjectProvider<com.holzyn.actor.domain.account.service.LocalAccountService>
                                             localAccountServiceProvider) {
        return new IdentityPortAdapter(currentUserProvider, localAccountRepositoryProvider.getIfAvailable(),
                localAccountServiceProvider.getIfAvailable());
    }

    /**
     * 项目查询端口。
     *
     * <p>{@code WorldIndexDao} 走 {@link ObjectProvider}：它依赖 registry 数据源，纯单测/未建目录库
     * 的上下文里可能不存在，此时 {@code worldIndexOf} 返回 {@code null}，世界侧按「无快照」兜底
     * （与 legacy 的 {@code if (worldIndexDao != null)} 一致）。</p>
     *
     * @param projectRepository 项目仓库
     *
     * @param worldIndexDaoProvider 世界目录库（可能不存在）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(ProjectPort.class)
    public ProjectPort projectPort(ActorProjectRepository projectRepository,
                                   ObjectProvider<WorldIndexDao> worldIndexDaoProvider,
                                   ObjectProvider<com.holzyn.actor.domain.worldstore.MountedWorld> mountedWorldProvider) {
        return new ProjectPortAdapter(projectRepository, worldIndexDaoProvider.getIfAvailable(),
                mountedWorldProvider.getIfAvailable());
    }

    /**
     * 决策链路上下文端口。
     *
     * <p>无依赖：{@code AiCallContext} 是静态工具，适配器本身不需要任何 Bean。</p>
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(TraceContextPort.class)
    public TraceContextPort traceContextPort() {
        return new TraceContextPortAdapter();
    }

    /**
     * 提示词目录端口（P15）。
     *
     * @param promptTemplateService 提示词模板服务
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(PromptCatalog.class)
    public PromptCatalog promptCatalog(PromptTemplateService promptTemplateService) {
        return new PromptCatalogAdapter(promptTemplateService);
    }

    /**
     * 事务提交后执行端口。
     *
     * <p>无依赖：{@code AfterCommit} 是静态工具，事务同步由 Spring 自己管理。</p>
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(AfterCommitPort.class)
    public AfterCommitPort afterCommitPort() {
        return new AfterCommitPortAdapter();
    }

    /**
     * 设置项读写端口（npc 状态调参面的运行时覆盖）。
     *
     * <p>仓储走 {@link ObjectProvider}：设置表随世界库装配，纯单测上下文里可能不存在；
     * 缺席时读返回空、写静默 no-op，与 legacy「调参面板未装配」的降级口径一致。</p>
     *
     * @param repositoryProvider 设置表仓储（可能不存在）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(SettingsStorePort.class)
    public SettingsStorePort settingsStorePort(
            ObjectProvider<ActorSettingRepository> repositoryProvider) {
        return new SettingsStorePortAdapter(repositoryProvider);
    }

    /**
     * 场景提示词组装端口（agent/对话域不再直连 {@code PromptService}）。
     *
     * @param promptService 场景提示词组装服务
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(PromptScenePort.class)
    public PromptScenePort promptScenePort(com.holzyn.actor.domain.settings.service.PromptService promptService) {
        return new PromptSceneAdapter(promptService);
    }

    /**
     * 配置巡检端口（ops 调试台配置页只读 + 脱敏）。
     *
     * @param providerRepository 模型配置仓库
     *
     * @param templateRepository 模板仓库
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(ConfigInspectPort.class)
    public ConfigInspectPort configInspectPort(
            com.holzyn.actor.domain.settings.repository.ModelProviderRepository providerRepository,
            com.holzyn.actor.domain.settings.repository.ActorPromptTemplateRepository templateRepository) {
        return new ConfigInspectAdapter(providerRepository, templateRepository);
    }

    /**
     * 用量明细查询端口（ops 调试用量页不再直连用量仓储）。
     *
     * @param logRepository 用量日志仓库
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(UsageQueryPort.class)
    public UsageQueryPort usageQueryPort(
            com.holzyn.actor.domain.usage.repository.ActorUsageLogRepository logRepository) {
        return new UsageQueryAdapter(logRepository);
    }
}

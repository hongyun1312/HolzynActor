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
import com.holzyn.actor.shared.port.kernel.AfterCommitPort;
import com.holzyn.actor.shared.port.platform.ConfigInspectPort;
import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.shared.port.project.ProjectPort;
import com.holzyn.actor.shared.port.PromptCatalog;
import com.holzyn.actor.shared.port.platform.PromptScenePort;
import com.holzyn.actor.shared.port.platform.SettingsStorePort;
import com.holzyn.actor.shared.port.TraceContextPort;
import com.holzyn.actor.shared.port.platform.UsageQueryPort;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Assembly of the transitional adapters for platform, project, and tracing (prerequisite of).
 *
 * The beans here form the new seam between the memory and unity modules and legacy: those modules know only
 * shared.port, while the real implementations, namely the current user of the account domain, the project repository,
 * and call tracing, stay in their own domains and are wired here.
 *
 * projectPort carries no @Transactional because a port implementation must not open its own transaction (T2).
 * existsForUser is called from a @Transactional caller, which owns the transaction boundary, and a transaction opened by
 * the adapter would only split several queries of one business action into separate transactions.
 *
 * Every bean is marked ConditionalOnMissingBean so that a module which later ships a real implementation, for example a
 * project artifact that implements ProjectPort itself, makes this adapter step aside without any change to the app
 * assembly.
 */
@Configuration
public class PlatformPortConfiguration {

    /**
     * Current identity port, backed by the current user resolver and the optional local account repository and
     * service.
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
     * Project query port.
     *
     * WorldIndexDao is resolved through an ObjectProvider because it depends on the registry datasource and may be
     * absent in a pure unit test or in a context without a catalog database. worldIndexOf then returns null and the world
     * side falls back to treating the world as having no snapshot, matching the legacy null check.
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
     * Decision chain context port. It has no dependency because AiCallContext is a static utility and the adapter needs
     * no bean of its own.
     */
    @Bean
    @ConditionalOnMissingBean(TraceContextPort.class)
    public TraceContextPort traceContextPort() {
        return new TraceContextPortAdapter();
    }

    /**
     * Prompt catalog port (P15), backed by the prompt template service.
     */
    @Bean
    @ConditionalOnMissingBean(PromptCatalog.class)
    public PromptCatalog promptCatalog(PromptTemplateService promptTemplateService) {
        return new PromptCatalogAdapter(promptTemplateService);
    }

    /**
     * After-commit execution port. It has no dependency because AfterCommit is a static utility and Spring manages the
     * transaction synchronization itself.
     */
    @Bean
    @ConditionalOnMissingBean(AfterCommitPort.class)
    public AfterCommitPort afterCommitPort() {
        return new AfterCommitPortAdapter();
    }

    /**
 * Settings read and write port, which provides the runtime overrides of the npc state tuning surface.
     *
     * The repository is resolved through an ObjectProvider because the settings table is assembled with the world
     * database and may be absent in a pure unit test context. When it is absent reads return empty and writes are silent
     * no-ops, matching the legacy degradation of an unassembled tuning panel.
     */
    @Bean
    @ConditionalOnMissingBean(SettingsStorePort.class)
    public SettingsStorePort settingsStorePort(
            ObjectProvider<ActorSettingRepository> repositoryProvider) {
        return new SettingsStorePortAdapter(repositoryProvider);
    }

    /**
 * Scenario prompt assembly port, which keeps agent and the dialogue domain from calling PromptService
     * directly.
     */
    @Bean
    @ConditionalOnMissingBean(PromptScenePort.class)
    public PromptScenePort promptScenePort(com.holzyn.actor.domain.settings.service.PromptService promptService) {
        return new PromptSceneAdapter(promptService);
    }

    /**
 * Configuration inspection port, which serves the configuration page of the ops console read-only and
     * redacted.
     */
    @Bean
    @ConditionalOnMissingBean(ConfigInspectPort.class)
    public ConfigInspectPort configInspectPort(
            com.holzyn.actor.domain.settings.repository.ModelProviderRepository providerRepository,
            com.holzyn.actor.domain.settings.repository.ActorPromptTemplateRepository templateRepository) {
        return new ConfigInspectAdapter(providerRepository, templateRepository);
    }

    /**
 * Usage detail query port, which keeps the usage page of the ops console from reaching into the usage
     * repository.
     */
    @Bean
    @ConditionalOnMissingBean(UsageQueryPort.class)
    public UsageQueryPort usageQueryPort(
            com.holzyn.actor.domain.usage.repository.ActorUsageLogRepository logRepository) {
        return new UsageQueryAdapter(logRepository);
    }
}

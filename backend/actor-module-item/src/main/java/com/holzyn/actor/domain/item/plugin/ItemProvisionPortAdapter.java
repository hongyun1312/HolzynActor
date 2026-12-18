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

package com.holzyn.actor.domain.item.plugin;

import com.holzyn.actor.domain.item.provision.service.ItemProvisionService;
import com.holzyn.actor.shared.dto.project.ProvisionReportView;
import com.holzyn.actor.shared.port.item.ItemProvisionPort;
import org.springframework.beans.factory.ObjectProvider;

/**
 * 开局供给的过渡实现（随 item 构件收口）。
 *
 * <p><b>为什么用 {@link ObjectProvider} 而不是直接注入</b>：供给服务依赖库存/装备/角色/地点
 * 一整串 Bean，直接放进 {@code WorldLifecycleService} 会把它变成「世界打开强依赖物品域」；
 * provider 把装配推迟到真正打开世界时，物品域缺省（{@code item.enabled=false}）时静默跳过。</p>
 */
public class ItemProvisionPortAdapter implements ItemProvisionPort {

    private final ObjectProvider<ItemProvisionService> provisionProvider;

    /**
     * 构造。
     *
     * @param provisionProvider 开局供给服务（可能不存在）
     */
    public ItemProvisionPortAdapter(ObjectProvider<ItemProvisionService> provisionProvider) {
        this.provisionProvider = provisionProvider;
    }

    @Override
    public void provisionOnOpen(long projectId) {
        ItemProvisionService service = provisionProvider.getIfAvailable();
        if (service != null) {
            service.provisionQuietly(projectId);
        }
    }

    @Override
    public ProvisionReportView provision(long projectId, long gameSecond) {
        ItemProvisionService service = provisionProvider.getIfAvailable();
        if (service == null) {
            return new ProvisionReportView(0, 0, 0, 0, "item-domain-disabled");
        }
        ItemProvisionService.ProvisionReport report = service.provision(projectId, gameSecond);
        return new ProvisionReportView(report.characters(), report.locations(), report.grants(),
                report.worn(), report.skipped());
    }

    @Override
    public void relabelCurrency(long projectId, String eraLevel) {
        ItemProvisionService service = provisionProvider.getIfAvailable();
        if (service != null) {
            service.relabelCurrency(projectId, eraLevel);
        }
    }
}

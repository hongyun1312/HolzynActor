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

import com.holzyn.actor.domain.craft.entity.ActorCraftJob;
import com.holzyn.actor.domain.craft.facility.CraftFacilities;
import com.holzyn.actor.domain.craft.service.CraftService;
import com.holzyn.actor.shared.dto.item.CraftFacilityView;
import com.holzyn.actor.shared.dto.item.CraftJobResult;
import com.holzyn.actor.shared.dto.item.CraftRecipeView;
import com.holzyn.actor.shared.dto.item.CraftStartRequest;
import com.holzyn.actor.shared.dto.world.WorldFactView;
import com.holzyn.actor.shared.port.item.CraftPort;
import org.springframework.beans.factory.ObjectProvider;

import java.util.List;

/**
 * {@link CraftPort} 的过渡实现：把制作域的服务方法接到契约上。
 *
 * <p><b>为什么服务用 {@link ObjectProvider} 而不是构造注入</b>：{@code CraftService}
 * 依赖物品/世界事实/设施查询一长串 Bean，而它所在的链路又会被世界侧的效果结算在启动期反向触达。
 * 构造注入会在装配阶段就把两边的图连起来；拿 provider 只在自己被调用时才取实例，
 * 启动顺序就与调用顺序一致（这类环在真实启动时才炸，见 AGENTS §8.1.5）。</p>
 *
 * <p><b>为什么设施类型在这里解析</b>：从 {@code attributes_json} 认类型要 Jackson，
 * {@code shared} 装不下（契约层零框架依赖）。解析动作放在适配器里，契约只交出结果。</p>
 */
public class CraftPortAdapter implements CraftPort {

    private final ObjectProvider<CraftService> craftServiceProvider;

    public CraftPortAdapter(ObjectProvider<CraftService> craftServiceProvider) {
        this.craftServiceProvider = craftServiceProvider;
    }

    private CraftService service() {
        return craftServiceProvider.getIfAvailable();
    }

    @Override
    public boolean enabled() {
        CraftService service = service();
        return service != null && service.enabled();
    }

    @Override
    public CraftRecipeView findRecipe(Long projectId, String recipeKey, String itemKey, String actionText) {
        CraftService service = service();
        return service == null ? null : service.findRecipe(projectId, recipeKey, itemKey, actionText);
    }

    @Override
    public CraftFacilityView resolveFacility(Long projectId, String locationRef, String locationName) {
        CraftService service = service();
        if (service == null) {
            return null;
        }
        WorldFactView fact = service.resolveFacility(projectId, locationRef, locationName);
        if (fact == null) {
            return null;
        }
        return new CraftFacilityView(fact.getFactKey(), fact.getLocationId(), fact.getName(),
                CraftFacilities.factTypeOf(fact.getAttributesJson()));
    }

    @Override
    public boolean facilityMatches(String requiredType, String facilityType, String facilityName) {
        return CraftFacilities.matches(requiredType, facilityType, facilityName);
    }

    @Override
    public List<CraftRecipeView> catalogOf(Long projectId) {
        CraftService service = service();
        return service == null ? List.of() : service.catalogOf(projectId);
    }

    @Override
    public int clampBatches(int requested) {
        CraftService service = service();
        return service == null ? Math.max(1, requested) : service.clampBatches(requested);
    }

    @Override
    public String activeRecipeKeyOf(Long projectId, String actorRef) {
        CraftService service = service();
        if (service == null) {
            return null;
        }
        return service.activeJobOf(projectId, actorRef).map(ActorCraftJob::getRecipeKey).orElse(null);
    }

    @Override
    public String occupantOf(Long projectId, String facilityRef, String selfRef) {
        CraftService service = service();
        return service == null ? null : service.occupantOf(projectId, facilityRef, selfRef);
    }

    @Override
    public CraftJobResult start(CraftStartRequest request) {
        CraftService service = service();
        if (service == null) {
            throw new IllegalStateException("制作域未装配，craft.make 不能开工");
        }
        return service.start(request);
    }
}

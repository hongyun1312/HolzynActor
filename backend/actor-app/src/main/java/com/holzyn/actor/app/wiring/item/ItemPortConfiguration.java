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

package com.holzyn.actor.app.wiring.item;

import com.holzyn.actor.domain.item.plugin.CraftPortAdapter;
import com.holzyn.actor.domain.item.plugin.EquipmentPortAdapter;
import com.holzyn.actor.domain.item.plugin.ItemPolicyPortAdapter;
import com.holzyn.actor.domain.item.plugin.ItemProvisionPortAdapter;
import com.holzyn.actor.domain.item.plugin.ItemQueryPortAdapter;
import com.holzyn.actor.domain.item.plugin.ItemStockPortAdapter;
import com.holzyn.actor.domain.item.plugin.MarketPortAdapter;
import com.holzyn.actor.domain.item.plugin.ProvisionQueryPortAdapter;
import com.holzyn.actor.domain.item.plugin.ResourceLedgerPortAdapter;

import com.holzyn.actor.domain.craft.service.CraftService;
import com.holzyn.actor.domain.equip.service.EquipmentService;
import com.holzyn.actor.domain.item.config.ItemProperties;
import com.holzyn.actor.domain.item.fact.ItemStockFacts;
import com.holzyn.actor.domain.item.provision.service.ItemProvisionService;
import com.holzyn.actor.domain.item.repository.ActorItemLedgerRepository;
import com.holzyn.actor.domain.item.repository.ActorItemStackRepository;
import com.holzyn.actor.domain.item.service.InventoryService;
import com.holzyn.actor.domain.item.wear.WearProperties;
import com.holzyn.actor.domain.market.service.MarketService;
import com.holzyn.actor.shared.port.CraftPort;
import com.holzyn.actor.shared.port.EquipmentPort;
import com.holzyn.actor.shared.port.ItemPolicyPort;
import com.holzyn.actor.shared.port.ItemProvisionPort;
import com.holzyn.actor.shared.port.ItemQueryPort;
import com.holzyn.actor.shared.port.ItemStockPort;
import com.holzyn.actor.shared.port.MarketPort;
import com.holzyn.actor.shared.port.ProvisionQueryPort;
import com.holzyn.actor.shared.port.ResourceLedgerPort;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * item 侧七个端口的过渡装配（起； 补 P18 / P127）。
 *
 * <p><b>为什么放在一个配置类里</b>：它们最终都由 item 构件提供，且共享同一批表
 * （物品/库存/装备/市场）。拆成五个配置类只会让「item 插件提供哪些端口」散成五处。</p>
 *
 * <p><b>为什么服务走 {@link ObjectProvider}</b>：三个服务（制作/装备/市场）各自依赖
 * 物品库存、世界事实、设施查询等一长串 Bean，其中若干会被世界侧的效果结算在启动期反向触达。
 * {@code @Bean} 的位置参数是必需依赖，在装配阶段就会把两边连起来；provider 只在自己被调用时取值，
 * 启动顺序就等于调用顺序（AGENTS §8.1.5：Bean 环只在真实启动时才炸）。</p>
 *
 * <p><b>{@code InventoryPort} 不在这里</b>：它由 {@code DbInventoryService} 直接实现，
 * 只在 {@code holzyn.actor.item.enabled=true} 时装配；未装配时世界侧按「物品域不可用」降级。</p>
 */
@Configuration
public class ItemPortConfiguration {

    /**
     * 制作端口。
     *
     * @param craftServiceProvider 制作服务（可能不存在）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(CraftPort.class)
    public CraftPort craftPort(ObjectProvider<CraftService> craftServiceProvider) {
        return new CraftPortAdapter(craftServiceProvider);
    }

    /**
     * 装备端口。
     *
     * @param equipmentServiceProvider 装备服务（可能不存在）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(EquipmentPort.class)
    public EquipmentPort equipmentPort(ObjectProvider<EquipmentService> equipmentServiceProvider) {
        return new EquipmentPortAdapter(equipmentServiceProvider);
    }

    /**
     * 市场端口。
     *
     * @param marketServiceProvider 市场服务（可能不存在）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(MarketPort.class)
    public MarketPort marketPort(ObjectProvider<MarketService> marketServiceProvider) {
        return new MarketPortAdapter(marketServiceProvider);
    }

    /**
     * 物品域开关端口。
     *
     * @param itemProperties 物品域配置
     *
     * @param wearProperties 损耗域配置
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(ItemPolicyPort.class)
    public ItemPolicyPort itemPolicyPort(ItemProperties itemProperties, WearProperties wearProperties) {
        return new ItemPolicyPortAdapter(itemProperties, wearProperties);
    }

    /**
     * 库存事实同步端口。
     *
     * @param stockFactsProvider 库存事实同步器（可能不存在）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(ItemStockPort.class)
    public ItemStockPort itemStockPort(ObjectProvider<ItemStockFacts> stockFactsProvider) {
        return new ItemStockPortAdapter(stockFactsProvider);
    }

    /**
     * 生活物资读面（npc 的「背包里最该吃/喝的那件」「这地方像不像市场」）。
     *
     * <p>无协作者：两个被委托的类都是纯静态工具（无状态、无外部依赖），恒可用。</p>
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(ProvisionQueryPort.class)
    public ProvisionQueryPort provisionQueryPort() {
        return new ProvisionQueryPortAdapter();
    }

    /**
     * 物品查询与转移（/ P18：agent 主动性扫描的首个真实消费方）。
     *
     * @param inventoryProvider 库存服务（可能不存在）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(ItemQueryPort.class)
    public ItemQueryPort itemQueryPort(ObjectProvider<InventoryService> inventoryProvider) {
        return new ItemQueryPortAdapter(inventoryProvider);
    }

    /**
     * 开局供给（/ P127：世界打开时发初始物品，替代 project 直连 {@code ItemProvisionService}）。
     *
     * @param provisionProvider 开局供给服务（可能不存在）
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(ItemProvisionPort.class)
    public ItemProvisionPort itemProvisionPort(
            ObjectProvider<ItemProvisionService> provisionProvider) {
        return new ItemProvisionPortAdapter(provisionProvider);
    }

    /**
     * 资源账本只读端口（P4/P166：world 的粮食流水对账）。
     *
     * <p>无协作者：两个仓储都是恒存在的 Spring Data 接口；物品域开关关闭时库存本身不会被写入，
     * 对账读到「全 0」就是如实结果。写入口仍是 {@code InventoryService}，本端口只验算。</p>
     *
     * @param ledgerRepository 账本仓储
     *
     * @param stackRepository 持有栈仓储
     *
     * @return 端口实现
     */
    @Bean
    @ConditionalOnMissingBean(ResourceLedgerPort.class)
    public ResourceLedgerPort resourceLedgerPort(ActorItemLedgerRepository ledgerRepository,
                                                 ActorItemStackRepository stackRepository) {
        return new ResourceLedgerPortAdapter(ledgerRepository, stackRepository);
    }
}

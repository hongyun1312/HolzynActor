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
import com.holzyn.actor.shared.port.item.CraftPort;
import com.holzyn.actor.shared.port.item.EquipmentPort;
import com.holzyn.actor.shared.port.item.ItemPolicyPort;
import com.holzyn.actor.shared.port.item.ItemProvisionPort;
import com.holzyn.actor.shared.port.item.ItemQueryPort;
import com.holzyn.actor.shared.port.item.ItemStockPort;
import com.holzyn.actor.shared.port.item.MarketPort;
import com.holzyn.actor.shared.port.project.ProvisionQueryPort;
import com.holzyn.actor.shared.port.world.ResourceLedgerPort;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Transitional assembly of the item side ports, introduced with and completed for P18 and P127.
 *
 * They live in one configuration class because the item artifact ultimately provides all of them and they share the same
 * tables for items, inventory, equipment, and markets. Splitting them into several classes would scatter the answer to
 * which ports the item plugin provides.
 *
 * The services are resolved through ObjectProviders because the craft, equipment, and market services each depend on a
 * long chain of beans covering inventory, world facts, and facility queries, several of which the effect settlement on
 * the world side reaches during startup. Positional parameters of a @Bean method are required dependencies and would
 * connect both sides during assembly, whereas a provider resolves the value only when it is called, so the startup order
 * becomes the call order. This follows AGENTS section 8.1.5, since a bean cycle only blows up at a real startup.
 *
 * InventoryPort is not here: DbInventoryService implements it directly and it is assembled only when
 * holzyn.actor.item.enabled is true. When it is absent the world side degrades to treating the item domain as unavailable.
 */
@Configuration
public class ItemPortConfiguration {

    /**
     * Craft port, backed by the craft service when it is present.
     */
    @Bean
    @ConditionalOnMissingBean(CraftPort.class)
    public CraftPort craftPort(ObjectProvider<CraftService> craftServiceProvider) {
        return new CraftPortAdapter(craftServiceProvider);
    }

    /**
     * Equipment port, backed by the equipment service when it is present.
     */
    @Bean
    @ConditionalOnMissingBean(EquipmentPort.class)
    public EquipmentPort equipmentPort(ObjectProvider<EquipmentService> equipmentServiceProvider) {
        return new EquipmentPortAdapter(equipmentServiceProvider);
    }

    /**
     * Market port, backed by the market service when it is present.
     */
    @Bean
    @ConditionalOnMissingBean(MarketPort.class)
    public MarketPort marketPort(ObjectProvider<MarketService> marketServiceProvider) {
        return new MarketPortAdapter(marketServiceProvider);
    }

    /**
     * Item domain switch port, backed by the item and wear configuration.
     */
    @Bean
    @ConditionalOnMissingBean(ItemPolicyPort.class)
    public ItemPolicyPort itemPolicyPort(ItemProperties itemProperties, WearProperties wearProperties) {
        return new ItemPolicyPortAdapter(itemProperties, wearProperties);
    }

    /**
     * Inventory fact synchronisation port, backed by the stock facts synchroniser when it is present.
     */
    @Bean
    @ConditionalOnMissingBean(ItemStockPort.class)
    public ItemStockPort itemStockPort(ObjectProvider<ItemStockFacts> stockFactsProvider) {
        return new ItemStockPortAdapter(stockFactsProvider);
    }

    /**
 * Read side of daily provisions, which answers which carried item is the best to eat or drink and whether a
     * place looks like a market.
     *
     * It has no collaborator because both delegates are pure static utilities with no state and no external dependency,
     * so the port is always available.
     */
    @Bean
    @ConditionalOnMissingBean(ProvisionQueryPort.class)
    public ProvisionQueryPort provisionQueryPort() {
        return new ProvisionQueryPortAdapter();
    }

    /**
 * Item query and transfer (and P18), the first real consumer of the proactive scan in agent.
     */
    @Bean
    @ConditionalOnMissingBean(ItemQueryPort.class)
    public ItemQueryPort itemQueryPort(ObjectProvider<InventoryService> inventoryProvider) {
        return new ItemQueryPortAdapter(inventoryProvider);
    }

    /**
 * Opening supply (and P127), which issues the initial items when a world opens and replaces the direct call
     * from project into ItemProvisionService.
     */
    @Bean
    @ConditionalOnMissingBean(ItemProvisionPort.class)
    public ItemProvisionPort itemProvisionPort(
            ObjectProvider<ItemProvisionService> provisionProvider) {
        return new ItemProvisionPortAdapter(provisionProvider);
    }

    /**
     * Read-only resource ledger port (P4 and P166), used by world to reconcile the grain ledger.
     *
     * It has no optional collaborator because both repositories are Spring Data interfaces that always exist. When the
     * item domain switch is off the inventory is never written, and reading all zeros is the truthful result. The write
     * entry point remains InventoryService and this port only verifies.
     */
    @Bean
    @ConditionalOnMissingBean(ResourceLedgerPort.class)
    public ResourceLedgerPort resourceLedgerPort(ActorItemLedgerRepository ledgerRepository,
                                                 ActorItemStackRepository stackRepository) {
        return new ResourceLedgerPortAdapter(ledgerRepository, stackRepository);
    }
}

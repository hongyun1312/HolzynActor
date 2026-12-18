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

package com.holzyn.actor.domain.market.service;

import com.holzyn.actor.domain.item.config.ItemProperties;
import com.holzyn.actor.domain.item.service.InventoryService;
import com.holzyn.actor.domain.market.config.MarketProperties;
import com.holzyn.actor.shared.dto.character.CharacterProfileView;
import com.holzyn.actor.shared.dto.item.TradeRequest;
import com.holzyn.actor.shared.dto.item.TradeResult;
import com.holzyn.actor.shared.dto.world.WorldLocationView;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.port.world.FactDecayHook;
import com.holzyn.actor.shared.port.world.LocationQueryPort;
import com.holzyn.actor.shared.util.NpcRefs;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 日常生产与出货（每游戏日一次）。
 *
 * <p><b>为什么需要它</b>：物品域此前只有「消耗」没有「生产」——世界里所有东西都来自开局发放，
 * 之后只减不增：渔夫不捕鱼、农夫不收麦、匠人不做活。账本能查到的永远只有 consume/drink/trade，
 * 没有一个 {@code craft}（产出）。这样的世界过不了几天就会「粮尽钱空」：普通居民手里的铜钱
 * 从十几文一路买到零，店铺的货架只出不进，市场沦为摆设。人是要干活的——干活才有东西卖，
 * 卖了才有钱买粮，这条循环不断，日子才像日子。</p>
 *
 * <p><b>循环怎么闭</b>：① 每天按职业产出（渔获、收麦、打猎、木作、织布）；
 * ② 除了自己留用的份例，剩下的挑<b>当天出得起钱的铺子</b>卖掉——铺子付钱，居民得钱；
 * ③ 居民再拿钱买吃食（既有的消耗/购买路径），钱回到铺子。钱与人手都在这条环上走，
 * 不会单向流干。</p>
 *
 * <p><b>为什么挂在 {@link FactDecayHook} 上</b>：世界引擎每游戏小时回调一次事实巡检，
 * 物品域的腐坏、制作的作业扫描已经挂在这里；日频的活儿在同一条回调里按游戏日去重即可，
 * 不必为「每天一次」再开一条引擎通道。</p>
 *
 * <p><b>时间口径</b>：只认游戏秒。世界暂停时日子不往前过，也就不会有人凭空多打一网鱼。
 * 幂等键按「游戏日 + 人 + 物品」固定，重放安全。</p>
 *
 * <p><b>事务边界</b>：本类零 AI，逐笔记账走物品/市场的短事务；整体不加事务——
 * 一个人卖不掉不该把别人的收成一起回滚。</p>
 */
@Slf4j
@Component
public class DailyEconomyLoop implements FactDecayHook {

    /** 账本原因：劳动者一天的产出（{@code CREATION_REASONS} 白名单内） */
    static final String REASON_PRODUCE = "craft";

    /** 账本原因：出货（成交走市场唯一写入口） */
    static final String REASON_TRADE = "trade";

    /** 规则分隔符（{@code 职业关键词:物品键:日产量}） */
    private static final String RULE_SEPARATOR = ":";

    private final InventoryService inventoryService;
    private final MarketService marketService;
    private final CharacterQueryPort characterQueryPort;
    private final LocationQueryPort locationQueryPort;
    private final ItemProperties itemProperties;
    private final MarketProperties marketProperties;

    /**
     * 每个世界最近一次结算的游戏日（内存态；重启后当日会再结算一次，幂等键保证不重复产出）。
     */
    private final ConcurrentHashMap<Long, Long> lastSettledDay = new ConcurrentHashMap<>();

    /**
     * 构造。
     *
     * <p><b>为什么 {@code marketService} 与 {@code inventoryService} 要 {@code @Lazy}</b>：本类是
     * 事实巡检（{@code FactDecayHook}）的实现，而市场又依赖世界事实查询——事实巡检收口时会把所有
     * hook 一次性注入，直接拿市场服务会形成「事实巡检 → 市场 → 事实查询 → 事实巡检」的装配环。
     * 注入代理即可破环：真正用到时（每日结算那一刻）两侧都已就绪。</p>
     *
     * @param inventoryService  物品唯一写入口
     *
     * @param marketService     市场唯一写入口（成交/定价）
     *
     * @param characterQueryPort 角色读口（职业 → 产出）
     *
     * @param locationQueryPort 地点读口（找铺子收货）
     *
     * @param itemProperties    物品域配置（总开关）
     *
     * @param marketProperties  市场配置（总开关）
     */
    public DailyEconomyLoop(InventoryService inventoryService,
                            @org.springframework.context.annotation.Lazy MarketService marketService,
                            CharacterQueryPort characterQueryPort, LocationQueryPort locationQueryPort,
                            ItemProperties itemProperties, MarketProperties marketProperties) {
        this.inventoryService = inventoryService;
        this.marketService = marketService;
        this.characterQueryPort = characterQueryPort;
        this.locationQueryPort = locationQueryPort;
        this.itemProperties = itemProperties;
        this.marketProperties = marketProperties;
    }

    /**
     * 每游戏小时回调；只在游戏日跨过时结算一次。
     *
     * @param projectId 项目/世界 ID
     *
     * @param gameSecond 当前游戏秒
     */
    @Override
    public void onHour(Long projectId, long gameSecond) {
        if (projectId == null) {
            return;
        }
        if (itemProperties == null || !itemProperties.isEnabled()) {
            return;
        }
        if (marketProperties == null || !marketProperties.isEnabled()
                || !marketProperties.isProductionEnabled()) {
            return;
        }
        long day = Math.floorDiv(gameSecond, 86_400L);
        Long previous = lastSettledDay.get(projectId);
        if (previous != null && previous == day) {
            return;
        }
        lastSettledDay.put(projectId, day);
        try {
            settleDay(projectId, day, gameSecond);
        } catch (RuntimeException e) {
            // 一天的生产失败不影响世界推进；下一天继续
            log.warn("[日用] 日常生产结算失败（隔离继续）：project={} day={} : {}", projectId, day, e.getMessage());
        }
    }

    /**
     * 结算一个游戏日：产出 → 出货。
     *
     * @param projectId 项目/世界 ID
     *
     * @param day 游戏日
     *
     * @param gameSecond 当前游戏秒
     *
     * @return 结算结果（日志/冒烟断言用）
     */
    public Report settleDay(Long projectId, long day, long gameSecond) {
        List<CharacterProfileView> characters = safeCharacters(projectId);
        if (characters.isEmpty()) {
            return Report.EMPTY;
        }
        List<Job> jobs = planJobs(characters);
        int produced = 0;
        for (Job job : jobs) {
            try {
                inventoryService.add(projectId, job.itemKey(), job.qty(), job.holderRef(),
                        REASON_PRODUCE, null, gameSecond,
                        "eco:prod:" + day + ":" + job.holderRef() + ":" + job.itemKey());
                produced += job.qty();
            } catch (RuntimeException e) {
                log.debug("[日用] 产出失败（跳过）：project={} ref={} item={} : {}",
                        projectId, job.holderRef(), job.itemKey(), e.getMessage());
            }
        }
        List<Long> shops = shopsWithMoney(projectId);
        int trades = 0;
        int sold = 0;
        int maxTrades = Math.max(0, marketProperties.getProductionMaxTradesPerDay());
        int maxSell = Math.max(1, marketProperties.getProductionMaxSellPerItem());
        int keep = Math.max(0, marketProperties.getProductionKeepForSelf());
        if (!shops.isEmpty()) {
            for (Job job : jobs) {
                if (trades >= maxTrades) {
                    break;
                }
                int surplus = Math.min(maxSell,
                        inventoryService.quantityOf(projectId, job.holderRef(), job.itemKey()) - keep);
                if (surplus <= 0) {
                    continue;
                }
                try {
                    TradeResult result = marketService.trade(new TradeRequest(projectId, job.holderRef(),
                            "loc:" + shops.get(0), job.itemKey(), surplus, null, false, REASON_TRADE,
                            null, gameSecond, "eco:sell:" + day + ":" + job.holderRef() + ":" + job.itemKey()));
                    trades++;
                    sold += result.qty();
                } catch (RuntimeException e) {
                    // 铺子钱不够/货不在：换下一个人，不打断整日结算
                    log.debug("[日用] 出货失败（跳过）：project={} ref={} item={} : {}",
                            projectId, job.holderRef(), job.itemKey(), e.getMessage());
                }
            }
        }
        if (produced > 0 || trades > 0) {
            log.info("[日用] 日常生产结算：project={} day={} 产出 {} 件 / 成交 {} 笔 {} 件 / 收货铺 {} 家",
                    projectId, day, produced, trades, sold, shops.size());
        }
        return new Report(produced, trades, sold, characters.size());
    }

    /**
     * 按职业排出当日活计（只排「有明确行当」的人；玩家与已故不排）。
     *
     * @param characters 项目角色
     *
     * @return 活计清单（保持角色 id 顺序，结果可复现）
     */
    List<Job> planJobs(List<CharacterProfileView> characters) {
        List<Job> jobs = new ArrayList<>();
        for (CharacterProfileView ch : characters) {
            if (ch == null || ch.characterId() == null || ch.deleted() || ch.deceased() || ch.player()) {
                continue;
            }
            Producer producer = producerOf(ch.occupation(), marketProperties.getProductionRules());
            if (producer == null) {
                continue;
            }
            String ref = NpcRefs.of(ch.characterId());
            if (ref == null) {
                continue;
            }
            jobs.add(new Job(ref, producer.itemKey(), producer.qty()));
        }
        return jobs;
    }

    /**
     * 职业 → 产出映射（职业文本包含关键词即命中；无职业/认不出/规则非法返回 {@code null}）。
     *
     * @param occupation 职业文本
     *
     * @param rules 产出规则（{@code 职业关键词:物品键:日产量}）
     *
     * @return 产出定义
     */
    static Producer producerOf(String occupation, List<String> rules) {
        if (occupation == null || occupation.isBlank() || rules == null) {
            return null;
        }
        String text = occupation.trim();
        for (String rule : rules) {
            Producer producer = parseRule(rule);
            if (producer == null) {
                continue;
            }
            if (text.contains(producer.keyword())) {
                return producer;
            }
        }
        return null;
    }

    /**
     * 解析一条产出规则（{@code 职业关键词:物品键:日产量}；非法规则忽略，不让配置错误拖垮结算）。
     *
     * @param rule 规则文本
     *
     * @return 产出定义；非法返回 {@code null}
     */
    static Producer parseRule(String rule) {
        if (rule == null || rule.isBlank()) {
            return null;
        }
        String[] parts = rule.split(RULE_SEPARATOR);
        if (parts.length != 3) {
            return null;
        }
        String keyword = parts[0].trim();
        String itemKey = parts[1].trim();
        if (keyword.isEmpty() || itemKey.isEmpty()) {
            return null;
        }
        int qty;
        try {
            qty = Integer.parseInt(parts[2].trim());
        } catch (NumberFormatException e) {
            return null;
        }
        if (qty <= 0) {
            return null;
        }
        return new Producer(keyword, itemKey, qty);
    }

    /** 有钱收货的铺子（按铜钱存量降序；只认有 id 的地点）。 */
    private List<Long> shopsWithMoney(Long projectId) {
        List<Long> out = new ArrayList<>();
        try {
            List<WorldLocationView> locations = locationQueryPort.locationsOf(projectId);
            List<Map.Entry<Long, Integer>> ranked = new ArrayList<>();
            for (WorldLocationView loc : locations) {
                if (loc == null || loc.getId() == null) {
                    continue;
                }
                int coin = inventoryService.quantityOf(projectId, "loc:" + loc.getId(),
                        marketService.currencyKey());
                if (coin > 0) {
                    ranked.add(Map.entry(loc.getId(), coin));
                }
            }
            ranked.sort(Comparator.comparingInt((Map.Entry<Long, Integer> e) -> -e.getValue())
                    .thenComparingLong(Map.Entry::getKey));
            for (Map.Entry<Long, Integer> e : ranked) {
                out.add(e.getKey());
            }
        } catch (RuntimeException e) {
            log.debug("[日用] 铺子盘点失败（按无铺处理）：project={} : {}", projectId, e.getMessage());
        }
        return out;
    }

    /** 角色列表（读取失败空表）。 */
    private List<CharacterProfileView> safeCharacters(Long projectId) {
        try {
            List<CharacterProfileView> rows = characterQueryPort.profilesOfProject(projectId);
            return rows == null ? List.of() : rows;
        } catch (RuntimeException e) {
            log.debug("[日用] 角色读取失败（按空处理）：project={} : {}", projectId, e.getMessage());
            return List.of();
        }
    }

    /**
     * 产出定义。
     *
     * @param keyword 职业关键词
     *
     * @param itemKey 物品键
     *
     * @param qty     日产量
     */
    record Producer(String keyword, String itemKey, int qty) {
    }

    /**
     * 一条当日活计。
     *
     * @param holderRef 干活的人（npc:{id}）
     *
     * @param itemKey 产出物品键
     *
     * @param qty 产出数量
     */
    record Job(String holderRef, String itemKey, int qty) {
    }

    /**
     * 一日结算结果。
     *
     * @param produced 产出件数
     *
     * @param trades 成交笔数
     *
     * @param soldQty 出货件数
     *
     * @param workers 参与生产的角色数
     */
    public record Report(int produced, int trades, int soldQty, int workers) {

        /** 空结果。 */
        public static final Report EMPTY = new Report(0, 0, 0, 0);
    }
}

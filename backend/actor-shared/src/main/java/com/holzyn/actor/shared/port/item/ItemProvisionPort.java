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

package com.holzyn.actor.shared.port.item;

import com.holzyn.actor.shared.contract.FrozenApi;


/**
 * 开局供给端口（P127）。
 *
 * <p><b>它是什么</b>：世界打开时按职业/地点把初始物品发到角色身上与铺子里。
 * 原来 {@code WorldLifecycleService} 直接注入 {@code ItemProvisionService}——
 * 那是 {@code project -> item} 这条边唯一的来源，也是「世界域知道物品域有个服务」的越界。</p>
 *
 * <p><b>为什么只开一个动词</b>：调用方只做一件事「世界开了，发东西」。发放细节
 * （谁发什么、发多少、怎么幂等）全在 item 域内部；把这些搬进契约等于把
 * 「物品域怎么开局」冻结成跨模块 API。</p>
 *
 * <p><b>为什么不做成事件</b>：世界打开是同步流程（打开结果要立刻可读），
 * 事件化会让「打开完成」与「东西发完」之间出现窗口，前端第一屏就可能是空背包。
 * 端口调用保持同步语义，事务边界仍由提供方（item）按既有 {@code @Transactional} 负责。</p>
 */
@FrozenApi(since = "1.2.0", owner = "item", status = FrozenApi.Status.DRAFT,
        note = "P127；B10 替代 project 直接注入 ItemProvisionService")
public interface ItemProvisionPort {

    /**
     * 世界打开时补一次物品供给（幂等、尽力而为；失败不得影响世界打开）。
     *
     * @param projectId 项目 ID（= 世界 ID）
     */
    void provisionOnOpen(long projectId);

    /**
     * 供给并返回结果（世界初始化向导要把「发了多少」写进工作流日志）。
     *
     * <p>与 {@link #provisionOnOpen} 同一实现、同一幂等键；区别只在是否返回统计。</p>
     *
     * @param projectId  项目 ID
     *
     * @param gameSecond 发放时刻（&le;0 取世界时钟）
     *
     * @return 供给结果（永不 {@code null}）
     */
    com.holzyn.actor.shared.dto.project.ProvisionReportView provision(long projectId, long gameSecond);

    /**
     * 让本世界的货币目录条目改称这个世界使用的货币名。
     *
     * <p>种子目录只有一行「铜钱」，所有世界照抄——有银行的小镇也用铜钱结算。这里只改叫法，
     * 不动数量与价格：现金额度本身是数字，单位由世界自己决定。</p>
     *
     * @param projectId 项目 ID
     *
     * @param eraLevel  世界声明的时代档（前现代与奇幻世界保持种子叫法）
     */
    void relabelCurrency(long projectId, String eraLevel);
}

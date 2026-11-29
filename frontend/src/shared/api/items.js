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

//
// 物品与装备（M×I 对接 · M6 物品面板）
//
// 全部只读；唯一带副作用的是 provision（幂等补发开局供给，运维用）。
// 后端：domain/item/controller/ItemController。R6-A3：换成生成客户端。
//
import { configuration, unwrap } from './client'
import { ItemApi } from './generated/api/item-api'

const itemApi = new ItemApi(configuration)

// 有物品的持有者清单（人/货架；左栏选择器）
export const fetchItemHolders = (projectId) => unwrap(itemApi.itemHolders(projectId))

// 某持有者的背包 + 装备（holder=npc:1 / loc:65）
export const fetchItemHolder = (projectId, holder) => unwrap(itemApi.itemHolder(projectId, holder))

// 本项目可见的物品定义（本项目 + 全局）
export const fetchItemDefs = (projectId) => unwrap(itemApi.itemDefs(projectId))

// 最近物品流水（holder 可空=全世界；limit≤200）
// params 原样透传（契约只声明了 holder/limit，其余筛选键由后端解释），保持改造前行为。
export const fetchItemLedger = (projectId, params) =>
  unwrap(itemApi.itemLedger(projectId, undefined, undefined, { params }))

// 幂等补发开局供给（正常由「打开世界」自动触发）
export const provisionItems = (projectId) => unwrap(itemApi.itemProvision(projectId))

# actor-module-item

> **引擎归属**：**世界引擎（WE）**｜**模块性质**：**官方模块（Official，随主仓发布并受架构守卫约束）**｜**模块 id**：`item`（启动序 110）
> **版本**：`1.1.4-beta.1`（随父 POM `holzyn-actor-parent`）｜**构件**：`actor-module-item`｜**包根**：`com.holzyn.actor.domain.item`（含 `craft` / `market` / `equip`）
> **规模**：主源码 51（item 23 · craft 8 · market 5 · equip 4 · plugin 9 · 其它 2）· 对外端口 10 · 表主 8 · Controller 1 · 测试 13 类 / 135 例
> **状态**：稳定（Stable）｜**核对日期**：2026-11-22

世界的**东西**。角色要活下去，就得有家当：粮食、工具、钱、衣服。本模块负责「东西是什么、怎么做出来、怎么买卖、穿在身上会怎样、什么时候会坏」——物质世界的那一半。角色只是持有者，规则属于世界。

## 定位

WE 的**物质与经济层**。物品定义、市场粮价、制作配方、耐久腐坏都是「世界物质」的规则；归 CE 会让市场行情跟着角色心智走，WE 无法独立裁决交易。

## 负责什么

| 能力域 | 关键类（举例） | 说明 |
| --- | --- | --- |
| **物品定义与堆叠** | `InventoryService` · `ActorItemDef` / `ActorItemStack` / `ActorItemLedger` | 定义（图鉴/属性/堆叠上限/腐坏时长/装备槽）、持有层（品质 × 耐久 × 新鲜锚点）、账本（幂等键载体） |
| **账本与对账** | `InventoryService` · `ResourceLedgerPortAdapter` · `actor_item_ledger` | 每笔增减一行；**qtyDelta 是世界净增减**（产出 +、消耗 −、转移 0） |
| **制作** | `CraftService` · `CraftJobSweepHook` · `actor_item_recipe` / `actor_craft_job` | 配方解析、材料扣减、作业推进、设施占用、产物落层 |
| **交易与价格** | `MarketService` · `actor_market_quote` / `actor_market_trade` | 报价、撮合、结算与赊账 |
| **装备** | `EquipmentService` · `actor_item_equipment` | 槽位、穿戴/卸下、成色解析 |
| **耐久与腐坏** | `ItemDecayHook` · `WearRules`（`shared.util`） | 磨损/修复/腐坏 tick；按新鲜锚点现算品质，重复结算不漂移 |
| **开局供给** | `ItemProvisionService` · `ItemProvisionPortAdapter` | 世界打开时发东西（幂等、尽力而为） |
| **只读门面** | `ItemController` | 持有者清单、持有栈、台账、图鉴、背包装备等面板数据 |

## 不负责什么

| 能力 | 归属 | 协作方式 |
| --- | --- | --- |
| 角色状态（体力、饥饿、心情） | `actor-module-npc` | 物品只影响这些状态的输入，不持有它们；经 `ProvisionQueryPort` 回答「最该吃/喝什么」 |
| 买不买、做什么的决策 | `actor-module-agent` | 本模块只提供可行性与结果 |
| 世界事实的可信度 | `actor-module-world` | 经 `WorldFactPort` 写；库存/价格最终由事实层背书 |
| 地点与空间 | `actor-module-map` | 物品在哪个地块/房子由 `LocationQueryPort` 提供参照 |
| 开局供给的触发时机 | `actor-module-project` | 「世界打开时发东西」由 project 触发，本模块只实现供给 |
| AI 文案生成 | `actor-infra-ai` | 一律经 `AiGateway` |

## 关键不变量（改这里之前必须知道）

1. **账本口径 = 世界净增减**：`qtyDelta` 在「转移」时必须是 **0**（`fromRef` 与 `toRef` 都非空即转移）。早期实现记成 `-amount`，导致账实不符（水 −2、coin −19）。存量历史行由仓储 SQL 的 `CASE` 归零，**不需要迁移脚本**。
2. **单一写入口**：每张表的 `save` 只允许出现在一个服务里（见下表），其它模块只能经契约。
3. **腐坏按新鲜锚点现算**：品质由 `AnchorSecond` + 腐坏时长推导，重复结算不得漂移；不要把「当前品质」落成可变列再改。
4. **制作占用设施是资源锁**：作业推进与设施占用要在同一短事务内判定，避免两个作业同时占同一口灶。
5. **市场价不是常量**：报价由供需与季节计算（`MarketPricing` 在 `shared.util`），单测要固定输入，不要断言绝对价格。
6. **供给幂等**：同一世界重复触发开局供给只应生效一次（按世界 + 套件键去重）。
7. **`FactDecayHook` 由本模块实现**：事实巡检的扩展钩子定义在 world、实现在这里，别把它搬回世界侧。

## 权威表（单一写入口）

| 表 | 实体 | 唯一写方 |
| --- | --- | --- |
| `actor_item_def` | `ActorItemDef` | `InventoryService`（含懒建定义） |
| `actor_item_stack` | `ActorItemStack` | `InventoryService` |
| `actor_item_ledger` | `ActorItemLedger` | `InventoryService` |
| `actor_item_recipe` | `ActorItemRecipe` | `CraftService`（只读登记由 `InventoryService` 懒建） |
| `actor_craft_job` | `ActorCraftJob` | `CraftService` |
| `actor_item_equipment` | `ActorItemEquipment` | `EquipmentService` |
| `actor_market_quote` | `ActorMarketQuote` | `MarketService` |
| `actor_market_trade` | `ActorMarketTrade` | `MarketService` |

`TableOwnershipTest` 扫描 `backend/actor-*/src/main/java`，上述八张表的 `save` 只允许出现在本构件。

## 对外契约（本模块提供 · 10 个）

> 其中 9 个由 `plugin/` 适配器实现；`InventoryPort` 由 `item/service/DbInventoryService` 直接实现（唯一写入口，不再经过适配层）。

| 端口 | 用途 | 主要消费方 |
| --- | --- | --- |
| `ItemQueryPort`（P18） | 背包读面 + 定义查询 + 转移命令 | agent（主动性扫描） |
| `InventoryPort` | 世界侧执行面：转移/消耗/产出/磨损 | world（效果结算）、agent |
| `CraftPort`（P36） | 配方与设施判定、开工 | world（CRAFT 裁决 / `craft.make`） |
| `EquipmentPort`（P37） | 穿戴/卸下/成色 | world（装备上下文 / `item.equip`） |
| `MarketPort`（P38） | 报价、买卖、结算 | world（TRADE 裁决）、agent（货币键） |
| `ItemPolicyPort`（P39） | 物品域运行期开关（只开三个数，不做通用 `ConfigPort`） | world / agent |
| `ItemStockPort`（P40） | 库存事实同步（`sync:*` 纯转发） | world |
| `ProvisionQueryPort`（P104） | 「最该吃/喝」「像不像市场」「快不能用」「有货要出手」 | npc（生理需求）、agent（主动性） |
| `ItemProvisionPort`（P127） | 开局供给（幂等、尽力而为） | project（打开世界） |
| `ResourceLedgerPort`（P166） | 资源账本只读（粮食流水对账） | world（P4 资源账本首条链） |

**消费的契约**：`LocationQueryPort`（空间）、`WorldFactPort`（事实）、`WorldEventPublishPort`（事件）、`SimClock`（时间）、`CharacterQueryPort`（持有者）、`AiGateway` / `PromptCatalog`（AI 文案）、`TraceContextPort`。

## HTTP 面（1 个 Controller）

| 路径前缀 | 内容 |
| --- | --- |
| `/api/worlds/{projectId}/items` | 持有者清单、持有栈、台账、图鉴、背包装备（5 端点） |

## 配置项（`holzyn.actor.item.*` / `craft.*` / `market.*` / `equip.*` / `wear.*` / `provision.*`）

| 前缀 | 说明 |
| --- | --- |
| `holzyn.actor.item.*` | 堆叠上限、腐坏时长、品质档位、定义懒建开关 |
| `holzyn.actor.craft.*` | 配方、作业时长、设施容量 |
| `holzyn.actor.market.*` | 报价波动、撮合、赊账上限 |
| `holzyn.actor.equip.*` | 装备槽位与成色 |
| `holzyn.actor.wear.*` | 磨损/修复速率 |
| `holzyn.actor.provision.*` | 开局供给套件与开关 |

## 依赖与边界

- **允许依赖**：`actor-shared`（含 `CraftRules` / `WearRules` / `MarketPricing` / `EquipmentSlot` 等纯工具）、`actor-support` + data-jpa / webmvc / json / tx / lombok。
- **禁止**：任何其它业务构件、`actor-infra-ai`、`actor-app`。
- **星型拓扑**：`ModuleBoundaryTest`；表所有权 `TableOwnershipTest`。
- **事务边界**：端口实现不开事务；跨表结算（扣材料 + 建作业）用一个短事务。

## 目录与分层

```
backend/actor-module-item/src/main/java/com/holzyn/actor/domain/
├── item/plugin/       9  9 个端口适配器
├── item/entity/       4  定义 / 堆叠 / 账本 / 装备
├── item/repository/   4  对应仓储
├── item/model/        3  定义模型、品质、成色
├── item/provision/    3  开局供给（套件、幂等键、写入）
├── item/service/      2  库存主服务、只读装配
├── item/wear/         2  耐久与腐坏钩子
├── item/fact/         1  库存事实同步
├── item/config/       2  物品域配置
├── item/api/          1  ItemController
├── craft/             8  配方、作业、设施、扫尾钩子（model 2 · service 2 · config 1 · entity 1 · repository 1 · facility 1）
├── market/            5  报价、撮合、结算（entity 2 · repository 2 · config 1 + model/service）
├── equip/             4  装备（entity/model/repository/service 各 1）
└── item/module/       1  ItemModuleDeclaration（@ActorModule id=item, order=110）
```

## 测试与验收

```powershell
mvn -o -B -ntp -f backend/pom.xml -pl actor-module-item -am test
```

- **账本口径（最重要）**：`InventoryServiceTest`（转移 delta=0 且 from/to 均非空）、`ResourceLedgerPortAdapterTest`（只读对账）、`ItemStockFactsTest`。
- **制作**：`CraftServiceTest`、`CraftFacilitiesTest`、`CraftJobSweepHookTest`。
- **市场**：`MarketServiceTest`。
- **装备与磨损**：`EquipmentServiceTest`、`ItemCarryTextTest`、`ItemDecayHookTest`。
- **供给**：`ItemProvisionServiceTest`、`ProvisionKitTest`、`ItemDbProviderConditionTest`。
- 全量守卫：`TableOwnershipTest`、`AiCallOutsideTransactionTest`、`ModuleBoundaryTest`。

## 修改本模块的固定动作

1. **改账本** → 先确认「转移不计世界净额」；跑 `InventoryServiceTest` + `ResourceReconcilerTest`（在 world）双向对账。
2. **加表** → Flyway 脚本（`db/migration/world/V2xx`）+ 实体/仓储 + `table-owners.yaml` + `TableOwnershipTest`。
3. **加端口** → `actor-shared` 定契约 + `port-catalog.md` 登记 → `plugin/` 适配器 → `ApplicationContextSmokeTest`。
4. **改价格/磨损** → 只改 `shared.util` 的纯函数（`MarketPricing` / `WearRules`），别在服务里写第二份公式。
5. **改腐坏** → 保持「按新鲜锚点现算」，不要新增「当前品质」可变列。
6. 收工门：本构件测试 + 全量 `mvn test`。

## 延伸阅读

- [`docs/架构/概念注册表.md`](../../docs/架构/概念注册表.md)——「物品 / 堆叠 / 账本 / 配方 / 报价」的权威归属
- [`backend/architecture/port-catalog.md`](../architecture/port-catalog.md)——P18 / P36–P40 / P104 / P127 / P166
- [`backend/architecture/table-owners.yaml`](../architecture/table-owners.yaml)——8 张物品表的归属
- [`docs/设计文档/HolzynActor_世界引擎与角色引擎_边界设计与开发路线图_V1.0.md`](../../docs/设计文档/HolzynActor_世界引擎与角色引擎_边界设计与开发路线图_V1.0.md)——item 归 WE 的理由（市场粮价不能跟着角色心智走）

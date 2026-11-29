# actor-module-world

> **引擎归属**：**世界引擎（WE）**｜**模块性质**：**官方模块（Official，随主仓发布并受架构守卫约束）**｜**模块 id**：`world`（启动序 20）
> **版本**：`1.1.4-beta.1`（随父 POM `holzyn-actor-parent`）｜**构件**：`actor-module-world`｜**包根**：`com.holzyn.actor.domain.world`
> **规模**：主源码 289（service 50 · entity 33 · repository 33 · plugin 28 · fact 22 · vo 17 · adjudicate 14 · api 16 · config 12 · authority 10 · engine 9 · dialog 8 · effect 7 · event 6 · 其它 24）· 对外端口 35 · 表主 39 · Controller 18 · 测试 73 类 / 541 例
> **状态**：稳定（Stable）｜**核对日期**：2026-11-22

世界引擎的**时间与事实源**：整个项目里「现在几点、这里是什么地方、这件事到底有没有发生、世界在怎么变」只由它说了算。它是所有角色行为的公共参照系，也是「世界可回放、可对比、可断言」的前提。

## 定位

WE 的**事实与运行主体**。角色引擎（CE）只能通过 `WorldViewPort` 等只读端口看世界、通过 `ActionAdjudicationPort` 请求裁决；本模块不替角色思考，也不实现角色的身体。

## 负责什么

| 能力域 | 关键类（举例） | 说明 |
| --- | --- | --- |
| **时间** | `WorldClockService` · `SeasonService` · `WeatherSwitchService` · `WorldTickPort` 实现 | 游戏时钟、日历、季节/天气切换；`actor_world_clock.last_game_second` 是**唯一权威** |
| **事件与账本** | `WorldEventService` · `WorldCausalityService` · `EventJournalService` · `actor_sim_journal` | 世界事件总线（发布/订阅/归档/可见性/时间窗）、因果链、账本双写与回放 |
| **事实层** | `WorldFactService` · `WorldFactQueryImpl` · `FactSweepService` · `FactPerceptionSubscriber` | 事实的写入/查询/小时巡检/衰减钩子；事实是「已经发生且被确认」的那一层 |
| **地点与实体** | `WorldLocationService` · `LocationNormalizationService` · `WorldEntityPort` 实现 | 地点注册/归一、世界实体（势力、组织、资源）的状态读写 |
| **世界设定与种子** | `WorldSettingPortAdapter` · `WorldSeedPortAdapter` · `WorldSettingService` | 世界观分节版本化覆盖、六维设定写入、地图/角色种子 |
| **宏观与中观社会** | `Macro*Service`（经济/派系/人口/收成/文化/技术/涌现/反馈）· `Meso*Service` | 宏观指标演化、中观组织与指令、宏观账本与快照 |
| **信息扩散** | `InfoDiffusionService` · `InfoDistortionService` · `InfoPerceptionService` | 消息包传播、失真、到达感知 |
| **世界帧与环境** | `WorldFrameService` · `WorldEnvironmentPort` 实现 | 每 tick 的世界帧（气候/氛围/在场）、环境上下文 |
| **世界侧裁决** | `ActionAdjudicationService` · `ActionIntentReader` · `ActionResolutionService` | 意图单点解读 → 裁决 → 结论回送 CE（`ActionResolutionPort`） |
| **演化** | `WorldEvolutionMechanismService` · `EvolutionDramatizeTrigger` · `WorldEvolutionPort` | 演化场景与演化拍的编排与读写 |
| **世界引擎运行态** | `WorldEngineConfigService` · `WorldEngineTickStatService` | `actor_world_engine`（预算/参数）与 tick 统计的唯一跨构件入口 |
| **世界视图** | `WorldViewService` · `WorldViewPort`（P164） | **CE 看世界的唯一入口**：同 tick 同版本的世界视图快照 |
| **编年史** | `WorldChronicleService` · `WorldChroniclePort` | 世界大事记与归档 |
| **运行模式** | `OperatingModeService` · `OperatingModePort`（P168） | 世界 / 聊天 / 陪伴三模式的唯一读写口径：三模式各自独立又可相互包含，模式只能从这里读 |
| **玩家化身** | `PlayerAvatarService` · `PlayerAvatarPort`（P171） | 玩家在模拟世界里的那一具身体：进入/离开/移动/说话/心跳与随身物品；化身**不是 NPC**——不进角色表、不占人口与谱系 |

## 不负责什么

| 能力 | 归属 | 协作方式 |
| --- | --- | --- |
| 角色档案、需求、情绪、关系、目标、行动日志 | `actor-module-npc` | 经 `CharacterQueryPort` / `NpcStatePort` / `CharacterCommandPort` 等读快照、写请求 |
| 角色决策、扮演、感知编排、行动执行 | `actor-module-agent` | CE 提交意图 → 本模块裁决 → 结论经 `ActionResolutionPort` 回送 |
| 地图生成、路径、坐标、沙盘、落位 | `actor-module-map` | 经 `LocationQueryPort` / `SpatialQueryPort` 等读空间 |
| 物品、制作、市场、装备 | `actor-module-item` | 经 `ItemStockPort` / `CraftPort` / `MarketPort` 协作 |
| 记忆分层与检索 | `actor-module-memory` | 经 `MemoryPort` / `MemoryQueryPort`（本模块只写「世界记忆」段） |
| 世界生成（六维世界观、角色阵容、故事计划） | `actor-module-worldgen` | 生成完只提交 `WorldSeedPort` 命令，不直接写表 |
| 项目、存档、挂载 | `actor-module-project` | 经 `ProjectPort` / `WorldGatePort` / `WorldLifecyclePort` |
| AI 供应商与协议 | `actor-infra-ai` | 一律经 `AiGateway` |
| 判定与护栏 | `actor-module-decision` | 经 `DecisionGatePort` / `AiGuardPort` |

## 关键不变量（改这里之前必须知道）

1. **时间只有一个口径**：读时间只走 `SimClock`（实现 `WorldClockSimClockAdapter`）；禁止注入别的时钟自己算，也禁止把「真实流逝 × 速率」当第二时间源。读不到抛 `WorldClockUnavailableException`，**不返回 null/0**。
2. **表写入口唯一**：本模块 39 张表的 `save` 只允许出现在这里；其它模块只能经 `shared.port` 读写（`TableOwnershipTest` 守）。
3. **世界视图单一入口**：CE 不得分散读时钟/环境/宏观/生计，一律经 `WorldViewPort`（同 tick 内版本一致，`WorldViewEntryTest` 守）。
4. **裁决单出口**：意图解读只在 `ActionIntentReader`；结论只经 `ActionResolutionService` 落地并回送 CE。禁止在别处再解析一次 `action_json`。
5. **事件总线 Bean 名固定 `worldEventBusService`**：`actor-module-agent` 里还有同简单名的 `WorldEventService`（会话事件），按类型或默认名注入会撞车——只有上下文冒烟会报。
6. **含 AI 的编排禁止 `@Transactional`**：`AiCallOutsideTransactionTest` 反射守护；落库交给短事务服务。
7. **两处跨模块回指的 `@Lazy` 不许去掉**：`agent` 的 `AiContextInjector.worldSeedPort`（环：`AiGateway → … → WorldLocationService → AiGateway`）与 `item` 的 `CraftService.worldFactService/worldFactQuery`（环：`WorldFactPort → FactSweepService → CraftJobSweepHook → CraftService → WorldFactPort`）。本模块改动端口实现链时，先确认这两处仍是惰性代理，否则只在真实启动时炸。
8. **事件订阅只实现 `WorldEventListener`**：订阅方不得反向 import 世界内部类；新增订阅方不需要改本模块。
9. **随机一律走 `DeterministicRandom`**：噪声、天气、演化抽样都要可用 `(module, aggregateRef, gameSecond, purpose)` 复现（`RandomSourceGuardTest` 守）。
10. **`FactDecayHook` 由物品域实现**：事实巡检的扩展钩子在本模块定义、在 `actor-module-item` 实现，别把它搬回世界侧。

## 对外契约（本模块提供 · 35 个）

| 分类 | 端口 | 用途 |
| --- | --- | --- |
| **时钟与运行** | `SimClock` · `WorldClockReadPort`（只读别名）· `WorldRuntimePort` · `WorldAdvancePort` · `WorldTickPort` · `WorldActionDispatchPort` | 读时间、推进单轮、挂钩心跳、到期行动派发 |
| **事件** | `WorldEventPublishPort` · `WorldEventQueryPort` · `EventLogPort` · `WorldEventListener` · `WorldTimelinePort` | 发布/订阅、查询、手动注入事件 |
| **事实与世界状态** | `WorldFactPort` · `WorldEntityPort` · `WorldSettingPort` · `WorldLoopPolicyPort` · `WorldEnvironmentPort` · `WorldFramePort` · `WorldViewPort` | 事实读写、实体、设定、循环策略、环境、世界帧、**世界视图** |
| **图谱与感知** | `WorldGraphPort` · `WorldPerceptionPort` · `WorldLocalityPort` · `WorldMemoryPort` · `WorldMesoPort` · `WorldMacroLedgerPort` | 六维聚合、感知上下文、「所处之地」段、世界记忆段、中观、宏观入账 |
| **地点** | `LocationQueryPort` | 地点只读查询（段头常量由本模块定义） |
| **编年史与演化** | `WorldChroniclePort` · `WorldEvolutionPort` · `EvolutionStream` | 编年史写入、演化读写、演化流式出口 |
| **裁决** | `ActionAdjudicationPort` | 执行前裁决 + 门控执行 |
| **对话回写** | `WorldDialogPort` | 对话结果回写世界（P46） |
| **引擎运行态** | `WorldEngineConfigPort` · `WorldEngineTickStatPort` | `actor_world_engine` / `_tick_stat` 的唯一跨构件入口 |
| **模式与化身** | `OperatingModePort`（P168）· `PlayerAvatarPort`（P171）· `CompanionPresencePort`（P174） | 三模式读写口径；玩家化身的在场判定/入场/离场/移动；陪伴影子的入场/离场/跟随（心跳、同地点比较留在世界侧） |

装配入口：`domain.world.plugin.WorldPluginConfiguration`（24 个 `@Bean`，全部 `@ConditionalOnMissingBean`，便于测试替换）。

## HTTP 面（18 个 Controller）

| 路径前缀 | 内容 |
| --- | --- |
| `/api/worlds/{id}/world-info` · `world-locations` | 世界概览、地点增删改查 |
| `/api/worlds/{projectId}/world-events` · `world-facts` · `world-graph` | 事件、事实、六维图谱 |
| `/api/worlds/{projectId}/world-memory` · `world-frame` | 世界记忆段、世界帧 |
| `/api/worlds/{projectId}/world-engine` | 引擎预算/参数 |
| `/api/worlds/{projectId}/player` | 玩家化身：进入/离开/移动/说话/心跳/背包（写入口按 `PLAYER_AVATAR` 能力门控，读不门控） |
| `/api/worlds/{projectId}/operating-mode` · `/api/modes/capabilities` | 运行模式：读当前模式、切换（世界/聊天/陪伴）、各模式能力清单 |
| `/api/worlds/{id}/macro` · `/meso` · `/resources` | 宏观指标、中观组织、资源余额 |
| `/api` 根 | 时钟、时间线、场景、演化、环境 |

## 数据面（本模块是唯一写入口的 39 张表）

```
时钟与运行   actor_world_clock · actor_world_engine · actor_world_engine_tick_stat · actor_world_climate_config
事件与账本   actor_event · actor_event_archive · actor_sim_journal
事实         actor_world_fact · actor_world_fact_knowledge · actor_world_fact_log
设定与实体   actor_world_setting · actor_world_entity · actor_world_location · actor_world_authority_state
世界帧/场景  actor_world_frame · actor_scene · actor_story_plan
宏观         actor_world_macro_snapshot · actor_world_macro_event · actor_world_macro_delta
             actor_world_macro_trace · actor_macro_delta_rule · actor_macro_diversity
             actor_macro_emergence_event · actor_macro_emergence_member
中观         actor_meso_group · actor_meso_membership · actor_meso_directive · actor_meso_response
演化         actor_evolution · actor_evolution_participant · actor_evolution_turn
扩散         actor_info_packet · actor_info_diffusion
编年史       actor_world_chronicle · actor_world_chronicle_archive
玩家化身     wld.player_avatar · wld.player_item（投影库 world 的 wld schema；每项目恰一行化身 + 按 def_key 聚合的轻量背包）
陪伴影子     wld.companion_presence（跟着你走的那副身体；目录库那份入场关系在 cmp.companion_world_link）
```

## 配置项（`holzyn.actor.world.*` / `journal.*` / `macro.*` / `meso.*` / `climate.*` / `world-frame.*`）

| 前缀 / 键 | 说明 |
| --- | --- |
| `holzyn.actor.world.tick-game-minutes` · `max-ai-calls` · `max-catch-up-seconds` · `tick-queue-capacity-game-seconds` | 推进粒度、预算、追帧上限、队列容量 |
| `holzyn.actor.world.sim-enabled` · `all-npc-ai-enabled` · `ai-polish-enabled` | 世界推进总开关、全员 AI、AI 润色 |
| `holzyn.actor.world.deferral-warn-threshold-game-seconds` · `dispatch-wait-seconds` | 延迟告警与派发等待 |
| `holzyn.actor.world.lookahead.*` · `world-outlook.enabled` | 前瞻与展望段 |
| `holzyn.actor.journal.*` | 账本开关、保留天数、单世上限、回放上限、载荷上限 |
| `holzyn.actor.macro.*` · `meso.*` · `climate.*` · `emergence.*` | 宏观/中观/气候/涌现的参数与开关 |
| `holzyn.actor.world-memory.*` | 世界记忆段的注入条数、蒸馏、编年史保留年数 |
| `holzyn.actor.world-frame.*` · `world-info.*` · `environment.*` | 世界帧校验/摘要、世界信息、环境上下文 |
| `holzyn.actor.behavior-diversity.*` · `evolution-dramatize.*` · `world-loop.*` | 行为多样性、演化戏剧化、世界循环策略 |
| `holzyn.actor.world.avatar.heartbeat-timeout-ms` | 玩家心跳超时（默认 300000 = 5 分钟，夹在 30 秒~1 小时；离线判定按真实时间，世界暂停也照常到期） |

## 依赖与边界

- **允许依赖**：`actor-shared`（契约）、`actor-support`（技术支撑）+ JPA / webmvc / json / validation / tx / lombok。
- **禁止**：任何其它业务构件（编译期零依赖）；`actor-infra-ai`（AI 只走 `AiGateway`）；`actor-app`。
- **星型拓扑**：与其它 14 个插件只经 `shared.port` 协作，由 Enforcer + `ModuleBoundaryTest` 守护。
- **五层落位**：`api/`（HTTP/SSE）· `service/`（用例编排与事务边界）· `domain/`（实体/仓储/值对象/模型，本模块实体在 `entity/`）· `plugin/`（端口实现）· `infra/`（按需，本构件未建）。
- **事务边界**：端口实现自己不开事务；含 AI 的编排（宏观 AI、事件润色、演化编排）无 `@Transactional`。

## 目录与分层

```
backend/actor-module-world/src/main/java/com/holzyn/actor/domain/world/
├── api/          16  HTTP/SSE 控制器（含运行模式、玩家化身）
├── service/      50  时钟/地点/宏观/中观/编年史/世界帧/感知/扩散/记忆/演化
├── adjudicate/   14  行动裁决：意图解读（ActionIntentReader）→ 裁决 → 结论回送
├── authority/    10  权威裁定：实体/仓储/服务/实现
├── fact/         22  事实层：实体/仓储/模型/服务/实现/订阅者/控制器
├── entity/       33  世界 JPA 实体
├── repository/   33  世界仓储
├── event/         6  事件总线、因果链、SSE/Ws 广播、字段归一
├── effect/        7  裁决效果落地
├── dialog/        8  对话回写世界（时耗、摘要、位置同步、情境缓冲）
├── engine/        9  世界引擎运行态（预算、tick 统计、报告）
├── journal/       3  账本双写、回滚、序列化
├── dispatch/      1  到期行动派发
├── ledger/        1  资源对账（世界净增减口径）
├── config/       12  世界/宏观/中观/气候/环境/账本/化身配置
├── plugin/       28  35 个端口的适配器与装配（24 个 @Bean）
├── vo/           17  视图对象
├── dto/           7  域内 DTO（含玩家动作请求体）
├── model/         2  纯模型
├── mode/          4  运行模式（世界/聊天/陪伴三态的唯一读写口径）
├── player/        1  玩家化身用例（进入/离开/移动/说话/心跳/背包）
├── companion/     4  陪伴影子（入场/离场/跟随）：服务 + 实体 + 仓储 + 端口适配器
├── support/       2  构件内支撑
├── view/          1  世界视图快照组装
└── module/        1  WorldModuleDeclaration（@ActorModule id=world, order=20）
```

## 测试与验收

```powershell
mvn -o -B -ntp -f backend/pom.xml -pl actor-module-world -am test
```

- **时间口径**：`WorldClockServiceTest`、`WorldClockContractTest`、`WorldClockFastForwardTest`（快进不漂移）。
- **事件与账本**：`WorldEventServiceTest`（发布/幂等/归档/可见性/时间窗）、`WorldCausalityServiceTest`、`EventJournalServiceTest`、`JournalDualWriteTest`、`JournalRollbackTest`、`ActorEventArchiveTest`。
- **事实**：`WorldFactServiceImplTest`、`WorldFactQueryImplTest`、`WorldFactLedgerServiceTest`、`FactSweepServiceTest`、`FactKnowledgeServiceImplTest`、`FactPerceptionSubscriberTest`、`FactTypesTest`。
- **裁决**：`ActionIntentReaderTest`、`IntentClassifierTest`、`ActionResolutionServiceTest`、`AdjudicationParseTest`、`DueActionDispatchServiceTest`。
- **宏观/中观**：`Macro*Test`（经济/派系/人口/收成/技术/文化/涌现/反馈/调度/状态/模板/轨迹）、`Meso*Test`。
- **世界视图**：`WorldViewServiceTest` + `WorldViewEntryTest`（在 `actor-app`，守「CE 只经 P164 看世界」）。
- **资源对账**：`ResourceReconcilerTest`（转移不改变世界净额）。
- **玩家化身**：`PlayerAvatarServiceTest`（择优落位、复入保留位置、心跳过期即离线、缺席不可行动、按名/按 ID 移动、说话只被同地点活人听见、事件失败不影响说话、背包按 `def_key` 聚合与扣空删除）。
- **陪伴影子**：`CompanionPresenceServiceTest`（落在你此刻站的地方、玩家不在场时拒绝、重进复用同一副身体、跟随只挪跟随中的人、没有地址时无操作、离场幂等、在场清单只含未离场）。
- 全量守卫：`TableOwnershipTest`、`WorldScheduledGateTest`、`AiCallOutsideTransactionTest`、`ContextSmoke`。

## 修改本模块的固定动作

1. **加表** → 先加 Flyway `db/migration/world/V2xx`（禁止 JPA 自动改表）→ 实体 + 仓储 → `table-owners.yaml` 归属 → `TableOwnershipTest` 绿。
2. **加端口** → `actor-shared` 定契约 + `port-catalog.md` 登记 → 在 `plugin/` 加适配器 → `WorldPluginConfiguration` 加 `@Bean` → 跑 `ApplicationContextSmokeTest`。
3. **改时间推进** → 先看 `WorldAdvancePort` 单轮契约与 `TickBarrier`；改完必须核对 `actor_world_clock` 基线未漂移。
4. **改裁决** → 意图解读只能在 `ActionIntentReader`，结论落地只能在 `ActionResolutionService`；CE 侧不新增解析。
5. **加 AI 编排** → 方法上不许有 `@Transactional`，落库拆到短事务服务，并加入 `AiCallOutsideTransactionTest`。
6. 收工门：本构件测试 + 全量 `mvn test` + `ApplicationContextSmokeTest`（动了装配时）。

## 延伸阅读

- [`docs/设计文档/HolzynActor_世界引擎与角色引擎_边界设计与开发路线图_V1.0.md`](../../docs/设计文档/HolzynActor_世界引擎与角色引擎_边界设计与开发路线图_V1.0.md)——WE/CE 归属、交互矩阵与端口白名单
- [`backend/architecture/port-catalog.md`](../architecture/port-catalog.md)——本模块 35 个端口的编号与消费方
- [`backend/architecture/table-owners.yaml`](../architecture/table-owners.yaml)——39 张表的归属
- [`docs/架构/概念注册表.md`](../../docs/架构/概念注册表.md)——「世界时间 / 事实 / 事件」等概念的权威归属

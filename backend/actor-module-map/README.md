# actor-module-map

> **引擎归属**：**世界引擎（WE）**｜**模块性质**：**官方模块（Official，随主仓发布并受架构守卫约束）**｜**模块 id**：`map`（启动序 40）
> **版本**：`1.1.4-beta.1`（随父 POM `holzyn-actor-parent`）｜**构件**：`actor-module-map`｜**包根**：`com.holzyn.actor.domain.map`（含 `mapgen` / `mapnav` / `sandbox` / `worldmap`）
> **规模**：主源码 154（mapgen 68 · worldmap 36 · mapnav 36 · sandbox 23 + 装配 1）· 对外端口 10 · 表主 17 · Controller 6 · 测试 31 类 / 224 例
> **状态**：稳定（Stable）｜**核对日期**：2026-11-22

世界的**空间**。世界不止有时间线，还有一个能站人的地面：山、水、路、聚落、房子。本模块回答「这片世界长什么样、角色站在哪、从这里到那里怎么走、沙盘上该画成什么样」。

## 定位

WE 的**空间与呈现层**。它是四个子域的合并体：地图生成（`mapgen`）、坐标与路径（`mapnav`）、沙盘（`sandbox`）、世界地图数据（`worldmap`）——四者共用一个坐标口径与一个投影口径。

它还是**可被单独验证**的插件：同一颗种子、同一份输入，离线跑两遍必须得到同一个布局哈希（`MapLayoutDeterminismTest`）——这是「结构改完、行为没变」的唯一证据。

## 负责什么

| 能力域 | 关键类（举例） | 说明 |
| --- | --- | --- |
| **地图生成** | `MapGenOrchestrator` · `TerrainData` · `MapPlacer` · `MapRoadPlanner` | 地形高度/水陆/植被、聚落与道路、地块与地物；`mapgen.ai-enabled=false` 时全链路确定性兜底 |
| **地块与地物** | `MapFeature*` · `MapParcel*` · `MapAssetType*` | 地块划分、地物与地物组、资产类型、覆盖（override） |
| **坐标与导航** | `GridAStar` · `CostField` · `NavGridCodec` · `TargetResolver` · `NpcMovementService` | 网格/世界坐标换算、A* 与代价场、目标解析、米制路径与意图驻留 |
| **落位与住址** | `NpcPlaceView` · `NpcHome*` · `NpcPath*` | NPC 住所、同住关系、家在哪个地块、院子与宅子归属 |
| **沙盘投影** | `WorldSandboxStateService` · `WorldSandboxSseHub` · `MovementService` | 把位置/朝向/移动状态投影成引擎侧可读的下行数据；格制移动状态机 |
| **沙盘场景** | `ScenePresetService` · `SceneAssetService` · `ScenePlacementService` | 场景预设、资产库、摆放与干预（外部指令驱动） |
| **世界地图数据** | `WorldMapGenerationService` · `WorldMapQueryService` · `MoveEncounterService` | 世界地图条目、布局覆盖、移动遭遇 |
| **表的写入口** | `MapPersistService` / `WorldMapPersistService` / 各 `*Service` 写方法 | 17 张地图表的 `save` 只允许出现在本构件 |

## 不负责什么

| 能力 | 归属 | 协作方式 |
| --- | --- | --- |
| 世界时间与事实裁定 | `actor-module-world` | 本模块不定义「现在几点」「这件事是否成立」，只读 `WorldRuntimePort` / `WorldFactPort` |
| 角色状态与关系 | `actor-module-npc` | 经 `CharacterQueryPort` / `NpcStatePort` 读快照 |
| 路径上的行为决策 | `actor-module-agent` | 本模块只回答「能不能到、多远」，走不走由 CE 决定 |
| 引擎客户端通道（Unity） | `actor-module-unity` | 沙盘数据送到引擎是 `unity` 的事；本模块只提供数据与广播 |
| 场景资产的三维制作 | 美术资源（仓外） | 本模块不生成模型与贴图 |
| AI 调用协议 | `actor-infra-ai` | 一律经 `AiGateway`；生成编排不含 `@Transactional` |

## 两套坐标系（本模块最容易误用的约定）

| 口径 | 单位与范围 | 谁写 | 谁读 | 契约 |
| --- | --- | --- | --- | --- |
| **米制（权威）** | 米，`0..map.size`（线上 1024） | 日程/寻路（`actor_npc_path`）、落位（`actor_npc_position`） | 感知的坐标段、时间审计的到达复算 | `SpatialQueryPort.fixOf / pathsOf / walkingPathOf` |
| **格制（沙盘）** | 格，`0..500`（渲染单位），格距 0.2 m | 沙盘移动状态机（`actor_movement`）、沙盘状态（`actor_sandbox_state`） | 感知的在途描述、沙盘 SSE | `MovementPort`、`MapQueryPort` |

**两套坐标不许混用**：历史上出现过「正走在去河神庙的路上（从铁匠铺出发）」——坐标读权威行（米），在途描述读沙盘移动行（格），方向与出发点分别来自两套数据。护栏写在契约形状里：`SpatialFixView.source` 告诉调用方坐标来自哪一侧，`MapPathView`（米）与 `MapMovementView`（格）是两个 record、两个端口、谁也不冒充谁。

## 关键不变量（改这里之前必须知道）

1. **水陆只走 `TerrainData.waterCell()`**：禁止再写 `height <= seaLevel`——内陆湖水面高程高于海平面，这是「棕湖 + 路压湖面」两个 bug 的共同根因。
2. **同一数值只算一次**：聚落半径只由 `MapPlacer.townRadiusMeters()` 提供（地形骨架与落位两段流水线共用），各算一份就会出现「街比镇长出 80 米」。
3. **投影只有一份**：实体 → 契约的映射只在 `MapViews`，被 P11/P55/P70/P78 共用；四份映射各写一遍就是四套会漂移的口径。
4. **端口实现自己不开事务**：写动作与调用方同事务，只读动作无事务。
5. **含 AI 的编排禁止 `@Transactional`**：`MapGenOrchestrator`、`WorldMapGenerationService`、`MoveEncounterService`、`WorldMapProfileService`、`MapAssetPolicyService`、`MapRoadPlanService`——落库由 `MapPersistService` 的短事务承担（`AiCallOutsideTransactionTest` 守）。
6. **确定性可复现**：同一 seed + 同一输入 → 同一布局哈希；AI 关闭时任何「随机」都必须走 `DeterministicRandom`。
7. **地点名与地图特征名必须对齐**：AI 关闭时按世界地点原名生成具名设施（`WorldMapBrief.fromLocations`），否则地图上永远是「无名设施」，角色找不到「南溪渡口」。

## 对外契约（本模块提供 · 10 个）

| 端口 | 用途 |
| --- | --- |
| `MapGenerationPort`（P71） | 地图生成管线入口（结构图 + S0–S5 编排 + `hasMap`） |
| `MapQueryPort`（P11） | 沙盘状态只读（坐标/移动状态/场景） |
| `MapRuntimePort`（P55） | 运行时坐标/要素/路径的读写与失效 |
| `SpatialQueryPort`（P70） | 空间只读面：地点/坐标/候选/附近/区域/方位/路程/落点/路径 |
| `MapMovementPort`（P69 `MovementPort`） | 沙盘移动状态机（格制）+ `REASON_*` 常量 |
| `NpcMovementPort`（P78） | 米制路径与意图驻留（权威侧移动） |
| `SandboxStatePort`（P68） | 沙盘编排 8 个动作 + `publishClock`（想法气泡/同步/搬迁通知） |
| `SandboxQueryPort`（P40） | 沙盘场景查询 |
| `SandboxInterventionPort`（P39） | 沙盘干预（外部指令驱动） |
| `SandboxSsePort` | 沙盘实时广播（10 类事件） |

另外本模块实现 `WorldEventListener`（`WorldSandboxSseHub` 订阅世界事件推沙盘），它不是「提供给别人」的端口，实现即可。

**消费的契约**：`LocationQueryPort`（地点）、`CharacterQueryPort` / `NpcActivityPort` / `NpcStatePort`（角色）、`NpcArrivalPort`（到达通知）、`WorldEventPublishPort`（事件）、`WorldSeedPort` / `WorldRuntimePort`（设定与时钟）、`WorldViewPort`（世界视图）、`AiGateway` / `PromptCatalog` / `UsageMeter`（AI 侧）、`TraceContextPort`、`DialoguePort` / `ConversationLivePort`（对话）。

## HTTP 面（6 个 Controller）

| 路径前缀 | 内容 |
| --- | --- |
| `/api/worlds/{projectId}/map` | 地图生成（11 端点）、角色落位（3 端点） |
| `/api/worlds/{projectId}/map/layout` | 布局覆盖与校验（5 端点） |
| `/api/worlds/{projectId}/world-map` | 世界地图条目（5 端点） |
| `/api/worlds/{projectId}/sandbox` | 沙盘场景/资产/摆放/干预（19 端点） |
| `/api/debug/move-encounter` | 移动遭遇调试（2 端点） |

## 数据面（本模块是唯一写入口的 17 张表）

```
世界地图与布局   actor_world_map
地块与地物       actor_map_parcel · actor_map_feature · actor_map_feature_group
                 actor_map_feature_override · actor_map_road · actor_map_asset_type
落位与住址       actor_npc_home · actor_home_member · actor_npc_position
                 actor_npc_path · actor_npc_routine
沙盘             actor_sandbox_scene · actor_sandbox_asset · actor_sandbox_placement · actor_sandbox_state
移动             actor_movement
```

## 配置项（`holzyn.actor.mapgen.*` / `mapnav.*` / `world-map.*` / `sandbox.*`）

| 键 | 说明 |
| --- | --- |
| `holzyn.actor.mapgen.ai-enabled` | 生成是否用 AI；`false` = 确定性兜底（比对改动必须用它） |
| `holzyn.actor.mapgen.*` | 尺寸、种子、地形/道路/聚落参数 |
| `holzyn.actor.mapnav.*` | 寻路代价、格距、可达性阈值 |
| `holzyn.actor.world-map.*` | 世界地图生成参数 |
| `holzyn.actor.sandbox.sse-enabled` | 沙盘 SSE 广播开关 |
| `holzyn.actor.scene-preset-dir` | 场景预设目录 |

## 依赖与边界

- **允许依赖**：`actor-shared`、`actor-support` + webmvc / jpa / validation / json / tx / lombok。
- **禁止**：任何其它业务构件、`actor-infra-ai`、`actor-app`；对 world/npc/agent 具体类的 import 会在编译期失败。
- **星型拓扑**：与其它插件只经 `shared.port` 协作（`ModuleBoundaryTest`）。
- **事务边界**：端口实现不开事务；AI 编排无 `@Transactional`，落库走 `MapPersistService`。

## 目录与分层

```
backend/actor-module-map/src/main/java/com/holzyn/actor/domain/
├── mapgen/     68  生成：algo（地形/连通性/道路）20 · service 12 · plugin 13 · entity 7 · model 7 · repository 7 · vo 2
├── worldmap/   36  世界地图数据：service 8 · model 7 · vo 4 · entity 3 · repository 3 · api 2 · config 1 · dto 1
├── mapnav/     36  坐标与路径：service 12 · algo 6 · vo 4 · entity 3 · repository 3 · api 2 · config 1
├── sandbox/    23  沙盘：vo 8 · service 6 · entity 4 · repository 4 · api 1
└── map/         1  MapModuleDeclaration（@ActorModule id=map, order=40）
```

`plugin/` 13 个类 = 10 个端口适配器 + `MapViews`（唯一投影）+ 2 个装配类（`MapPortConfiguration` / `SandboxPortConfiguration`）；`api/` 6 个 Controller。

## 测试与验收

```powershell
mvn -o -B -ntp -f backend/pom.xml -pl actor-module-map -am test
```

- **确定性**：`MapLayoutDeterminismTest`（同种子 → 同布局哈希，另配「换种子必须换哈希」反例）、`MapgenConnectivityTest`、`MapGenStagesTest`、`TerrainSemanticsTest`。
- **离线全链路**：`MapGenPipelineOfflineTest`（真实 S0b 契约 + AI 关闭 + 1024 图，断言要素名含世界地点名）、`MapBriefLocationsFallbackTest`。
- **道路与可达**：`MapRoadRealityTest`、`GridAStarTest`、`CostFieldTest`、`MapPathRealismTest`、`NavGridCodecTest`。
- **落位一致**：`NpcPlaceViewTest`、`NpcSpatialConsistencyTest`、`NpcIntentLockTest`、`NpcMovementServiceTest`、`TargetResolverTextTest`。
- **沙盘**：`WorldSandboxStateServiceTest`、`WorldSandboxSseHubTest`、`SceneAssetServiceTest`、`ScenePlacementServiceTest`、`ScenePresetServiceTest`。
- **世界地图**：`WorldMapGenerationServiceTest`、`WorldMapQueryServiceTest`、`Parser/Validator/MechanismGenerator`、`MoveEncounterServiceTest`、`MovementServiceTest`。
- 全量守卫：`TableOwnershipTest`、`AiCallOutsideTransactionTest`、`ModuleBoundaryTest`。

## 修改本模块的固定动作

1. **改地形/水陆** → 只经 `TerrainData.waterCell()`；比对改动前后必须用 `mapgen.ai-enabled=false`（AI 是非确定性的，会误导结论）。
2. **改落位/住址** → 检查 `NpcSpatialConsistencyTest`（米制与格制不许互串）；聚落半径只从 `MapPlacer.townRadiusMeters()` 取。
3. **改生成管线** → 同步 `MapGenPipelineOfflineTest` 与 `MapLayoutDeterminismTest`；新增 AI 节点必须无 `@Transactional`。
4. **加端口** → `actor-shared` 定契约 + `port-catalog.md` 登记 → `plugin/` 适配器 → `MapPluginConfiguration` 装配 → `ApplicationContextSmokeTest`。
5. **改沙盘事件** → 同步 `SandboxSsePort` 的事件全集与 `WorldSandboxSseHubTest`。
6. 收工门：本构件测试 + 全量 `mvn test`（动了装配时加 `ApplicationContextSmokeTest`）。

## 延伸阅读

- [`docs/架构/概念注册表.md`](../../docs/架构/概念注册表.md)——「坐标 / 地块 / 沙盘 / 落位」等概念的权威归属
- [`backend/architecture/port-catalog.md`](../architecture/port-catalog.md)——P11 / P39 / P40 / P55 / P68–P71 / P78
- [`backend/architecture/table-owners.yaml`](../architecture/table-owners.yaml)——17 张地图表的归属
- [`docs/设计文档/HolzynActor_世界引擎与角色引擎_边界设计与开发路线图_V1.0.md`](../../docs/设计文档/HolzynActor_世界引擎与角色引擎_边界设计与开发路线图_V1.0.md)——map 归 WE 的理由

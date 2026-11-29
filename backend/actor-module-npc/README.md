# actor-module-npc

> **引擎归属**：**角色引擎（CE）**｜**模块性质**：**官方模块（Official，随主仓发布并受架构守卫约束）**｜**模块 id**：`npc`（启动序 50）
> **版本**：`1.1.4-beta.1`（随父 POM `holzyn-actor-parent`）｜**构件**：`actor-module-npc`｜**包根**：`com.holzyn.actor.domain.npc`（含 `character` / `crowd` / `combat`）
> **规模**：主源码 85（npc/state 18 · plugin 18 · goal 6 · profile 6 · character 15 · crowd 9 · combat 3 · 其它 10）· 对外端口 18 · 表主 12 · Controller 4 · 测试 17 类 / 162 例
> **状态**：稳定（Stable）｜**核对日期**：2026-11-22

角色的**本体**：「这个人是谁、现在什么状态、和谁什么关系、想要什么、身体撑不撑得住」——所有角色作为「一个会消耗、会疲惫、会被看见的存在」，都在这里定义。人格的成长史不在这里，那是 `actor-module-growth`。

## 定位

CE 的**身体与状态权威**。它写世界库的 `act`/`soc` schema，但语义归角色引擎：饥饿、心情、关系是角色的事，不是世界规则。

## 负责什么

| 能力域 | 关键类（举例） | 说明 |
| --- | --- | --- |
| **角色档案** | `CharacterService` · `CharacterQueryPortAdapter` | 身份标识、姓名、性别年龄、外观、聚落与家庭、生死状态 |
| **运行态** | `NpcStateService` · `NpcStateHistoryService` · `NpcActivityStateService` | 需求（饥饿/口渴/精力/卫生/社交/娱乐/舒适/健康）、心情与情绪、睡眠作息、孕态、生理基线 |
| **当前行动** | `NpcActivityStateService` · `ActionLogPortAdapter` | 此刻在做什么、上一次做了什么——**当前行动的唯一权威** |
| **目标** | `CharacterGoalPortAdapter` · `ActorGoal*` | 短期/长期目标、计划与进行中的打算（运行期目标） |
| **关系** | `CharacterRelationService` · `CharacterEdgePortAdapter` · `RelationProvisionPortAdapter` | 亲疏、信任、恩怨与关系变化；关系边写入 |
| **生理耦合** | `PhysioNeedService` · `PhysioPortAdapter` | 需求恶化如何影响行动选择（饿了会去找吃的），供决策层消费 |
| **人群** | `OrdinaryNpcService` · `CrowdRuntimePortAdapter` · `CrowdDrivePortAdapter` | 非关键角色的群体化调度与批量行动，避免每个路人都跑一遍完整 AI |
| **战斗** | `CombatService` · `CombatPortAdapter` | 冲突与伤害结算 |
| **图谱/诊断** | `NpcDiagnosticsPortAdapter` · `AgentProfilePortAdapter` | 只读诊断面、脑力配置读面 |
| **表的写入口** | 上述各服务的写方法 | 12 张角色表的 `save` 只允许出现在本构件 |

## 不负责什么

| 能力 | 归属 | 协作方式 |
| --- | --- | --- |
| 记忆（记得什么、忘了什么） | `actor-module-memory` | 经 `MemoryPort` 写入 / `MemoryQueryPort` 读取 |
| 对话与会话（消息、群聊、世界书、玩家档案） | `actor-module-dialogue` | 经 `DialoguePort` / `ConversationPort` |
| 人格与生命历程（人格档案、谱系、婚育、面具、演化） | `actor-module-growth` | 经 `PersonaPort` / `GrowthLifecyclePort` 等 |
| 决策与扮演（怎么想、说什么） | `actor-module-agent` | 本模块只提供「他现在是什么状态」，经 `NpcStatePort` 等 |
| 空间位置权威（站在哪、家在哪） | `actor-module-map` | 经 `SpatialQueryPort` 读，不重复定义坐标 |
| 世界时间与事实 | `actor-module-world` | 经 `WorldViewPort` 读，不自己算时间 |

## 关键不变量（改这里之前必须知道）

1. **契约读面不过滤软删，调用方必须自己拦**：`profileOf(id)` 按主键取行，与 `profilesOfProject`（带 `deleted=0`）口径不同。历史上换端口后丢了 `deleted` 判断，表现为「删角色后知识卡被重新建出来」，测试只报「期望 0 实际 1」。
2. **写面动词按 id 重查**：`CharacterGoalPort.mark*` 全部先 `findById` 再改。测试只桩列表查询就会静默 no-op——服务不抛异常、日志正常、返回计数也对，只有状态没变。这类假绿比编译错误贵得多。
3. **纯函数口径只有一份**：关系状态中文词（`RelationStates`）、地点类型判定（`PlaceKinds`）、生理换算（`PhysioProfile`）住 `shared.util`，原实现改为委托，禁止各写一份。
4. **契约字段名不许「顺手改漂亮」**：`ArchitectureTest` 的冻结库按 `类名.字段名` 记账、只减不增；把 `promptCatalog` 改成更准确的名字会当场记一条新增违规。
5. **换契约可能接进新 Bean 环**：`MemoryPort` 的实现比旧的 `L1FuzzificationService` 依赖重得多，装配链绕回 `NpcStateService` 就是 `BeanCurrentlyInCreationException`——必须 `@Lazy`，改完跑 `ApplicationContextSmokeTest`。
6. **当前行动只有一个写者**：`NpcActivityStateService`。别处只能经 `NpcActivityPort` 请求更新。
7. **人群不走全链路 AI**：`OrdinaryNpcService` 的批量策略是「程序化优先、抽样升级」，新增逻辑不要偷偷接一次完整决策。

## 对外契约（本模块提供 · 18 个）

| 分类 | 端口 | 用途 |
| --- | --- | --- |
| **档案与状态** | `CharacterQueryPort`（P01）· `CharacterCommandPort`（P04）· `CharacterSeedPort`（P47）· `NpcStatePort`（P02）· `NpcActivityPort`（P76）· `PhysioPort` | 读写档案、写入状态、落库新角色、活动状态语义、生理危险判定 |
| **目标与关系** | `CharacterGoalPort`（P112）· `CharacterEdgePort`（P111）· `RelationProvisionPort`（P05 扩展） | 目标写入、关系边写入、关系拓扑供给 |
| **行动与计划** | `ActionPlanCommandPort`（P05）· `ActionLogPort`（P06）· `InterruptRecordPort`（P115） | 计划写入、行动日志读面、打断记录 |
| **人群** | `CrowdRuntimePort`（P110）· `CrowdDrivePort`（P113）· `CrowdProvisionPort`（P02 扩展） | 人群调度、驱动式决策、居民供给 |
| **其它** | `CombatPort`（P07）· `NpcDiagnosticsPort`（P108）· `AgentProfilePort`（P114） | 战斗结算、只读诊断、脑力配置 |

**消费的契约**：`SimClock` / `WorldViewPort`（时间与世界视图）、`MemoryPort` / `MemoryQueryPort`（记忆）、`PersonaPort` / `GrowthLifecyclePort`（人格与成长）、`DialoguePort`（会话成员清理）、`SpatialQueryPort` / `MapQueryPort`（空间）、`ProvisionQueryPort`（物资）、`WorldEventPublishPort`（事件）、`AiGateway` / `PromptCatalog`（AI）、`TraceContextPort`。

## HTTP 面（4 个 Controller）

| 路径前缀 | 内容 |
| --- | --- |
| `/api` 根 | `CharacterController`（20 端点：角色 CRUD、关系、知识卡）、`CrowdController`（19 端点：普通居民、批量生成） |
| `/api/npc-state-config` | 状态调参（3 端点） |
| `/api/worlds/{projectId}/npc-state` | 世界内角色状态（3 端点） |

## 数据面（本模块是唯一写入口的 12 张表）

```
档案与画像   actor_profile · actor_profile_brain · actor_field_dict
状态与情绪   actor_state · actor_state_history · actor_emotion_anchor
目标与计划   actor_goal · actor_plan
关系与日志   actor_relation · actor_action_log
人群与打断   actor_crowd_runtime · actor_interrupt_record
```

## 配置项

| 键 | 说明 |
| --- | --- |
| `holzyn.actor.npc-state.*` | 状态衰减/需求阈值/情绪参数（按角色类型分段） |
| `holzyn.actor.world-loop.enabled` | 是否参与世界循环推进 |

## 依赖与边界

- **允许依赖**：`actor-shared`、`actor-support`（`JsonColumnConverter` 转 `persona_json` 等列、`AfterCommit`、`SseLifecycle` 供居民批量生成进度流）+ data-jpa / webmvc / validation / json / tx。
- **禁止**：任何其它业务构件、`actor-infra-ai`（AI 只走 `AiGateway`）、`actor-app`。
- **星型拓扑**：与其它插件只经 `shared.port`（`ModuleBoundaryTest`）。
- **事务边界**：端口实现不开事务；批量生成/状态推进的落库各自短事务。

## 目录与分层

```
backend/actor-module-npc/src/main/java/com/holzyn/actor/domain/
├── npc/state/       18  状态服务、历史、调参、情绪锚点、配置
├── npc/plugin/      18  18 个端口的适配器
├── npc/goal/         6  目标
├── npc/profile/      6  档案与画像
├── npc/action/       2  行动日志读面
├── npc/relation/     2  关系写面
├── npc/physio/       1  生理需求耦合
├── npc/player/       1  玩家角色
├── character/       15  角色聚合：service 5 · vo 5 · dto 4 · api 1
├── crowd/            9  人群：vo 4 · dto 2 · entity 2 · repository 2 · service 1 · api 1
├── combat/           3  战斗：model 2 · service 1
└── npc/module/       1  NpcModuleDeclaration（@ActorModule id=npc, order=50）
```

## 测试与验收

```powershell
mvn -o -B -ntp -f backend/pom.xml -pl actor-module-npc -am test
```

- **状态与情绪**：`NpcStateHistoryServiceTest`、`NpcStateTuningServiceTest`、`NpcActivityStateServiceTest`、`NpcActivityEventTest`、`EmotionEvalParseTest`、`EmotionAnchorSeederTest`。
- **决策输入**：`CrowdDecisionParseTest`、`DecisionCrowdCandidatesTest`、`PhysioNeedServiceTest`。
- **角色与关系**：`CharacterServiceTest`、`CharacterRelationMetaResolverTest`、`RelationRefsTest`、`PlayerCharacterServiceTest`。
- **人群与战斗**：`OrdinaryNpcServiceTest`、`OrdinaryNpcServiceC19Test`、`OrdinaryNpcScheduleTest`、`CombatServiceTest`。
- 全量守卫：`TableOwnershipTest`、`AiCallOutsideTransactionTest`、`ModuleBoundaryTest`、`ArchitectureTest`（冻结库只减不增）。

## 修改本模块的固定动作

1. **改状态字段/衰减** → 同步 `npc-state.*` 配置、`NpcStateServiceTest` 与前端状态面板字段；状态是 CE 的唯一权威，别在 world 侧再算一份。
2. **加端口** → `actor-shared` 定契约（只读/写面分开）+ `port-catalog.md` 登记 → `plugin/` 适配器 → `ApplicationContextSmokeTest`。
3. **换依赖实现** → 检查 Bean 环，必要时 `@Lazy`；构造点 ≤2 个改构造器注入，否则字段注入并在提交说明写清冻结库增量。
4. **改关系口径** → 中文词只改 `RelationStates`，别在各服务里写字符串。
5. **改人群策略** → 保持「程序化优先、抽样升级」，不要让路人跑完整决策链。
6. 收工门：本构件测试 + 全量 `mvn test`。

## 延伸阅读

- [`docs/架构/概念注册表.md`](../../docs/架构/概念注册表.md)——「角色 / 状态 / 关系 / 目标」的权威归属
- [`backend/architecture/port-catalog.md`](../architecture/port-catalog.md)——P01–P07 / P76 / P108–P115
- [`backend/architecture/table-owners.yaml`](../architecture/table-owners.yaml)——12 张角色表的归属
- [`docs/设计文档/HolzynActor_世界引擎与角色引擎_边界设计与开发路线图_V1.0.md`](../../docs/设计文档/HolzynActor_世界引擎与角色引擎_边界设计与开发路线图_V1.0.md)——npc 归 CE 的裁定

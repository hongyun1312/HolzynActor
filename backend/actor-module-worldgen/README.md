# actor-module-worldgen

> **引擎归属**：**世界引擎（WE）**｜**模块性质**：**官方模块（Official，随主仓发布并受架构守卫约束）**｜**模块 id**：`worldgen`（启动序 100）
> **版本**：`1.1.4-beta.1`（随父 POM `holzyn-actor-parent`）｜**构件**：`actor-module-worldgen`｜**包根**：`com.holzyn.actor.domain.worldgen`
> **规模**：主源码 44（service 19 · model 7 · vo 6 · entity 3 · repository 3 · dto 2 · api 1 · config 1 · plugin 1 · 装配 1）· 对外端口 2 · 表主 3 · Controller 1 · 测试 22 类 / 131 例
> **状态**：稳定（Stable）｜**核对日期**：2026-11-22

世界的**出生**。世界运行起来之后的一切归 `actor-module-world`，但从「一段文字设定」到「一个有地形、有聚落、有一群人的世界」这段**一次性工序**归这里。它慢、贵、且不可逆，所以必须可观测、可中断、可续跑。

## 定位

WE 的**离线生成管线**，**不进 tick**。它产出的是世界设定、地点候选、角色种子与故事计划——都是「世界还没开始跑的时候」的东西。

## 负责什么

| 能力域 | 关键类（举例） | 说明 |
| --- | --- | --- |
| **生成工作流** | `WorldGenPipelineService` · `WorldGenTaskService` · `WorldGenTaskRunner` | 把世界创建拆成有依赖关系的节点（6 维世界观 / 角色阵容 + 逐角色深度 / 故事规划 + 风格档案），按顺序或并行执行 |
| **断点续跑与重试** | `WorldGenTaskRecoveryRunner` · `WorldGenVersionedSave` · `actor_worldgen_node_attempt` | 失败重试（CAS 校验尝试数）、崩溃后续跑、同任务幂等复用行 |
| **进度推送** | `WorldGenTaskSseHub` · `WorkflowProgress` | 服务端事件流实时推进度（前端看到「现在生成哪个阶段」）；任务级进度快照经 `WorkflowProgress` 供世界初始化轮询 |
| **结构校验** | `WorldGenSchemaValidator*` | 模型产出的世界观结构（规则体系、时空、社会、历史文化、存在、信息）与角色/故事结构必须过 schema 校验才允许入库，避免半成品世界 |
| **六维映射落库** | `WorldGenPersistService` | 维度产物 → 世界观分节（core_laws→规则体系、space_time→地理 + 地点候选、society→势力、history_culture→文化/历史、existence/information→自由文本）；写入口只经 `WorldSeedPort` |
| **角色落地** | `WorldGenCharacterService` · `WorldGenCastPortAdapter` | roster（阵容结构）+ depth（四维深度）合并成一条 `CharacterSeedPort` 命令，按「同世界同名」幂等跳过 |
| **故事计划** | `WorldGenStoryPlanService` | 故事引擎三层力学（显性/引擎/兑现）+ 风格档案，落版本链并提取「世界氛围片段」供运行期注入 |
| **节点执行器** | `WorldGenAiNodeExecutor` · `WorldGenScriptNodeExecutor` · `LocalArchiveService` | AI 节点、脚本节点、本地归档（离线可跑） |

## 不负责什么

| 能力 | 归属 | 协作方式 |
| --- | --- | --- |
| 世界观设定的写入口 | `actor-module-world` | `WorldSeedPort` 的提供方是世界；本模块只提交命令 |
| 角色表写入 | `actor-module-npc` | 只提交 `CharacterSeedPort` 命令 |
| 运行期世界推进 | `actor-module-world` | 时间流逝、事件演化不在这里 |
| 世界初始化的 6 步编排 | `actor-module-project` | 完整模式下由 project 的 `WorldLifecyclePort` 触发 |
| 地图绘制与落位 | `actor-module-map` | 本模块只产出「要什么样的世界」 |
| 模型接入 | `actor-infra-ai` | 一律经 `AiGateway`；提示词只取 `PromptCatalog` 的编码常量 |

## 关键不变量（改这里之前必须知道）

1. **生成是幂等的**：同一任务重跑必须复用已完成的节点产物（版本链 + 尝试数 CAS），不许重复建角色/地点。
2. **先校验后入库**：schema 校验不过的产物一律不落库；落库只经 `WorldSeedPort` / `CharacterSeedPort` 两个命令口。
3. **写入口在别人家**：本模块**不写** `actor_world_setting` 与 `actor_profile`；表主是 world 与 npc。
4. **AI 调用不得在事务内**：节点执行器无 `@Transactional`（`AiCallOutsideTransactionTest` 守），落库拆短事务。
5. **可续跑**：任何新节点都要能被 `WorldGenTaskRecoveryRunner` 重新捡起——写入必须带幂等键，不能依赖「只在内存里跑一次」。
6. **进度必须落库**：SSE 断了不影响状态；进度快照进任务表，前端重连能续上。
7. **AI 是非确定性的**：比对改动前后差异不能用「生成结果文本相同」作判据；要断言结构与关键字段。

## 对外契约（本模块提供 · 2 个）

| 端口 | 用途 | 消费方 |
| --- | --- | --- |
| `WorldGenCastPort`（P48） | 角色阵容生成（roster + depth → 角色种子命令） | project（初始化）、agent（按需补角色） |
| `WorkflowProgress`（P46） | 工作流进度回调（`WorldLifecyclePort.runInit` 的第二个参数） | project（初始化编排） |

**消费的契约**：`WorldSeedPort`（世界观/地点写入）、`CharacterSeedPort`（角色写入）、`KnowledgeIngestPort`（资料入库）、`PromptCatalog`（模板编码）、`UsageMeter`（用量）、`AiGateway`（AI）、`TraceContextPort`（追踪）、`SseLifecycle`（进度流）。

## HTTP 面（1 个 Controller）

| 路径前缀 | 内容 |
| --- | --- |
| `/api/worldgen` | 工作流启动/查询/续跑/取消、任务进度、SSE 流、产物预览（12 端点） |

## 数据面（本模块是唯一写入口的 3 张表）

```
工作流     actor_worldgen_workflow       （节点图、状态、版本）
任务       actor_worldgen_task           （任务、幂等键、进度快照）
节点尝试   actor_worldgen_node_attempt   （CAS 尝试数、失败原因、产物指针）
```

## 配置项（`holzyn.actor.worldgen.*`）

| 键 | 说明 |
| --- | --- |
| `holzyn.actor.worldgen.*` | 节点并行度、单节点超时、重试次数、角色数量上限、故事计划参数 |
| `holzyn.actor.data-dir` | 本地归档（离线）目录 |

## 依赖与边界

- **允许依赖**：`actor-shared`、`actor-support` + data-jpa / webmvc / json / validation / tx / lombok。
- **禁止**：任何其它业务构件、`actor-infra-ai`、`actor-app`。
- **星型拓扑**：`ModuleBoundaryTest`；本模块是「离线管线」，不参与世界 tick。
- **事务边界**：端口实现不开事务；节点执行含 AI，落库走短事务。

## 目录与分层

```
backend/actor-module-worldgen/src/main/java/com/holzyn/actor/domain/worldgen/
├── service/     19  管线、任务、节点执行器、校验、落库、角色、故事计划、SSE、恢复
├── model/        7  节点定义、维度、故事三层、风格档案
├── vo/           6  任务进度、产物预览、校验报告
├── entity/       3  workflow / task / node_attempt
├── repository/   3  对应仓储
├── dto/          2  请求/响应
├── api/          1  WorldGenController
├── config/       1  WorldGenProperties
├── plugin/       1  WorldGenCastPortAdapter
└── module/       1  WorldgenModuleDeclaration（@ActorModule id=worldgen, order=100）
```

## 测试与验收

```powershell
mvn -o -B -ntp -f backend/pom.xml -pl actor-module-worldgen -am test
```

- **管线与任务**：`WorldGenPipelineServiceTest`、`WorldGenTaskServiceTest`、`WorldGenTaskRunnerTest`、`WorldGenTaskRecoveryRunnerTest`、`WorldGenParallelExecutionTest`、`WorldGenTaskVersionedSaveTest`。
- **校验**：`WorldGenSchemaValidatorTest`、`WorldGenSchemaValidatorCharacterTest`、`WorldGenSchemaValidatorStoryPlanTest`、`WorldGenDefinitionParserTest`。
- **节点**：`WorldGenAiNodeExecutorTest`、`WorldGenAiNodeExecutorBatchTest`、`WorldGenAiNodeExecutorStoryTest`、`WorldGenScriptNodeExecutorTest`、`LocalArchiveServiceTest`。
- **落库与角色**：`WorldGenPersistServiceTest`、`WorldGenCharacterServiceTest`、`WorldGenStoryPlanServiceTest`、`WorldGenRendererTest`、`WorldGenWorkflowSeederTest`。
- **进度**：`WorldGenTaskSseHubTest`、`WorldGenPropertiesDefaultsTest`。
- 全量守卫：`TableOwnershipTest`、`AiCallOutsideTransactionTest`、`ModuleBoundaryTest`。

## 修改本模块的固定动作

1. **加节点** → 在 `model/` 定义节点与依赖，在 `service/` 加执行器；必须可被恢复器重跑（幂等键 + 尝试数 CAS）。
2. **改落库** → 只经 `WorldSeedPort` / `CharacterSeedPort`；不要在本模块直接写 world/npc 的表。
3. **改 schema 校验** → 同步三套校验测试；放宽校验前先想清楚「半成品世界」怎么回滚。
4. **改提示词** → 只动 `PromptCatalog` 的模板资产与编码常量，并同步 `PromptTemplateServiceTest`（platform）。
5. **改进度协议** → 同步 SSE 事件形状与前端消费方；进度快照要能单独查。
6. 收工门：本构件测试 + 全量 `mvn test`（动了装配时加 `ApplicationContextSmokeTest`）。

## 延伸阅读

- [`docs/架构/概念注册表.md`](../../docs/架构/概念注册表.md)——「世界生成 / 六维设定 / 故事计划 / 角色阵容」的权威归属
- [`backend/architecture/port-catalog.md`](../architecture/port-catalog.md)——P46 / P48
- [`backend/architecture/table-owners.yaml`](../architecture/table-owners.yaml)——3 张生成表的归属
- [`docs/架构/模块边界契约.md`](../../docs/架构/模块边界契约.md)——离线管线与 tick 的边界

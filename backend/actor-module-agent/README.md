# actor-module-agent

> **引擎归属**：**角色引擎（CE）**｜**模块性质**：**官方模块（Official，随主仓发布并受架构守卫约束）**｜**模块 id**：`agent`（启动序 60）
> **版本**：`1.1.4-beta.1`（随父 POM `holzyn-actor-parent`）｜**构件**：`actor-module-agent`｜**包根**：`com.holzyn.actor.domain.agent`（含 `action` / `knowledge`）
> **规模**：主源码 168（runtime 50 · plugin 37 · brain 19 · knowledge 17 · prompt 8 · event 6 · learning 6 · roleplay 5 · 其它 20）· 对外端口 38 · 表主 8 · Controller 9 · 测试 26 类 / 223 例
> **状态**：稳定（Stable）｜**核对日期**：2026-11-22

角色的**大脑与手脚**：把「看到什么、记得什么、身体怎么样、世界现在什么样」变成「现在做什么、说什么」，并把结果落成世界可观察的后果——感知、思考、表达、执行、学习这条链路都在这里。

## 定位

CE 的**运行时与心智编排**。它是 CE 里唯一驱动「什么时候决策」的构件；世界推进由 WE 的 `WorldAdvancePort` 发起，本模块提供 `AgentDecisionPort` 接收「到点决策」，并把结果作为 `ActionIntent` 交给世界裁决。

## 负责什么

| 能力域 | 关键类（举例） | 说明 |
| --- | --- | --- |
| **决策运行时** | `AgentRuntime` · `AgentDecisionPortAdapter` · `AiIntensityGate` · `BudgetGuard` | 到点决策、预算窗口、AI 强度闸门、可重入控制、tick 屏障 |
| **决策重试与台账** | `DecisionRetryService` · `DecisionLedgerPortAdapter` · `DecisionMissingEvent` | 决策失败入队重试、台账留痕、缺失显式记录（**禁止伪造活动文本**） |
| **策略链（脑）** | `AgentBrainPortAdapter` · `brain/strategy/*`（含阶段行为模板） | 按场景选策略链（日常起居、社交、工作、异常应对、发育阶段门控） |
| **感知与刺激** | `StimulusPortAdapter` · `PerceptionSnapshotAdapter` · `EnvironmentStimulusService` · `StimulusLogService` | 世界帧变化、事件、他人言行 → 角色可理解的输入；感知快照供调试/决策共用 |
| **上下文装配** | `AgentContextPortAdapter` · `ContextSegmentPortAdapter` · `PromptPrefixPortAdapter` · `PromptMetricsPortAdapter` | 稳定前缀 + 动态段（世界/角色卡/关系/记忆/情境）+ 去重与配额 |
| **角色扮演** | `RoleplayChatPortAdapter` · `SocialDenialService` | 生成角色说出的话：语气、口癖、情绪、动机与本角色一致 |
| **行动执行** | `ActionExecutionPortAdapter` · `ActionResolutionPortAdapter` · `AgentActionTriggerPortAdapter` | 执行已裁决的行动本体；接收世界回送的结论（失败/零效果写经历记忆） |
| **自主性与等待** | `AutonomousChatPortAdapter` · `SolitudeService` · `WaitPlanService` · `IdleFrequencyService` · `ForesightService` | 不等被问也发起对话；独处段、等待计划、空闲降频、前瞻 |
| **学习与关系动力学** | `learning/*` · `AgentRelationPortAdapter` | 从结果回溯修正判断（自我效能、经验沉淀）、对话/事件的关系增量 |
| **知识桥** | `knowledge/*` · `KnowledgeIngestPortAdapter` · `CharacterKnowledgePortAdapter` | 世界设定与人物知识卡的检索增强（多路召回、生命周期、向量化） |
| **对话实时** | `ConversationLivePortAdapter` | 把生成中的消息实时推给订阅方（沙盘气泡等） |
| **世界引擎钩子** | `WorldEngine*PortAdapter`（事件/规划/主动性/学习/独处/等待/空闲） | 世界引擎在跨日与空闲时刻回调 CE 的七个挂点 |

## 不负责什么

| 能力 | 归属 | 协作方式 |
| --- | --- | --- |
| 世界推进、时钟、事实、裁决 | `actor-module-world` | 经 `WorldAdvancePort` / `WorldViewPort` / `ActionAdjudicationPort` / `WorldEventPublishPort` |
| 判定闸门、护栏、A/B、judge | `actor-module-decision` | 经 `DecisionGatePort` / `AiGuardPort` |
| 记忆的分层与召回口径 | `actor-module-memory` | 经 `MemoryPort` / `MemoryQueryPort` / `WorkingMemoryPort`；本模块只消费检索结果 |
| 会话与消息存储、世界书、玩家档案 | `actor-module-dialogue` | 经 `DialoguePort` / `ConversationPort` / `PromptContextPort` |
| 角色状态权威 | `actor-module-npc` | 经 `NpcStatePort` / `CharacterQueryPort` / `ActionPlanPort` 读快照、写请求 |
| 人格与成长门控 | `actor-module-growth` | 经 `PersonaPort` / `GrowthCompliancePort` / `AttentionPort` |
| 空间与路径 | `actor-module-map` | 经 `SpatialQueryPort` / `NpcMovementPort` |
| 物品、制作、交易 | `actor-module-item` | 经 `ItemQueryPort` / `CraftPort` / `MarketPort` |
| AI 协议与供应商 | `actor-infra-ai` | **只经 `AiGateway`**；POM 里没有 `langchain4j` / `spring-ai-*` / `actor-infra-ai` |

## 关键不变量（改这里之前必须知道）

1. **tick 里零 AI 调用**：世界推进的同 tick 只做派发与预算判定；决策走异步派发 + 重试队列（`DecisionRetryPort`），保证 WE 的 tick 不被 AI 时长拖住。
2. **决策失败必须显式留痕**：入队重试优先；入队失败才记「缺失」（`DecisionMissingEvent` + 台账）。**禁止伪造活动文本**——旧 `programmaticUpdate` 保留但零调用方。
3. **行动必须变成 `ActionIntent`**：CE 只描述「打算做什么」，由 WE 裁决与落地；本模块不直接改世界事实。
4. **世界视图只读**：看世界一律经 `WorldViewPort`（同 tick 同版本），不分散读时钟/环境/宏观。
5. **AI 调用不得在事务内**：编排方法不许 `@Transactional`（`AiCallOutsideTransactionTest` 守），落库拆短事务。
6. **上下文段位有配额**：每段字符预算来自 `holzyn.actor.context.*`；新增段必须同时加配额与 `PromptMetrics` 计量，否则会挤爆稳定前缀。
7. **提示词模板只取 `PromptCatalog` 的编码常量**：不许在代码里硬编码场景码（拼错会静默落默认模板）。
8. **三个巨型类仍是拆分债**：`AgentRuntime`、`RoleplayService`、`PerceptionService` 仍在；新增逻辑优先落到子包（`brain/`、`perception/`、`roleplay/`），不要再往巨型类里堆。
9. **策略链依赖既有服务一律 `@Lazy`**：已实测 Bean 环（`physioNeedService → npcStateService → Router`），不破环会在真实启动时才炸。

## 对外契约（本模块提供 · 38 个）

| 分类 | 端口 | 用途 |
| --- | --- | --- |
| **决策运行时** | `AgentRuntimePort`（P99）· `AgentDecisionPort`（P151）· `AgentBrainPort`（P100）· `DecisionActivationPort`（P27）· `DecisionRetryPort`（P154）· `DecisionLedgerPort`（P153）· `AiIntensityPort`（P28）· `AgentActionTriggerPort`（P72）· `AgentRuntimeAdminPort`（P138） | 到点决策、策略链、激活状态、重试队列、台账、AI 强度、手动触发、运行时自省 |
| **感知与刺激** | `PerceptionTextPort`（P152）· `PerceptionSnapshotPort`（P140）· `StimulusPort` · `EnvironmentStimulusPort` · `StimulusLogPort`（P141） | 决策用感知文本、感知快照、即时刺激、环境刺激（`EnvironmentStimulusService` 直接实现）、刺激日志 |
| **上下文与 Prompt** | `AgentContextPort`（P42）· `ContextSegmentPort` · `PromptPrefixPort` · `PromptMetricsPort` · `PromptInspectionPort`（P137） | 上下文注入、段位、稳定前缀、指标、Prompt 自省 |
| **表达** | `RoleplayChatPort`（P73）· `AutonomousChatPort`（P139）· `ConversationLivePort`（P74） | 扮演发言、自主群聊驱动、对话实时 |
| **行动与结论** | `ActionExecutionPort` · `ActionResolutionPort`（P165）· `AgentRelationPort`（P101）· `CharacterRelationPort` | 执行行动本体、接收裁决结论、关系动力学增量 |
| **知识与学习** | `KnowledgeIngestPort`（P128）· `CharacterKnowledgePort`（P119） | 知识写入、角色知识卡 |
| **世界引擎钩子** | `WorldEngineEventPort` · `WorldEnginePlanningPort` · `WorldEngineInitiativePort` · `WorldEngineLearningPort` · `WorldEngineSolitudePort` · `WorldEngineWaitPlanPort` · `WorldEngineIdlePort` | 跨日事件、跨日规划、主动性、学习周期、独处段、等待计划、空闲降频 |
| **其它** | `EvolutionPlayPort` · `NpcArrivalPort`（P79）· `DecisionLedgerQueryPort`（P142） | 演化播放编排、到达通知、台账查询 |

**消费的契约**：`WorldViewPort` / `WorldAdvancePort` / `WorldFactPort` / `WorldEventPublishPort` / `WorldGraphPort`（世界侧）、`SimClock`、`NpcStatePort` / `CharacterQueryPort` / `ActionPlanPort` / `ActionPlanCommandPort` / `ActionLogPort` / `CharacterEdgePort` / `CrowdRuntimePort`（角色侧）、`MemoryPort` / `MemoryQueryPort` / `WorkingMemoryPort`（记忆）、`DialoguePort` / `ConversationPort` / `PromptContextPort`（对话）、`PromptCatalog` / `PromptScenePort` / `UsageMeter` / `IdentityPort`（平台）、`DecisionGatePort` / `AiGuardPort`（判定）、`SpatialQueryPort` / `NpcMovementPort`（空间）、`ItemQueryPort` / `ProvisionQueryPort`（物品）、`AiGateway`（AI）、`TraceContextPort`（追踪）。

## HTTP 面（9 个 Controller）

| 路径前缀 | 内容 |
| --- | --- |
| `/api` 根 | `ActionController`（8）· `ConversationController`（7）· `GoalController`（7）· `KnowledgeController`（16）· `GroupChatConfigController`（3）· `DecisionCoordinationController`（7） |
| `/api/realtime-stimulus` | 实时刺激注入（3） |
| `/api/worlds/{projectId}/realtime-decision` | 实时决策开关（1） |
| `/api/worlds/{projectId}/world-engine` | 世界引擎决策驱动（4） |

## 数据面（本模块是唯一写入口的 8 张表）

```
决策与台账   actor_decision_log · actor_decision_retry · actor_conflict_record · actor_foresight_record
状态增量     actor_state_delta
资源占用     actor_resource_occupancy
知识         actor_knowledge_doc · knowledge_candidate
```

## 配置项（节选 · 前缀 `holzyn.actor.*`）

| 前缀 | 说明 |
| --- | --- |
| `holzyn.actor.agent.*` | 总开关、每 tick 预算、单角色可重入 |
| `holzyn.actor.world.decision.retry-*` | 决策重试：开关、最大尝试、退避、待处理上限、过期时间 |
| `holzyn.actor.context.*` | 上下文段位字符预算（世界/角色卡/关系/地点/决策卡/稳定前缀） |
| `holzyn.actor.perception.enabled` · `proactive-retrieval.*` | 感知开关、主动检索（冷却、top-k、token 上限） |
| `holzyn.actor.roleplay.*` | 扮演：深夜段、群聊欲望阈值、群轮时长、自主群聊（概率/节拍/配额/事件回应） |
| `holzyn.actor.knowledge.*` · `knowledge-bridge.enabled` | 知识生命周期（热/陈旧/归档阈值、维护间隔）、知识桥开关 |
| `holzyn.actor.learning.*` | 反思周期与预算、关系增量（对话/事件） |
| `holzyn.actor.self-check.*` · `self-efficacy.enabled` · `muse-strategy.*` | 自检、自我效能、缪斯策略抽样 |
| `holzyn.actor.memory.*`（部分） | 行动/事件的记忆重要性阈值（写入由 memory 执行） |

## 依赖与边界

- **允许依赖**：`actor-shared`、`actor-support` + webmvc / jpa / validation / json / tx / lombok。
- **禁止**：`actor-infra-ai`、`langchain4j`、`spring-ai-*`、任何其它业务构件、`actor-app`——**智体层不认识任何具体模型 SDK**，这是本构件最硬的验收。
- **星型拓扑**：本模块对外提供 38 个端口，同时消费 40+ 个其它模块的契约（`ModuleBoundaryTest`）。
- **五层落位**：`api/`（HTTP/SSE）· `service/`（用例编排）· `domain/`（实体/仓储/模型）· `plugin/`（端口实现，37 类）· `infra/`（按需）。
- **事务边界**：编排含 AI，无 `@Transactional`；落库各自短事务。

## 目录与分层

```
backend/actor-module-agent/src/main/java/com/holzyn/actor/domain/
├── agent/runtime/       50  决策运行时（AgentRuntime / 预算 / 强度闸 / 重试 / 台账 / 屏障 / 空闲 / 前瞻）
├── agent/plugin/        37  端口适配器（另有 `EnvironmentStimulusService` 直接实现 `EnvironmentStimulusPort`）
├── agent/brain/         19  策略链与阶段行为模板
├── knowledge/           17  知识桥：service 9 · entity 2 · repository 2 · api/dto/vo 各 1
├── agent/prompt/         8  提示词解析（DecisionReAct / GroupReply / 工程断言）
├── agent/event/          6  事件订阅（关系学习 / 记忆 / 自主群聊 / 环境刺激 / 实时决策）
├── agent/learning/       6  反思、自我效能、关系增量
├── agent/roleplay/       5  扮演与社会拒绝
├── agent/thinking/       4  思考模板与解析
├── agent/context/        3  上下文装配与段位
├── agent/conversation/   3  会话桥
├── agent/perception/     3  感知
├── agent/initiative/     2  主动性
├── agent/memory/         2  记忆桥
├── agent/action/         1  行动接入
├── action/               2  行动 API 与执行
└── agent/module/         1  AgentModuleDeclaration（@ActorModule id=agent, order=60）
```

## 测试与验收

```powershell
mvn -o -B -ntp -f backend/pom.xml -pl actor-module-agent -am test
```

- **决策运行时**：`BudgetGuardTest`、`AiIntensityGateTest`、`TickBarrierTest`、`DecisionRetryServiceTest`、`DecisionMissingEventTest`、`RunModesTest`、`RealtimeDecisionActivationServiceTest`、`StimulusLogServiceTest`。
- **策略与解析**：`StageBehaviorTemplatesTest`、`DecisionReActParseTest`、`GroupReplyParseTest`、`PromptEngineeringTest`、`ForesightDecisionParseTest`、`ForesightServiceTest`、`TomInferenceTest`。
- **扮演与自主性**：`SocialDenialServiceTest`、`SolitudeServiceTest`、`IdleFrequencyServiceTest`。
- **知识桥**：`KnowledgeRetrievalServiceTest`、`KnowledgeRetrievalMultiRecallTest`、`KnowledgeRetrievalLifecycleFilterTest`、`KnowledgeRetrievalQueryCacheTest`、`KnowledgeVectorizerServiceTest`、`QueryTopicExtractorTest`。
- **端口**：`ActionResolutionPortAdapterTest`（结论回送）。
- 全量守卫：`TableOwnershipTest`、`AiCallOutsideTransactionTest`、`ActionBoundaryTest`（意图只经单点解读）、`ModuleBoundaryTest`。

## 修改本模块的固定动作

1. **改决策链路** → 先看 `AgentRuntimePort` / `AgentDecisionPort` 与 `DecisionRetryPort` 的契约；任何在 tick 内同步等 AI 的写法都会被 `WorldScheduledGateTest` 与 P5 的判据打回。
2. **加端口** → `actor-shared` 定契约 + `port-catalog.md` 登记 → `plugin/` 适配器（注意 Bean 环，必要时 `@Lazy`）→ `ApplicationContextSmokeTest`。
3. **加策略** → 放 `brain/strategy/`，注册即入链；依赖既有服务一律 `@Lazy`。
4. **改上下文段** → 同步 `holzyn.actor.context.*` 配额与 `PromptMetrics` 计量；模板改动同步 `PromptTemplateServiceTest` 计数（在 platform）。
5. **改提示词** → 只改 `PromptCatalog` 里的模板资产，代码只引用编码常量。
6. **改行动** → 意图由 `ActionIntent` 表达，执行只经 `ActionExecutionPort`；不许在本模块直接改世界表。
7. 收工门：本构件测试 + 全量 `mvn test`（动了装配时加 `ApplicationContextSmokeTest`）。

## 延伸阅读

- [`docs/设计文档/HolzynActor_世界引擎与角色引擎_边界设计与开发路线图_V1.0.md`](../../docs/设计文档/HolzynActor_世界引擎与角色引擎_边界设计与开发路线图_V1.0.md)——P4 行为意图与裁决、P5 调度解耦的裁定
- [`docs/架构/adr/ADR-0009-智体域二次拆分评估.md`](../../docs/架构/adr/ADR-0009-智体域二次拆分评估.md)——巨型类的拆分评估
- [`backend/architecture/port-catalog.md`](../architecture/port-catalog.md)——P27/P28/P42/P72–P74/P99–P101/P137–P142/P151–P154/P165
- [`backend/architecture/table-owners.yaml`](../architecture/table-owners.yaml)——8 张智体表的归属

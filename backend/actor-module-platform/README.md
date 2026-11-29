# actor-module-platform

> **引擎归属**：**共享内核（Shared）**｜**模块性质**：**官方模块（Official，随主仓发布并受架构守卫约束）**｜**模块 id**：`platform`（启动序 130）
> **版本**：`1.1.4-beta.1`（随父 POM `holzyn-actor-parent`）｜**构件**：`actor-module-platform`｜**包根**：`com.holzyn.actor.domain.settings`（含 `usage` / `account` / `assistant`）
> **规模**：主源码 60（assistant 18 · settings 18 · account 9 · usage 5 · plugin 7 · 装配 1 · 其它 2）· 对外端口 7（+1 见下）· 表主 9 · 提示词模板资产 187 · Controller 5 · 测试 17 类 / 155 例
> **状态**：稳定（Stable）｜**核对日期**：2026-11-22

世界的**控制台与账房**：模型从哪来、提示词长什么样、这次跑花了多少钱、你是谁、AI 助手能帮你做什么——这些不属于任何一条角色故事线，却是整个产品能被使用、能被计费、能被调整的前提。

## 定位

**共享层**的「设置 + 提示词 + 计量 + 身份」四合一。它是全仓提示词的**唯一来源**，也是「一次 AI 调用花了多少」的唯一记账口。

## 负责什么

| 能力域 | 关键类（举例） | 说明 |
| --- | --- | --- |
| **设置** | `SettingsStoreService` · `SettingsStorePortAdapter` · `actor_setting` | 键值 + 作用域读写，`SettingsStorePort` 是唯一写入口 |
| **模型接入配置** | `ModelApiService` · `ModelApiController` · `ModelProvider` | 供应商与端点录入、可用模型清单与上下文容量元数据、连通性自检与模型目录（探测经 `ModelProbePort`） |
| **提示词模板** | `PromptTemplateService` · `resources/prompts/**`（187 个） | 三层回退（用户级 → 项目级 → 内置）、变量渲染、场景登记（温度/输出额度）——**全仓提示词的唯一来源** |
| **场景装配** | `PromptService` · `PromptScenePortAdapter` | 单聊/群聊/行动生成/打断恢复/世界事件与世界事件润色六类场景的段装配 + 前缀注入 + 去重 |
| **用量与成本** | `UsageLogService` · `UsageService` · `UsageMeterAdapter` · `UsageQueryPortAdapter` | `actor_usage_log` 记账、按世界/场景/模型聚合、用量视图 |
| **本地账户与身份** | `LocalAccountService` · `IdentityPortAdapter` · `CurrentUserProvider` | `actor_local_account` / `sys_user` 与「当前身份」（本项目没有云端账号，身份只在本机成立） |
| **项目级 AI 助手** | `Assistant*Service` · `AssistantController` | 会话/消息/干预计划三张表、function calling 工具循环、SSE 流式回答、运行观测卡片、项目文档 RAG（经 `DocsRagPort`） |
| **加密** | `AesCipherService`（`settings.crypto`） | API Key 加解密的唯一实现，只有 `ModelApiService` 使用 |

## 不负责什么

| 能力 | 归属 | 协作方式 |
| --- | --- | --- |
| AI 协议实现（供应商适配、重试、并发、缓存、向量库） | `actor-infra-ai` | 本模块只声明「我要什么」：`AiProviderPort` / `DocsRagPort` / `ModelProbePort` |
| 判定与评审 | `actor-module-decision` | `DecisionGatePort` / `AiGuardPort` |
| 业务数据 | 各业务模块 | 本模块不持有角色、记忆、地图、物品事实 |
| 项目与存档 | `actor-module-project` | 经 `ProjectPort` |
| AI 调用轨迹落库 | `actor-module-ops` | 本模块只按 `AiCallObservationPort` 读详情/明细，按 `TraceContextPort` 开 trace 上下文 |
| 调试台页面 | `actor-module-ops` | 配置页/用量图页属于 ops 的控制器；本模块只提供只读视图与明细 |
| 前端页面 | 前端仓内 | 本模块只提供后端能力 |

## 关键不变量（改这里之前必须知道）

1. **提示词只有一处**：模板资产在 `resources/prompts/`，代码只引用 `PromptCatalog.CODE_*` 常量；新增/改模板必须同步 `PromptTemplateServiceTest` 的计数断言（**那是模板漂移的唯一拦网**）并在 `PromptSpecRegistry` 登记。
2. **三层回退不许打乱顺序**：用户级 → 项目级 → 内置；顺序错会让改一处配置污染所有世界。
3. **`SettingsStorePort` 是唯一写入口**：别处不许直接 `save` `actor_setting`。
4. **用量「一次调用一条」**：`UsageMeter` 只收 `AiUsageRecord`，实现方保证幂等；重复记账会让成本报表翻倍且难查。
5. **API Key 加密只有一个实现**：`AesCipherService`；密钥来自 `holzyn.actor.api-key-secret`，不得把明文写进日志或响应。
6. **身份是单机的**：没有云端账号，「当前用户」由本机构成，不要把多租户假设带进来。
7. **助手工具循环必须可中断**：SSE 断流后要能停；工具调用失败要降级成文字回答而不是卡死。

## 对外契约（本模块提供 · 7 个）

> 计数口径＝实现类住在本模块；`PromptCatalog`（P15）的适配器在组装根 `actor-app` 的 `app/wiring/PromptCatalogAdapter`，能力同样属本模块（`PromptTemplateService`）——**全仓提示词的唯一来源**在这里。

| 端口 | 用途 | 主要消费方 |
| --- | --- | --- |
| `PromptCatalog`（P15） | 模板三层回退渲染 + 系统提示词 + 温度/额度 + 内置清单与分类 | agent / decision / growth / ops / world / worldgen / map / project / dialogue |
| `PromptScenePort`（P129） | 六类场景的提示词装配（`actionGen` / `groupOrchestrator` / `interruptResume` / `interruptProbe` / `worldEvent` / `worldEventPolish`） | agent / dialogue / ops |
| `UsageMeter`（P16） | 用量记账（只收 `AiUsageRecord`） | agent / decision / world / worldgen / project / growth / item / ops |
| `UsageQueryPort`（P133） | 区间明细（聚合口径留给调试台） | ops |
| `IdentityPort`（P16） | 当前用户 + 昵称 + 玩家档案段（`playerProfileText`） | 全仓 12 个模块 |
| `SettingsStorePort`（P98） | 设置项读写 | 设置页、各模块开关 |
| `ConfigInspectPort`（P132） | 调试台配置脱敏视图（**类型里没有密钥字段**——不下发由类型保证，而非调用方记得打码） | ops |
| `AiProviderPort`（P14 配套） | 供应商配置解析（端点/密钥/模型名） | infra-ai（网关取配置） |

**消费的契约**：`AiGateway` / `ModelProbePort` / `DocsRagPort`（AI 侧）、`PromptCatalog`（自身）、`ProjectPort`（项目归属）、`AiCallObservationPort`（观测）、`TraceContextPort`（追踪）、`SseLifecycle`（助手流式）。

## HTTP 面（5 个 Controller）

| 路径前缀 | 内容 |
| --- | --- |
| `/api/model-apis` | 供应商与模型目录、连通性自检（15 端点） |
| `/api` 根 | `PromptTemplateController`（5：模板 CRUD/预览）、`UsageController`（2：用量总览/区间） |
| `/api/assistant` | 项目级助手：会话、消息、SSE、干预（15 端点） |
| `/api/local-account` | 本地账户与当前身份（6 端点） |

## 数据面（本模块是唯一写入口的 9 张表）

```
设置     actor_setting
模型     actor_model_provider
提示词   actor_prompt_template
用量     actor_usage_log
账户     actor_local_account · sys_user
助手     actor_assistant_session · actor_assistant_message · actor_assistant_intervention
```

## 配置项

| 键 | 说明 |
| --- | --- |
| `holzyn.actor.assistant.*` | 助手：模型、工具循环上限、RAG 参数、SSE 超时 |
| `holzyn.actor.api-key-secret` | API Key 加解密密钥（**不得入库、不得进日志**） |
| 模型端点/密钥 | 存在 `actor_model_provider`（加密列），不在 yml 里 |

## 依赖与边界

- **允许依赖**：`actor-shared`（含 `PromptNormalizer` / `PromptSegments` / `AiUsageTexts` 等纯工具）、`actor-support` + data-jpa / webmvc / json / validation / tx / lombok。
- **禁止**：任何其它业务构件、`actor-infra-ai`、`actor-app`。
- **星型拓扑**：`ModuleBoundaryTest`；表所有权 `TableOwnershipTest`。
- **模板资产**：`src/main/resources/prompts/**` 属本模块；其它模块新增模板必须提 PR 到本模块并登记场景码。

## 目录与分层

```
backend/actor-module-platform/src/main/java/com/holzyn/actor/domain/
├── assistant/      18  service 8 · vo 4 · entity 3 · repository 3 · api/config/dto 各 1
├── settings/       18  entity 3 · repository 3 · service 3 · api 2 · dto 2 · vo 2 · crypto 1 · 配置
├── account/         9  entity 2 · repository 2 · vo 2 · api 1 · converter 1 · service 1
├── usage/           5  service 2 · entity 1 · repository 1 · api 1
├── platform/plugin/ 7  7 个端口适配器
└── platform/module/ 1  PlatformModuleDeclaration（@ActorModule id=platform, order=130）

backend/actor-module-platform/src/main/resources/prompts/   187 个模板资产
```

## 测试与验收

```powershell
mvn -o -B -ntp -f backend/pom.xml -pl actor-module-platform -am test
```

- **提示词（最关键）**：`PromptTemplateServiceTest`（模板计数 + 三层回退 + 变量渲染）、`PromptServiceTest`（六类场景装配）。
- **模型接入**：`ModelApiServicePurposeTest`、`ModelApiRoleTest`（**批量端点模型不得被选为对话角色**）、`ModelApiContextWindowTest`、`AiReadinessTest`。
- **加密**：`AesCipherServiceTest`。
- **用量**：`UsageServiceTest`、`UsageServiceRegistryStatsTest`。
- **助手**：`AssistantChatServiceTest`、`AssistantDocsRagServiceTest`、`AssistantToolExecutorTest`、`AssistantSessionServiceTest`、`AssistantInterventionServiceTest`、`AssistantModeResolverTest`、`DocsKnowledgeIndexerTest`。
- **账户**：`LocalAccountServiceTest`。
- 全量守卫：`TableOwnershipTest`、`AiCallOutsideTransactionTest`、`ModuleBoundaryTest`、`OpenApiSpecExportTest`。

## 修改本模块的固定动作

1. **加/改模板** → 加 `prompts/**` 资产 + `PromptCatalog` 编码常量 + `PromptSpecRegistry` 登记 + 改 `PromptTemplateServiceTest` 计数（漏改等于关掉漂移告警）。
2. **改场景装配** → 只改 `PromptService`，同步 `PromptScenePort` 的六个动词与 `PromptServiceTest`。
3. **改用量的口径** → 先改 `AiUsageRecord`（`shared.dto`）再改记账与聚合；保证「一次调用一条」。
4. **改模型目录** → 同步 `ModelApiRoleTest`；批量判定端点（如只支持 `/evaluate` 的模型）必须标 `supportsChat=false`，否则会被选成对话模型。
5. **改密钥处理** → 只走 `AesCipherService`；日志与响应里不许出现明文/密文。
6. 收工门：本构件测试 + 全量 `mvn test`（动了装配时加 `ApplicationContextSmokeTest`）。

## 延伸阅读

- [`docs/架构/概念注册表.md`](../../docs/架构/概念注册表.md)——「提示词模板 / 场景 / 用量 / 身份」的权威归属
- [`backend/architecture/port-catalog.md`](../architecture/port-catalog.md)——P15 / P16 / P98 / P129 / P132 / P133
- [`backend/architecture/table-owners.yaml`](../architecture/table-owners.yaml)——9 张平台表的归属
- [`docs/架构/模块边界契约.md`](../../docs/架构/模块边界契约.md)——模板与场景码的纪律

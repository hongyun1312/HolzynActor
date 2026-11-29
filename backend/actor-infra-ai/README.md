# actor-infra-ai

> **引擎归属**：**共享内核（Shared）**——是 `@ActorModule` 插件（模块 id `infra-ai`，启动序 10）｜**模块性质**：**官方模块（Official，随主仓发布并受架构守卫约束）**
> **版本**：`1.1.4-beta.1`（随父 POM `holzyn-actor-parent`）｜**构件**：`actor-infra-ai`｜**包根**：`com.holzyn.actor.ai`
> **规模**：主源码 22（Spring AI 网关 8 · LangChain4j/向量 4 · judge 3 · 场景路由 2 · 端口适配 4 · 插件声明 1）· 对外端口 6 · 测试 9 类 / 51 例
> **状态**：稳定（Stable）｜**核对日期**：2026-11-22

项目的 **AI 接入基础设施**：把「哪家模型、用哪个端点、超时多久、并发几路、花了多少 token」这些与业务无关的事收在一处，让上层只管「我要问什么」。**它是一层可替换的管道，不是大脑——判断与人格不在这里。**

## 定位

AI 是插件，不是基础层：业务模块只认 `shared.port.AiGateway`，本构件负责实现它，并提供供应商路由、并发闸、语义缓存、嵌入模型与向量检索。

## 负责什么

| 能力 | 实现 | 说明 |
| --- | --- | --- |
| **对话/流式/嵌入网关** | `spring.AiSpringChatGateway` | `AiGateway` 的唯一实现：普通对话、流式输出、结构化调用；屏蔽 OpenAI 兼容协议差异 |
| **供应商与场景路由** | `route.SceneRouter` · `SceneRoutingProperties` + `plugin.AiRoutePortAdapter` | 按场景把请求分发到不同模型端点（`AiRoutePort`）；运行期可热更新（`SceneRoutingAdminPort`） |
| **本地 judge 旁路** | `judge.JudgeChatClient` · `JudgeScoreParse` | `JudgePort` 实现：批量张量请求（state + questions）+ 一次前向，**不吃 messages、不生成文字**；判定层 `DecisionCallClient` 走同构旁路 |
| **并发闸** | `spring.GatewayConcurrencyLimiter` | 防止瞬间打满配额；观测值经 `GatewayIntrospectionPort`（`/actuator` 与冒烟判据） |
| **语义缓存** | `spring.SemanticCacheService` | 相同问题不重复付费（按语义相似度命中） |
| **HTTP 连接与探测** | `spring.Http11OpenAiHttpClient` · `ModelCatalogClient` · `ChatModelProbe` | 连接复用、模型目录拉取（`ModelProbePort`）、连通性自检 |
| **追踪接入** | `spring.HolzynTraceAdvisor` | 每次调用产出用量/耗时/场景标签，写入 `AiTracePort` 链路的观测面 |
| **嵌入与向量** | `langchain4j.DynamicEmbeddingModelFactory` · `VectorStoreService` · `RagSearchService` | 按配置动态装配嵌入模型、向量写入与相似度检索（供记忆与知识库使用） |
| **模型目录自省** | `plugin.ModelProbeAdapter` · `GatewayIntrospectionAdapter` | 设置页的模型清单与并发观测 |

## 不负责什么

| 能力 | 归属 | 原因 |
| --- | --- | --- |
| 提示词模板与场景装配 | `actor-module-platform`（`PromptCatalog` / `PromptScenePort`） | 本构件只接收渲染后的文本 |
| 判定策略、护栏、A/B 实验 | `actor-module-decision`（`DecisionGatePort` / `AiGuardPort`） | 判定「该不该过」属于质量层，本构件只管「怎么发出去」 |
| 记忆口径（分层、召回、巩固） | `actor-module-memory` | 本构件只提供向量能力，不懂记忆语义 |
| 用量记账与成本口径 | `actor-module-platform`（`UsageMeter`） | 本构件只产出用量观测，不定义账目 |
| 业务调用方 | 任何业务模块 | 业务模块**不得编译期依赖本构件**，一律经 `AiGateway` |

## 关键不变量（改这里之前必须知道）

1. **业务侧只认 `AiGateway`**：为一次 AI 调用而 import `com.holzyn.actor.ai.spring.*` 一律禁止（`AiSpringChatGateway` 是实现，不是入口）。请求/结果/用量/异常四类类型只从 `shared.dto` / `shared.error` 取。
2. **允许的「自省/探针」例外只有四处**：`SpringAiStartupReporter`（启动打印模型缓存）、`TestController`（评估台读并发闸）、`ModelApiService`（设置页连通性探针 + 模型目录）、`JudgeChatClient`（判定层自带 HTTP 客户端）——它们读的是网关内部状态或压根绕开网关。新增例外要先改本条与 `AGENTS.md`。
3. **judge 通道不吃 messages**：判定模型的报文是 `state + questions` 的批量张量；把它改造成对话式会同时改坏判定口径与成本模型。
4. **并发闸与语义缓存是唯一执行点**：不要在业务模块里再包一层重试/限流，出现第二处就是两套配额。
5. **模型目录与端点探测不许落密钥**：`ModelProbePort` 的返回类型里没有密钥字段——不下发由类型保证，而非调用方记得打码。
6. **`GatewayIntrospectionPort` 只读**：并发闸观测值是冒烟判据，不允许被写侧污染。
7. **POM 不许被业务模块反向依赖**：`ModuleBoundaryTest` 守星型拓扑，本构件只依赖 `actor-shared` + 技术库 + Spring AI / LangChain4j。

## 对外契约（本模块提供）

| 端口 | 编号 | 用途 |
| --- | --- | --- |
| `AiGateway` | P14 | 对话 / 流式 / 嵌入的唯一入口 |
| `AiRoutePort` | P77 | 场景 → 模型端点的路由解析 |
| `SceneRoutingAdminPort` | P144 | 场景路由生效表 + 运行时热更新 |
| `ModelProbePort` | P134 | 模型连通性与目录探测 |
| `GatewayIntrospectionPort` | P145 | 并发闸观测值（冒烟判据） |
| `JudgePort` | P136 | 本地判定模型的评分调用与解析（`JudgeChatClient`） |

## 目录与分层

```
backend/actor-infra-ai/src/main/java/com/holzyn/actor/ai/
├── spring/      AiSpringChatGateway · GatewayConcurrencyLimiter · SemanticCacheService
│                Http11OpenAiHttpClient · ModelCatalogClient · ChatModelProbe · HolzynTraceAdvisor
│                DynamicChatModelFactory
├── langchain4j/ DynamicEmbeddingModelFactory · VectorStoreService · RagSearchService
├── judge/       JudgeChatClient · JudgeProperties · JudgeScoreParse
├── route/       SceneRouter · SceneRoutingProperties
├── plugin/      AiRoutePortAdapter · GatewayIntrospectionAdapter · ModelProbeAdapter · SceneRoutingAdminAdapter
└── module/      InfraAiModuleDeclaration（@ActorModule id=infra-ai, order=10）
```

测试在 `backend/actor-infra-ai/src/test/java/com/holzyn/actor/ai/`：`GatewayConcurrencyLimiterTest`、`SemanticCache`（隐含于网关测试）、`ChatModelProbeTest`、`ModelCatalogClientTest`、`Http11OpenAiHttpClientTest`、`DynamicChatModelFactoryTest`、`DynamicEmbeddingModelFactoryTest`、`VectorStoreServiceTest`、`HolzynTraceAdvisorTest`、`CancelInterruptsHangingReadTest`。

## 依赖与边界

- **允许依赖**：`actor-shared`（契约与 DTO）、`actor-support`（技术支撑）+ Spring AI 2.0.1 / LangChain4j 1.19.0 / Spring Web。
- **禁止**：任何 `actor-module-*`、`actor-app`、`actor-runtime`；禁止业务规则与提示词文本。
- **被依赖方向**：没有构件编译期依赖它——**只能经 `shared.port.AiGateway`**。
- **守卫**：`ModuleBoundaryTest`（零反向依赖：没有任何构件编译期依赖本构件）、`AiCallOutsideTransactionTest`（AI 调用不得在事务内）、`EngineBoundaryTest`（6 个端口 owner 归属）。
- **配置**：`holzyn.actor.ai.*`（供应商/端点/模型/超时）、`holzyn.actor.ai.gateway-concurrency.*`、`holzyn.actor.ai.judge.*`、`holzyn.actor.ai.scene-routing.*`；env 松弛绑定规则：点→下划线、连字符删除。

## 测试与验收

```powershell
mvn -o -B -ntp -f backend/pom.xml -pl actor-infra-ai -am test
```

- 并发/取消：`GatewayConcurrencyLimiterTest`、`CancelInterruptsHangingReadTest`（流式读挂起必须可取消）。
- 探测/目录：`ModelCatalogClientTest`、`ChatModelProbeTest`。
- 模型装配：`DynamicChatModelFactoryTest`、`DynamicEmbeddingModelFactoryTest`、`VectorStoreServiceTest`。
- 配置守卫：`GatewayConcurrencyYamlTest`（在 `actor-app`）。
- 真实调用属非确定性：比对行为差异必须用固定 seed 或断言结构化字段，不要把「AI 文本一样」当判据。

## 修改本模块的固定动作

1. **加模型能力**：先加 `shared.port` 契约（若已有契约能表达就不许加），再在 `plugin/` 实现；业务侧零改动是验收判据。
2. **改报文协议**：同步 `JudgeScoreParse` / `DecisionCallClient` 两侧解析与 `actor-module-decision` 的单测。
3. **改配置键**：同步 `application.yml` 与 `GatewayConcurrencyYamlTest` / 相关 yml 校验测试。
4. **加自省例外**：必须先改本条与 `AGENTS.md` §8.1.11，否则视为破坏「业务只认契约」。
5. 收工门：本构件测试 + `ApplicationContextSmokeTest` + 全量 `mvn test`。

## 延伸阅读

- [`docs/设计文档/HolzynActor_决策模型本地部署与多模型适配_设计文档_V1.0.md`](../../docs/设计文档/HolzynActor_决策模型本地部署与多模型适配_设计文档_V1.0.md)——判定模型旁路与多模型适配
- [`docs/架构/模块边界契约.md`](../../docs/架构/模块边界契约.md)——AI 调用不得在事务内等纪律
- [`backend/architecture/port-catalog.md`](../architecture/port-catalog.md)——P14 / P77 / P134 / P136 / P144 / P145

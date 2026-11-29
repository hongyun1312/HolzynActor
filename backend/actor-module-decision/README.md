# actor-module-decision

> **引擎归属**：**共享内核（Shared）**｜**模块性质**：**官方模块（Official，随主仓发布并受架构守卫约束）**｜**模块 id**：`decision`（启动序 120）
> **版本**：`1.1.4-beta.1`（随父 POM `holzyn-actor-parent`）｜**构件**：`actor-module-decision`｜**包根**：`com.holzyn.actor.ai.decision`（含 `ai.guard`）
> **规模**：主源码 55（decision 12 · ab 12 · gate 9 · adapter 5 · local 5 · guard 4 · protocol 3 · plugin 2 · 其它 3）· 对外端口 2 · 表主 2 · Controller 5 · 测试 9 类 / 76 例
> **状态**：稳定（Stable）｜**核对日期**：2026-11-22

AI 输出的**质检与裁判**。世界里的每一次生成都可能跑偏：说了不该说的话、给了格式不对的答案、选了根本做不到的行动。本模块不负责「想」，负责「这个想法能不能过」——它是决策链上的闸门与记分员。

## 定位

它是**共享层**而非某个引擎的一部分：判定/护栏/闸门既服务 CE 的决策，也服务 WE 的裁决。归 CE 会让 WE 的裁决依赖 CE；归 WE 会让 CE 的决策依赖 WE 的判定实现。

## 负责什么

| 能力域 | 关键类（举例） | 说明 |
| --- | --- | --- |
| **判定闸门** | `DecisionGatePortAdapter` · `DecisionService` · `DecisionTemplates` · `DecisionScenes` | 对关键决策做二次判定，不合格就拦下或降级；场景与模板集中登记 |
| **本地小模型客户端** | `DecisionCallClient` · `DecisionRequest` / `DecisionResponse` · `DecisionBatchSplitter` | 判定走**本地小模型 + 一次前向**（批量张量协议，`state + questions`）；拿不到就 fail-closed |
| **升级回退** | `DecisionEscalationClient` | 本地模型不可用时回退到文本模型重问，或给程序化默认值 |
| **judge 评分** | `JudgePort` 的消费方（`ops` 的 `BehaviorJudgeService`） | 调用独立评分模型给生成内容打分，判定层消费其解析结果（`JudgeScoreParse` 在 infra-ai） |
| **A/B 实验** | `DecisionAbService` · `DecisionSampler` · `actor_decision_ab_run` / `_sample` | 判定模型与文本模型各判一次，比对一致率、分布尖锐度、延迟与阈值标定 |
| **护栏** | `AiGuardPortAdapter` · `GuardRailPolicy` · `GuardRailTracker` | 内容与格式硬守卫（越界内容拦截、结构化输出校验、重复/空输出检测），失败时决定重试还是放弃 |
| **本地模型管理** | `DecisionLocalInstaller` · `DecisionLocalRuntime` · `DecisionLocalController` | 进程安装/启动、端点探测、切流（让判定层可以完全离线跑） |
| **判定留痕** | `AiTracePort` 消费方 | 每次判定为什么过、为什么不过，写进 `actor_ai_call_log`（`params_snapshot` + `user_prompt` + 原始请求/响应） |

## 不负责什么

| 能力 | 归属 | 协作方式 |
| --- | --- | --- |
| 生成与决策编排 | `actor-module-agent` | 本模块只评判结果，不产出结果 |
| 提示词模板库 | `actor-module-platform` | 只用 `PromptCatalog` 取模板与场景码 |
| AI 网关协议与供应商 | `actor-infra-ai` | 经 `AiGateway`；judge 由 `JudgePort`（实现在 infra-ai） |
| 判定模型那条旁路 HTTP | 本模块自己持有 | 判定模型不吃 messages、不生成文字，报文是批量张量请求，连网关都不经过 |
| 记忆与知识 | `actor-module-memory` / `actor-module-agent` | 上下文从哪来由它们提供 |
| 追踪落库 | `actor-module-ops` | 本模块只是调用方（`AiTracePort` / `TraceContextPort` / `AiCallObservationPort`） |
| 业务「什么算合格」 | 对应业务模块 | 本模块只执行判定，不定义业务标准 |

## 关键不变量（改这里之前必须知道）

1. **fail-closed**：判定模型拿不到结果时，默认是**拦截/降级**，不是放行。改这个默认值等于改产品安全策略，必须走评审。
2. **判定报文不是对话**：`DecisionCallClient` 发的是 `state + questions` 的批量张量，返回结构化分数。把它改成 chat 会同时改坏口径与成本模型。
3. **A/B 样本取自真实调用**：经 `AiCallObservationPort` 取样，不要用构造样本冒充线上分布。
4. **护栏失败要能解释**：每次拦截写清命中的规则与原文片段；没有留痕的拦截在复盘时无法归因。
5. **判定不得在事务内**：含 AI 的判定/评分方法无 `@Transactional`（`AiCallOutsideTransactionTest` 守）。
6. **调试端点路径不许改**：`/api/debug/decision`、`/api/debug/decision/gate`、`/api/debug/decision/ab`、`/api/debug/guard-rails` 是调试前端与脚本的锚点。
7. **POM 不引模型 SDK**：判定层只认 `AiGateway` 与 `shared.dto`；唯一例外是那条旁路 HTTP（JDK `HttpClient` 自持）。

## 对外契约（本模块提供 · 2 个）

| 端口 | 用途 | 消费方 |
| --- | --- | --- |
| `DecisionGatePort`（P102） | 判定层 choice 契约：场景判定、模板、状态 | npc / agent / growth / world（替代直接注入 `DecisionGate` / `DecisionTemplates`） |
| `AiGuardPort` | AI 护栏：内容/格式硬校验与重试决策 | agent / world / dialogue / platform |

**消费的契约**：`AiGateway`（文本模型回退）、`JudgePort`（评分模型，实现在 infra-ai）、`PromptCatalog`（模板与场景码）、`UsageMeter`（用量）、`TraceContextPort` / `AiTracePort` / `AiCallObservationPort`（追踪与取样）、`SseLifecycle`（A/B 批跑进度）。

## HTTP 面（5 个 Controller）

| 路径前缀 | 内容 |
| --- | --- |
| `/api/debug/decision` | 判定调试（3 端点：单次判定、场景列表、模板） |
| `/api/debug/decision/gate` | 闸门调试（5 端点） |
| `/api/debug/decision/ab` | A/B 实验（5 端点：建批次、跑、报告、样本） |
| `/api/debug/guard-rails` | 护栏调试（5 端点） |
| `/api/settings/decision-models` | 本地判定模型的安装/启动/切换/探测（10 端点） |

## 数据面（本模块是唯一写入口的 2 张表）

```
A/B 批次   actor_decision_ab_run     （配置、阈值、指标汇总）
A/B 样本   actor_decision_ab_sample  （单条判定对比、延迟、分布）
```

## 配置项（`holzyn.actor.ai.decision.*` / `ai.guard.*`）

| 前缀 | 说明 |
| --- | --- |
| `holzyn.actor.ai.decision.*` | 本地端点、模型、超时、批量大小、阈值、场景开关 |
| `holzyn.actor.ai.decision.gate.*` | 闸门场景与模板映射、降级策略 |
| `holzyn.actor.ai.decision.ab.*` | A/B 取样、批次上限、报告口径 |
| `holzyn.actor.ai.guard.*` | 护栏开关、规则阈值、重试上限 |

## 依赖与边界

- **允许依赖**：`actor-shared`、`actor-support` + data-jpa / webmvc / validation / json / tx / lombok。
- **禁止**：`actor-infra-ai`、`langchain4j`、`spring-ai-*`、任何其它业务构件、`actor-app`。
- **星型拓扑**：`ModuleBoundaryTest`；本模块无 `service/` 顶层包，业务编排在 `ai.decision.*` 内。
- **事务边界**：A/B 批次与样本落库短事务；判定/评分本身无事务。

## 目录与分层

```
backend/actor-module-decision/src/main/java/com/holzyn/actor/ai/
├── decision/          12  判定主服务、场景、模板、请求/响应、批量切分、采样、调试
├── decision/ab/       12  A/B：服务、报告、指标、实体与仓储
├── decision/gate/      9  闸门：场景注册、策略、阈值、调试
├── decision/local/     5  本地模型：安装、运行时、探测、切流
├── decision/adapter/   5  升级回退、协议适配
├── decision/protocol/  3  批量张量协议（编解码、批次）
├── decision/plugin/    2  DecisionGatePort / AiGuardPort 适配器
├── decision/debug/     1  调试控制器
├── decision/social/    1  社交判定
├── guard/              4  护栏策略、追踪、规则
└── decision/module/    1  DecisionModuleDeclaration（@ActorModule id=decision, order=120）
```

## 测试与验收

```powershell
mvn -o -B -ntp -f backend/pom.xml -pl actor-module-decision -am test
```

- **协议与判定**：`DecisionRequestTest`、`DecisionResponseTest`、`DecisionBatchSplitterTest`、`DecisionSamplerTest`、`DecisionTemplatesTest`。
- **A/B**：`DecisionAbCoreTest`、`DecisionAbSampleFactoryTest`。
- **护栏**：`GuardRailPolicyTest`、`GuardRailTrackerTest`。
- 真实判定模型属外部依赖：单测只验协议与口径，联调走 `/api/debug/decision` 与真实端点。
- 全量守卫：`TableOwnershipTest`、`AiCallOutsideTransactionTest`、`ModuleBoundaryTest`。

## 修改本模块的固定动作

1. **加判定场景** → 在 `DecisionScenes` 登记 + `DecisionTemplates` 加模板 + `holzyn.actor.ai.decision.*` 加开关；缺一不可。
2. **改协议** → 同步 `DecisionRequest`/`DecisionResponse` 编解码、`DecisionBatchSplitter` 与 infra-ai 的 `JudgeScoreParse`。
3. **改降级** → fail-closed 默认不许静默改成放行；降级路径必须有留痕。
4. **改护栏** → 规则与提示文案分离；拦截必须记录命中规则与原文片段。
5. **改 A/B** → 样本必须来自真实调用；报告口径改动要同步 `DecisionAbCoreTest`。
6. 收工门：本构件测试 + 全量 `mvn test`（动了装配时加 `ApplicationContextSmokeTest`）。

## 延伸阅读

- [`docs/设计文档/HolzynActor_决策模型本地部署与多模型适配_设计文档_V1.0.md`](../../docs/设计文档/HolzynActor_决策模型本地部署与多模型适配_设计文档_V1.0.md)——本地判定模型、旁路协议与多模型切流
- [`backend/architecture/port-catalog.md`](../architecture/port-catalog.md)——P102 / P136 与护栏
- [`docs/架构/概念注册表.md`](../../docs/架构/概念注册表.md)——「判定 / 闸门 / 护栏 / A/B」的权威归属
- [`docs/设计文档/HolzynActor_世界引擎与角色引擎_边界设计与开发路线图_V1.0.md`](../../docs/设计文档/HolzynActor_世界引擎与角色引擎_边界设计与开发路线图_V1.0.md)——decision 归 Shared 的理由

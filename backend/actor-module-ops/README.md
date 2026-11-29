# actor-module-ops

> **引擎归属**：**共享内核（Shared）**｜**模块性质**：**官方模块（Official，随主仓发布并受架构守卫约束）**｜**模块 id**：`ops`（启动序 150）
> **版本**：`1.1.4-beta.1`（随父 POM `holzyn-actor-parent`）｜**构件**：`actor-module-ops`｜**包根**：`com.holzyn.actor.domain.debug`（含 `dev` / `evaluation` / `observability` / `ops`）
> **规模**：主源码 76（debug 24 · evaluation 21 · dev 9 · observability 5 · ops 11 · plugin 3 · 其它 3）· 对外端口 5 · 表主 10 · Controller 10 · 测试 12 类 / 105 例
> **状态**：稳定（Stable）｜**核对日期**：2026-11-22

世界的**仪表盘与维修口**。世界跑起来之后，总要有人能看见「现在到底在发生什么」、能跑一次评估、能把可疑的数据摊开看。它是**只读消费方**——看、算、报，但不改业务事实。

## 定位

共享层的**观测与运维面**。它写自己的四类表（AI 调用日志、测试运行、评估、时间审计探针），写业务数据必须走对应模块的唯一写入口。

## 负责什么

| 能力域 | 关键类（举例） | 说明 |
| --- | --- | --- |
| **调试接口** | `DebugController` · `DebugDbService` · `DebugLogBuffer` · `DebugDriftMetricsService` | `/api/debug/**`：总览、事件流、AI 调用追踪、Prompt 巡检、场景路由、漂移度量、NPC 位置、数据库浏览 |
| **AI 调用追踪** | `AiCallTraceService` · `AiCallContext` · `AiCallLogRetentionService` · `actor_ai_call_log` | 每次调用的请求/响应/用量/耗时落库；保留策略按天清理 |
| **开发者控制台** | `DevController` · `actor_dev_param` / `actor_dev_audit` | 参数面板、`dev-override.yml` 覆盖、系统维护（Flyway 迁移/校验）、分库数据页（系统库 ↔ 任一存档库） |
| **评估** | `EvaluationService` · `TemporalAuditController` · `actor_eval_run` / `_sample` / `_score` | LLM-as-Judge 样本评分批跑、行为质量报告、`test_run_log` 完整回放（命令/干预/快照时间线） |
| **时间轴审计** | `TemporalAuditSupport` · `TemporalAuditService` · `actor_temporal_probe` | 因果链审计：`countsByRule` 从 violations 派生（Σ ≡ size），在途/被打断单列 `observations` |
| **可观测** | `ProjectObservabilityController` · `GlobalSearchService` · `AiRuntimeStatusService` | 项目可观测页、全局搜索（角色/地点/事件/知识/项目）、AI 运行状态 |
| **测试运行** | `TestController` · `TestRunService` · `actor_test_run` / `_event` / `actor_test_usage_log` | 沙盘式测试运行：并发限流冒烟、`test-enabled` 门禁（`TestGatePort` 的实现方） |
| **追踪上下文** | `ops.trace.TraceContext` · `TraceContextPortAdapter` | 决策链路的进程内可见面（唯一实现） |

## 不负责什么

| 能力 | 归属 | 协作方式 |
| --- | --- | --- |
| 写业务数据 | 各业务构件 | 本模块只写自己的四类表；修业务数据必须走对应模块的唯一写入口 |
| 业务判定 | `actor-module-world` / `actor-module-agent` / `actor-module-memory` | 本模块只读、只算、只报 |
| AI 调用本身 | `actor-infra-ai` | 一律经 `AiGateway`；judge 经 `JudgePort`，本模块只消费评分结果 |
| 存储布局（库在哪、怎么连、未挂载存档怎么只读打开） | `actor-module-project` | 经 `WorldStoreAccessPort`；本模块只管「哪些表能看、怎么分页、哪些列脱敏」 |
| 前端界面 | 调试前端（`debug-frontend`） | 本模块只提供后端能力 |

## 关键不变量（改这里之前必须知道）

1. **只读纪律**：本模块不许 `save` 业务表；`DebugDbService` 的浏览器只读，写操作只能在 `actor_dev_param` / `actor_dev_audit`（开发参数）与测试运行表。
2. **审计口径自洽**：`TemporalAuditService.causal()` 的 `countsByRule` 必须从 `violations` 派生（Σ 必须等于 `violations.size()`），在途/被打断单列 `observations`——历史上 counts 366 与明细 129 分叉，审计结论因此不可信。
3. **AI 证据只能取自应用自写日志或 DB**：`actor_ai_call_log` 或 `HOLOZYN_ACTOR_LOG_FILE`（AI 层日志 `additivity=false`）；不得用控制台输出充当证据。
4. **脱敏由类型保证**：`ConfigInspectPort` 的返回类型里没有密钥字段；新增字段前先问「这个字段能不能给调试台」。
5. **分库浏览借出即关**：`WorldStoreAccessPort` 的连接用完必须关闭，否则未挂载的存档会被锁住。
6. **`test-enabled` 门禁**：测试运行会真建世界/真跑 AI，必须受 `TestGatePort` 闸门控制；默认关闭。
7. **保留策略有兜底**：`actor_ai_call_log` 的清理按天 + 最大条数，刷新过快会撑爆世界库。

## 对外契约（本模块提供 · 5 个）

| 端口 | 用途 | 主要消费方 |
| --- | --- | --- |
| `AiTracePort` | 单次 AI 调用追踪（开始/请求/响应/结束） | agent / decision / world / platform |
| `AiTraceHandle` | 单次追踪句柄（`setUserPrompt` 等） | 同上 |
| `TraceContextPort`（P25） | 决策链路上下文（`traceAiCall` 的唯一入口） | agent / growth / world / decision |
| `AiCallObservationPort`（P131） | AI 调用观测（列表/详情/取样） | decision（A/B 取样）、platform |
| `TestGatePort`（P120） | 测试模式门禁（实现由 `TestRunService` 直接提供） | 所有会建世界/跑 AI 的测试入口 |

**消费的契约**（全部来自 `shared`，一个模块实现类都不 import）：`PromptInspectionPort`（P137）、`AgentRuntimeAdminPort`（P138）、`AutonomousChatPort`（P139）、`PerceptionSnapshotPort`（P140）、`StimulusLogPort`（P141）、`DecisionLedgerQueryPort`（P142）、`MemoryInspectionPort`（P143）、`SceneRoutingAdminPort`（P144）、`GatewayIntrospectionPort`（P145）、`WorldStoreAccessPort`（P146）、`ProjectPort`（P17）、`WorldEventPublishPort`（事件流）、`AiGateway`、`JudgePort`。

## HTTP 面（10 个 Controller）

| 路径前缀 | 内容 |
| --- | --- |
| `/api/debug` | 调试总览、事件流、AI 调用追踪、漂移度量（18 端点） |
| `/api/debug/prompts` · `/api/debug/prompt-metrics` · `/api/debug/scene-routing` | Prompt 巡检、指标、场景路由（4 + 4 + 5 端点） |
| `/api/dev` | 参数面板、`dev-override.yml`、Flyway 维护、分库数据页（18 端点） |
| `/api/ops/journal` | 世界账本回放（3 端点） |
| `/api/worlds/{projectId}` | 项目可观测页（3 端点） |
| `/api/worlds/{projectId}/debug/npc-position` | NPC 位置诊断（2 端点） |
| `/api/worlds/{projectId}/temporal-audit` | 时间轴审计（7 端点） |
| `/api/worlds/{projectId}/test` | 测试运行与冒烟（12 端点） |

## 数据面（本模块是唯一写入口的 10 张表）

```
AI 追踪    actor_ai_call_log
开发参数   actor_dev_param · actor_dev_audit
评估       actor_eval_run · actor_eval_sample · actor_eval_score
测试运行   actor_test_run · actor_test_run_event · actor_test_usage_log
时间审计   actor_temporal_probe
```

## 配置项（`holzyn.actor.debug.*` / `evaluation.*` / `test-usage.*`）

| 前缀 | 说明 |
| --- | --- |
| `holzyn.actor.debug.ai-log.*` | AI 日志：开关、文件开关、prompt 截断、保留天数、维护间隔 |
| `holzyn.actor.debug.log-buffer-size` · `log-append.enabled` | 调试日志环形缓冲大小、是否追加到文件 |
| `holzyn.actor.debug.agent-overview.days` | 引擎总览统计窗口 |
| `holzyn.actor.evaluation.*` | 评估：采样（场景/窗口/条数）、judge（并发/输入上限/提供方标签）、rubric 版本、`test-enabled` |
| `holzyn.actor.test-usage.*` | 测试运行用量单独记账（开关、run 标签） |

## 依赖与边界

- **允许依赖**：`actor-shared`、`actor-support`（`SseLifecycle`）+ data-jpa / webmvc / json / flyway / tx / lombok。
- **禁止**：任何其它业务构件、`actor-infra-ai`、`actor-app`；**零模块类 import**（全部经 `shared.port`）。
- **星型拓扑**：`ModuleBoundaryTest`；本模块无 `service/` 顶层包，按域分包。
- **事务边界**：只读查询无事务；评估批跑与测试运行落库各短事务；含 AI 的批跑方法无 `@Transactional`。

## 目录与分层

```
backend/actor-module-ops/src/main/java/com/holzyn/actor/domain/
├── debug/         24  service 16 · api 5 · entity/log/plugin/repository/vo 各 1
├── evaluation/    21  entity 5 · repository 5 · temporal 5 · vo 5（+ service 2 · api 1 计入总数）
├── dev/            9  service 7 · api 1 · config 1
├── observability/  5  service 2 · vo 2 · api 1
├── ops/           11  plugin 3 · usage 3 · journal 1 · trace 1 · module 1 · 其它 2
└── （ops/module）   1  OpsModuleDeclaration（@ActorModule id=ops, order=150）
```

## 测试与验收

```powershell
mvn -o -B -ntp -f backend/pom.xml -pl actor-module-ops -am test
```

- **AI 追踪**：`AiCallTraceServiceTest`、`AiCallTraceServiceTestUsageHookTest`、`AiCallContextTest`、`AiCallLogRetentionServiceTest`。
- **调试**：`DebugDbServiceTest`（表白名单与分页）、`DebugLogBufferTest`、`DebugDriftMetricsServiceTest`、`DebugUsageStatsServiceTest`。
- **审计**：`TemporalAuditSupportTest`（**counts 必须等于 violations 数**）。
- **可观测**：`AiRuntimeStatusServiceTest`、`JournalReplayControllerTest`、`TraceContextTest`。
- 全量守卫：`TableOwnershipTest`、`AiCallOutsideTransactionTest`、`ModuleBoundaryTest`、`ApplicationContextSmokeTest`。

## 修改本模块的固定动作

1. **加调试端点** → 放 `/api/debug/**` 且只读；要写就写 `actor_dev_param` / `actor_dev_audit`，不许碰业务表。
2. **改审计口径** → `countsByRule` 必须从 `violations` 派生；新增观测项进 `observations` 而不是 counts。
3. **改 AI 日志** → 同步保留策略与 `debug.ai-log.*` 配置；prompt 截断长度会影响复盘质量，改之前想清楚。
4. **加分库浏览** → 只经 `WorldStoreAccessPort`，连接借出即关；脱敏在查询层做，不靠前端。
5. **改测试运行** → 必须过 `TestGatePort`；测试运行会真建世界/真跑 AI，默认关闭。
6. 收工门：本构件测试 + 全量 `mvn test`（动了装配时加 `ApplicationContextSmokeTest`）。

## 延伸阅读

- [`docs/架构/概念注册表.md`](../../docs/架构/概念注册表.md)——「追踪 / 评估 / 测试运行 / 审计」的权威归属
- [`backend/architecture/port-catalog.md`](../architecture/port-catalog.md)——P120 / P131 / P137–P146
- [`backend/architecture/table-owners.yaml`](../architecture/table-owners.yaml)——10 张运维表的归属
- [`docs/验收报告/`](../../docs/验收报告/)——评估与审计口径的历史结论

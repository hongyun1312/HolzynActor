# actor-runtime

> **引擎归属**：**共享内核（Shared Kernel）**——容器层，不是 `@ActorModule` 插件｜**模块性质**：**官方模块（Official，随主仓发布并受架构守卫约束）**
> **版本**：`1.1.4-beta.1`（随父 POM `holzyn-actor-parent`）｜**构件**：`actor-runtime`｜**包根**：`com.holzyn.actor.runtime`
> **规模**：主源码 21（装配/注册 5 · 引擎归属 4 · 账本旁路 3 · 事件总线 2 · 诊断端点 2 · 随机源 2 · 调度 1 · 配置 1 · 构建信息 1）· 测试 9 类 / 51 例
> **状态**：稳定（Stable）｜**核对日期**：2026-11-22

进程内的**轻量运行容器**：把散落的插件「装起来、转起来、照看起来」，但不参与任何业务判断。容器一旦开始懂业务，插件化就退化成「把大单体切成小单体、再重新耦合回去」。

## 定位

它是唯一知道「一共有哪些 `@ActorModule`」的地方——但它只知道**读到的自述**，不知道这些插件内部实现什么。

## 负责什么

| 能力 | 实现 | 说明 |
| --- | --- | --- |
| **模块装配** | `module.ModuleRegistry` · `ModuleLifecycle` | 扫描 `@ActorModule` → `PluginDescriptor`，校验 `requires`，缺一个 fail-fast 并给中文诊断 |
| **端口绑定自检** | `ModuleRegistry` + `EngineCatalog` | 枚举 `shared.port` 全部契约，逐个回答「谁实现了它」：0 实现 → WARN 记 `unboundPorts`；1 实现 → 绑定；N 实现 → 标了 `@MultiProvider` 的列出全部，未标的判**冲突**并 fail-fast |
| **引擎归属表** | `engine.EngineCatalog` · `EngineId` | 15 个插件的 WE/CE/Shared 归属（5/5/5）与 18 个端口 owner 词的引擎映射；`EngineBoundaryTest` 守「表与声明一致」 |
| **引擎报告** | `engine.EngineReport(Service)` | `/actuator/engines` 与健康指示器读的三引擎视图（模块数、端口数、跨引擎边数、未归属清单） |
| **世界 tick 调度** | `tick.WorldTickScheduler` | 三个 `@Scheduled`：世界推进扫描（12.5 真实秒）、到期行动派发（60 秒）、账本保留维护（每日） |
| **事件总线** | `bus.InProcessEventBus` · `EventCounters` | 同步投递、逐订阅方异常隔离、计数可查（`published`/`delivered`/`failed` **读取端点时现取**，扫描期定格就永远是 0） |
| **账本旁路** | `journal.JournalSinkAdapter` · `JournalHealth` · `DomainEventJson` | 作为 `DomainEventListener` 把域事件记进世界账本，发布方**不需要知道自己在被记账**；降级状态进 `/actuator/modules` 的 `journalStatus` |
| **确定性随机** | `random.HashedDeterministicRandom` · `LegacyDeterministicRandom` | 按 `(module, aggregateRef, gameSecond, purpose)` 做 SHA-256 派生种子；`LegacyDeterministicRandom` 与 `new Random(seed)` 逐位同序列，供显式种子调用点回退。**不是安全随机源** |
| **诊断端点** | `endpoint.ModulesEndpoint` · `EnginesEndpoint` | `/actuator/modules`（模块清单 / 端口绑定 / 冲突 / 未绑定 / 未归属 / 域事件计数）、`/actuator/engines`（三引擎报告） |

**tick 的依赖只有 4 个契约**：`WorldGatePort`、`WorldAdvancePort`、`WorldActionDispatchPort`、`EventJournal`——零个业务实现类。本构件里出现任何 `com.holzyn.actor.domain.*` 的 import，就说明有契约漏了。

## 不负责什么

| 能力 | 归属 | 原因 |
| --- | --- | --- |
| 任何业务判断 | 各业务插件 | 业务规则属于插件，容器不做取舍 |
| 数据访问 | 各业务构件 | 不放实体、不放仓储、不持有业务数据 |
| AI 调用 | `actor-infra-ai`（经 `AiGateway`） | 容器不直连模型 |
| 「有哪些插件」的知识 | 15 个插件的声明类 | 容器只读它们的自述 |
| 调度线程池 | `actor-app`（`SchedulerPoolConfig`） | 池是装配参数，容器只声明「什么时候触发」 |
| 世界怎么推进 | `actor-module-world`（`WorldAdvancePort`） | 容器只搬触发时机，不搬推进算法 |

## 关键不变量（改这里之前必须知道）

1. **容器不 import 业务实现**：调度链只认契约；新增依赖先问「有没有对应端口」，没有就先加端口。
2. **端口冲突 fail-fast**：N 个实现且未标 `@MultiProvider` → 启动失败。要「广播/钩子」语义就必须显式标注。
3. **事件计数现取**：`Totals` 在端点读取时计算，不允许在扫描期定格。
4. **`WorldTickScheduler` 的开关走构造参数 `@Value`**：字段注入会让 `new` 出来的实例与 Spring 装配的实例行为不同（开关永远 false），单测只能反射补。
5. **账本默认关闭**：`holzyn.actor.journal.enabled=false`，打开会让每次域事件多一次写库。
6. **确定性随机只有一份派生口径**：两个实现并存只为了「显式种子调用点零改动替换」；新增随机需求一律走 `DeterministicRandom` 契约，禁止 `new Random()`。
7. **模块归属必须在 `EngineCatalog` 登记**：新增插件不登记 → `EngineCatalogTest` / `EngineBoundaryTest` 红，且诊断里会出现「未归属模块」。

## HTTP / 端点面

| 端点 | 内容 |
| --- | --- |
| `/actuator/modules` | 模块清单、端口绑定、冲突、未绑定、未归属、域事件计数、`journalStatus` |
| `/actuator/engines` | 三引擎报告（模块数 / 端口数 / 跨引擎调用边 / 未归属清单） |
| `/actuator/health`（`modules` 指示器） | 模块装载健康度 |

## 配置项（`holzyn.actor.runtime.*` / `journal.*` / `scheduler.*`）

| 键 | 默认 | 含义 |
| --- | --- | --- |
| `runtime.enabled` | `true` | 总开关；`false` 时跳过登记，端点返回 `DISABLED` |
| `runtime.strict-bindings` | `true` | 端口冲突是否 fail-fast |
| `runtime.endpoint-allow-remote` | `false` | `/actuator/modules` 是否允许非回环访问（由 `actor-app` 的 `ActuatorAccessFilter` 执行） |
| `world.scan-interval-ms` | `12500` | 世界推进扫描间隔（12.5 真实秒 = 5 游戏分钟 @ rate=24） |
| `scheduler.world-scan-enabled` | `true` | 世界推进扫描开关（`false` = 只留手动推进） |
| `scheduler.action-execute-enabled` | `true` | 到期行动派发开关（`false` = 计划留待手动触发） |
| `journal.enabled` | `false` | 账本总开关；关闭时 `journalStatus=DISABLED` |
| `journal.retention-days` | `30` | 按 `created_at` 清理超期行 |
| `journal.max-rows-per-project` | `200000` | 单世上限，超限时每次维护最多裁 10% |
| `journal.replay-max-rows` | `5000` | 单次回放窗口上限（实现另有硬上限 50 000） |
| `journal.payload-max-bytes` | `32768` | 单行载荷上限，超限截断成 `{"truncated":true,…}` |

## 目录与分层

```
backend/actor-runtime/src/main/java/com/holzyn/actor/runtime/
├── module/    ModuleRegistry · ModuleLifecycle · ModuleHealthIndicator · ModuleReport · ModuleState
├── engine/    EngineCatalog（15 模块归属 + 18 owner 映射）· EngineId · EngineReport · EngineReportService
├── tick/      WorldTickScheduler（3 个 @Scheduled，依赖 4 个契约）
├── journal/   JournalSinkAdapter · JournalHealth · DomainEventJson
├── bus/       InProcessEventBus · EventCounters
├── endpoint/  ModulesEndpoint · EnginesEndpoint
├── random/    HashedDeterministicRandom · LegacyDeterministicRandom
├── config/    RuntimeProperties
└── RuntimeBuildInfo（版本读取：jar 清单 → pom.properties → dev）
```

测试在 `backend/actor-runtime/src/test/java/com/holzyn/actor/runtime/`：`ModuleRegistry`（模块/端口/冲突）、`EngineCatalogTest`、`EngineReportServiceTest`、`WorldTickSchedulerTest`、`InProcessEventBusTest`、`JournalSinkAdapterTest`、`DomainEventJournalEndToEndTest`、`DomainEventJsonTest`、`DeterministicRandomTest`。

## 依赖与边界

- **允许依赖**：`actor-shared`（契约）、`actor-support`（技术支撑）+ Spring Boot actuator/autoconfigure。
- **禁止**：任何 `actor-module-*`、`actor-infra-ai`、`actor-app`；任何 `com.holzyn.actor.domain.*` / `com.holzyn.actor.ai.*` 的实现类。
- **被依赖方向**：只有 `actor-app` 依赖它（装配根）。
- **守卫**：`ModuleBoundaryTest`（R10 星型拓扑）、`EngineBoundaryTest`（归属表与实现一致性）、`SchedulerOwnershipTest`（`@Scheduled` 只允许出现在容器与少数登记类）。

## 测试与验收

```powershell
mvn -o -B -ntp -f backend/pom.xml -pl actor-runtime -am test
```

- `EngineCatalogTest`：15 模块 / 5+5+5 归属 / 18 owner 映射、不可变、未知 id 抛诊断。
- `WorldTickSchedulerTest`：闸门短路、开关关闭、三任务各自行为、`journal` 维护调用。
- `JournalSinkAdapterTest` + `DomainEventJournalEndToEndTest`：域事件 → 账本行（含降级、截断、回放）。
- `DeterministicRandomTest`：同键同序列、跨进程稳定、`LegacyDeterministicRandom` 与 `new Random(seed)` 逐位一致。
- 配置改动：跑 `ApplicationContextSmokeTest`（`actor-app`）+ 对应 yml 校验测试。

## 修改本模块的固定动作

1. **加端口绑定/装配能力**：先在 `actor-shared` 定契约，本构件只读契约；不要 import 业务类。
2. **加诊断端点**：沿用 `@Endpoint(id=...)` + 计入 `ModuleReport`；端点输出里不许出现密钥/明文配置。
3. **改 tick 频率或任务**：同步 `SchedulerOwnershipTest` 与 `holzyn.actor.world.scan-interval-ms` 的语义说明；世界时间基线不因扫描频率变化而漂移。
4. **新增模块**：`EngineCatalog.MODULE_ENGINES` + `EngineCatalogTest`；否则引擎报告会出现「未归属」。
5. 收工门：本构件测试 + `ApplicationContextSmokeTest` + 全量 `mvn test`。

## 延伸阅读

- [`docs/设计文档/HolzynActor_世界引擎与角色引擎_边界设计与开发路线图_V1.0.md`](../../docs/设计文档/HolzynActor_世界引擎与角色引擎_边界设计与开发路线图_V1.0.md)——三引擎归属与交互矩阵
- [`ADR-0008 组装根与端口归位`](../../docs/架构/adr/ADR-0008-R7组装根与端口归位.md)——装配根与端口归位的裁定
- [`backend/architecture/port-catalog.md`](../architecture/port-catalog.md)——内核契约（`SimClock` / `DomainEventBus` / `EventJournal` / `DeterministicRandom`）的登记

# actor-support

> **引擎归属**：**共享内核（Shared Kernel）**——构件层，不是 `@ActorModule` 插件｜**模块性质**：**官方模块（Official，随主仓发布并受架构守卫约束）**
> **版本**：`1.1.4-beta.1`（随父 POM `holzyn-actor-parent`）｜**构件**：`actor-support`｜**包根**：`com.holzyn.actor.support`
> **规模**：主源码 5（SSE 生命周期 1 · 持久化 2 · 事务 1 · tick 屏障 1）· 测试 3 类 / 18 例
> **状态**：稳定（Stable）｜**核对日期**：2026-11-22

插件之间**共享的 Spring 侧机制**：需要框架运行期、但**没有业务语义**的公共骨架。它既不进 `actor-shared`（契约层必须零框架依赖），也不属于 `actor-runtime`（那是容器与装配），更不该由某个业务插件私有——一旦私有，第二个插件要用就只能复制一份，同一条规则于是出现两个版本。

## 定位

三类基础设施中的第三类：**技术支撑**。它的存在判据不是「别人可能用得上」，而是「已经有 ≥2 个构件在用」。

## 负责什么

| 类 | 能力 | 谁在用 |
| --- | --- | --- |
| `sse.SseLifecycle` | SSE 连接生命周期：登记、按项目/场景聚合存活集合、空闲超时判定与清理、心跳节拍 | 各业务的 SSE Hub（地图沙盘、世界事件、世界生成、调试日志、对话） |
| `persistence.JsonColumnConverter` | JPA JSON 列 ↔ Java 值的转换（实体里的 `*_json` 列） | 多个持有 JSON 列的构件 |
| `persistence.BooleanIntConverter` | `@Convert`：库里 `0/1` 整型 ↔ 布尔 | 同上（本仓布尔列以整型存储） |
| `tx.AfterCommit` | 事务提交后执行（避免在事务里做不可回滚的副作用） | 通知、广播、事件外发 |
| `tick.TickBarrier` | 一次 tick 内「谁先谁后」的屏障（等待同 tick 的异步任务收敛） | 世界 tick 与决策派发 |

## 不负责什么

| 能力 | 归属 | 原因 |
| --- | --- | --- |
| 任何契约（端口、DTO、域事件） | `actor-shared` | 本构件出现 `port`/`dto`/`event` 包，就意味着契约层被拆成了两处 |
| 业务事件内容与各 SSE 流的形状 | 各业务插件 | 本构件只回答「这条连接值不值得写」，不解析负载 |
| 追踪上下文的实现 | `actor-module-ops`（`ops.trace`），对外只经 `TraceContextPort` | 追踪只有一个消费构件时，闸门判定它必须住在唯一消费方 |
| 装配与端口绑定 | `actor-app`、各模块 `plugin/` | 本构件只提供机制，不提供接线 |
| 容器与调度 | `actor-runtime` | 模块生命周期、tick 调度、事件总线属于容器 |
| 数据访问 | 各业务构件 | 本构件不放实体、不放仓储、不碰数据库；SSE 是进程内状态，落库即失去意义 |

## 关键不变量（改这里之前必须知道）

1. **准入三条（闸门会拦）**：① 依赖白名单之外一律不许；② 包名只能是技术切片（禁止业务域词，如 `world`/`npc`）；③ **每个顶层 public 类型至少被 2 个构件引用**——三条由 `scripts/dev/arch/gate.mjs` 的「actor-support 准入边界」检查。
2. **零内部依赖**：连 `actor-shared` 都不依赖，因此任何构件都能安全依赖它，且不会与别的构件产生编译期边。
3. **只放机制，不放规则**：出现「什么算过期」「什么该提醒」之类的判定，说明业务语义漏进来了。
4. **反向案例要记住**：`TraceContext` 曾住这里，后来只剩 1 个消费构件，闸门判红，于是整类搬进 `ops.trace`——「公共」不是免费的，只有真被复用的才配留在这儿。

## 目录与分层

```
backend/actor-support/src/main/java/com/holzyn/actor/support/
├── sse/          SseLifecycle（连接生命周期）
├── persistence/  JsonColumnConverter · BooleanIntConverter（JPA 列转换）
├── tx/           AfterCommit（提交后执行）
└── tick/         TickBarrier（同 tick 收敛屏障）
```

测试在 `backend/actor-support/src/test/java/com/holzyn/actor/support/`：`SseLifecycleTest`、`JsonColumnConverterTest`、`AfterCommitTest`。

## 依赖与边界

- **允许依赖**：`spring-context` / `spring-tx` / `spring-webmvc`（SSE）与 Jakarta 注解；**零内部构件依赖**。
- **禁止**：`actor-shared`、`actor-runtime`、任何 `actor-module-*`、`actor-app`；JPA 只允许注解与 `AttributeConverter`，不允许实体/仓储。
- **被依赖方向**：全部业务构件、`actor-runtime`、`actor-app` 可以依赖它；它不认识任何人。
- **闸门**：`gate.mjs`「actor-support 准入边界」+ `ModuleBoundaryTest`（星型拓扑白名单）。

## 测试与验收

```powershell
mvn -o -B -ntp -f backend/pom.xml -pl actor-support -am test
```

- 三个机制测试：`SseLifecycleTest`（登记/聚合/超时/清理）、`JsonColumnConverterTest`（JSON 列往返）、`AfterCommitTest`（提交后执行、无事务时立即执行）。
- 结构闸门：`node scripts/dev/arch/gate.mjs` 的「actor-support 准入边界」一条，判红即说明有类型只被 1 个构件使用或包名带业务词。

## 修改本模块的固定动作

1. 先确认**已有第二个消费构件**——只有一个消费方的机制应搬进那个构件，而不是放这里。
2. 包名只允许技术词（`sse` / `persistence` / `tx` / `tick` / `cache` / `http`）。
3. 新增顶层 public 类型时同步跑 `gate.mjs`，确认「≥2 构件引用」成立。
4. 涉及 Spring 运行期行为（连接、事务、转换器）的改动必须跑 `ApplicationContextSmokeTest`。
5. 收工门：本构件测试 + 全量 `mvn test`。

## 延伸阅读

- [`docs/架构/模块边界契约.md`](../../docs/架构/模块边界契约.md)——三层基础设施的职责切分
- [`scripts/dev/arch/gate.mjs`](../../scripts/dev/arch/gate.mjs)——准入边界与构件 README 三段式的闸门实现
- [`backend/architecture/port-catalog.md`](../architecture/port-catalog.md)——本构件不提供端口；追踪上下文归 `ops`

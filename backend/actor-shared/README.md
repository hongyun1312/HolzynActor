# actor-shared

> **引擎归属**：**共享内核（Shared Kernel）**——构件层，不是 `@ActorModule` 插件｜**模块性质**：**官方模块（Official，随主仓发布并受架构守卫约束）**
> **版本**：`1.1.4-beta.1`（随父 POM `holzyn-actor-parent`）｜**构件**：`actor-shared`｜**包根**：`com.holzyn.actor.shared`
> **规模**：主源码 392（端口 161 · DTO 175 · 工具 29 · 内核 9 · 视图 8 · 错误 5 · 冻结元数据 2 · SPI 2 · 事件 1）· 测试 9 类 / 61 例
> **状态**：稳定（Stable）｜**核对日期**：2026-11-22

全仓唯一的**跨模块契约层**：所有插件与运行容器只认识它，彼此互不认识。它是 19 个构件之间唯一的「共同语言」，也是「换一个模块的实现、别的模块零改动」这句承诺能成立的前提。

---

## 定位

世界引擎（WE）与角色引擎（CE）之间、以及它们与共享内核之间，**唯一允许的编译期依赖**。任何跨模块调用都必须在这里先有契约（接口 + 不可变记录），实现住在提供方模块的 `plugin/` 包。

它回答四类问题：

| 问题 | 由哪一层回答 | 位置 |
| --- | --- | --- |
| 「我需要别人做一件事，怎么调」 | **端口**（有返回值、需强一致读的能力） | `shared/port/` |
| 「发生了这件事，通知一声」 | **域事件**（只通知、不回头要结果） | `shared/event/` + `shared/kernel/DomainEventBus` |
| 「跨模块传的数据长什么样」 | **只读 DTO / 视图**（不可变 record） | `shared/dto/`、`shared/view/` |
| 「失败怎么表达、响应怎么包」 | **错误与响应信封** | `shared/error/` |

> **计数口径（各构件 README 通用）**：「对外端口 N」＝实现类住在那个构件里的端口数；`@FrozenApi.owner` 是**契约 owner 词**（历史上按域书写，如 `sandbox` 归 map、`knowledge` 归 agent、`runtime` 归容器），**不总等于实现模块**——两者都以 `port-catalog.md` 的台账与 `EngineBoundaryTest` 的引擎归属断言为准。适配器允许住在组装根 `actor-app` 的 `app/wiring/`（白名单由 `ModuleBoundaryTest` 守），这类端口不计入提供方构件的 `plugin/` 数。

## 负责什么

- **跨模块调用面（161 个端口）**：角色快照、记忆读写、世界时间、地图查询、AI 调用、提示词渲染、用量计量、身份、项目/存档、判定、观测等能力一律以接口对外；实现者由 `@FrozenApi.owner` 声明，落地在提供方模块。
- **模拟内核契约（9 个）**：让世界「可回放、可对比、可断言」的底层抽象——`SimClock`（**全仓唯一时间读口径**）、`ClockSnapshot`、`DomainEventBus`、`DomainEventListener`、`EventJournal`、`JournalEntry`、`JournalStats`、`DeterministicRandom`、`WorldClockUnavailableException`。
- **只读视图（8 个）**：`WorldViewSnapshot`、`EnvironmentContextVO`、`WorldGraphVO`、`ItemFlowView`、`ResourceBalance`、`ActionDispatchReport`、`WorldCategory`、`WorldTone`——跨引擎传递的读模型，不含可变对象、不含数据库实体。
- **零依赖工具（29 个）**：纯 JDK 的文本与规则口径，被两个以上模块反复使用才允许进来，例如 `RelationStates`（关系状态中文词）、`PlaceKinds`（地点类型判定）、`PhysioProfile`（生理换算）、`MarketPricing`、`WearRules`、`PromptSegments`、`PromptNormalizer`、`TokenEstimator`、`JsonUtil`、`NpcRefs`/`ItemRefs`（引用编解码）。
- **契约冻结元数据**：`@FrozenApi(since, owner, status, note)` 标记每个契约的归属与「这个签名还能不能改」，`@MultiProvider` 标记「N 个实现是常态」的广播/钩子契约。
- **SPI 自述**：`@ActorModule`（插件声明注解）与 `PluginDescriptor`（容器读到的自述），供 `actor-runtime` 装配。
- **统一错误与信封**：`R`、`PageResult`、`ErrorResponse`、`BizException`、`AiCallException`。

## 不负责什么

| 能力 | 归属 | 原因 |
| --- | --- | --- |
| 任何实现 | 提供方模块的 `plugin/` | 契约层出现实现＝所有插件的「只依赖契约」退化成「依赖实现」 |
| Spring / JPA / HTTP 客户端等运行期框架类型 | 各业务构件、`actor-support` | 出现即破坏「契约零框架依赖」，`ContractGuardTest` 会红 |
| 业务错误码与提示文案 | 各业务模块 | 全仓异常都搬进来，契约层会变成第二个公共杂物间 |
| Web 支撑设施（全局异常处理、SPA 回退、静态资源、健康检查、库结构校验） | `actor-app` / `actor-module-ops` | 它们需要 Servlet/JDBC 运行期，不属于「共同语言」 |
| 装配与 Bean 绑定 | `actor-app`、各模块 `plugin/` | 契约层不装配自己 |

## 关键不变量（改这里之前必须知道）

1. **零框架依赖**：`pom.xml` 只允许 JDK + 极少数注解级依赖；`ContractGuardTest` 六条断言分别守依赖纯净性、包形状、`@FrozenApi` 齐全、签名宽度、事件 sealed 全集、注解纯净性。
2. **每个端口必须带 `@FrozenApi(owner = "...")`，且 owner 必须在 `EngineCatalog.OWNER_ENGINES` 登记**（`EngineBoundaryTest` 硬规则）。未知 owner 会让跨引擎调用统计失真。
3. **签名里禁止**：JPA 实体、`Map<String,Object>`、`Object`、受检异常。跨模块只能传 record。
4. **新增端口必须先有真实调用方**，并在 `backend/architecture/port-catalog.md` 登记编号（P 台账）；没有调用方的端口是为未来许愿，会被评审挡回。
5. **端口实现禁止自己开事务**：写动作与调用方同事务，只读动作无事务（`docs/架构/模块边界契约.md` §5.4 T2）。
6. **域事件是 `sealed DomainEvent` 全集**：新增事件必须同时改 sealed 声明，编译器会强制所有订阅方处理。
7. **类数预算已超**：设计预算 150 类，实测 392。这是已登记的拆分债（`docs/架构/adr/ADR-0005-契约与读模型的边界.md` §4），**只许在新增契约时克制，不许把预算当借口塞实现**。

## 目录与分层

```
backend/actor-shared/src/main/java/com/holzyn/actor/shared/
├── port/       161  跨模块调用面（每个能力一个接口，@FrozenApi 标注 owner）
├── dto/        175  跨模块传参/返回的不可变 record（*View / *Command / *Report / *Spec）
├── util/        29  纯 JDK 口径工具（多模块复用的判定与格式化）
├── kernel/       9  模拟内核：时钟、事件总线、账本、确定性随机
├── view/         8  跨引擎只读视图（世界视图快照、环境、图谱、物品流、资源余额）
├── error/        5  R / PageResult / ErrorResponse / BizException / AiCallException
├── contract/     2  @FrozenApi / @MultiProvider
├── spi/          2  @ActorModule / PluginDescriptor
└── event/        1  sealed DomainEvent（域事件全集）
```

测试在 `backend/actor-shared/src/test/java/com/holzyn/actor/shared/`：`ContractGuardTest`（6 条契约守卫）、`DomainEventEnvelopeTest`、`PluginDescriptorTest`，以及 6 个 `util` 口径测试。

## 依赖与边界

- **允许依赖**：仅 JDK 与注解级库；**零内部构件依赖**（连 `actor-support` 都不依赖）。
- **禁止**：Spring、JPA、Jackson 运行期类型、任何 `actor-module-*`、`actor-runtime`、`actor-app`。
- **谁可以依赖它**：全部 18 个构件（星型拓扑的中心）；这也是 `ModuleBoundaryTest` 允许白名单的第一条。
- **方向**：`shared → 无`；`*.→ shared` 单向。反方向 import 会在编译期失败。

## 测试与验收

```powershell
mvn -o -B -ntp -f backend/pom.xml -pl actor-shared -am test
```

- `ContractGuardTest`：依赖纯净性 / 包形状 / `@FrozenApi` 齐全 / 签名宽度 / 事件 sealed 全集 / 注解纯净性——**改契约层必须它先绿**。
- `EngineBoundaryTest`（在 `actor-app`）：端口 owner 与实现引擎一致性，跑全量时覆盖本构件 161 个端口。
- 其它：`DomainEventEnvelopeTest`（事件信封）、`PluginDescriptorTest`（SPI 自述）、`util` 六个口径测试（文本/引用/价格/磨损/片段/Token）。

## 修改本模块的固定动作

1. **加端口**：先确认有真实调用方 → 在 `port/` 建接口 + `@FrozenApi(owner, since, status, note)` → `port-catalog.md` 登记编号 → 提供方模块实现（`plugin/`）→ 跑 `ApplicationContextSmokeTest`（唯一能抓「有消费方、没提供方」的测试）。
2. **加 DTO**：只放 record；不得含实体、不得含可变集合引用。
3. **加事件**：改 `DomainEvent` sealed 声明 → 编译期会点名所有未处理的订阅方。
4. **改口径**：`util` 里的判定（关系词、地点类型、生理换算、价格、磨损）是**单一实现**，原实现必须改为委托，禁止各写一份。
5. **收工门**：`ContractGuardTest` + 全量 `mvn test`；契约层坏了不会在业务用例里显形，只会在下一轮集成时连环炸。

## 延伸阅读

- [`docs/架构/模块边界契约.md`](../../docs/架构/模块边界契约.md)——边界与测试纪律总纲
- [`docs/架构/adr/ADR-0005-契约与读模型的边界.md`](../../docs/架构/adr/ADR-0005-契约与读模型的边界.md)——port / dto / view 的取舍与类数债
- [`backend/architecture/port-catalog.md`](../architecture/port-catalog.md)——161 个端口的编号、提供方、消费方台账
- [`docs/架构/概念注册表.md`](../../docs/架构/概念注册表.md)——概念的唯一归属，先查再加

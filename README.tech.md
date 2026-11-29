# HolzynActor 技术版 README

> 面向开发者：架构、模块边界、构建、测试与扩展方式。
>
> 用户向介绍见 [README.ch.md](README.ch.md)（简体中文）/ [README.md](README.md)（English）。
>
> 版本 `v1.1.4-beta.1` · 核对日期 2026-11-26

HolzynActor 是一个单体、多构件、插件化的 Java 后端加 Vue 前端的本地世界模拟引擎。后端只有一个可执行 jar，但源码按「共享契约 + 插件 + 容器 + 装配根」拆开：插件之间没有编译期依赖，跨模块调用必须先有契约，架构守卫与契约守卫在测试期检查这些约束是否被绕过。

这份文档是开发者的入口。需要修改某个模块前，先读该模块自己的 `README.md` 与 `actor-shared` 里的端口契约。

## 1. 技术栈

| 层 | 技术 | 版本 / 说明 |
|---|---|---|
| 语言 | Java | 21（父 POM 与 Enforcer 固定 `[21,22)`） |
| 后端框架 | Spring Boot | 4.1.0 |
| AI 接入 | Spring AI | 2.0.1（对话、流式、结构化输出） |
| 向量与嵌入 | LangChain4j | 1.19.0（OpenAI 兼容嵌入 + 本地向量库） |
| 数据库 | H2 | 嵌入式文件库，MySQL 兼容模式；目录库 + 每世界一库 |
| schema 迁移 | Flyway | 程序化执行，`ddl-auto=none`，迁移脚本是 schema 唯一权威 |
| 架构守卫 | ArchUnit | 1.5.1（冻结库 + 定制规则） |
| 前端 | Vue 3 / Vite 8 | Vue 3.5、Vue Router 5、Pinia 4、Element Plus 2.14 |
| 前端可视化 | PixiJS / AntV G6 / ECharts | 8 / 5 / 6 |
| 桌面端 | Electron + electron-updater | 主进程拉起后端 sidecar，托盘与自动更新 |
| 构建 | Maven / npm | Maven 3.9+、Node.js 20+ |

## 2. 仓库地图

```
HolzynActor/
├── backend/
│   ├── pom.xml                 反应堆父 POM：21 个模块、版本与依赖单点
│   ├── actor-shared/           跨模块契约：port / dto / view / event / kernel / spi
│   ├── actor-support/          无业务语义的技术支撑：SSE、JSON 列、AfterCommit、tick 屏障
│   ├── actor-runtime/          进程内容器：模块登记、端口绑定、tick 调度、事件总线、账本
│   ├── actor-infra-ai/         AI 网关插件：供应商路由、并发闸、语义缓存、嵌入与向量
│   ├── actor-module-*/         15 个业务插件（见 §4）
│   ├── actor-module-life-memory/  记忆的第二套实现（生活记忆）
│   └── actor-app/              唯一装配根与打包点：启动类、wiring、全局 Web 设施
├── frontend/                   Vue 3 主前端，按 features/<域> 组织
├── debug-frontend/             调试前端（ECharts，hash 路由），构建进 static/debug
├── desktop/                    Electron 桌面壳、安装包与自动更新
├── docs/                       理论参考与借鉴来源
├── packaging/                  桌面端裁剪 JRE 与打包资源
└── assets/                     README 截图、品牌与地图素材
```

## 3. 架构

### 3.1 星型拓扑

```
                    actor-app（唯一装配根 / 唯一打包点）
                         │ 装配全部构件
        ┌────────────────┼──────────────────┐
   actor-runtime    actor-infra-ai      actor-module-* ×16
        │                │                   │
        └────────────────┴───────────────────┘
                         │ 只依赖契约
                    actor-shared
```

内部依赖规则：业务插件只允许依赖 `actor-shared`（技术机制可以依赖 `actor-support`），不允许依赖其它插件、`actor-runtime`、`actor-infra-ai` 或 `actor-app`。父 POM 的 `maven-enforcer-plugin` 在 `validate` 阶段用 `bannedDependencies` 拦截，`ModuleBoundaryTest` 再用 ArchUnit 复查一遍。

`actor-app` 是唯一例外：它认识所有构件，负责把所有 `shared.port` 的实现和跨模块 `@Bean` 连起来。装配代码集中在 `app/wiring/**`，新增端口实现如果放在别处，`ModuleBoundaryTest` 会失败。

### 3.2 三个引擎

16 个 `@ActorModule` 按「世界事实 / 角色心智 / 共享能力」划分，归属表在 `actor-runtime` 的 `EngineCatalog`：

| 引擎 | 模块 | 职责 |
|---|---|---|
| 世界引擎（WE，5） | `world` `map` `item` `worldgen` `unity` | 时间与事实、空间、物质经济、世界出生、外部引擎适配 |
| 角色引擎（CE，6） | `npc` `agent` `growth` `memory` `dialogue` `companion` | 身体与状态、决策与表达、人格与生命历程、记忆、会话、陪伴 |
| 共享层（Shared，5） | `project` `decision` `platform` `ops` `infra-ai` | 世界壳与存档、判定与护栏、设置与提示词、观测、AI 网关 |

跨引擎的编译期依赖会被 `EngineBoundaryTest` 判红。需要跨引擎协作时，先在 `actor-shared` 定义端口，由目标引擎实现。

### 3.3 契约层

`actor-shared` 是所有插件与容器唯一的共同语言，零框架依赖（不引 Spring、JPA、Jackson 运行期类型）：

| 包 | 内容 |
|---|---|
| `shared/port/` | 跨模块调用面：有返回值、需要强一致读的能力 |
| `shared/dto/` | 不可变 record：命令、视图、报告、规格 |
| `shared/view/` | 跨引擎只读视图：世界视图快照、环境、图谱、物品流、资源余额 |
| `shared/event/` | `sealed DomainEvent` 域事件全集 |
| `shared/kernel/` | `SimClock`、`DomainEventBus`、`EventJournal`、`DeterministicRandom` |
| `shared/error/` | `R`、`PageResult`、`ErrorResponse`、`BizException`、`AiCallException` |
| `shared/contract/` | `@FrozenApi`、`@MultiProvider` |
| `shared/spi/` | `@ActorModule`、`PluginDescriptor` |

约束：

- 每个端口必须带 `@FrozenApi(owner = "...")`，`owner` 必须在 `EngineCatalog.OWNER_ENGINES` 登记；
- 端口签名只允许 record、JDK 类型与 `shared` 内类型，禁止 JPA 实体、`Map<String,Object>`、`Object`、受检异常；
- 新增端口必须先有真实调用方，并在 `actor-shared` 的端口契约里登记编号；
- 新增域事件必须改 `DomainEvent` 的 sealed 声明，编译器会点名所有未处理的订阅方；
- `ContractGuardTest` 的六条断言守住依赖纯净性、包形状、`@FrozenApi` 齐全、签名宽度、事件全集与注解纯净性。

### 3.4 运行时容器

`actor-runtime` 不参与业务判断，只回答「装了哪些插件、每个端口由谁实现、什么时候触发」：

- `ModuleRegistry`：扫描 `@ActorModule`，校验 `requires`，缺依赖时 fail-fast；逐个端口检查实现数量，0 实现记 WARN，多实现且未标 `@MultiProvider` 判冲突；
- `EngineCatalog`：模块与端口 owner 的引擎归属表，`/actuator/engines` 与引擎守卫共同读取；
- `WorldTickScheduler`：世界推进扫描、到期行动派发、账本保留维护三个 `@Scheduled`，只依赖 4 个契约；
- `InProcessEventBus`：同步投递，逐订阅方隔离异常；
- `JournalSinkAdapter`：作为 `DomainEventListener` 把域事件写进世界账本，发布方不需要知道自己在被记账；
- `HashedDeterministicRandom`：按 `(module, aggregateRef, gameSecond, purpose)` 派生确定性种子。

诊断端点：`/actuator/modules`（模块、端口绑定、冲突、未绑定、域事件计数）、`/actuator/engines`（三引擎报告）。

### 3.5 装配根

`actor-app` 是唯一的 Spring 上下文入口：

- `HolzynActorApplication`：启动类、根包扫描、JPA 实体与仓储扫描；
- `app/wiring/**`：按域拆分的装配包与白名单适配器；
- `app/common/**`：全局异常、SPA 前进回退、静态资源缓存、H2 文件锁守卫、优雅停机、健康检查、库结构校验；
- `app/smoke/**`：真实启动后验证关键链路的冒烟 Runner；
- `ApplicationContextSmokeTest`：全仓唯一加载完整上下文的测试，随机端口 + 临时数据目录跑一次目录库迁移。

配置或装配改动必须跑这个测试。yml 键名拼错、占位符写坏、有消费方没提供方，只有它能在测试期发现。

### 3.6 可替换实现

插件化的验收标准是「换实现，其他模块零改动」。当前已经在这些位置落地：

| 能力 | 开关 / 契约 | 实现 |
|---|---|---|
| 记忆 | `holzyn.actor.plugins.memory.implementation` + `MemoryPort` 等 4 个端口 | `legacy`（落库，默认）、`ephemeral`（进程内演练）、`life`（生活记忆） |
| 陪伴 | `holzyn.actor.plugins.companion.enabled` | 关闭后入口隐藏、接口返回 501，数据保留 |
| 地图生成 | `mapgen.ai-enabled` | 开启走 AI 契约 + 确定性算法；关闭走纯确定性兜底 |
| AI 供应商 | `AiGateway` + `AiRoutePort` | Spring AI 网关实现，按场景路由到不同端点 |
| 判定模型 | `DecisionGatePort` | 本地小模型旁路 HTTP，失败回退文本模型或程序化默认值 |

实现类住在提供方模块的 `plugin/` 包（少量装配适配器在 `app/wiring/**` 白名单），消费方只注入端口。写错 `memory.implementation` 会被 `MemoryImplementationGuard` 拒绝启动，而不是静默退回某个实现。

## 4. 模块清单

| 构件 | 引擎 | 负责 |
|---|---|---|
| `actor-shared` | 共享内核 | 端口、DTO、只读视图、域事件、模拟内核、错误信封 |
| `actor-support` | 共享内核 | SSE 生命周期、JSON 列转换、事务提交后回调、tick 屏障 |
| `actor-runtime` | 共享内核 | 模块登记、端口绑定、tick 调度、事件总线、账本旁路、确定性随机 |
| `actor-app` | 共享内核 | 启动、装配、全局 Web 设施、打包 |
| `actor-infra-ai` | 共享 | AI 网关、供应商与场景路由、并发闸、语义缓存、嵌入与向量、judge 旁路 |
| `actor-module-world` | WE | 世界时钟、事件与账本、事实层、地点、宏观与中观、信息扩散、世界帧、裁决、世界视图、编年史、运行模式、玩家化身 |
| `actor-module-map` | WE | 地图生成 S0–S5、地块与地物、坐标与寻路、落位与住址、沙盘投影与场景、世界地图数据 |
| `actor-module-item` | WE | 物品定义与堆叠、账本、制作、市场与赊账、装备、耐久与腐坏、开局供给 |
| `actor-module-worldgen` | WE | 世界生成工作流、断点续跑、进度 SSE、结构校验、六维落库、角色阵容、故事计划 |
| `actor-module-unity` | WE | Unity 协议桥、WebSocket 会话、沙盘干预翻译、环境帧、坐标变换、外部时钟对齐、感知回灌 |
| `actor-module-npc` | CE | 角色档案、需求与情绪、当前行动、目标、关系、生理耦合、普通人群、战斗 |
| `actor-module-agent` | CE | 决策运行时、重试与台账、策略链、感知与刺激、上下文装配、扮演、行动执行、学习、知识桥 |
| `actor-module-growth` | CE | 人格版本、生命阶段、婚育、谱系、遗传、社会面具、可发生空间、认知注意力与 LOD |
| `actor-module-memory` | CE | 四层记忆、写入去重、检索与注入、反思巩固、蒸馏归档、遗忘模糊、记忆健康 |
| `actor-module-life-memory` | CE（实现构件） | 生活记忆：情节 / 时刻 / 线索 / 未完成 / 印象 / 日记，作为 `MemoryPort` 的第二套实现 |
| `actor-module-dialogue` | CE | 对谈会话与消息、群聊、上下文拼装、世界书、玩家档案、摘要与沉淀、冻结快照 |
| `actor-module-companion` | CE | 陪伴角色主档、陪伴空间、对话节奏、心情与日记、主动消息、惦记、独处笔记、入场 |
| `actor-module-project` | 共享 | 项目本体、初始化向导、导入导出、目录库与世界库、挂载与闸门、存档生命周期 |
| `actor-module-decision` | 共享 | 判定闸门、本地判定模型、升级回退、judge 评分、A/B 实验、护栏 |
| `actor-module-platform` | 共享 | 设置、模型接入配置、提示词模板与场景装配、用量记账、本地账户、项目级 AI 助手 |
| `actor-module-ops` | 共享 | 调试接口、AI 调用追踪、开发者控制台、评估、时间轴审计、可观测、测试运行 |

> 每个构件目录下都有自己的 `README.md`，写明了「负责什么 / 不负责什么 / 关键不变量 / 对外契约 / 数据面 / 配置项 / 修改动作」，改代码前先读它。

## 5. 数据与存储

### 5.1 两库结构

- **目录库**（registry）：`data/holzyn-registry.mv.db`，存世界索引、账户、全局设置、陪伴主档等跨世界数据；
- **世界库**（world）：每个世界一个 H2 文件库，位于 `data/worlds/<uid>/`，存该世界的角色、记忆、事件、地图、物品与用量。

目录库与世界库都由程序化 Flyway 建表，`spring.flyway.enabled=false` 关掉了自动装配：目录库在连接池建立时迁移，世界库在挂载时迁移。`ddl-auto=none`，JPA 不自动改表。

### 5.2 世界库 schema

世界库固定 10 个 schema，唯一定义在 `WorldSchemas`：

```
act  行动与结果        eco  经济与市场        mnd  记忆与心智
ops  运行与观测        per  人物档案          sct  社会关系
soc  社会与组织        spc  空间与地图        sys  系统表
wld  世界事实与时间
```

schema 名、迁移目录、Flyway 历史表名三处必须一致；`WorldSchemas.location()` 与 `historyTable()` 是唯一派生入口，不在别处写字符串。

### 5.3 迁移与表所有权

- 目录库脚本：`backend/actor-module-project/src/main/resources/db/migration/registry/<schema>/`；
- 世界库脚本：`backend/actor-module-project/src/main/resources/db/migration/world/<schema>/`；
- 新表/新列一律加 `V*.sql`，不得靠 JPA 自动改表；
- 每张表只有一个写入服务，`TableOwnershipTest` 逐表断言；
- 世界库里的全局镜像表由 `GlobalMirrorWriteGuard` 在 Hibernate 层挡住写入。

### 5.4 存档

`actor-module-project` 负责 `.holzyn` 存档包的导出与导入：导出把世界目录打包（可选密码），导入先预览、再建项目、最后落世界库。版本不兼容直接拒绝，不覆盖已有世界。删除世界是归档到 `data/archive/deleted-worlds/`，不是物理抹除。

## 6. 前端

### 6.1 组织

```
frontend/src/
├── features/<域>/            页面、组件、composable（account / assistant / character / chat /
│                             companion / crowd / dialogue / gallery / live / observe /
│                             project / settings / timeline / world / worldmemory …）
├── shared/
│   ├── api/                  HTTP 客户端与按域拆分的 API
│   ├── components/           通用组件（SpotlightPill、HIcon、PageTabs 等）
│   ├── composables/          跨页面组合式逻辑（面板上下文、开发者模式等）
│   ├── layout/               AppShell、侧栏、顶栏、窗口控制与 navModel
│   ├── router/               路由定义与守卫
│   ├── sse/                  SSE 连接与重连
│   ├── store/                Pinia store
│   ├── styles/               设计令牌（变量、z-index、主题）
│   └── theme/                深浅主题
```

### 6.2 约束

- 导航、快捷键、命令面板与抽屉入口全部派生自 `navModel.js`，不另建一套；
- 三层导航语义：一层 `AppShell`，二层页内 `PageTabs`，三层面板内 `el-tabs`；
- `el-tab-pane` 必须加 `lazy`，否则隐藏面板会被 `querySelector` 与合成点击命中；
- z-index 只用 `variables.css` 里的 `--z-*` 令牌；
- 页面高度用 `height:100%; min-height:0`，不写 `calc(100vh - N)`；
- 文本高亮统一走 `SpotlightPill` + `spotlight.js`，不拼 `v-html`；
- 新增顶层路由必须同步 `SpaForwardController` 白名单，否则打到 jar 才 404。

### 6.3 调试前端

`debug-frontend/` 是独立的调试可视化前端（端口 5175，hash 路由），构建产物进 `actor-app/src/main/resources/static/debug`，通过 `http://localhost:18080/debug/` 访问。

## 7. 构建与运行

### 7.1 环境

- JDK 21（`JAVA_HOME` 指向 21）；
- Maven 3.9+；
- Node.js 20+；
- 桌面端打包另需 Electron 与 NSIS（`desktop/` 内 `npm install` 会下载）。

### 7.2 常用命令

```bash
# 全量构建：前端 → 静态资源 → 可执行 jar
build.bat                 # Windows
bash build.sh             # macOS / Linux

# 只编译后端（在 backend 目录执行）
mvn -o -q compile

# 全量测试
mvn -o -B -ntp -f backend/pom.xml test

# 运行应用（仓库根执行）
mvn -o -f backend/pom.xml -pl actor-app -am spring-boot:run
# 或
java -jar backend/actor-app/target/holzyn-actor-1.1.4-beta.1.jar

# 前端开发（5174，已代理 /api、/uploads 到 18080）
cd frontend && npm install && npm run dev
```

`build.bat` / `build.sh` 会把 `frontend/dist` 同步到 `backend/actor-app/src/main/resources/static`，把 `debug-frontend/dist` 同步到 `static/debug`，然后用 `-Dmaven.test.skip=true` 打包。静态资源必须落在 `actor-app`，因为它是唯一打包点。

### 7.3 端口与目录

| 项 | 默认值 | 说明 |
|---|---|---|
| 后端 HTTP | `18080` | `HOLOZYN_ACTOR_SERVER_PORT` 覆盖；桌面端用随机端口 `SERVER_PORT` |
| 前端 dev | `5174` | Vite，代理到 18080 |
| 调试前端 dev | `5175` | 独立工程 |
| H2 TCP | `9092` | 应用运行时可用数据库工具直连 |
| 数据目录 | `./data` | `HOLOZYN_ACTOR_DATA_DIR` 覆盖 |
| 上传目录 | `./uploads` | `HOLOZYN_ACTOR_UPLOAD_DIR` 覆盖 |
| 日志 | `logs/` | `HOLOZYN_ACTOR_LOG_FILE` 覆盖 |

### 7.4 关键配置

配置分两个文件：`application.yml`（基础设施：端口、数据源、JPA、AI 网关、embedding）与 `application-actor.yml`（业务：记忆、世界、成长、宏观、群聊、实时决策、陪伴）。`application-{profile}.yml` 优先级最高。

常见开关：

- `holzyn.actor.world.sim-enabled`：世界推进总开关；
- `holzyn.actor.world.tick-game-minutes`：每 tick 推进的游戏分钟数；
- `holzyn.actor.plugins.memory.implementation`：`legacy` / `ephemeral` / `life`；
- `holzyn.actor.plugins.companion.enabled`：陪伴插件开关；
- `mapgen.ai-enabled`：地图 AI 契约开关；
- `holzyn.actor.journal.enabled`：世界账本开关（默认关闭）。

改配置后必须跑 `ApplicationContextSmokeTest`，并同步对应的 yml 校验测试（routing / thinking / world* / gateway-concurrency）。

### 7.5 桌面端

```bash
cd desktop
npm install
npm start                 # 开发联调：用本机 JDK + actor-app/target 下的 jar
npm run pack              # NSIS 安装版
npm run pack:portable     # 免安装版
```

`desktop/build-desktop.bat` 会依次构建后端 jar、生成裁剪 JRE（`packaging/runtime`）、打包安装包。桌面端数据落在 `%LOCALAPPDATA%\HolzynActor`，与安装目录分离。

## 8. 测试与质量门

### 8.1 规模与命令

截至 2026-11-26：589 个测试源文件、约 4,900 个测试方法（`@Test` 计数）。全量测试：

```bash
mvn -o -B -ntp -f backend/pom.xml test
```

只跑契约层：

```bash
mvn -o -B -ntp -f backend/pom.xml -pl actor-shared -am test
```

只跑装配冒烟：

```bash
mvn -o -B -ntp -f backend/pom.xml -pl actor-app -am test \
  -Dtest=ApplicationContextSmokeTest "-Dsurefire.failIfNoSpecifiedTests=false"
```

### 8.2 守卫清单

| 测试 | 守什么 |
|---|---|
| `ContractGuardTest`（actor-shared） | 契约层零框架依赖、包形状、`@FrozenApi` 齐全、签名宽度、事件 sealed 全集、注解纯净性 |
| `ArchitectureTest`（actor-app） | ArchUnit 规则与冻结库，禁止新增违规 |
| `EngineBoundaryTest` | 模块与端口 owner 的引擎归属一致，16 个 `@ActorModule` 全部登记 |
| `ModuleBoundaryTest` | 星型拓扑：插件之间零编译期边，装配白名单 |
| `TableOwnershipTest` | 每张业务表只有一个写入口 |
| `ModuleCouplingBudgetTest` | 模块耦合边预算 |
| `AiCallOutsideTransactionTest` | 含 AI 调用的方法不得带 `@Transactional` |
| `SchedulerOwnershipTest` | `@Scheduled` 只出现在登记类，且维护任务过世界闸门 |
| `RandomSourceGuardTest` | 随机数只走 `DeterministicRandom` |
| `MappingsSnapshotTest` / `OpenApiSpecExportTest` | 端点与 OpenAPI 契约不漂移 |
| `VersionConsistencyTest` | POM、代码与前端版本串一致 |
| `ApplicationContextSmokeTest` | 全量装配、随机端口、临时数据目录、目录库迁移 |

ArchUnit 使用冻结库管理存量违规。冻结库只减不增：任何试验性改动后先恢复冻结库，再判定结果；台账减少必须能解释。

### 8.3 前端检查

```bash
cd frontend
npm run build
npm run lint
npm run check:size
```

`debug-frontend` 同样需要 `npm run build`。前端产物进入 jar 后，重新打包才能看到变化。

### 8.4 CI

`.github/workflows/ci.yml` 并行跑三个作业：

1. 后端 `mvn -B -ntp -f backend/pom.xml test`（JDK 21）；
2. 主前端 `npm install && npm run build`（Node 20）；
3. 调试前端 `npm install && npm run build`。

发布打包走 `.github/workflows/release.yml`，打 `v*` 标签触发。

### 8.5 测试纪律

- 后端源码改完先 `mvn -o -q compile`，devtools 只认 `target/classes`；
- 配置/装配改动跑 `ApplicationContextSmokeTest`；
- 契约层改动跑 `ContractGuardTest` 与全量测试；
- 前端改动必须 `npm run build` 通过，并把 `dist` 同步进 `actor-app` 的 `static`；
- `mvn package` 退出码为 1 时看 `Tests run` 与 `BUILD` 行，不只看退出码。

## 9. 扩展指南

### 9.1 新增业务插件

1. 在 `backend/` 下建模块，父 POM 的 `<modules>` 增加一行；
2. 模块 POM 只依赖 `actor-shared`（需要 SSE/JSON 转换等机制时加 `actor-support`），不得依赖其它插件；
3. 写 `@ActorModule(id, name, order, requires, basePackages, artifact)` 声明类；
4. 在 `EngineCatalog.MODULE_ENGINES` 登记引擎归属，并同步 `EngineCatalogTest`；
5. 模块内建 `README.md`，写清负责/不负责、关键不变量、对外契约、数据面与配置；
6. 跑 `ApplicationContextSmokeTest`、`ModuleBoundaryTest`、`EngineBoundaryTest` 与全量测试。

### 9.2 新增跨模块端口

1. 先确认有真实调用方，不为未来许愿；
2. 在 `actor-shared` 的 `shared/port/` 建接口，加 `@FrozenApi(owner, since, status, note)`；
3. 在 `EngineCatalog.OWNER_ENGINES` 登记 owner；
4. 在 `actor-shared` 的端口契约里登记端口编号、提供方与消费方；
5. 提供方在 `plugin/` 包实现，装配要么在模块自己的配置类，要么在 `actor-app` 的 `app/wiring/**` 白名单；
6. 端口实现不得自己开事务：写动作跟调用方同事务，只读动作无事务。

### 9.3 新增可替换实现

1. 先定义端口与命令/结果 DTO，消费方只注入端口；
2. 实现放在独立构件或同模块的 `plugin/` 包，用 `@ConditionalOnProperty` 选择；
3. 枚举型开关必须有校验，非法值 fail-fast，不允许静默退回默认实现；
4. 两个实现的行为要等价：适配器只做 1:1 直调，不加工、不吞异常；
5. 测试同时覆盖两个实现，并在 `ApplicationContextSmokeTest` 下各跑一次装配。

### 9.4 新增表或迁移

1. 在对应 schema 的迁移目录新增 `V*.sql`，不修改已发布的迁移；
2. 明确每张表的唯一写入服务；
3. 写服务放在拥有该表的模块，其它模块经端口读写；
4. 跑 `TableOwnershipTest` 与全量测试；
5. 需要并发控制的表带 `row_version`，需要按世界时间查询的表带 `game_second`。

### 9.5 新增前端页面

1. 在 `frontend/src/features/<域>/views` 建页面，组件与 composable 放同域目录；
2. 在 `shared/router/index.js` 注册路由，导航项加到 `navModel.js`；
3. 新增顶层路由同步 `SpaForwardController` 白名单；
4. 页内切面用 `el-tab-pane` 时加 `lazy`；
5. 颜色、间距、z-index 用设计令牌，不写魔法值；
6. 跑 `npm run build`、`npm run lint`、`npm run check:size`。

## 10. 关键不变量

1. **AI 调用不进事务**：含模型调用的方法不得带 `@Transactional`，落库交给短事务服务。
2. **插件不互相依赖**：跨模块只走 `shared.port`；插件 POM 里出现另一个 `actor-module-*` 就是架构违规。
3. **每张表一个写入口**：别的模块只能读或调用该入口，不允许第二处 `save`。
4. **时间只从 `SimClock` 读**：不注入别的时钟自己算，也不把「真实流逝 × 速率」当第二时间源。
5. **AI 调用只走 `AiGateway`**：业务代码不 import `com.holzyn.actor.ai.spring.*`（登记在案的自省/探针例外除外）。
6. **记忆写入只走 `MemoryPort`**：不直连 `AgentMemoryService` 或具体实现。
7. **契约只住 `actor-shared`**：新增端口必须带 `@FrozenApi`、登记 owner。
8. **新增端口先有调用方**：没有真实消费方的端口不进契约层。
9. **Flyway 是 schema 唯一权威**：新表/新列一律迁移脚本，不靠 JPA 自动改表。
10. **导航与布局单一来源**：导航、快捷键、命令面板派生自 `navModel.js`；z-index 只用 `--z-*`。
11. **新顶层路由同步 SPA 白名单**：否则开发态正常、打到 jar 404。
12. **冻结库只减不增**：改动架构规则后先恢复冻结库再判定。

## 11. 文档地图

| 文档 | 用途 |
|---|---|
| [README.ch.md](README.ch.md) | 用户向介绍、安装与快速开始（简体中文） |
| [README.md](README.md) | 用户向介绍、安装与快速开始（English） |
| [README.tech.md](README.tech.md) | 本文：架构、模块边界、构建、测试与扩展 |
| [docs/HolzynActor_理论参考与借鉴来源_V1.0.md](docs/HolzynActor_理论参考与借鉴来源_V1.0.md) | 理论与借鉴来源 |
| [CHANGELOG.md](CHANGELOG.md) | 版本变更 |
| [CONTRIBUTING.md](CONTRIBUTING.md) | 贡献指南 |
| [SECURITY.md](SECURITY.md) | 安全策略 |

## 12. 许可

Apache License 2.0，版权归 Copyright (c) 2026 HONGYUN 所有。完整文本见 [LICENSE](LICENSE)，第三方依赖声明见 [NOTICE](NOTICE)。

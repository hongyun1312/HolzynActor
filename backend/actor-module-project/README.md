# actor-module-project

> **引擎归属**：**共享内核（Shared）**｜**模块性质**：**官方模块（Official，随主仓发布并受架构守卫约束）**｜**模块 id**：`project`（启动序 30）
> **版本**：`1.1.4-beta.1`（随父 POM `holzyn-actor-parent`）｜**构件**：`actor-module-project`｜**包根**：`com.holzyn.actor.domain.project`（含 `worldstore`）
> **规模**：主源码 69（worldstore 36 · project/service 8 · vo 7 · dto 5 · plugin 5 · api 4 · entity/model/repository/module 各 1）· 对外端口 5 · 表主 2 · Controller 5 · 测试 23 类 / 137 例
> **状态**：稳定（Stable）｜**核对日期**：2026-11-22

世界的**壳与存档**。在角色开始生活之前，得先有一个世界：叫什么、什么题材、从哪一刻开始计时、放在磁盘哪个目录、什么时候能打开、关掉以后怎么回来。本模块负责「世界作为一件可存档的东西」的整个生命周期，以及它在目录库里的身份。

## 定位

它是三引擎之外的**共享层**——世界壳、存档、挂载先于两个引擎运行，所以既不归 WE 也不归 CE。归 WE 会把「世界不存在时」的启动/导入逻辑也塞进引擎。

## 负责什么

| 能力域 | 关键类（举例） | 说明 |
| --- | --- | --- |
| **项目本体** | `ProjectService` · `ProjectController` | 建档/改名/删除、列表与详情、封面、简介、题材与基调 |
| **世界初始化向导** | `WorldInitService` · `WorldInitStatusService` · `WorldInitController` | 分步建世界（宏观设定 → 势力/地点 → 角色 → 关系 → 开局）、步骤状态机、跳过/重试、SSE 进度 |
| **导入导出** | `ProjectImportService` · `WorldParseService` · `WorldArchiveService` · `ProjectImportController` | `.holzyn` 存档包导入（预览 → 建项目 → 落世界库）、世界观/角色卡批量导入 |
| **目录库 / 世界库分档** | `WorldRegistryService` · `WorldIndexDao` · `RegistrySchema` · `WorldDataSourceFactory` · `WorldRoutingDataSource` | 目录库程序化 Flyway、世界库连接池 + 世界库 Flyway、按上下文路由 |
| **挂载与闸门** | `MountedWorld` · `WorldSessionService` · `WorldGate` · `WorldRequestContextFilter` · `GlobalContextInterceptor` · `GlobalMirrorWriteGuard` | 同一时刻只挂一个世界；`tryMaintenance` 挡住「没挂载就写库」 |
| **存档生命周期** | `WorldLifecycleService` · `WorldAdoptService` · `WorldArchiveService` · `WorldManifestService` · `WorldSchemas` | 打开/关闭/归档/收编、清单与校验、10 schema 单一口径 |
| **世界资料同步** | `KnowledgeIngestPortAdapter` | 世界观设定、角色卡知识入库与向量化（经 `KnowledgeIngestPort` 调知识域） |
| **工作流驱动** | `WorldWorkflowController` · `WorkflowProgress` | 世界生成工作流的进度与续跑入口 |

## 不负责什么

| 能力 | 归属 | 协作方式 |
| --- | --- | --- |
| 角色档案与世界事实 | `actor-module-npc` / `actor-module-world` | 本模块只保证「世界库建好了、表齐了」 |
| AI 调用的实现 | `actor-infra-ai` | 世界观解析与元信息建议确实会调 AI，但一律经 `AiGateway` + `PromptCatalog` + `TraceContextPort` |
| 知识入库的实现 | `actor-module-agent` | 切分、向量化、生命周期在知识域；本模块只发「同步这个世界」的意图 |
| 用量记账 | `actor-module-platform` | 本模块只上报 `AiUsageRecord` |
| 库浏览/调试 | `actor-module-ops` | `DevDbBrowseService` 直连 JDBC 浏览存储表，属 ops |
| 身份认证 | `actor-module-platform` | 当前用户由 `IdentityPort` 提供；收编行归属是常量（单用户架构） |

## 关键不变量（改这里之前必须知道）

1. **同一时刻只挂载一个世界**：`MountedWorld` 是唯一真相；跨世界读写会串库。`WorldRequestContextFilter` 负责把请求绑到挂载世界。
2. **没挂载就写库＝写错库**：所有带 `@Scheduled` 的维护任务必须先过 `WorldGatePort.tryMaintenance`——挡的是写错库，不是性能（`WorldScheduledGateTest` 逐类扫描守这条）。
3. **`actor_project` 一张表、两套写方、列不重叠**：结构列走 JPA（`ProjectService.update`，短事务）；存档索引列走 JDBC（`WorldIndexDao`，世界关闭时一次性 `update`）。两边都不覆盖对方的列——这是「全局实体 + 世界内只读镜像」的既定约定。
4. **Flyway 是 schema 唯一权威**：目录库 `db/migration/global/V1xx`、世界库 `db/migration/world/V2xx`；`ddl-auto=none`、`baseline-on-migrate=true`。新表/新列一律加脚本，禁止靠 JPA 自动改表。
5. **10 个 schema 单一口径**：`WorldSchemas` 是 schema 名的唯一来源，别在别处写字符串。
6. **全局镜像只读**：世界库里的镜像表由 `GlobalMirrorWriteGuard`（Hibernate 层）挡住写入。
7. **收编（adopt）不改角色/世界事实**：只接管目录与文件位置，语义不变，避免「打开别人存档把剧情改了」。

## 对外契约（本模块提供 · 4 个）

| 端口 | 用途 | 主要消费方 |
| --- | --- | --- |
| `ProjectPort`（P17 前半） | 项目读模型：存在性、归属、名称、简介、详情卡片、关键词检索、世界会话/挂载态 | agent / platform / ops / world / memory / unity / worldgen / growth |
| `WorldLifecyclePort`（P17 后半） | 建世界、初始化编排、打开/关闭/归档 | worldgen（完整模式触发初始化）、流程端点 |
| `WorldGatePort`（P26） | 「没有挂载世界就跳过」的维护闸门 | 8 个带 `@Scheduled` 维护任务的模块 |
| `WorldStoreAccessPort`（P146） | 分库范围清单 + 只读连接（借出即关） | ops（分库数据页、未挂载存档只读浏览） |

`ProjectPort` 的两个投影分工：`ProjectView`（id / owner / name / createdAt）给「时钟起算点与 AI 归属」；`ProjectDetailView`（+ code / status / summary / updatedAt）给调试卡片与全局搜索命中。**不加宽成一张表**，是为了不让 world 拿到它不该解释的列。

**消费的契约**：`KnowledgeIngestPort`（知识同步）、`PromptCatalog` / `UsageMeter` / `IdentityPort`（平台）、`AiGateway`（AI）、`TraceContextPort`（追踪）、`SseLifecycle`（初始化进度流）。

## HTTP 面（5 个 Controller）

| 路径前缀 | 内容 |
| --- | --- |
| `/api/worlds` | `ProjectController`（3：列表/建档/详情）、`WorldInitController`（8：分步初始化 + SSE）、`WorldWorkflowController`（3：工作流进度/续跑）、`WorldLifecycleController`（13：打开/关闭/归档/收编/清单） |
| `/api/worlds/parse` | `ProjectImportController`（5：导入预览/执行、解析） |

## 数据面（本模块是唯一写入口）

| 表 | 写方 | 说明 |
| --- | --- | --- |
| `actor_project`（结构列） | `ProjectService` | 名称、封面、简介、题材、状态、删除 |
| `actor_project`（存档索引列） | `WorldIndexDao`（JDBC） | `data_dir_name` / `world_status` / `schema_version` / `manifest_json` / 大小与 token 汇总 |
| `actor_schema_meta` | `RegistrySchema` | 目录库 schema 版本标记 |
| 目录库 16 张索引表 / 世界库 113 张基线表的结构 | `RegistrySchema` + `db/migration/global/V1xx` · `WorldDataSourceFactory` + `db/migration/world/V2xx` | **schema 结构由本模块拥有**，表数据归各业务构件 |

## 配置项（`holzyn.actor.world-store.*` / `holzyn.actor.data-dir` / `demo-world.*`）

| 键 | 说明 |
| --- | --- |
| `holzyn.actor.data-dir` | 数据根目录（世界库在 `<data-dir>/worlds/<uid>/world`） |
| `holzyn.actor.world-store.*` | 世界库连接池、Flyway、清单与归档参数 |
| `holzyn.actor.demo-world.seed-enabled` · `resource` | 演示世界播种（仅开发） |
| `spring.datasource.*` | 目录库连接 |

## 依赖与边界

- **允许依赖**：`actor-shared`、`actor-support`（`SseLifecycle`）+ data-jpa / jdbc / hibernate（`HibernatePropertiesCustomizer` 注册写守卫）/ webmvc / json / validation / flyway / tx。
- **禁止**：任何其它业务构件、`actor-infra-ai`、`actor-app`。
- **schema 权威**：`db/migration/**` 由本模块拥有；其它模块新增表必须提脚本给本模块，号段按 `docs/设计文档` 的分配表执行。
- **星型拓扑**：`ModuleBoundaryTest`；表所有权 `TableOwnershipTest`。

## 目录与分层

```
backend/actor-module-project/src/main/java/com/holzyn/actor/domain/
├── worldstore/        36  目录库/世界库分档、路由数据源、挂载、闸门、生命周期、收编、归档、镜像守卫
├── project/service/    8  项目本体、初始化向导、导入、解析
├── project/vo/         7  项目视图、初始化状态、清单视图
├── project/dto/        5  请求/响应
├── project/plugin/     4  ProjectPort / WorldLifecyclePort / WorldGatePort / WorldStoreAccessPort
├── project/api/        4  项目/初始化/工作流/导入控制器
├── project/entity/     1  ActorProject
├── project/repository/ 1  ActorProjectRepository
├── project/model/      1  项目模型
└── project/module/     1  ProjectModuleDeclaration（@ActorModule id=project, order=30）
```

## 测试与验收

```powershell
mvn -o -B -ntp -f backend/pom.xml -pl actor-module-project -am test
```

- **分库与路由**：`WorldDataSourceFactoryTest`、`WorldRoutingDataSourceTest`、`WorldContextTest`、`WorldPathsTest`、`RegistrySchema` 相关（`RegistryDataMigratorTest`、`RegistryRehearsalTest`）。
- **挂载与闸门**：`WorldGateTest`、`WorldSessionServiceTest`、`WorldRequestContextFilterTest`、`WorldMirrorSyncServiceTest`。
- **镜像写守卫**：`GlobalMirrorWriteGuardTest`、`GlobalMirrorWriteGuardHibernateTest`、`MirrorTablesContractTest`。
- **生命周期**：`WorldLifecycleServiceTest`、`WorldAdoptServiceTest`、`WorldArchiveServiceTest`、`WorldManifestTest`、`WorldIndexDaoTest`、`WorldTimeFillerHibernateTest`。
- **初始化/导入**：`WorldInitServiceTest`、`ProjectImportServiceTest`、`WorldParseServiceTest`、`DemoWorldSeederTest`。
- 全量守卫：`WorldScheduledGateTest`（在 `actor-app`）、`TableOwnershipTest`、`ApplicationContextSmokeTest`。

## 修改本模块的固定动作

1. **加表/加列** → 写 Flyway 脚本（目录库 `V1xx` / 世界库 `V2xx`）+ 实体/仓储；`ddl-auto` 永远 `none`。
2. **改分库/路由** → 跑 `WorldRoutingDataSourceTest` + 真实启动（`ApplicationContextSmokeTest` 会跑一次目录库 Flyway）。
3. **改挂载闸门** → 同步 `WorldScheduledGateTest`（它逐类扫描 `@Scheduled`，新增定时任务必须过闸门）。
4. **改 `actor_project`** → 分清结构列（JPA）与索引列（JDBC），两边都不许覆盖对方。
5. **改生命周期** → 关闭世界前先 `paused`，H2 是独占文件锁；归档/收编要保留清单校验。
6. 收工门：本构件测试 + 全量 `mvn test` + `ApplicationContextSmokeTest`。

## 延伸阅读

- [`docs/架构/adr/ADR-0003-H2多schema数据隔离决策门.md`](../../docs/架构/adr/ADR-0003-H2多schema数据隔离决策门.md)——目录库/世界库分档的决策背景
- [`docs/架构/adr/ADR-0006-R5数据模型重建与10schema.md`](../../docs/架构/adr/ADR-0006-R5数据模型重建与10schema.md)——10 schema 口径与迁移号段
- [`backend/architecture/port-catalog.md`](../architecture/port-catalog.md)——P17 / P26 / P146
- [`docs/架构/概念注册表.md`](../../docs/架构/概念注册表.md)——「项目 / 存档 / 挂载」的权威归属

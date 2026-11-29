# actor-app

> **引擎归属**：**共享内核（Shared Kernel）**——装配根与唯一打包点，不是 `@ActorModule` 插件｜**模块性质**：**官方模块（Official，随主仓发布并受架构守卫约束）**
> **版本**：`1.1.4-beta.1`（随父 POM `holzyn-actor-parent`）｜**构件**：`actor-app`｜**启动类**：`com.holzyn.actor.HolzynActorApplication`
> **规模**：主源码 47（装配 20 · 通用支撑 13 · 冒烟 5 · 配置 4 · Web 3 · 启动类 1 · 运行时过滤器 1）· 测试 186 类 / 1,952 例
> **状态**：稳定（Stable）｜**核对日期**：2026-11-23

20 个构件里**唯一的打包点与唯一的装配点**：整个项目只产出一个可执行产物，也只有一个地方知道「一共有哪些插件」——装配由插件自述驱动，而装配点负责把它们连起来。它自己不实现业务，只负责把别人装起来。

## 定位

它是「组装根（composition root）」：所有 `shared.port` 的实现、所有跨模块 `@Bean` 连线、所有全局 Web 设施都收在这里。业务规则一律不进来。

## 负责什么

| 能力 | 位置 | 说明 |
| --- | --- | --- |
| **启动与扫描** | `HolzynActorApplication` | Spring Boot 启动类、根包扫描、JPA 实体/仓储扫描范围 |
| **装配（wiring）** | `app/wiring/**`（20 类） | 12 个域装配包（agent / ai / dialogue / gate / growth / item / knowledge / memory / npc / platform / project）+ 8 个白名单适配器：`ActionPlanPortAdapter`、`AfterCommitPortAdapter`、`DocsRagAdapter`、`EmbeddingPortAdapter`、`KnowledgeVectorAdapter`、`LegacyMemoryPortAdapter`、`PromptCatalogAdapter`、`SpaceDecisionPortAdapter` |
| **全局 Web 支撑** | `app/common`（13 类） | 全局异常处理、SPA 前进回退白名单、静态资源缓存过滤、H2 文件锁守卫、优雅停机、健康检查、系统信息、通知、桌面端自动打开、库结构校验、启动报告、旧表清理、加密工具 |
| **配置** | `app/config` + `com.holzyn.actor.config` | `WebMvcConfig`、`H2TcpServerConfig`、`SchedulerPoolConfig`（`taskScheduler` 线程池，默认 4 条，`holzyn.actor.scheduling.pool-size`） |
| **Web 过滤/兼容** | `app/web`、`app/runtime` | `ApiVersionAliasFilter`（`/api` 版本别名）、`MemoryController`、`ActuatorAccessFilter`（回环限制） |
| **冒烟脚本** | `app/smoke`（5 类） | `IntegrationSmokeRunner`、`CraftSmokeRunner`、`ItemSmokeRunner`、`MarketSmokeRunner`、`WearSmokeRunner`（真实启动后验证关键链路） |
| **打包** | `pom.xml` | 全仓唯一的 `spring-boot-maven-plugin` repackage；桌面端安装包依赖它产出的 jar |
| **装配验证** | `src/test/.../ApplicationContextSmokeTest` | 唯一真实加载完整 Spring 上下文的测试（全量装配 + 随机端口 + 临时数据目录跑一次目录库 Flyway） |

## 不负责什么

| 能力 | 归属 | 原因 |
| --- | --- | --- |
| 任何业务逻辑 | 各业务插件 | 装配点不做判断 |
| 实体与仓储 | 各业务构件 | 数据模型不在这里持有 |
| 端口契约定义 | `actor-shared` | 装配点只连线，不定义语言 |
| 模块生命周期与调度 | `actor-runtime` | 装配点只把容器装起来 |
| 迁移脚本的「号段归属」 | `actor-module-project` | 脚本聚合在 `backend/src/main/resources/db/migration`，但号段与 schema 权威归 project |

## 关键不变量（改这里之前必须知道）

1. **`app.plugin` 已不存在**：新增 `shared.port` 实现**只能**出现在 `app/wiring/**`，且必须同时进 `ModuleBoundaryTest` 的白名单常量，否则 R12 直接红。
2. **唯一的 Spring 上下文测试就在这里**：`ApplicationContextSmokeTest` 是全仓唯一能抓「yml 键名拼错、占位符写坏、有消费方没提供方」的网；**任何配置/装配改动必须跑它**。
3. **架构守卫全在这棵测试树**：`arch/ArchitectureTest`（ArchUnit + 冻结库）、`arch/EngineBoundaryTest`（引擎边界）、`arch/ModuleBoundaryTest`（星型拓扑）、`arch/TableOwnershipTest`（表所有权）、`arch/ModuleCouplingBudgetTest`（耦合预算）、`arch/VersionConsistencyTest`、`MappingsSnapshotTest`、`OpenApiSpecExportTest`、`SchedulerOwnershipTest`、`AiCallOutsideTransactionTest`、`RuntimeModulesWiringTest`、`ActionBoundaryTest`、`WorldViewEntryTest`、`RandomSourceGuardTest`、`TraceContextGuardTest`、`WorldScheduledGateTest`。
4. **SPA 路由白名单**：新增顶层前端路由必须同步 `SpaForwardController` 白名单——开发态被 Vite history 回退掩盖，只有打到 jar 才 404。
5. **端口固定 `18080`**：`HOLOZYN_ACTOR_SERVER_PORT` 可覆盖（松散绑定：点→下划线、连字符删除）；桌面端另用 `SERVER_PORT` 随机端口。
6. **Flyway 是 schema 唯一权威**：`ddl-auto=none`、`baseline-on-migrate=true`；新表/新列一律加 `db/migration/V*.sql`。
7. **jar 里的静态资源来自前端构建**：改前端后必须 `npm run build` 并把 `dist` 同步进 `actor-app/src/main/resources/static`（调试前端进 `static/debug`）再重建 jar。

## HTTP / 端点面（全局）

| 路径 | 内容 |
| --- | --- |
| `/api/health` | 健康检查 |
| `/api/system` | 系统信息、优雅停机 |
| `/api/notifications` | 站内通知 |
| `/api/memory/**` | 记忆透视页（25 个端点，调试用） |
| `/api/**` 其它 | 由各业务构件提供（见各模块 README 的「HTTP 面」） |
| `/actuator/**` | `modules` / `engines` / `health` 等管理端点（回环限制由 `ActuatorAccessFilter` 执行） |

## 配置（关键项）

| 键 | 默认 | 含义 |
| --- | --- | --- |
| `server.port` / `HOLOZYN_ACTOR_SERVER_PORT` | `18080` | 服务端口 |
| `holzyn.actor.scheduling.pool-size` | `4` | `@Scheduled` 线程池大小（世界推进与维护任务不再互抢线程） |
| `spring.datasource.*` | 见 `application.yml` | 目录库；世界库按世界切换（`WorldRoutingDataSource`） |
| `holzyn.actor.log.file` / `HOLOZYN_ACTOR_LOG_FILE` | 见 yml | 应用自写日志文件（AI 证据只能取自它或 DB） |

## 目录与分层

```
backend/actor-app/src/main/java/com/holzyn/actor/
├── HolzynActorApplication.java        启动类
├── app/wiring/                        装配：12 个域包 + 8 个白名单适配器（20 类）
├── app/common/                        全局异常 / SPA 回退 / 静态资源 / H2 锁 / 健康 / 系统信息 / 通知（13 类）
├── app/config/                        WebMvcConfig · H2TcpServerConfig
├── app/runtime/                       ActuatorAccessFilter
├── app/web/                           ApiVersionAliasFilter · MemoryController
├── app/smoke/                         5 个真实链路冒烟 Runner
└── config/                            SchedulerPoolConfig（taskScheduler）

backend/actor-app/src/test/java/com/holzyn/actor/
├── arch/                              架构守卫（ArchUnit / 引擎 / 模块 / 表所有权 / 耦合预算 / 版本一致性）
├── config/                            AiCallOutsideTransactionTest · 各 yml 校验测试
├── （根）                              ApplicationContextSmokeTest · RuntimeModulesWiringTest · WorldViewEntryTest
└── domain/**                          集成/契约测试（WorldFrameContract、GlobalSearch、DeceasedDispatchGuard 等）
```

## 依赖与边界

- **允许依赖**：全部 18 个构件（它是唯一允许「认识所有人」的构件）。
- **禁止**：反向依赖——任何构件都不许依赖 `actor-app`（`ModuleBoundaryTest` 守）。
- **装配白名单**：`app/wiring/**` 之外不允许出现 `shared.port` 的实现；白名单常量与代码必须同步。
- **出口**：`spring-boot-maven-plugin` repackage 只在本构件启用。

## 测试与验收

```powershell
# 装配冒烟（改配置/装配必跑）
mvn -o -B -ntp -f backend/pom.xml -pl actor-app -am test -Dtest=ApplicationContextSmokeTest "-Dsurefire.failIfNoSpecifiedTests=false"

# 全量守卫
mvn -o -B -ntp -f backend/pom.xml -pl actor-app -am test

# 契约快照（改了 Controller/端口签名才需要更新）
mvn -o -B -ntp -f backend/pom.xml -pl actor-app -am test "-Dopenapi.update=true"
```

- `ApplicationContextSmokeTest`：全量装配 + 随机端口 + 临时数据目录；**唯一的上下文级网**。
- `OpenApiSpecExportTest`：与 `backend/architecture/contracts/openapi.yaml` 逐字节比对，改了接口必须重新生成并提交 diff。
- `MappingsSnapshotTest`：`/actuator/mappings` 端点快照，防止「悄悄多/少一个端点」。
- `VersionConsistencyTest`：POM 版本与代码内版本串一致。
- 收工门：全量 `mvn test` 绿（`BUILD SUCCESS` 为准，不看退出码）。

## 修改本模块的固定动作

1. **加装配**：优先放进对应 `app/wiring/<域>/`；若必须放根，同步更新 `ModuleBoundaryTest` 白名单。
2. **改配置**：改完立刻跑 `ApplicationContextSmokeTest`；`routing`/`thinking`/`world*`/`gateway-concurrency` 段各有专属校验测试要同步。
3. **加全局设施**：先问「这是不是某个模块的职责」——全局异常、SPA 回退、静态资源才属于这里。
4. **改接口**：重新生成 OpenAPI 契约（`-Dopenapi.update=true`）并提交 `backend/architecture/contracts/openapi.yaml` 的增量 diff。
5. **前端资源更新**：`npm run build` → 同步 `static` → 重建 jar。
6. 收工门：`ApplicationContextSmokeTest` + 全量 `mvn test`。

## 延伸阅读

- [`ADR-0008 组装根与端口归位`](../../docs/架构/adr/ADR-0008-R7组装根与端口归位.md)——为什么端口实现要集中到组装根
- [`docs/架构/模块边界契约.md`](../../docs/架构/模块边界契约.md)——边界与测试纪律
- [`backend/architecture/port-catalog.md`](../architecture/port-catalog.md)——装配白名单所对应的端口台账
- [`AGENTS.md`](../../AGENTS.md)——§8.4 测试与验收纪律（配置改动必须跑冒烟）

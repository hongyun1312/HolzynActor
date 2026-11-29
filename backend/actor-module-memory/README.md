# actor-module-memory

> **引擎归属**：**角色引擎（CE）**｜**模块性质**：**官方模块（Official，随主仓发布并受架构守卫约束）**｜**模块 id**：`memory`（启动序 80）
> **版本**：`1.1.4-beta.1`（随父 POM `holzyn-actor-parent`）｜**构件**：`actor-module-memory`｜**包根**：`com.holzyn.actor.domain.memory`
> **规模**：主源码 41（service 15 · entity 6 · plugin 6 · repository 6 · vo 5 · common 2 · 装配 1）· 对外端口 4 · 表主 6 · 测试 21 类 / 256 例
> **状态**：稳定（Stable）｜**核对日期**：2026-11-22

角色的**记忆**。世界跑得越久，角色见过的事越多；记忆决定一个角色记得什么、忘掉什么、什么时候想起什么。它也是「换实现、其他模块零改动」的第一个试点：数据库落库实现与进程内演练实现二选一，靠配置切换。

## 定位

CE 的**经验层**。它不产生内容（内容来自观察、对话、世界事件），只负责**留存、分层、检索、遗忘**——并把「此刻该想起什么」整理成可直接塞进提示词的文本。

## 负责什么

| 能力域 | 关键类（举例） | 说明 |
| --- | --- | --- |
| **分层记忆** | `AgentMemoryService` · `MemoryWorkingService` · `CoreMemoryService` | 工作记忆（L1，当前挂心的事）、短期（近期见闻）、长期（L2，沉淀经历）、核心（自我认知与关键关系），以及层间升降 |
| **写入与去重** | `AgentMemoryService.recordObservation` · `MemoryDedup` | 同一件事被反复观察时不重复入库，而是更新新旧度与出现次数 |
| **检索与注入** | `MemoryQueryPortAdapter` · `MemoryInjectorService` · `MemoryInjectionRouter` | 给定情境（在哪、和谁、正在做什么）挑出该被想起的几条，整理成 prompt 段 |
| **反思与巩固** | `MemoryConsolidationService` · `MemoryBatchConsolidate` | 零散见闻归纳成更高层认识；巩固受「世界是否在运行」约束——世界静止时数据不动 |
| **蒸馏与归档** | `MemoryDistillService` · `MemoryArchiveService` · `MemoryTierMigrationRunner` | 久远记忆压成摘要、过期内容挪进归档，控制总量不无限膨胀 |
| **遗忘与模糊** | `L1FuzzificationService` · `actor_memory_fuzz_state` | 按时间与重要度让细节逐渐失真（真实回忆本来就会走样），含隔夜清洗 |
| **记忆健康** | `MemoryHealthService` · `MemoryInspectionAdapter` | 分层是否失衡、是否有僵尸条目，供运维与设置页查看 |
| **可替换实现** | `EphemeralMemoryPort` · 组装根的 DB 实现 | `MemoryPort` 的两个实现二选一，切换后其他模块零改动 |

## 不负责什么

| 能力 | 归属 | 协作方式 |
| --- | --- | --- |
| 角色档案与运行态 | `actor-module-npc` | 记忆只引用 `character_ref`，不重复定义角色 |
| 对话内容 | `actor-module-dialogue` / `actor-module-agent` | 本模块只回答「该想起什么」 |
| 世界事实与时间 | `actor-module-world` | 只读消费；世界静止时不巩固 |
| 模型调用 | `actor-infra-ai` | 一律经 `AiGateway`；提示词模板属于 `actor-module-platform` |
| 向量能力本身 | `actor-infra-ai` | 本模块只用 `EmbeddingPort` / 向量检索，不自己装配模型 |

## 关键不变量（改这里之前必须知道）

1. **唯一写入口**：四层记忆的写只允许发生在本模块；别的模块只能读（`MemoryQueryPort` / `WorkingMemoryPort`）或经 `MemoryPort` 请求写入。
2. **写记忆禁止直连实现**：新代码只认 `shared.port.MemoryPort`，不得直接注入 `AgentMemoryService`——插件化的验收是「换实现，其他模块零改动」，直连实现等于把这条判据作废。
3. **实现二选一**：`holzyn.actor.plugins.memory.implementation` 只接受 `legacy`（默认，落库）或 `ephemeral`（进程内演练）；**写错会被 `MemoryImplementationGuard` 拒绝启动**——非法值下两个实现都不装配，记忆写入会静默失效。
4. **两个实现行为必须等价**：适配器只做 1:1 直调，不加工、不吞异常；任何「顺手优化」都会让「切换前后行为一致」这条判据失效。
5. **世界静止时不动数据**：巩固/蒸馏/归档都受世界运行闸门约束（`WorldGatePort`）；否则暂停的世界会在后台越跑越热。
6. **AI 调用不得在事务内**：`consolidate` / `distill` 含 AI，必须在事务外调用（`AiCallOutsideTransactionTest` 守），结果写回落短事务。
7. **遗忘是特性不是 bug**：模糊/降层/淘汰都有配置阈值（`memory.fuzz.*` / `memory.archive.*`），调参前先看 `MemoryHealthService` 的分层数据。
8. **预算优先**：注入给 prompt 的 token 有硬预算（`memory.inject.budget-*`），超了要截断而不是挤掉别人的段。

## 对外契约（本模块提供 · 4 个）

| 端口 | 用途 |
| --- | --- |
| `MemoryPort`（P12） | 记忆域写面：记录观察、巩固、L1 清洗（两个实现二选一） |
| `MemoryQueryPort`（P116） | 记忆读面：核心块 / L2 检索 / 反思行 |
| `WorkingMemoryPort`（P118） | 工作记忆（L1 短期层）写入 |
| `MemoryInspectionPort`（P143） | 记忆自省：健康度、反思行、核心/L2/L1 报表（给 `ops` 调试台） |

**消费的契约**：`SimClock` / `WorldViewPort` / `WorldGatePort`（时间与运行态）、`NpcStatePort` / `CharacterQueryPort`（角色）、`DialoguePort`（对话沉淀来源）、`AiGateway` / `PromptCatalog` / `UsageMeter`（AI）、`EmbeddingPort`（向量）、`TraceContextPort`（追踪）、`WorldEventPublishPort`（记忆事件）。

## 数据面（本模块是唯一写入口的 6 张表）

```
记忆主体   actor_memory          （分层、重要度、新旧度、访问计数）
工作记忆   actor_memory_working
核心记忆   actor_memory_core
归档       actor_memory_archive
模糊状态   actor_memory_fuzz_state
谱系记忆   actor_memory_lineage
```

## 配置项（`holzyn.actor.memory.*` / `plugins.memory.*`）

| 前缀 | 说明 |
| --- | --- |
| `holzyn.actor.plugins.memory.implementation` | `legacy`（落库，默认）/ `ephemeral`（进程内演练） |
| `holzyn.actor.memory.enabled` · `budget` · `top-k` · `retrieval-top-k` | 总开关、注入预算、检索条数 |
| `holzyn.actor.memory.inject.*` | 各层注入预算与打分权重（episodic/reflection/semantic × imp/rec/rel） |
| `holzyn.actor.memory.router.*` | 注入路由：档位、预算、各档 L1/L2 条数、模糊阈值 |
| `holzyn.actor.memory.working.*` | 工作记忆：TTL、去重、提升阈值、维护间隔 |
| `holzyn.actor.memory.core.*` | 核心记忆：块数/字符上限、基线生成、自编辑 |
| `holzyn.actor.memory.consolidation.*` | 巩固：批量间隔、合并阈值 |
| `holzyn.actor.memory.distill.*` | 蒸馏：阈值、最小压缩比、prompt 版本 |
| `holzyn.actor.memory.archive.*` | 归档：陈旧阈值、降层、淘汰、单世上限 |
| `holzyn.actor.memory.fuzz.*` | 模糊：基础速率、增长/阻尼、最大噪声、隔夜清洗 |
| `holzyn.actor.memory.gate.*` / `extract-gate.*` | 写入闸门与抽取审核（AI 复核阈值） |

## 依赖与边界

- **允许依赖**：`actor-shared`、`actor-support`（`JsonColumnConverter`）+ data-jpa / autoconfigure / tx / lombok。
- **禁止**：任何其它业务构件、`actor-infra-ai`、`actor-app`；`MemoryPort` 的 DB 实现由组装根接线，本模块只提供 `EphemeralMemoryPort`。
- **星型拓扑**：`ModuleBoundaryTest`；本模块无 `api/`（没有 HTTP 面，调试读取走 `ops`）。
- **事务边界**：端口实现不开事务；含 AI 的巩固/蒸馏方法无 `@Transactional`。

## 目录与分层

```
backend/actor-module-memory/src/main/java/com/holzyn/actor/domain/memory/
├── service/     15  记忆主服务、工作/核心、巩固、蒸馏、归档、模糊、注入、路由、健康、向量
├── entity/       6  actor_memory / _working / _core / _archive / _fuzz_state / _lineage
├── repository/   6  对应仓储
├── plugin/       6  MemoryPort(ephemeral) + MemoryQuery / WorkingMemory / MemoryInspection 适配器
├── vo/           5  注入结果、健康度、报表行
├── common/       2  构件内共用（实现选择、常量）
└── module/       1  MemoryModuleDeclaration（@ActorModule id=memory, order=80）
```

## 测试与验收

```powershell
mvn -o -B -ntp -f backend/pom.xml -pl actor-module-memory -am test
```

- **契约与实现切换**：`MemoryContractTest`、`EphemeralMemoryPortTest`、`MemoryImplementationGuardTest`（在 `actor-app`）。
- **分层与注入**：`MemoryWorkingServiceTest`、`CoreMemoryServiceTest`、`MemoryInjectorServiceTest`、`MemoryInjectionRouterTest`、`MemoryAttentionWeightingTest`、`MemoryBatchConsolidateTest`。
- **巩固/蒸馏/归档/模糊**：`MemoryConsolidationServiceTest`、`MemoryDistillServiceTest`、`MemoryArchiveServiceTest`、`L1FuzzificationServiceTest`、`MemoryTierMigrationRunnerTest`。
- **抽取与解析**：`MemoryExtractParseTest`、`MemoryExtractParseM1Test`、`MemoryExtractReviewParseTest`、`CoreMemoryUpdateParseTest`。
- **健康与事件**：`MemoryHealthServiceTest`、`MemoryRecordedEventTest`、`MemoryVectorServiceTest`、`AgentMemoryServiceStaticsTest`。
- 全量守卫：`TableOwnershipTest`、`AiCallOutsideTransactionTest`、`ModuleBoundaryTest`。

## 修改本模块的固定动作

1. **改写入口径** → 只改 `MemoryPort` 实现内部；契约签名不动，其他模块零改动是验收判据。
2. **切实现** → 改 `holzyn.actor.plugins.memory.implementation`，跑 `MemoryContractTest` 证明两实现行为一致；非法值会被守卫拒绝启动（这是故意的）。
3. **改检索/注入** → 同步 `memory.inject.*` / `router.*` 配置与 `MemoryInjectorServiceTest`；token 预算不能靠挤别人。
4. **加记忆类型** → 先改 `shared` 里的类型枚举/常量（若属跨模块概念），再改分层与打分权重。
5. **改巩固/蒸馏** → 必须在 `WorldGatePort` 之后、事务之外；落库短事务。
6. 收工门：本构件测试 + 全量 `mvn test`（改了实现选择/装配时加 `ApplicationContextSmokeTest`）。

## 延伸阅读

- [`docs/架构/概念注册表.md`](../../docs/架构/概念注册表.md)——「记忆分层 / 核心记忆 / 巩固 / 遗忘」的权威归属
- [`backend/architecture/port-catalog.md`](../architecture/port-catalog.md)——P12 / P116 / P118 / P143
- [`backend/architecture/table-owners.yaml`](../architecture/table-owners.yaml)——6 张记忆表的归属
- [`docs/设计文档/HolzynActor_世界引擎与角色引擎_边界设计与开发路线图_V1.0.md`](../../docs/设计文档/HolzynActor_世界引擎与角色引擎_边界设计与开发路线图_V1.0.md)——memory 归 CE 的裁定

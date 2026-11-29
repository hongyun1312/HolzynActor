# actor-module-growth

> **引擎归属**：**角色引擎（CE）**｜**模块性质**：**官方模块（Official，随主仓发布并受架构守卫约束）**｜**模块 id**：`growth`（启动序 70）
> **版本**：`1.1.4-beta.1`（随父 POM `holzyn-actor-parent`）｜**构件**：`actor-module-growth`｜**包根**：`com.holzyn.actor.domain.growth`
> **规模**：主源码 114（persona 16 · space 16 · romance 14 · mask 10 · stage 10 · genetic 9 · plugin 8 · evolution 7 · lineage 7 · 其它 17）· 对外端口 8 · 表主 10 · Controller 1 · 测试 25 类 / 162 例
> **状态**：稳定（Stable）｜**核对日期**：2026-11-22

角色的**生命历程**：「这个人怎么长成现在这样、会和谁成家、会不会有孩子、老了以后变成什么样」——一切随时间单向推进、且**不可逆**的东西都在这里。角色的当下状态不在这里，那是 `actor-module-npc`。

## 定位

CE 的**时间性人格层**。它管三件事：人格（会变）、阶段（会过）、关系后果（会结出婚育与谱系）。所有变更都要有「为什么变」的证据，且必须可回到某个世界时刻。

## 负责什么

| 能力域 | 关键类（举例） | 说明 |
| --- | --- | --- |
| **人格** | `PersonaRevisionService` · `PersonaPortAdapter` | OCEAN 五维 + 价值观 + 人格档案版本史；偏移评估与写回（含防抖与截断） |
| **阶段** | `GrowthGateService` · `GrowthStage` · `GrowthCompliancePortAdapter` | 婴幼儿/少年/成年/老年/死亡五阶段的判定、跨越叙事、死亡叙事；阶段合规护栏 |
| **婚育** | `romance/*` | 心动、求婚、婚礼、怀孕、分娩、新生儿人格种子、寡妇/鳏夫回填 |
| **谱系** | `LineageService` · `FamilyGraphPlanner` · `ProfileCompletionService` · `GrowthLineagePortAdapter` | 家族树、亲缘关系生成、家族起源、人物档案补齐 |
| **遗传** | `MendelianRecombinator` · `EpigeneticModifier` · `ActorGrowthGenome*` | 基因组、性状表达、后代生成 |
| **面具** | `MaskService` · `ProgrammaticMaskBreachDetector` | 人格面具的持有/破损/固化与情境切换检测 |
| **可发生空间** | `GrowthSpaceService` · `SpaceDecisionCandidates` · `SpacePreconditionEvaluator` · `GrowthSpacePortAdapter` | 成长空间（社会空间：茶馆、田埂）的生成、前置条件、触发判定与选择 |
| **演化** | `evolution/*` · `PersonalityShiftEventSubscriber` · `AccidentJudge` | 周期性评估、事故判定、偏移证据收集 |
| **注意力** | `CognitiveAttentionService` · `AttentionPortAdapter` | 认知注意力档位（focus / ambient / dormant）——决定记忆与上下文配额 |
| **LOD** | `BrainTierService` | 脑力档位（远处角色降级调度） |
| **生命周期调度** | `GrowthLifecyclePortAdapter` | 世界引擎的 6 个维护动作收敛到本模块（P123） |
| **指标与调试** | `GrowthMetricsService` · `GrowthDebugController` · `GrowthDebugPortAdapter` | 成长指标与调试触发 |

## 不负责什么

| 能力 | 归属 | 协作方式 |
| --- | --- | --- |
| 当下状态（需求、情绪、位置、当前行动） | `actor-module-npc` | 经 `NpcStatePort` / `CharacterQueryPort` 读快照 |
| 记忆落库与检索 | `actor-module-memory` | 经 `MemoryPort` 写入、`MemoryQueryPort` / `WorkingMemoryPort` 读取 |
| 决策与叙事生成 | `actor-module-agent` | 本模块只提供「该不该变、变成什么」的判定输入 |
| 关系行与目标行的写面 | `actor-module-npc` | 经 `CharacterEdgePort`（P111）/ `CharacterGoalPort`（P112） |
| 位置权威（生于何处、住在哪里） | `actor-module-map` | 本模块的「可发生空间」是**社会空间**，不是坐标 |
| 判定闸门与护栏 | `actor-module-decision` | 经 `DecisionGatePort` |
| 世界时间与事实 | `actor-module-world` | 经 `SimClock` / `WorldViewPort`，不自己算时间 |

## 关键不变量（改这里之前必须知道）

1. **写面先查后改**：端口写面动词一律「按 id 重查再改」。测试只桩列表查询就会静默 no-op——服务不抛异常、日志正常、计数也对，只有状态没变（这类假绿比编译错误贵得多）。
2. **读面不过滤软删**：`profileOf(id)` 按主键取行，与 `profilesOfWorld`（带 `deleted=0`）口径不同；调用方必须自己拦。
3. **模板场景码是模板资产的名字**：`PromptCatalog.CODE_*` 放在契约里，调用方不许硬编码字符串（拼错会静默落默认模板）。
4. **`AiCallContext` 不能搬进 `actor-shared`**：它的 sink 是 `Consumer<AiCallTrace>`，而 `AiCallTrace` 依赖 JPA 实体；调用方一律改用 `TraceContextPort.traceAiCall(...)`。
5. **不可逆变更必须有证据**：阶段跨越、面具固化、人格大偏移都要落一行「为什么」；没有证据的变更在复盘中无法解释。
6. **演化必须幂等**：同一游戏日重复评估不得重复写偏移（按事件/日期去重）。
7. **注意力档位影响配额，不影响事实**：dormant 只降低注入与召回，不改变角色状态。

## 对外契约（本模块提供 · 8 个）

| 端口 | 用途 |
| --- | --- |
| `PersonaPort`（P06） | 人格档案读写：ability / 短位元读面 / `applySelfEfficacy` |
| `GrowthRuntimePort`（P97） | 成长域运行期开关投影 |
| `GrowthLifecyclePort`（P123） | 生命周期调度：世界引擎的 6 个维护动作 |
| `GrowthCompliancePort`（P122） | 阶段/空间/知识边界三条护栏 + 面具读面 + 拦截计数 + `stageInfo` |
| `GrowthSpacePort`（P121） | 「此刻可发生空间」的维护与渲染 |
| `GrowthLineagePort`（P96） | 谱系边读面 |
| `AttentionPort` | 认知注意力档位（记忆/上下文配额） |
| `GrowthDebugPort`（P109） | 调试触发（只读/受控写） |

**消费的契约**：`NpcStatePort` / `CharacterQueryPort` / `CharacterEdgePort` / `CharacterGoalPort`（角色）、`MemoryPort` / `MemoryQueryPort` / `WorkingMemoryPort`（记忆）、`DecisionGatePort`（判定）、`CharacterRelationPort` / `AgentRelationPort`（关系增量）、`WorldEventPublishPort` / `SimClock` / `WorldViewPort`（世界）、`PromptCatalog` / `UsageMeter`（平台）、`AiGateway`（AI）、`SpaceDecisionPort`（空间决策能力，实现住在组装根）、`TraceContextPort`。

## HTTP 面（1 个 Controller）

| 路径前缀 | 内容 |
| --- | --- |
| `/api/debug/growth` | 成长调试台（35 端点：人格偏移、阶段门控、婚育、谱系、面具、空间触发、注意力） |

## 数据面（本模块是唯一写入口的 10 张表）

```
人格与画像   actor_profile_revision · actor_growth_mask · actor_growth_milestone
阶段         actor_growth_stage_gate · actor_growth_stage_constraint
遗传与谱系   actor_growth_genome · actor_growth_lineage
演化         actor_growth_shift_log
空间         actor_growth_space · actor_growth_space_log
```

## 配置项（`holzyn.actor.growth.*` / `social-gathering.*`）

| 键 | 说明 |
| --- | --- |
| `holzyn.actor.growth.*` | 阶段阈值、婚育概率、遗传参数、演化周期、LOD 档位 |
| `holzyn.actor.growth.persona.dim-batch` | 人格维度评估批大小（AI 调用批量） |
| `holzyn.actor.growth.shift.*` | 人格偏移：重大事件重要性阈值、节流窗口（游戏分钟） |
| `holzyn.actor.social-gathering.*` | 社交聚集：开关、权重、候选上限、深夜段、中心关键词 |

## 依赖与边界

- **允许依赖**：`actor-shared`、`actor-support` + data-jpa / webmvc / json / tx / lombok。
- **禁止**：任何其它业务构件、`actor-infra-ai`（AI 只走 `AiGateway`）、`actor-app`。
- **星型拓扑**：与其它插件只经 `shared.port`（`ModuleBoundaryTest`）。
- **事务边界**：端口实现不开事务；含 AI 的人格评估/演化叙事无 `@Transactional`，落库走短事务。

## 目录与分层

```
backend/actor-module-growth/src/main/java/com/holzyn/actor/domain/growth/
├── persona/     16  人格：档案、版本、偏移评估、写回
├── space/       16  可发生空间：生成、前置条件、候选、选择映射、合并身份
├── romance/     14  婚育：心动、求婚、婚礼、怀孕、分娩、新生儿
├── mask/        10  面具：持有、破损、固化、情境检测
├── stage/       10  阶段：判定、门控、跨越叙事、死亡
├── genetic/      9  遗传：基因组、孟德尔重组、表观修饰
├── plugin/       8  8 个端口适配器
├── evolution/    7  演化：周期评估、事故、偏移证据
├── lineage/      7  谱系：家族树、亲缘生成、档案补齐
├── lod/          3  脑力档位
├── attention/    2  认知注意力档位
├── config/       2  成长配置
├── guard/        2  成长护栏
├── infant/       2  婴幼儿行为
├── milestone/    2  里程碑
├── api/          1  GrowthDebugController
├── legacy/       1  兼容读取（老字段）
├── metrics/      1  成长指标
└── module/       1  GrowthModuleDeclaration（@ActorModule id=growth, order=70）
```

## 测试与验收

```powershell
mvn -o -B -ntp -f backend/pom.xml -pl actor-module-growth -am test
```

- **人格**：`PersonaRevisionServiceTest`、`GrowthPropertiesTest`。
- **阶段与护栏**：`GrowthGateServiceTest`、`GrowthStageTest`、`GrowthGuardServiceTest`。
- **婚育与谱系**：`LineageServiceTest`、`FamilyGraphPlannerTest`、`ProfileCompletionServiceTest`。
- **遗传与面具**：`MendelianRecombinatorTest`、`EpigeneticModifierTest`、`MaskServiceTest`、`ProgrammaticMaskBreachDetectorTest`。
- **空间**：`GrowthSpaceMergeIdentityTest`、`GrowthSpaceParseTest`、`SpacePreconditionEvaluatorTest`、`SpaceChoiceMapperTest`、`SpaceDecisionCandidatesTest`、`SocialGatheringCandidatesTest`、`ProgrammaticSpaceFactoryTest`。
- **其它**：`InfantBehaviorServiceTest`、`BrainTierServiceTest`、`GrowthMetricsServiceTest`。
- 全量守卫：`TableOwnershipTest`、`AiCallOutsideTransactionTest`、`ModuleBoundaryTest`。

## 修改本模块的固定动作

1. **改阶段/婚育规则** → 同步 `growth.*` 配置与 `GrowthStageTest`；跨越必须可回到某个世界时刻（写证据行）。
2. **改人格写回** → 检查防抖与截断；偏移证据缺失会被复盘判为「无因变更」。
3. **加端口** → `actor-shared` 定契约 + `port-catalog.md` 登记 → `plugin/` 适配器 → `ApplicationContextSmokeTest`。
4. **改空间候选** → 走 `SpaceDecisionPort`（实现在组装根）；不要把空间决策重新内联回本模块。
5. **改注意力** → 只影响注入/召回配额，不改变角色事实；同步 `AttentionPort` 与记忆路由测试。
6. 收工门：本构件测试 + 全量 `mvn test`。

## 延伸阅读

- [`docs/架构/概念注册表.md`](../../docs/架构/概念注册表.md)——「人格 / 阶段 / 面具 / 谱系 / 成长空间」的权威归属
- [`backend/architecture/port-catalog.md`](../architecture/port-catalog.md)——P06 / P96 / P97 / P109 / P121–P123
- [`backend/architecture/table-owners.yaml`](../architecture/table-owners.yaml)——10 张成长表的归属
- [`docs/设计文档/HolzynActor_世界引擎与角色引擎_边界设计与开发路线图_V1.0.md`](../../docs/设计文档/HolzynActor_世界引擎与角色引擎_边界设计与开发路线图_V1.0.md)——growth 归 CE 的裁定

# actor-module-life-memory

> **引擎归属**：**角色引擎（CE）**｜**模块性质**：**实验构件（Experimental，随主仓编译与守卫约束）**｜**模块 id**：`memory`（启动序 80，由 `MemoryModuleDeclaration` 认领，不新增模块）
> **版本**：`1.1.4-beta.1`（随父 POM `holzyn-actor-parent`）｜**构件**：`actor-module-life-memory`｜**包根**：`com.holzyn.actor.life.memory`
> **规模**：主源码 44（service 7 · recall 10 · entity 10 · repository 10 · plugin 7）· 对外端口 5 · 表主 10 · 测试 11 类 / 52 例
> **状态**：**M1 + M1.5 已交付，默认不启用**（`legacy` 仍是默认实现）；核对日期 2026-11-23

角色的**生活记忆**：把「发生过什么」存成一段段有地点、有当事人、有情绪、有确信度的经历，并允许角色记不清、还欠着、对某人有看法。它是记忆能力的**第二套实现**，与旧 `actor-module-memory` 二选一，靠配置切换，切换后其他模块零改动。

严格说，它不是「另一个记忆模块」，而是 `memory` 模块边界内的**可替换实现**：`MemoryModuleDeclaration` 的 `basePackages` 同时认领 `com.holzyn.actor.domain.memory` 与 `com.holzyn.actor.life.memory`，运行时模块数仍是 16。

## 定位

CE 的**经验层**，与旧实现的差别不在「存得更多」，而在**存成生活**：

| 维度 | 旧实现（`legacy`） | 本实现（`life`） |
| --- | --- | --- |
| 记忆单位 | 一条条「记忆条目」 | 情节（episode）→ 时刻（moment）→ 实体线索（link） |
| 时间 | 新旧度/衰减分 | 游戏秒 + 游戏日，按世界时钟 |
| 不确定 | 有 `fuzz_level`，但注入口吻是「不得遗忘」 | 每条自带 `certainty`，渲染时换「我印象里 / 我好像记得 / 只记得有这么回事」 |
| 未完成 | 无结构 | 承诺/债务/约定/秘密/结怨，带对方与到期时刻 |
| 关系 | 关系数值在对话沉淀里改 | 有向印象（我对某人的看法）与情节绑定 |
| 自我叙事 | 核心记忆块 | `life_self` 的反思块 + 规则版日记 |
| 对话记忆 | 事件首行（通常只剩玩家那句） | 订阅 dialog 事件，按说话人逐行落双方台词 |

## 负责什么

| 能力域 | 关键类 | 说明 |
| --- | --- | --- |
| **观察写入** | `LifeMemoryWriter` | 同一场戏合并成一段情节（默认 10 游戏分窗口），逐条时刻留证；项目级观察不抽承诺/不建印象 |
| **对话写入** | `LifeDialogueListener` | 只订阅 `dialog` 世界事件，按「谁说了什么」落时刻；承诺只从本人台词抽，印象只在对玩家开口时更新 |
| **线索召回** | `LifeRecallService` · `LifeCueExtractor` · `LifeRecallScorer` | 最近 200 段情节做候选，按「实体/地点线索 + 重要度 + 新近度 + 显著度 + 未完成」线性加权取前 N |
| **第一人称渲染** | `LifeMemoryRenderer` | 四段式：此刻想起 / 还搁着的事 / 你最近的日子 / 对某人的印象；段头段尾交代记忆边界，空召回也给最短边界 |
| **未完成结构** | `LifeOpenLoopService` · `LifeOpenLoopExtractor` | 只认本人当下说出口的承诺；回顾句（「我答应过的那件事」）与自称不算；`你/您`优先于第三方名字 |
| **有向印象** | `LifeImpressionService` | 「我对某人的看法」按情节更新；寒暄提名字不留印象，避免一次闲谈覆盖多年关系 |
| **自我叙事与日记** | `LifeMemoryWriter.recordReflection` · `LifeDiaryService` | 反思写 `life_self`；睡眠动作或按日批量收束时写规则版日记（零 AI） |
| **实体字典** | `LifeEntityIndexer` | 从 `CharacterQueryPort` / `LocationQueryPort` 同步人名、地名，按游戏时限频（默认 1 游戏时）；玩家角色映射为 `player:local` |
| **可替换装配** | `LifeMemoryConfiguration` | `implementation=life` 时整组接管四个旧端口 + 新增一个信号端口；切回 `legacy` 时本构件 Bean 全部不装配 |

## 不负责什么

| 能力 | 归属 | 协作方式 |
| --- | --- | --- |
| 角色档案与运行态 | `actor-module-npc` | 只读 `CharacterQueryPort`，只引用 `npc:{id}` |
| 对话生成、会话、世界回写 | `actor-module-dialogue` / `actor-module-world` | 只通过 `MemoryWrite` 与 `WorldEventListener` 消费，不改对话逻辑 |
| 世界事件、世界时间 | `actor-module-world` | 只读 `WorldEventView` 与 `SimClock` |
| 关系数值 | 对话沉淀 / 事件写入口 | 记忆不写关系表，只写「印象」作为证据 |
| AI 调用 | `actor-infra-ai` | 本实现**零新增 AI 调用**；观察、抽取、日记、渲染全是规则 |
| 旧记忆表 | `actor-module-memory` | `life` 启用时旧表只读不写，也不回填、不迁移 |

## 关键不变量（改这里之前必须知道）

1. **换实现，其他模块零改动**：消费方只认 `shared.port.MemoryPort` / `MemoryQueryPort` / `WorkingMemoryPort` / `MemoryInspectionPort`；禁止直连 `LifeMemoryWriter` 等实现类。
2. **单一写入口**：每张 `mnd.life_*` 表只有一个领域服务写——情节/时刻/线索/工作项/状态由 `LifeMemoryWriter`，未完成由 `LifeOpenLoopService`，印象由 `LifeImpressionService`，日记由 `LifeDiaryService`，实体字典由 `LifeEntityIndexer`。
3. **端口实现不开事务**：本模块所有端口适配器与写入服务都不加 `@Transactional`，写入落在调用方事务边界内（§5.4 T2）。
4. **零 AI**：`LifeMemoryWriter`、抽取器、渲染器都不得调 `AiGateway`；日记只能是规则版。将来要 AI 润色，必须另开可关闭的增强路径，且不得进事务。
5. **`SimClock` 是时间唯一口径**：读不到时钟时退回 0 并按项目只 WARN 一次；不得自己算「真实流逝 × 速率」。
6. **默认不启用**：`legacy` 仍是默认；`life` 是显式选择。改装配条件必须同时保证旧实现路径仍通过 `ApplicationContextSmokeTest`。
7. **不迁移旧数据**：`life` 从空表开始，旧表只读。A/B 必须用重建的干净世界，否则两边基线不同。
8. **schema 由 Flyway 管理**：10 张表在 `V2010__life_memory.sql`，`ddl-auto=none`；每张表必须有 `game_second`，需要并发的表带 `row_version`，身份列统一 `*_identity_code`。

## 对外契约（本模块提供 · 5 个）

| 端口 | 用途 |
| --- | --- |
| `MemoryPort` | 记忆写面：观察、里程碑、工作项、计划、反思、睡醒日结、回合后抽取（多数入口对本实现是 no-op，写入发生在观察/事件路径） |
| `MemoryQueryPort` | 记忆读面：检索、角色/project 记忆列表、核心段、注入文本（`promptContextOf/ByRef`） |
| `WorkingMemoryPort` | 工作记忆写入与「心里正惦记」注入段 |
| `MemoryInspectionPort` | 自省：情节/时刻/未完成/印象/日记/工作项报表与人工关闭未完成 |
| `LifeMemorySignalPort`（P176） | 结构化信号：回忆唤醒、未完成数量、显著人物、确信度分布（**只有 life 实现**；`legacy` 下不装配该 Bean，消费方按可选端口注入） |

**消费的契约**：`CharacterQueryPort` / `LocationQueryPort`（实体字典）、`SimClock`（世界时间）、`WorldEventListener`（对话事件广播）、`MemoryWrite`（观察）。

## 数据面（10 张 `mnd.life_*` 表）

```
情节       mnd.life_episode      一段经历：时间、地点、参与者、重要度、显著度、确信度、来源
时刻       mnd.life_moment       情节内的逐句证据：谁说的/谁在场、原话、影响
实体字典   mnd.life_entity_ref   人名/地名/物名 → 可匹配线索（玩家固定 player:local）
线索链接   mnd.life_link         episode/moment ↔ 实体，召回按此命中
未完成     mnd.life_open_loop    承诺/债务/约定/秘密/结怨 + 对方 + 到期 + 状态
有向印象   mnd.life_impression   我对某人的看法：底色、分量、因哪段情节、是否背着
自我叙事   mnd.life_self         反思块（心里话/信念），可版本化
工作记忆   mnd.life_working      此刻惦记的事（打算/带着/刚看到）
日记       mnd.life_diary        规则版日结：当天最值得记的几段
角色状态   mnd.life_state        每角色写入进度：最后情节/时刻/日记游戏日、总数
```

## 配置项（`holzyn.actor.life-memory.*` / `plugins.memory.*`）

| 键 | 默认 | 说明 |
| --- | --- | --- |
| `holzyn.actor.plugins.memory.implementation` | `legacy` | `legacy` / `ephemeral` / `life`；非法值由 `MemoryImplementationGuard` 拒绝启动 |
| `holzyn.actor.life-memory.enabled` | `true` | 总开关；关闭后不写任何生活记忆（读面仍可读旧数据） |
| `holzyn.actor.life-memory.episode.merge-window-seconds` | `600` | 同一场戏合并窗口（游戏秒） |
| `holzyn.actor.life-memory.episode.fade-after-days` | `14` | 低重要度、从未被想起的情节淡出年龄（游戏日） |
| `holzyn.actor.life-memory.recall.budget` | `6` | 每次召回注入的情节条数 |
| `holzyn.actor.life-memory.render.max-chars` | `900` | 注入段字符预算 |
| `holzyn.actor.life-memory.entity.sync-interval-seconds` | `3600` | 实体字典同步限频（游戏秒） |

## 依赖与边界

- **允许依赖**：`actor-shared`（契约/DTO/`SimClock`/事件广播）、`actor-support`（`JsonColumnConverter`）+ autoconfigure / data-jpa / starter-json / lombok / slf4j。
- **禁止**：任何其它业务构件、`actor-infra-ai`、`actor-app`；不新增 `@ActorModule`，模块归属仍是 `memory`。
- **事件订阅**：`LifeDialogueListener` 实现的是 `shared.port.WorldEventListener`（`@MultiProvider` 广播面），不是对 `actor-module-world` 的编译依赖。
- **事务边界**：端口实现不开事务；写入与事件回调都落在调用方边界内。
- **事务/AI 守卫**：`AiCallOutsideTransactionTest`（本模块无 AI 方法）、`ModuleBoundaryTest`、`TableOwnershipTest`、`RuntimeModulesWiringTest`。

## 目录与分层

```
backend/actor-module-life-memory/src/main/java/com/holzyn/actor/life/memory/
├── entity/      10  life_episode / moment / entity_ref / link / open_loop / impression / self / working / diary / state
├── repository/  10  对应 JpaRepository（Top-N、计数、按状态/时间查询）
├── recall/      10  LifeTexts（前缀/说话人/承诺句规整）、LifeCue、LifeCueExtractor、LifeRecallScorer、
│                   LifeCertainty、LifeLexicon、LifeOpenLoopDraft/Extractor、ScoredEpisode、LifeRecallResult
├── service/      7  LifeMemoryWriter、LifeRecallService、LifeMemoryRenderer、LifeEntityIndexer、
│                   LifeOpenLoopService、LifeImpressionService、LifeDiaryService
└── plugin/       7  LifeMemoryConfiguration、LifeDialogueListener、四个旧端口适配器、信号面适配器
```

## 测试与验收

```powershell
# 本构件（含 shared/support 反应堆前置）
mvn -o -B -ntp -f backend/pom.xml -pl actor-module-life-memory -am test

# 全量收工门
mvn -o -B -ntp -f backend/pom.xml test
```

- **文本规整**：`LifeTextsTest`（运输前缀、说话人拆分、第三方转述、自述承诺去重）。
- **召回与抽取**：`LifeCueExtractorTest`、`LifeRecallScorerTest`、`LifeCertaintyTest`、`LifeLexiconTest`、`LifeOpenLoopExtractorTest`（含「回顾句不算承诺」「自然承诺也认」）。
- **写入与渲染**：`LifeMemoryRendererTest`（四段式、边界、预算、前缀不泄漏）、`LifeDiaryServiceTest`、`LifeImpressionServiceTest`、`LifeOpenLoopServiceTest`（玩家映射、自称跳过）。
- **事件订阅**：`LifeDialogueListenerTest`（只接 dialog、按参与者写、失败不外抛）。
- **端到端**：`tools/persona-eval/bootstrap.mjs` + `probe-life-memory.mjs` + `compare-life-memory.mjs`；文档见设计文档 §12.2/§12.3。
- **守卫**：`ModuleBoundaryTest`、`TableOwnershipTest`、`WorldBaselineShapeTest`、`SchemaCommentCoverageTest`、`RuntimeModulesWiringTest`、`ApplicationContextSmokeTest`（life 下单独跑一次）。

## 当前状态与已知限制

- **M1 + M1.5 已交付，默认不启用**：`legacy` 仍是默认实现，`life` 需显式配置；切回只需改配置并重启，旧表不受影响。
- **首轮 A/B（单角色）持平**：legacy 75% / life 75%，四项指标无可见差异；两边都会在被问「第一次见面」时编造具体场景。
- **编造不是记忆段能单独压住的**：清空 registry 里历史关系设定后仍复现，说明是模型「逢问必答」倾向；下一步杠杆在对话护栏或 few-shot（设计 §13.3 Q4，尚未拍板）。
- **规则抽取偏保守**：「我答应/我保证/我一定」以及「我替你送」这类自然承诺能抽；没有承诺语义的「误不了」不会开条目（宁漏不误）。
- **召回候选池 200 段**：久远且低重要度的事不会进入候选；实体字典按游戏时限频，新角色首次同步前不会被线索命中。
- **世界暂停时 `gameSecond=0`**：recency 衰减与日记日结要等推进时钟的探针；当前 A/B 未覆盖。
- **未建**：`life_fact` 矛盾并存、疤与修复、章节/归档、向量加分、AI 抽取与日记润色（M2–M5）。

## 修改本模块的固定动作

1. **改写入/召回/渲染** → 只动本构件；先跑 52 个单测，再跑全量 `mvn test`。
2. **加表/加列** → 只能加 Flyway 迁移（`V2011+`），同步 `table-owners.yaml` / `schema-owners.yaml` 与形状守卫的基线计数，并补注释（`SchemaCommentCoverageTest`）。
3. **加端口** → 先有真实调用方，再在 `actor-shared` 定义 `@FrozenApi` 并登记 `port-catalog.md`；实现放本构件 `plugin/`。
4. **改事件消费** → 只订阅 `WorldEventListener`，不得直接依赖 `actor-module-world`；失败必须 WARN 后吞掉，不能阻断对话。
5. **调抽取口径** → 先改 `LifeOpenLoopExtractorTest` 的案例（误抽比漏抽更伤），再改正则；不要在渲染层补语义。
6. **切实现/回滚** → `HOLOZYN_ACTOR_PLUGIN_MEMORY=legacy|life`（启动时生效）；A/B 必须用重建的干净世界。

## 延伸阅读

- [`docs/设计文档/HolzynActor_角色生活记忆模块_设计文档_V1.0.md`](../../docs/设计文档/HolzynActor_角色生活记忆模块_设计文档_V1.0.md)——设计、里程碑、§12.2 试跑记录、§12.3 首轮 A/B
- [`backend/architecture/port-catalog.md`](../architecture/port-catalog.md)——`MemoryPort` / `MemoryQueryPort` / `WorkingMemoryPort` / `MemoryInspectionPort` / `LifeMemorySignalPort`（P176）
- [`backend/architecture/table-owners.yaml`](../architecture/table-owners.yaml)——10 张 `mnd.life_*` 的归属
- [`backend/actor-module-memory/README.md`](../actor-module-memory/README.md)——同一模块边界下的旧实现（默认）
- [`tools/persona-eval/`](../../tools/persona-eval/)——试跑与 A/B 探针

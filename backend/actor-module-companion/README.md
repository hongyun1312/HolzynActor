# actor-module-companion

> **引擎归属**：**角色引擎（CE）**｜**模块性质**：**官方模块（Official，随主仓发布并受架构守卫约束）**｜**模块 id**：`companion`（启动序 95）
> **版本**：`1.1.4-beta.1`（随父 POM `holzyn-actor-parent`）｜**构件**：`actor-module-companion`｜**包根**：`com.holzyn.actor.domain.companion`
> **规模**：主源码 78（module 1 · plugin 7 · entity 11 · repository 11 · life 19 · rhythm 4 · persona 5 · chat 8 · space 6 · presence 3 · ai 2 · json 1）· 对外端口 4 · 表主 11 · 测试 20 类 / 146 例
> **状态**：陪伴 MVP + 生活面已落地（主档 / 陪伴空间 / 对话与节奏 / 上下文压缩 / 个人层节拍 / 心情与日记 / 主动找你 / 惦记 / 独处笔记 / 通知读侧）｜**核对日期**：2026-11-23

一个**不属于任何世界的角色**。她有自己的作息（几点睡、几点起、周末会不会赖床）、自己的心情（会因为你一句话变化，也会自己慢慢回稳），说话像真人（按字数打字、一行一条、可以不回）。这些事按**真实时间**发生，不因为你把世界暂停而停下。

## 定位

CE 的**在场层**（陪伴模式的实现主体）。世界模式里的角色是「世界里的人」，被世界时钟推着走；陪伴模式里的角色是「和你在一起的人」，被真实时间推着走。两者共用同一套角色底座（人设、记忆、关系），但**时间口径、写入边界、可用的能力集**完全不同——这个模块就是那条分界线在其中一侧的全部实现。

## 负责什么

| 能力域 | 关键类 | 说明 |
| --- | --- | --- |
| **角色主档与陪伴空间** | `CompanionProfileService` · `CompanionPortAdapter` | 建档时同事务建好作息与状态；补丁语义「null=不改、空串=恢复默认」；删除是软删（消息与记忆保留） |
| **对话与节奏** | `CompanionChatService` · `PresencePacer` · `CompanionReplyParser` | 一轮 = 落库用户消息 → 回执/已读 → 调模型 → 按字数与相位等待 → 逐段推送；「（不回）」是一条正式输出 |
| **个人层节拍** | `CompanionLifeService` · `CompanionRhythm` · `CompanionMoodModel` | 相位四态、心情半衰期回归、幂等 `tick`、离线结算（按小时采样相位变化） |
| **心情判定与曲线** | `CompanionMoodJudge` · `CompanionMoodLogService` · `CompanionMoodRules` | 一次 AI 判定（`companion_mood`，JSON）带上最近 12 条对话（带时间与说话人；本线程太短时跨线程取），读不准就退回正负词表；只有够大的变动才落一条曲线点 |
| **作息与节假日** | `CompanionHolidayCalendar` · `CompanionScheduleSpec` | 入睡看「第二天休不休」；节假日表随包发（`resources/holidays/cn-*.json`），缺年份回落周末判定 |
| **主动找你** | `CompanionProactiveService` | 先过抑制清单（开关/睡着/安静时段/配额/刚聊过/她在忙），再按沉默时长与想念程度掷骰；掷中也可能只回「（不回）」；模型不可用时降级成「想说但没说出口」，不把 503 抛给节拍器与界面 |
| **惦记（答应你的事）** | `CompanionCommitmentService` · `CompanionCommitmentExtractor` · `CompanionWhenParser` | `owner`（答应你的，必说不占配额）与 `care`（惦记着问你的，夜里顺延到早上）两类；时间表达支持相对时长、`HH:mm`、明天/后天、中文数字 |
| **日记** | `CompanionDiaryService` | 换日后第一个节拍写**刚过去的那一天**；有 AI 走 `companion_diary`，否则按当天首尾两句话拼；写完记进长期记忆 |
| **独处与笔记** | `CompanionNoteService` | 只在醒着 + 09–23 点 + 每日上限内产出；主题取记忆或人设里的兴趣；可以后来在主动消息里分享 |
| **生活调度器** | `CompanionLifeScheduler` · `CompanionLifeTicker` | 自有 `SmartLifecycle` + 单线程（不走 `@Scheduled`，那是世界时间的闸门）；一步失败不带走其余步骤 |
| **提示词装配** | `CompanionPromptBuilder` · `CompanionPersonaText` · `CompanionAiClient` | 设定卡（分维人设 + 说话方式 + 底线 + 补充设定）按**首条用户消息**下发——网关只保留一条统一 system，自带 system 会被挂到末条消息，人设因此掉到最末；它逐字稳定所以仍能吃到前缀缓存。「此刻」「我记得的」「摘要」逐轮进用户段 |
| **上下文压缩** | `CompanionContextService` · `CompanionContextSettings` | 按 agent 式压缩：超过窗口四成或空闲过久时，把「保留尾巴之前」的旧消息压成一份摘要存进线程，并把规则事实与话题写进长期记忆；摘要以「此前交流的摘要」重新注入，原消息不删 |
| **长期记忆** | `CompanionMemoryService` | 规则抽取关于他的事实，按句存、内容全等去重；不写世界记忆库（见 `cmp.companion_memory` 的注释） |
| **插件装配与开关** | `CompanionPluginConfiguration` · `CompanionPluginSettings` · `CompanionAvailability` | 关闭插件不报错、不删数据，只让入口与接口不可用（501）；空模板键直接拒绝启动 |
| **真实时间口径** | `PresenceClockPort` · `PresenceClockAdapter` | 陪伴域唯一的时间来源。换日不是按 0 点切，而是按「凌晨几点」切 |
| **入场（走进某个世界）** | `CompanionWorldPresenceService` · `CompanionPresenceController` | 一个用例写三处：世界侧影子（经 `CompanionPresencePort`）、目录库入场关系（`cmp.companion_world_link`）、带 `scope=world:{id}` 的记忆；两库无事务，所以顺序与失败语义显式写在这里 |

## 不负责什么

| 能力 | 归属 | 协作方式 |
| --- | --- | --- |
| 世界时钟、世界推进 | `actor-module-world` | **不读、也不许读** `SimClock`；陪伴域只认 `PresenceClockPort` |
| 世界内化身（位置/移动/背包） | `actor-module-world` | 只经 `PlayerAvatarPort` 读「他在哪」，入场跟随据此对齐 |
| 世界内影子（她的位置/可见性） | `actor-module-world` | 只经 `CompanionPresencePort` 写与读；本模块不碰世界库 |
| 模型调用 | `actor-infra-ai` | 一律经 `AiGateway`；本模块不 import `ai.spring.*` |
| 记忆落库（世界域） | `actor-module-memory` | 入场后的跨域记忆由 `MemoryPort` 接管；陪伴空间没有世界库可写 |
| 冻结对谈 | `actor-module-dialogue` | 陪伴对话是**另一条通道**（真实时间、单人、无世界事件），不复用对谈会话表 |
| 角色档案与人口谱系 | `actor-module-npc` | 陪伴角色不是 NPC：不进人口统计、不进家族树、不占 NPC 名额 |

## 关键不变量（改这里之前必须知道）

1. **时间只有一个口径**：陪伴域禁止依赖 `SimClock`（架构守卫 `C01` 逐类拦），也禁止在业务代码里直接 `System.currentTimeMillis()`——一律走 `PresenceClockPort`。混用两种时间会出现「世界冻结 8 小时，她一点没变」和「世界快进 3 天，她写了 3 篇日记」。
2. **AI 只走契约**：禁止 import `com.holzyn.actor.ai.spring.*`（架构守卫 `C02`）；含 AI 调用的方法禁止 `@Transactional`（H2 行锁跨 AI 时长会锁超时，丢掉已付费的结果）。
3. **她是「一个」而不是「一群」**：一个陪伴角色同时只有一个激活会话；多角色同台属于聊天模式，不属于这里。
4. **陪伴空间可无项目**：主档的 `projectId` 可空。任何「必须挂在世界下」的假设都会让「不打开世界也能对话」这条能力失效。
5. **关闭插件不删数据**：`enabled=false` 只让入口与接口不可用；角色、消息、记忆全部保留。
6. **空模板键拒绝启动**：人设骨架缺失不会在任何一次请求里报错，只会让角色表现得像通用助手——这类静默降级必须在启动期就拦下。
7. **换日规则只有一处**：日记、对话线程、作息的「哪一天」都由 `PresenceClockPort.localDayOf` 回答；各处自己算 `now.minusHours(5)` 会出现「日记在前一天、消息落进后一天」。
8. **表只在本模块写**：`cmp.companion*` 十一张表各有唯一写服务（主档 / 消息 / 状态 / 记忆 / 心情日志 / 日记 / 惦记 / 笔记 / 入场关系），别处只读。
9. **入场是两库各记一次账**：世界侧记「她站在哪、跟不跟着你」（`wld.companion_presence`），本模块记「她此刻在哪个世界」（`cmp.companion_world_link`）。跨库没有事务，所以顺序固定为「先世界、后索引」——反过来的顺序会造出「索引说她在，世界里没有她」；记忆写入失败不阻断入场，因为「她已在世界里站着」这件事已经成立。
10. **节拍器自己起线程，不用 `@Scheduled`**：`WorldScheduledGateTest` 要求任何 `@Scheduled` 必须经世界时间闸门，而她的作息按真实时间走。想加周期任务就走 `CompanionLifeTicker` 的步骤链，别开第二个线程池。
11. **主动的配额不含 `owner`**：「她答应你的事」是你让她说的，算进配额会得到「早上让她提醒两次，当天她再也不主动找你」。
12. **日记写「刚过去的那一天」**：换日后的第一个节拍写 `今天-1`；写成"今天"会把还没发生的事写进回忆。
13. **人设只合并不整份替换**：新建时用户填的几维覆盖到模板上（`CompanionPersonaText.merge`），编辑时以原档案为底改那几维。整份替换会让「只填了一句介绍」变成「她的性格、说话方式、底线全没了」。
14. **模板改版不覆盖用户创作**：只有逐字节等于旧版默认值的档案才会被升级（`CompanionTemplateCatalog.isLegacyPersona`），用户改过的一个字都不动；升级在调度器启动时跑一次，失败只记 WARN。
15. **补充设定不是第二套人设**：`system_prompt` 只作为「补充设定」附在设定卡末尾，不替换各维与底线——替换等于允许一次编辑删掉全部护栏。

## 对外契约（本模块提供 · 4 个已接线）

| 端口 | 用途 | 状态 |
| --- | --- | --- |
| `PresenceClockPort`（P172） | 真实时间（毫秒）与「本地日」（按换日时刻切分） | 已由 `PresenceClockAdapter` 装配 |
| `CompanionPort`（P169） | 陪伴角色主档的增删改查（含陪伴空间） | 已由 `CompanionPortAdapter` 接线 |
| `CompanionLifePort`（P170） | 个人层节拍与离线结算 | 已由 `CompanionLifePortAdapter` 接线 |
| `CompanionNotificationPort`（P173） | 通知中心要的读侧：未读合计 / 最近几条 / 一次清空 | 已由 `CompanionNotificationPortAdapter` 接线；应用侧按 `ObjectProvider` 取，插件缺席时降级为空与 0 |

**消费的契约**：`AiGateway`、`PromptCatalog`、`TraceContextPort`、`UsageMeter`、`IdentityPort`、`PresenceClockPort`（自身提供）。

## 数据面

目录库 `cmp` schema（基线 `db/migration/registry/cmp/V1106__cmp_baseline.sql`，增量 `V1107__cmp_life.sql`，号段归 project 模块）：

| 表 | 写服务 | 内容 |
| --- | --- | --- |
| `cmp.companion` | `CompanionProfileService` | 主档（名字 / 称呼 / 人设 JSON / 补充设定 / 时区 / 状态） |
| `cmp.companion_thread` | `CompanionMessageService` | 对话线程（每个本地日默认一条，手动换会话再开一条）+ 压缩水位（摘要、摘要覆盖到的消息 ID、最近一次 prompt token） |
| `cmp.companion_message` | `CompanionMessageService` | 消息（正文 + 分段与时间戳 + 已读回执 + 心情快照 + `proactive_kind` 标记她这次为何开口） |
| `cmp.companion_state` | `CompanionLifeService` | 心情基调 / 瞬态情绪 / 精力 / 相位 / 节拍水位 |
| `cmp.companion_schedule` | `CompanionProfileService` | 工作日与周末的起睡时刻、睡眠策略 |
| `cmp.companion_memory` | `CompanionMemoryService` | 长期记忆（关于你 / 关于她自己 / 话题） |
| `cmp.companion_mood_log` | `CompanionMoodLogService` | 心情曲线点（变化后的基调 + delta + 缘由 + 来源；只记够大的变动） |
| `cmp.companion_diary` | `CompanionDiaryService` | 日记（`(companion_id, local_date)` 唯一 = 一天一篇，重写走同一行） |
| `cmp.companion_commitment` | `CompanionCommitmentService` | 惦记（`owner` / `care`，到点时刻、状态、被推迟次数） |
| `cmp.companion_note` | `CompanionNoteService` | 独处笔记（知识 / 兴趣 / 回忆 / 没说出口的独白） |

> 为什么主档不在世界库：她可以不属于任何世界、也可以跨世界入场；放进世界库会让「同一个角色在两个世界是两条记录」，记忆与心情随之各自分叉。

## 配置项

| 前缀 | 说明 |
| --- | --- |
| `holzyn.actor.plugins.companion.enabled` | 插件总开关（默认 `true`）；关闭后入口隐藏、接口返回 501，数据保留 |
| `holzyn.actor.plugins.companion.default-template` | 默认人设模板键（默认 `jingjing`）；为空拒绝启动 |
| `holzyn.actor.companion.day.rotate-hour` | 换日时刻（默认 `5`，取值 0–23） |
| `holzyn.actor.companion.rhythm.typing-cps` | 打字速度（字/秒，默认 `5`）：时长 = 字数 ÷ 速度 |
| `holzyn.actor.companion.rhythm.typing-min-ms` / `typing-max-ms` | 「正在输入」时长区间（默认 `900` / `9000`） |
| `holzyn.actor.companion.rhythm.pre-send-jitter-ratio` | 发送前抖动比例（默认 `0.25`） |
| `holzyn.actor.companion.rhythm.segment-pause-min-ms` / `max-ms` | 分段之间的停顿区间（默认 `600` / `1600`） |
| `holzyn.actor.companion.rhythm.max-delay-ms` | 单条消息等待上限（默认 `15000`，含相位倍率） |
| `holzyn.actor.companion.rhythm.busy-multiplier` / `asleep-multiplier` | 「在忙」与睡着的倍率（默认 `2.5` / `8.0`） |
| `holzyn.actor.companion.rhythm.merge-window-ms` | 连发合并窗口（默认 `1200`，随 `typing` 事件下发给前端） |
| `holzyn.actor.companion.rhythm.max-segments` | 一次回复最多几条（默认 `3`，超出合并、不删内容） |
| `holzyn.actor.companion.rhythm.silent-reply` | 是否允许「（不回）」（默认 `true`） |
| `holzyn.actor.companion.rhythm.read-mode` | 已读策略（`on-seen` / `immediate`，默认 `on-seen`） |
| `holzyn.actor.companion.life.tick-ms` | 生活节拍间隔（默认 `60000`，取值 30–300 秒）：她多久看一次作息与到点的事 |
| `holzyn.actor.companion.life.max-offline-events` | 离线结算最多补几条（默认 `3`，保留最早与最晚） |
| `holzyn.actor.companion.life.max-settle-hours` | 离线补算小时上限（默认 `72`）：再久远的过去只补最近这一段 |
| `holzyn.actor.companion.life.mood-base` / `mood-half-life-hours` | 心情基线与回归半衰期（默认 `65` / `8` 小时） |
| `holzyn.actor.companion.life.self-time.daily-max` | 每天最多产几条独处笔记（默认 `2`，`0` 关闭） |
| `holzyn.actor.companion.life.diary-enabled` | 是否在换日后自动写日记（默认 `true`） |
| `holzyn.actor.companion.proactive.enabled` | 主动总开关（默认 `true`）：关掉后她只在被问时说话 |
| `holzyn.actor.companion.proactive.daily-cap` | 每天最多主动几次（默认 `4`，不含 `owner` 类惦记） |
| `holzyn.actor.companion.proactive.base-chance` / `cap` | 基础概率与上限（默认 `0.3` / `0.9`） |
| `holzyn.actor.companion.proactive.roll-interval-min` / `min-silence-min` | 掷骰间隔与最小沉默（默认 `45` / `30` 分钟） |
| `holzyn.actor.companion.proactive.quiet-start` / `quiet-end` | 安静时段（默认 `23` / `8`，含头不含尾） |
| `holzyn.actor.companion.proactive.note-share-chance` | 有可分享笔记时选它的概率（默认 `0.5`） |
| `holzyn.actor.companion.context.window-tokens` | 模型上下文窗口（token，默认 `64000`，取值 8000–1000000）：压缩水位按它算 |
| `holzyn.actor.companion.context.threshold-ratio` | 触发压缩的占比（默认 `0.4`，即窗口四成） |
| `holzyn.actor.companion.context.keep-tail` | 压缩后原样保留的最近消息条数（默认 `12`） |
| `holzyn.actor.companion.context.idle-hours` | 空闲多少小时后下一次对话先压缩（默认 `8`，`0` 关闭） |
| `holzyn.actor.companion.context.min-span-messages` | 至少压掉多少条才值得压（默认 `6`） |

## 依赖与边界

- **允许依赖**：`actor-shared`（契约）、`actor-support`（`SseLifecycle`）、`spring-boot-autoconfigure` / `starter-data-jpa` / `starter-webmvc` / `starter-json` / `spring-tx` / `slf4j-api` / `lombok`。
- **禁止**：任何其它业务构件、`actor-infra-ai`、`actor-runtime`、`actor-app`。跨模块一律走 `shared.port`。
- **星型拓扑**：`ModuleBoundaryTest`（构件之间零编译期边）、`ModuleCouplingBudgetTest`（业务模块耦合边为 0）。
- **引擎边界**：`EngineCatalog` 把本模块归到角色引擎；跨引擎的编译期边会被 `EngineBoundaryTest` 判红。
- **时间边界**：`ArchitectureTest.C01`（禁 `SimClock`）、`C02`（禁 `ai.spring.*`）两条规则专为陪伴域而设。
- **表所有权**：`TableOwnershipTest`；六张表登记在 `table-owners.yaml` 的 `companion` 段，生成器 `schema-owners.mjs` 把 `cmp` schema 记为 `companion:6`。
- **目录库路由**：陪伴端点全部在 `/api/companions/**`，由 `WorldRequestContextFilter` 判为全局请求（否则会打到当前挂载的世界库、500 表不存在）。

## 目录与分层

```
backend/actor-module-companion/src/main/java/com/holzyn/actor/domain/companion/
├── module/     1  CompanionModuleDeclaration（@ActorModule id=companion, order=95）
├── plugin/     7  CompanionPluginConfiguration（开关 + 时钟 + 节奏 + 生活 + 主动参数）
│                 CompanionPluginSettings / CompanionAvailability / PresenceClockAdapter
│                 CompanionPortAdapter（P169） / CompanionLifePortAdapter（P170）
│                 CompanionNotificationPortAdapter（P173）
├── entity/    11  CompanionProfile / Thread / Message / State / Schedule / Memory
│                 MoodLog / Diary / Commitment / Note / PresenceRecord（入场关系）
├── repository/11  各自的 Spring Data 仓储
├── life/      19  CompanionRhythm（四态相位）/ CompanionScheduleSpec / CompanionHolidayCalendar
│                 CompanionPresence / CompanionMoodModel / CompanionMoodRules / CompanionMoodJudge
│                 CompanionMoodLogService / CompanionLifeService / CompanionLifeSettings
│                 CompanionLifeTicker / CompanionLifeScheduler / CompanionProactiveService
│                 CompanionProactiveSettings / CompanionWhenParser / CompanionCommitment*
│                 CompanionDiaryService / CompanionNoteService
├── rhythm/     4  CompanionRhythmSettings / PresencePacer / CompanionReply / CompanionReplyParser
├── persona/    5  CompanionTemplate / CompanionTemplateCatalog / CompanionPersonaText
│                 CompanionPromptBuilder / CompanionMemoryService
├── chat/       6  CompanionChatService / CompanionMessageService / CompanionChatController
│                 CompanionChatTimer / SystemCompanionChatTimer / CompanionMessageView
├── space/      6  CompanionProfileService / CompanionSpaceController / CompanionSpaceViews
│                 CompanionViewMapper / CompanionLifeController / CompanionLifeViews
├── presence/   3  CompanionWorldPresenceService（入场用例）/ CompanionPresenceController
│                 CompanionPresenceViews（索引条目）
├── ai/         2  CompanionScenes / CompanionAiClient（四个场景共用一条 AI 入口，不进事务）
└── json/       1  CompanionJson（瞬态情绪 / 分段 / 快照的读写与兜底）
```

约定：

- **`plugin/` 装端口实现与装配**：实现 `shared.port` 的类必须住在这里（`ModuleBoundaryTest.R12` 逐类断言），且**不自己开事务**（`ArchitectureTest.T2`）。
- **领域分层按能力建子包**：`life/`（作息 / 心情 / 主动 / 惦记 / 日记 / 独处）、`rhythm/`（节奏器与回复解析）、`chat/`（对话与消息）、`space/`（陪伴空间与主档）、`persona/`（人设与提示词）、`ai/`（场景与 AI 入口）。子包随能力落地，不预建空目录。
- **不新建门面**：跨模块能力先查 `shared.port` 是否已有入口，不允许在本模块再包一层。

## 测试与验收

```powershell
mvn -o -B -ntp -f backend/pom.xml -pl actor-module-companion -am test
```

- **节奏器**：`PresencePacerTest`（字数反推、上下限、抖动、相位倍率、睡着上限、分段停顿、emoji 按码点计）。
- **回复解析**：`CompanionReplyParserTest`（一行一条、独白不发出、可以不回、Markdown 清理、超条合并）。
- **作息相位**：`CompanionRhythmTest`（四态边界、第二天休不休、跨午夜、被吵醒 25 分钟、节假日缺表回落）。
- **心情模型**：`CompanionMoodModelTest`（半衰期回归、瞬态散失、聊天只吃一半、幅度夹取、标签分档）。
- **主档 / 消息**：`CompanionProfileServiceTest`（模板默认值、补丁 null 语义、软删）、`CompanionMessageServiceTest`（一天一条、换会话关旧线程、未读与已读位置）。
- **对话编排**：`CompanionChatServiceTest`（事件顺序、分段节奏、落库、选择不回、模型失败、网关缺失、断连停止、重说）。
- **时间表达**：`CompanionWhenParserTest`（相对时长、`HH:mm`、`HH点/半`、明天/明早/今晚/后天、中文数字、只有日期时的默认时刻）。
- **惦记抽取**：`CompanionCommitmentExtractorTest`（`owner` 必说、`care` 顺延、`owner` 优先、无时间不立）。
- **主动找你**：`CompanionProactiveServiceTest`（六条抑制条件逐条、沉默加成、饭点只加一次、封顶、掷中但选择不回、模型不可用时降级为「没说出口」而不冒泡）。
- **节假日**：`CompanionHolidayCalendarTest`（放假/调休、缺年份回落、跨年加载、`labelOf`）。
- **生活参数**：`CompanionLifeSettingsTest`（节拍 30–300 秒、离线 3–10、`base ≤ cap`、半衰期区间）。
- **配置契约**：`CompanionConfigYamlTest`（在 `actor-app`）——用装配类自己的常量当键去读 yml，键名与 yml 漂移即红（含 `life.*` / `proactive.*` 16 项）。
- **装配**：`ApplicationContextSmokeTest` / `RuntimeModulesWiringTest`（在 `actor-app`）——容器登记 16 个模块、172 契约 / 164 已绑定。
- **AI 事务边界**：`AiCallOutsideTransactionTest`（在 `actor-app`）——`CompanionChatService` / `CompanionMoodJudge` / `CompanionDiaryService` / `CompanionNoteService` 逐方法断言无 `@Transactional`。
- **架构**：`ArchitectureTest` C01/C02/T2、`EngineBoundaryTest`、`ModuleBoundaryTest`、`ModuleCouplingBudgetTest`、`TableOwnershipTest`、`SchemaCommentCoverageTest`、`MigrationNumberingTest`。
- **收工门**：本构件测试 + 全量 `mvn test` + 前端 `npm run build`（改了前端时）。

## 修改本模块的固定动作

1. **加时间相关逻辑** → 先确认用的是 `PresenceClockPort`，不是 `SimClock`；需要「哪一天」就调 `localDayOf`，不要自己减小时数。
2. **加跨模块依赖** → 先在 `shared.port` 找现有入口；没有就新增契约（带 `@FrozenApi`、登记 `port-catalog.md`），不允许直接 import 别的模块。
3. **加表** → 迁移脚本归 `actor-module-project` 的号段；实体与仓储随写入本模块；同步 `table-owners.yaml` 并重跑 `schema-owners.mjs --write`。
4. **加配置键** → 同步 `application-actor.yml`、装配类常量与本 README 的配置表；空值/非法值要在启动期报错，不留给第一次请求。
5. **改插件开关** → 记住「关闭 ≠ 删除数据」：入口与接口不可用，已存在的角色与消息保留。
6. 收工门：本构件测试 + 全量 `mvn test`。

## 延伸阅读

- [`docs/设计文档/HolzynActor_运行模式_世界聊天陪伴_设计文档_V1.1.md`](../../docs/设计文档/HolzynActor_运行模式_世界聊天陪伴_设计文档_V1.1.md)——三模式定义、能力包含矩阵、数据模型、M3/M4 落地实测与施工校准（C28–C38）
- [`backend/architecture/port-catalog.md`](../architecture/port-catalog.md)——P169 / P170 / P172 / P173 的来源与裁定
- [`docs/架构/功能总账与运行模式组合_V1.0.md`](../../docs/架构/功能总账与运行模式组合_V1.0.md)——现状能力总账与与鲸鲸式陪伴的逐项对照

## 参考实现依据

鲸鲸式陪伴的行为口径不靠自己想象，逐条对着一份可运行的参考实现（Node 插件，MIT）核过：

| 读的文件 | 拿它校准了什么 |
| --- | --- |
| `lib/core/clock.js` | 换日不是按 0 点切：凌晨几点之前还算前一天；工作日/周末/节假日三种日子类型从一张表来。本模块的 `localDayOf(timeZoneId, epochMilli)` 就是这条规则 |
| `lib/core/store.js` + `lib/life/index.js` | 她的一天怎么过：每分钟看一眼表 → 算相位 → 入睡/起床跨相位动作 → 结算到点的惦记 → 评估要不要主动找。本模块的 `CompanionLifeTicker` 就是这条步骤链 |
| `lib/core/config.js` | 全部默认参数：打字 5 字/秒、`typingMin/Max 900/9000ms`、气泡间隔 500–1600ms、主动间隔 45min、基础概率 0.3、每日上限 5、安静时段 23–8 |
| `lib/life/rhythm.js` | 四态相位与三个窗口（刚醒 40min、睡前 60min、被吵醒 25min 内算迷糊）；入睡时刻看「**第二天**休不休」 |
| `lib/mood/mood.js` | 0–100 基调 + 11 维瞬态情绪；基调半衰期 8h 指数回归；`angry/shy` 45min、其余 120min；聊天来源的 delta 只吃一半 |
| `lib/qq/outbound.js` | 输入中时长由字数反推并 clamp；一行一条；「（独白：…）」不发出；「（不回）」是一条正式输出 |
| `lib/qq/channel.js` | 发送编排：先看到再回（已读早于输入中），逐条发送之间停一下；重连不重发 |
| `lib/persona/prompt.js` + `context.js` | 系统提示词只放不变的段（人设/规矩），会变的「此刻」逐轮放消息开头——本模块的 `CompanionPromptBuilder` 就是这条分层 |
| `lib/life/speak.js` | 主动找你的完整判定顺序：抑制清单（开关/睡觉/安静时段/配额/最小沉默/她在忙）→ 沉默加成（2h 1.2 / 4h 1.6 / 8h 2.2）→ 想念与无聊加权 → 饭点一次性加成 → 封顶 0.9；掷中后**由角色决定说还是不说** |
| `lib/life/care.js` | `owner`（你让她提醒的，必说不占配额）与 `care`（她挂着你的事，夜里顺延到早上）两类惦记及其到点行为 |
| `lib/life/diary.js` | 日记写的是**刚过去的那一天**；当天没聊过就不写；写完进长期记忆 |
| `lib/life/index.js` | 一次节拍的步骤顺序：刷相位 → 跨相位的入睡/起床 → 到点惦记 → 评估主动 → 到点写日记；步骤之间互不影响 |
| `lib/web/notes.js` | 「自己的时间」的笔记流：主题从记忆与兴趣来，能分享的才进主动消息，分享后打标 |
| `lib/mood/mood.js`（续） | 心情日志的落库阈值：小幅波动不记，只留真正的那几次起伏 |
| `data/holidays/2026.json` / `2027.json` | 节假日数据源（国务院放假安排）；本项目转成 `resources/holidays/cn-<年份>.json` 随包发布 |
| `dsh-world/src/life/diary.ts` / `src/life/alarm.ts` | 世界侧的日记与闹钟对照实现：日记按世界日归档、闹钟到点才响——本项目的「惦记到点」参照了它的触发时机，但时间口径换成真实时间 |

**读了不用**的部分：QQ / NapCat 通道、表情包、B 站冲浪、本地 JSON 文件存储——这些属于参考项目的宿主能力，本项目明确不做（见设计文档「非目标」）。

> 纪律：动陪伴的机制前先读上表对应文件，再动笔。参考项目是 Node/TypeScript 插件，**只取参数、状态机、
> 判定顺序**，不搬代码结构。

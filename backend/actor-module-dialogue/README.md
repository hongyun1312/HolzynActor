# actor-module-dialogue

> **引擎归属**：**角色引擎（CE）**｜**模块性质**：**官方模块（Official，随主仓发布并受架构守卫约束）**｜**模块 id**：`dialogue`（启动序 90）
> **版本**：`1.1.4-beta.1`（随父 POM `holzyn-actor-parent`）｜**构件**：`actor-module-dialogue`｜**包根**：`com.holzyn.actor.domain.dialogue`（含 `conversation`）
> **规模**：主源码 63（dialogue 40 · conversation 9 · plugin 3 · api 3 · 装配 1 · 其它 7）· 对外端口 3 · 表主 10 · Controller 4 · 测试 15 类 / 170 例
> **状态**：稳定（Stable）｜**核对日期**：2026-11-22

角色**说话这件事的容器**：谁和谁在哪个会话里说了什么、群聊里有谁、玩家在这个世界里的身份是什么——「对话发生过的痕迹」归它管；至于话说得漂不漂亮，那是 `actor-module-agent` 的事。

## 定位

CE 的**会话与表达留痕层**。本模块有**两代对话数据**，二者并存、各有一组契约：

| 代次 | 表 | 契约 | 认人方式 | 主要形态 |
| --- | --- | --- | --- | --- |
| **新对谈** | `actor_talk_*`（6 张） | `DialoguePort`（P54） | `character_ref` | 玩家 ↔ 单角色一对一、群聊 |
| **旧对话** | `actor_dialogue` / `_message` / `_member`（3 张）+ `actor_dialogue_config` | `ConversationPort`（P125） | `character_id` | 无玩家承载的「地点 NPC 内群」等 |

两代并存是事实，不是设计目标：新增功能一律走新对谈；旧对话只维护「读写面 + 配置」，不再加表。

## 负责什么

| 能力域 | 关键类（举例） | 说明 |
| --- | --- | --- |
| **新对谈** | `DialogueSessionService` · `DialogueMessageService` · `DialoguePortAdapter` | 会话创建/冻结、消息落库、按 `character_ref` 认人 |
| **旧对话** | `ConversationService` · `ConversationPortAdapter` | 会话/消息/成员三表读写，含流式消息两段式落库 |
| **群聊** | `DialogueGroupService` · `DialogueGroupChatService` | 群成员（present/manual）、群轮编排、群问候 |
| **上下文拼装** | `ConversationContextService` · `DialogueContextAssembler` · `PromptContextPortAdapter` | 记忆 + RAG 知识 + 人群环境三段拼成 prompt 文本（**逻辑只有一份**） |
| **世界书 / 玩家档案** | `DialogueWorldbookService` · `PlayerProfileService` | 关键词触发的世界书、玩家身份与对角色关系 |
| **摘要与沉淀** | `DialogueSummaryService` · `DialogueConsolidationService` | 滚动窗口摘要、对话沉淀（写关系增量 + 角色记忆 + 会话版本） |
| **冻结快照** | `DialogueFreezeService` | 世界暂停时的在场/关系快照，保证恢复后一致 |
| **会话 CRUD 门面** | `ConversationCrudController` | 建/改场景/详情/列表/消息/删除 |

## 不负责什么

| 能力 | 归属 | 协作方式 |
| --- | --- | --- |
| 台词生成（说什么、什么语气） | `actor-module-agent` | 本模块只提供会话、上下文与落库入口 |
| 生成式端点（send / stream / live-stream / world-event） | `actor-module-agent` | 它们驱动 Agent 生成，因此归 agent |
| 记忆的存取与分层 | `actor-module-memory` | 对话沉淀后经 `MemoryPort` 写入，怎么分层不归本模块 |
| 人格与面具 | `actor-module-growth` | 说话方式受人格影响，人格不属于这里 |
| 世界事实 | `actor-module-world` | 对话里提到的事实是否成立由 WE 裁定（`WorldDialogPort` 回写） |
| 空间/坐标 | `actor-module-map` | 群聊的「所在地点」只是引用，不是坐标权威 |

## 关键不变量（改这里之前必须知道）

1. **两代数据不混写**：`actor_talk_*` 与 `actor_dialogue*` 是两套表、两套契约；新功能只加新对谈，旧对话只维护不加表。
2. **`PromptContextPort` 只服务 prompt 拼装**：它不碰任何对话表，第二个消费者是冻结快照；不要把它扩展成「万能上下文口」。
3. **摘要/沉淀含 AI，不得 `@Transactional`**：`DialogueSummaryService.maybeSummarize`、`DialogueConsolidationService.preview` 无事务（`AiCallOutsideTransactionTest` 守）；写回走 `DialogueSessionService.update*` / `PlayerProfileService` 的短事务。
4. **`preview` 只读**：沉淀预览不落库、不惰性创建关系行——「确认前零写入」。
5. **会话成员清理有单一入口**：删角色时的会话成员清理走 `DialoguePort.forgetCharacter`（同时删会话成员 + 话题组成员两张表），不要在别处再写一遍。
6. **流式消息两段式落库**：先落占位行再回填内容，保证断流后消息不丢；改这段要同时看 `ConversationPort` 的写面语义。
7. **群聊在场快照冻结**：世界暂停期间角色位置静态，群成员判定必须用冻结快照，不能实时算。

## 对外契约（本模块提供 · 3 个）

| 端口 | 用途 | 主要消费方 |
| --- | --- | --- |
| `DialoguePort`（P54） | 新对谈 `actor_talk_*`：会话/消息/成员/冻结快照/删除清理 | agent（扮演回复）、platform（助手干预）、world（冻结快照） |
| `ConversationPort`（P125） | 旧对话三表读写（含流式消息两段式落库） | agent（扮演引擎与无玩家群聊）、ops、platform |
| `PromptContextPort`（P126） | 对话 prompt 上下文片段（记忆 + RAG + 人群环境） | agent |

另外 `ConversationLivePort`（P74，对话实时广播）由 `agent` 提供、本模块不实现；沙盘气泡订阅的是它。

**消费的契约**：`CharacterQueryPort` / `NpcStatePort` / `NpcActivityPort`（角色）、`MemoryPort` / `MemoryQueryPort`（记忆）、`PersonaPort`（人格）、`WorldEventPublishPort` / `WorldDialogPort`（世界）、`AiGateway` / `PromptCatalog` / `PromptScenePort` / `UsageMeter`（AI 与平台）、`KnowledgeRetrieval`（经 agent 的知识读面）、`TraceContextPort`。

## HTTP 面（4 个 Controller）

| 路径前缀 | 内容 |
| --- | --- |
| `/api/worlds/{projectId}/dialogue` | 对谈主面（27 端点：会话、消息、群聊、世界书、摘要、沉淀） |
| `/api` 根 | `ConversationCrudController`（7 端点：旧对话 CRUD）、`PlayerProfileController`（3 端点） |
| `/api/worlds/{projectId}/player-profile/relations` | 玩家-角色关系（2 端点） |
| `/api/player-profile` | 玩家档案（3 端点） |

## 数据面（本模块是唯一写入口的 10 张表）

```
新对谈   actor_talk_session · actor_talk_message · actor_talk_group_member
         actor_talk_worldbook · actor_talk_player_profile · actor_talk_player_relation
旧对话   actor_dialogue · actor_dialogue_message · actor_dialogue_member
配置     actor_dialogue_config
```

## 配置项

| 键 | 说明 |
| --- | --- |
| `holzyn.actor.rag.enabled` | 对话上下文里的 RAG 知识段开关 |
| 摘要/沉淀参数 | 走 `PromptCatalog` 模板与 `DialogueSessionService` 的窗口阈值（无独立前缀） |

## 依赖与边界

- **允许依赖**：`actor-shared`、`actor-support` + data-jpa / webmvc / validation / json / tx / lombok。
- **禁止**：任何其它业务构件、`actor-infra-ai`（AI 只走 `AiGateway`）、`actor-app`。
- **星型拓扑**：与其它插件只经 `shared.port`（`ModuleBoundaryTest`）。
- **事务边界**：端口实现不开事务；含 AI 的摘要/沉淀/群聊方法无 `@Transactional`，落库短事务。
- **JPQL 注意**：旧对话仓储里若有跨实体的字符串 JPQL（如按角色名子查询），改动时要跑启动冒烟——字符串引用不会在编译期报错。

## 目录与分层

```
backend/actor-module-dialogue/src/main/java/com/holzyn/actor/domain/
├── dialogue/service/     15  会话、消息、群聊、上下文、摘要、沉淀、冻结、世界书
├── dialogue/entity/      10  新对谈 6 表 + 旧对话相关实体
├── dialogue/repository/  10  对应仓储
├── dialogue/vo/          10  会话/消息/摘要/关系视图
├── dialogue/api/          3  对谈控制器
├── dialogue/plugin/       3  DialoguePort / PromptContextPort / ConversationPort 适配器
├── dialogue/dto/          2  请求/响应
├── conversation/service/  3  旧对话服务
├── conversation/vo/       3  旧对话视图
├── conversation/dto/      2  旧对话 DTO
├── conversation/rest/     1  旧对话 CRUD 控制器
└── dialogue/module/       1  DialogueModuleDeclaration（@ActorModule id=dialogue, order=90）
```

## 测试与验收

```powershell
mvn -o -B -ntp -f backend/pom.xml -pl actor-module-dialogue -am test
```

- **新对谈**：`DialogueSessionServiceTest`、`DialogueMessageServiceTest`、`DialogueFreezeServiceTest`、`DialogueGreetingServiceTest`。
- **群聊**：`DialogueGroupServiceTest`、`DialogueGroupChatServiceTest`。
- **上下文与提示词**：`DialogueContextAssemblerTest`、`ConversationContextServiceTest`。
- **摘要与沉淀**：`DialogueSummaryServiceTest`、`DialogueConsolidationServiceTest`、`DialogueWorldbookServiceTest`。
- **旧对话与玩家档案**：`ConversationServiceCrowdTest`、`PlayerProfileServiceTest`、`DialogueRelationServiceTest`。
- 全量守卫：`TableOwnershipTest`、`AiCallOutsideTransactionTest`、`ModuleBoundaryTest`。

## 修改本模块的固定动作

1. **加对话能力** → 一律落在新对谈（`actor_talk_*`）；旧对话只修不加表。
2. **改 prompt 片段** → 只改 `ConversationContextService`（逻辑唯一一份），同步 `DialogueContextAssemblerTest`。
3. **改摘要/沉淀** → 方法不许 `@Transactional`；写回走会话/档案服务短事务；`preview` 保持零写入。
4. **加端口** → `actor-shared` 定契约 + `port-catalog.md` 登记 → `plugin/` 适配器 → `ApplicationContextSmokeTest`。
5. **改群聊在场** → 用冻结快照，不要实时算位置。
6. 收工门：本构件测试 + 全量 `mvn test`。

## 延伸阅读

- [`docs/架构/概念注册表.md`](../../docs/架构/概念注册表.md)——「对谈 / 会话 / 群聊 / 世界书 / 玩家档案」的权威归属
- [`backend/architecture/port-catalog.md`](../architecture/port-catalog.md)——P54 / P74 / P125 / P126
- [`backend/architecture/table-owners.yaml`](../architecture/table-owners.yaml)——10 张对话表的归属
- [`docs/设计文档/HolzynActor_世界引擎与角色引擎_边界设计与开发路线图_V1.0.md`](../../docs/设计文档/HolzynActor_世界引擎与角色引擎_边界设计与开发路线图_V1.0.md)——dialogue 归 CE 的理由

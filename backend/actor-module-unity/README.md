# actor-module-unity

> **引擎归属**：**世界引擎（WE）**｜**模块性质**：**官方模块（Official，随主仓发布并受架构守卫约束）**｜**模块 id**：`unity`（启动序 140）
> **版本**：`1.1.4-beta.1`（随父 POM `holzyn-actor-parent`）｜**构件**：`actor-module-unity`｜**包根**：`com.holzyn.actor.domain.unity`
> **规模**：主源码 14（service 8 · ws 2 · api/config/model/装配 各 1）· 对外端口 2 · 表主 0 · Controller 1 · 测试 6 类 / 46 例
> **状态**：稳定（Stable）｜**核对日期**：2026-11-22

与 **Unity 引擎客户端**之间的实时通道。它让「引擎主导实时世界、本服务只做 AI 大脑」这种形态成立：引擎负责画面与物理，本模块负责把角色状态、感知、动作在两边对齐。

## 定位

它代表**外部世界引擎**——画面、物理、玩家操作的权威在引擎侧；本服务只做 AI 大脑。因此归 WE 而不是 CE：归 CE 会让外部引擎的时钟/环境被角色模块拥有。

## 负责什么

| 能力域 | 关键类（举例） | 说明 |
| --- | --- | --- |
| **协议桥** | `UnityProtocol` · `UnityBridgeController` | 消息信封封装与解析、协议版本协商、心跳与异常兜底，保证两端说同一种话 |
| **双向实时通道** | `UnitySessionRegistry` · `ws/*` | 以世界为单位的 WebSocket 连接管理：会话注册、上下线、断线清理、按世界广播；连接态即 `UnitySessionPort` 的实现（供别的模块判「这个世界的客户端还在不在」） |
| **沙盘桥接** | `UnityInitService` · `UnityProtocolService` | 把客户端干预命令（对话/动作/事件/时钟/天气）转成一次沙盘干预调用（`SandboxInterventionPort`）；把初始化要的概览与摆放快照按客户端协议重排（`pos/scale/rot` 三元组与 `unityPos` 换算留在本模块） |
| **环境帧上报** | `UnityEnvironmentService` | 客户端上报的天气/环境帧 → 读旧值、覆盖新值（`WorldEnvironmentPort`）、发世界事件（`WorldEventPublishPort`）、投递环境刺激（`EnvironmentStimulusPort`）、广播沙盘事件（`SandboxSsePort`） |
| **坐标变换** | `CoordinateTransformer` | 引擎世界坐标与本服务地图坐标的换算与量纲对齐，避免「同一栋房子在两边差几十米」 |
| **外部时钟对齐** | `ExternalClockService` | 引擎侧时间推进与本服务世界时钟的同步口径（`ExternalClockPort`），保证两边流逝率一致 |
| **感知注入** | `UnityPerceptionService` | 把引擎侧看到的场景（附近有什么、能听见什么）回灌给角色感知（`StimulusPort`），避免 AI 角色「看不见眼前的桌子」 |
| **配置** | `UnityProperties` | 通道开关、超时、限流、协议版本 |

## 不负责什么

| 能力 | 归属 | 协作方式 |
| --- | --- | --- |
| Unity 客户端本身（引擎工程、画面逻辑） | 仓外 | 本模块只提供协议与服务端能力 |
| 世界时间权威 | `actor-module-world` | 时间是 `SimClock`；本模块只做对齐，不另起时间源 |
| 沙盘的业务编排与合法性校验 | `actor-module-map` | 本模块只做「命令 → 端口参数」的翻译 |
| 世界事件落库与分发 | `actor-module-world` | 本模块只描述「发生了什么」 |
| 地图数据（生成、布局、导航） | `actor-module-map` | 本模块只消费 |
| 角色决策 | `actor-module-agent` | 感知回灌之后怎么想、怎么做不归本模块 |
| 身份与项目归属 | `actor-module-platform` / `actor-module-project` | 经 `IdentityPort` / `ProjectPort` |

## 关键不变量（改这里之前必须知道）

1. **时钟权威在连接期归 Unity，但写入口仍只有一个**：`ExternalClockPort` 不直接改 `actor_world_clock`；它把引擎推进位置拨到上报值（**只进不退** + seq 幂等）后复用 `WorldEngine` 的 simulate 循环推进。连接期间引擎「真实流逝 × rate」的自走路径跳过；断开 = 冻结在 `last_game_second`，重连不补离线。
   ⚠️ 单次上报有推进封顶（默认 24 游戏小时），防止 Unity 端异常大跳/重连补报雪崩；`paused=1` 时上报只更新位置、不模拟。
2. **坐标换算只有一份**：`CoordinateTransformer` 是唯一换算点；换算常量（比例、原点、y 轴朝向）改一处，别在两个服务里各算一遍。
3. **连接态是租约不是事实**：`UnitySessionPort` 回答「客户端在不在」，不代表角色真的在看；感知注入必须带来源与时效。
4. **协议信封兼容**：客户端可能是旧版，新增字段一律可选 + 默认值；破坏性变更要升协议版本并同时支持两版。
5. **断线要清理**：连接断开必须注销会话并停止向它广播；泄漏的连接会让 SSE/WS 计数虚高。
6. **环境帧幂等**：同一帧重复上报不得产生两条世界事件（按帧序号/时间戳去重）。
7. **不写业务表**：本模块零表主，所有状态都经端口落到属主模块。

## 对外契约（本模块提供 · 2 个）

| 端口 | 用途 | 消费方 |
| --- | --- | --- |
| `UnitySessionPort`（P43） | 引擎连接查询（某世界的客户端是否在线、会话列表） | world（决定是否推沙盘）、map（决定是否广播） |
| `ExternalClockPort`（P49） | 外部时钟权威状态（引擎侧时间、速率、是否暂停） | world（对齐与诊断） |

**消费的契约**：`SimClock`（服务端时间）、`SandboxInterventionPort`（沙盘干预）、`SandboxQueryPort`（沙盘概览/摆放快照）、`SandboxSsePort`（沙盘广播）、`WorldEnvironmentPort`（环境帧）、`WorldEventPublishPort`（世界事件）、`EnvironmentStimulusPort` / `StimulusPort`（感知与刺激）、`MapQueryPort` / `SpatialQueryPort`（坐标与要素）、`ProjectPort`（世界归属）、`IdentityPort`（当前用户）。

## HTTP / 通道面（1 个 Controller + WebSocket）

| 路径 | 内容 |
| --- | --- |
| `/api/worlds/{projectId}/unity/**` | 会话注册、概览、摆放快照、干预、环境帧上报、心跳（8 个 HTTP 端点） |
| `ws://…/ws/unity/{projectId}`（`ws/`） | 双向实时通道（原生 WebSocket，不经 STOMP）：注册、上下线、广播、断线清理 |

## 数据面

**零表主**：本模块不持有任何表；连接态是进程内注册表，环境/时钟/事件都落在属主模块。

## 配置项（`holzyn.actor.unity.*`）

| 键 | 说明 |
| --- | --- |
| `holzyn.actor.unity.enabled` | 通道总开关 |
| `holzyn.actor.unity.*` | 协议版本、心跳间隔、超时、单世界最大连接数、坐标换算参数 |

## 依赖与边界

- **允许依赖**：`actor-shared`、`actor-support` + webmvc / websocket / json / lombok。
- **禁止**：任何其它业务构件、`actor-infra-ai`、`actor-app`。
- **星型拓扑**：`ModuleBoundaryTest`；本模块无 `service/` 之外的 domain 实体（零表主）。
- **事务边界**：本模块无事务（只有通道与环境帧中转）；落库全在属主模块的端口实现里。

## 目录与分层

```
backend/actor-module-unity/src/main/java/com/holzyn/actor/domain/unity/
├── service/   8  UnityProtocolService · UnitySessionRegistry · UnityInitService · UnityEnvironmentService
│                 UnityPerceptionService · CoordinateTransformer · ExternalClockService · UnityWsHub
├── ws/        2  UnityWsHandler · UnityWsConfig（WebSocket 端点与握手）
├── api/       1  UnityBridgeController
├── config/    1  UnityProperties
├── model/     1  协议信封与消息类型
└── module/    1  UnityModuleDeclaration（@ActorModule id=unity, order=140）
```

## 测试与验收

```powershell
mvn -o -B -ntp -f backend/pom.xml -pl actor-module-unity -am test
```

- `UnityProtocolTest`：信封编解码、版本协商、未知字段容错。
- `UnitySessionRegistryTest`：注册/上下线/断线清理/按世界广播。
- `CoordinateTransformerTest`：换算往返、量纲对齐。
- `ExternalClockServiceTest`：引擎时间映射与暂停语义。
- `UnityEnvironmentServiceTest`：环境帧 → 覆盖 → 事件 → 刺激（含去重）。
- `UnityPerceptionServiceTest`：感知注入的来源与时效。
- 真实联调：需要 Unity 客户端在场，单测只覆盖协议与服务端行为。

## 修改本模块的固定动作

1. **改协议** → 先确认旧客户端兼容（新增字段可选 + 默认值），破坏性变更升版本并双版本共存。
2. **改坐标换算** → 只改 `CoordinateTransformer` 的常量，同步 `CoordinateTransformerTest`；不要在两个服务里各算一遍。
3. **加通道能力** → 只做「命令 → 端口参数」的翻译，业务校验留给 map/world。
4. **改环境帧** → 保持幂等（按帧序号去重），同步 `UnityEnvironmentServiceTest`。
5. **加端口** → `actor-shared` 定契约 + `port-catalog.md` 登记 → `plugin/` 适配器 → `ApplicationContextSmokeTest`。
6. 收工门：本构件测试 + 全量 `mvn test`。

## 延伸阅读

- [`docs/架构/概念注册表.md`](../../docs/架构/概念注册表.md)——「引擎会话 / 外部时钟 / 坐标」的权威归属
- [`backend/architecture/port-catalog.md`](../architecture/port-catalog.md)——P43 / P49
- [`docs/设计文档/HolzynActor_世界引擎与角色引擎_边界设计与开发路线图_V1.0.md`](../../docs/设计文档/HolzynActor_世界引擎与角色引擎_边界设计与开发路线图_V1.0.md)——unity 归 WE 的理由（外部世界引擎的时钟/环境不能被角色模块拥有）

# 参与贡献（CONTRIBUTING）

感谢你愿意参与 **HolzynActor（全境众生 · 浮生）**。项目以 Apache-2.0 协议开源，欢迎修 Bug、补文档、写测试、提建议，也欢迎反馈真实使用体验。

## 项目是什么

一台本地运行的 AI 世界模拟引擎：给它一段世界观，它生成世界、居民与家当，之后按自己的时钟持续运行。角色会感知、记忆、决策、行动与学习，事件会留下事实与因果。

- 后端：Java 21 · Spring Boot 4.1 · Spring Data JPA · H2 · Spring AI / LangChain4j
- 前端：Vue 3 · Element Plus · Vite · ECharts · AntV G6
- 桌面端：Electron + 随包裁剪 JRE（sidecar 启动后端）
- 架构：共享契约 + 插件 + 容器 + 装配根，19 个 Maven 模块、15 个 `@ActorModule`

> 使用前必须自行配置 AI 模型（设置 → API 配置）。程序化兜底只保证世界不崩，完全走兜底会明显僵硬。

架构、模块边界与扩展方式见 [技术版 README](README.tech.md)。

## 开发环境

| 依赖 | 版本 | 说明 |
|---|---|---|
| JDK | 21 | `JAVA_HOME` 指向 JDK 21 |
| Maven | 3.9+ | `mvn` 在 PATH（或设 `MAVEN_HOME`） |
| Node.js | 20+ | 前端与桌面端构建 |
| npm | 随 Node | 前端依赖安装与构建 |

## 快速上手

```bat
:: 1) 构建（前端 → actor-app 静态资源 → 可执行 jar）
build.bat

:: 2) 运行（本地 H2 数据库自动创建在 <仓库>\data）
run.bat
:: 浏览器打开 http://localhost:18080

:: 桌面端（可选）：一键构建安装包
desktop\build-desktop.bat
```

开发联调：

```bash
# 后端（仓库根执行，默认 18080）
mvn -f backend/pom.xml -pl actor-app -am spring-boot:run

# 前端（默认 5174，Vite 代理 /api、/uploads 到 18080）
cd frontend && npm install && npm run dev
```

## 仓库结构

```
backend/           Spring Boot 反应堆：actor-shared / actor-support / actor-runtime /
                   actor-infra-ai / actor-module-* / actor-app
frontend/          主前端（Vue 3；src/features 功能域 + src/shared 公共）
debug-frontend/    调试可视化前端（构建进 static/debug）
desktop/           Electron 桌面壳、安装包与自动更新
packaging/         桌面端裁剪 JRE 与打包资源
docs/              理论参考与借鉴来源
assets/            品牌图、截图与地图素材
```

## 开发约定

**架构不变量**

1. **含 AI 调用的方法不得加 `@Transactional`**：H2 行锁跨 AI 时长会超时，丢掉已付费的结果；`AiCallOutsideTransactionTest` 反射守护。
2. **不要随意修改既有服务的构造器签名**：确需新增依赖时，同步更新全部构造点与测试；构造点过多时可用 `@Autowired(required=false)` 字段注入。
3. **每张业务表只有一个写入口**：其他模块只能读，或调用该入口。
4. **跨模块调用只走 `shared.port`**：契约只住在 `actor-shared`，新增端口必须带 `@FrozenApi`。
5. **时间只从 `SimClock` 读**，AI 调用只走 `AiGateway`，记忆写入只走 `MemoryPort`。
6. **Flyway 是 schema 唯一权威**：新表/新列一律加迁移脚本，不靠 JPA 自动改表。

**前端约定**

- 导航、快捷键与命令面板派生自 `navModel.js`；
- z-index 只用 `variables.css` 里的 `--z-*` 令牌；
- `el-tab-pane` 加 `lazy`；
- 新增顶层路由同步 `SpaForwardController` 白名单；
- 文本高亮走 `SpotlightPill` + `spotlight.js`，不拼 `v-html`。

**文档与测试**

- 文档、注释与提交信息使用中文，代码标识符保留英文。
- 注释只解释「为什么」与约束，不写开发阶段、批次或临时状态。
- 提交前保证 `mvn -B -ntp -f backend/pom.xml -Pci test` 全绿；`ci` profile 只跳过依赖架构台账的守卫测试（`backend/architecture/`、`backend/archunit_store/` 不随公开仓发布）。改配置/装配还需跑 `ApplicationContextSmokeTest`。
- 改契约层跑 `mvn -B -ntp -f backend/pom.xml -pl actor-shared -am test`。
- 改前端跑 `npm run build`，并把 `dist` 同步进 `backend/actor-app/src/main/resources/static`。
- 改 Prompt 模板必须同步 `PromptTemplateServiceTest` 的计数断言，并在 `PromptSpecRegistry` 登记。
- 公开文档以根目录 [README](README.md)、[README.ch.md](README.ch.md)、[README.tech.md](README.tech.md)、[CHANGELOG](CHANGELOG.md) 与 [理论参考与借鉴来源](docs/HolzynActor_理论参考与借鉴来源_V1.0.md) 为准。

## 提交与 PR

1. Fork 仓库，新建分支：`fix/xxx` 或 `feat/xxx`。
2. 完成改动：代码 + 测试 + 必要文档；确认全量测试通过。
3. 提交信息建议格式：

   ```
   <类型>(<范围>): 一句话中文说明

   正文可选：改了什么 / 测试结果 / 影响的模块
   类型：feat | fix | docs | refactor | test | chore
   ```

4. 提 PR：标题中文一句话，描述写清「改动 + 测试结果 + 验证方式」。CI 通过后等待评审。

## 反馈渠道

- 使用问题：开 GitHub Issue，附操作系统/浏览器、操作步骤与 `logs/holzyn-actor.log` 相关片段。
- 安全问题：走 [SECURITY.md](SECURITY.md) 的私有报告通道，不要公开。

## 许可

Apache-2.0，见 [LICENSE](LICENSE) / [NOTICE](NOTICE)。参与贡献即表示同意在 Apache-2.0 条款下贡献代码。

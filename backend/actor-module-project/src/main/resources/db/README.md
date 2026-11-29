# `db/` —— 迁移脚本的代际地图（读这页，不要靠文件名猜）

> 这里同时躺着**四代** SQL，性质完全不同：有的每次启动都跑，有的只在测试里跑，有的根本不跑。
> 判断「该改哪一份」的唯一依据是下面这张表。设计依据与取舍见
> [`docs/设计文档/HolzynActor_SQL迁移脚本_目录合并与按域归属_设计文档_V1.0.md`](../../../../../../docs/设计文档/HolzynActor_SQL迁移脚本_目录合并与按域归属_设计文档_V1.0.md)。

## 1. 四代地图

| 目录 | 份数 | 号段 | 什么时候跑 | 能改吗 |
|---|---:|---|---|---|
| `migration/registry/<schema>/` | 6 | `V1100–V1105` | 每次启动，`RegistrySchema.migrate()`：**每 schema 一个 Flyway 实例**，历史表 `flyway_history_<schema>` | 只能**新增**更高版本号；已发布的文件一个字节都不能改 |
| `migration/world/<schema>/` | 10 | `V2000–V2009` | 挂载世界时，`WorldDataSourceFactory`：每 schema 一个 Flyway 实例 | 同上（世界可重建，但仍不要改已发布的基线） |
| `frozen/split-v1/{global,world}/legacy/` | 25 | `V100–V105`、`V200–V219` | **运行时一次都不跑**（R5 起没有代码执行它们；`LegacyWorldSplitMigrator` 已删除，`WorldStoreProperties.migrateLegacy` 只剩兼容字段）。只有三处读它：`gen-r5-baseline.mjs`（把旧增量折进基线）、`RegistryDataMigratorTest`（拿 V100–V105 造 pre-R5 目录库夹具）、`MigrationNumberingTest`（断言 25 份齐全） | 冻结。改它等于改「老库长什么样」，基线重生成与演练立刻错位 |
| `legacy/V1–V7` | 7 | `V1–V7` | **不跑**：是单体时代的基线，被生成器与校验测试当**文本**读（历史库真身） | 冻结。改了 `WorldSchemaParityTest` / `FlywayIdentityColumnTest` 就失去对照物 |

`ledger/mapping.json` 不是迁移脚本（Flyway 只认 `V*`/`R*` 前缀的 `.sql`）：它是
`RegistryDataMigrator` 的「旧表 → 新 schema.table + 列改名/布尔转换」清单，由
`scripts/dev/arch/gen-r5-baseline.mjs` 与基线**同源**生成。它原先放在 `migration/registry/` 里
（R9 前），会让「`migration/` 下都是给 Flyway 扫的文件」这句话不成立——现在 `migration/` 树内
除 `.sql` 外不允许有别的文件，由 `MigrationNumberingTest.ledgerOutsideMigrationTree` 守着。

## 2. 为什么全都在 `actor-module-project`

因为这两个数据库的**生命周期归 worldstore**（`domain.worldstore`）：它创建目录库连接池、创建世界库连接池、
决定何时迁移（`spring.flyway.enabled=false`，全是程序化调用）。Flyway 的 location 是代码里的常量：

- `RegistrySchema.LOCATION = "classpath:db/migration/registry"`
- `WorldSchemas.location(schema) = "classpath:db/migration/world/" + schema`

目录库 `RegistrySchema` 配了 `failOnMissingLocations(true)`（脚本不在本构件的 classpath 上就启动失败）；
**世界库 `WorldDataSourceFactory` 没有配**，location 写错只会得到「0 个迁移」而不报错——这是方案 B 落地前
必须先补的一条。把文件搬到别的构件，就要同时改这两个常量并把模块 jar 挂进扫描路径——而「一个 schema
一份历史表」意味着**迁移单位是 schema，不是模块**（10 个世界库 schema 里 4 个跨 2–3 个模块，见 §3）。

> **方案 B（模块内迁移）已实测可行**（2026-11-20，R9-P4）：Spring Boot 4.1 + Flyway 12.4.0 下，
> 嵌套 jar 里的 `classpath:` 目录能被扫到（探针 `V2099` 在 `act` 上真实执行）。但本批按设计文档
> §9 U-1 **不落地 B**；实测证据见 [`docs/验收报告/r9-sql-migration-ledger.md`](../../../../../../docs/验收报告/r9-sql-migration-ledger.md) §2。

## 3. schema 归谁：看台账，别看印象

`backend/architecture/schema-owners.yaml`（由 `scripts/dev/arch/schema-owners.mjs` 生成、闸门校验）是唯一事实源：

| 世界库 schema | 表 | 表主 | 单一模块？ |
|---|---:|---|---|
| `wld` | 24 | world 24 | ✅ |
| `spc` | 17 | map 17 | ✅ |
| `act` | 16 | npc 12 + agent 3（`identity` 无实体） | ❌ |
| `sct` | 15 | world 10 + worldgen 3 + agent 2 | ❌ |
| `ops` | 15 | ops 8 + agent 5 + decision 2 | ❌ |
| `per` | 10 | growth 10 | ✅ |
| `soc` | 10 | dialogue 10 | ✅ |
| `eco` | 8 | item 8 | ✅ |
| `mnd` | 6 | memory 6 | ✅ |
| `sys` | 11 | platform 9 + project 1（`schema_meta` 无实体） | ❌ |

结论：**6/10 单一模块、4/10 跨模块**；目录库同理（`registry/sys` = platform 6 + project 1）。
所以「按功能域放到各自模块」在当前实现下要落到 **schema**（`wld`/`spc`/`per`/`soc`/`eco`/`mnd` 已经天然一模块一域），
而不是落到 19 个构件——`actor-app`（组装根）与 `actor-runtime`（容器）**都没有表**，不该持有建表脚本。

### 3.1 没有 `@Entity` 的 5 张表：不是漏扫，是登记过的

`schema-owners.yaml` 的 `noEntity` 段逐张登记了「类别 + 理由」，生成器对**漏登记**（新表没类别）与
**陈旧登记**（表已删、条目还在）都直接退出——闸门「schema 归属与实体一致」因此变红。类别只有三种：

| 表 | 类别 | 谁在写 / 读 | 为什么没有实体 |
|---|---|---|---|
| `world.act.identity` | `reserved-domain` | 暂无 | 身份主表 R6 预建（`world_id+code` 唯一、`kind` 四值约束），尚未接线；`IdentityUniquenessTest` 断言形状 |
| `world.sys.schema_meta` | `infra-meta` | 迁移 / `SystemInfoController` | 世界库元信息（`schema_version` 等），原生 JDBC 读；`WorldArchiveService` 用它判定包内确是世界库 |
| `registry.sys.schema_meta` | `infra-meta` | 迁移 / `SystemInfoController` | 目录库元信息，原生 JDBC 读；旧库或 `remote` 配置下允许缺表 |
| `registry.ops.dev_param` | `dev-console` | `DevStoreDao` | dev 控制台参数，原生 JDBC 单一写入口 |
| `registry.ops.dev_audit` | `dev-console` | `DevStoreDao` | dev 控制台审计流水，同上 |

## 4. 号段

| 库 | 已用号段 | 下一个可用 | 谁守 |
|---|---|---|---|
| 目录库 | `V1100–V1105`（一 schema 一份） | 该 schema 的 `V1106+`（历史表按 schema 分，号段只需 schema 内不冲突） | `MigrationNumberingTest` |
| 世界库 | `V2000–V2009` | 该 schema 的 `V2010+` | `MigrationNumberingTest` |
| 冻结 split-v1 | `V100–V105` / `V200–V219` | 不再新增 | `MigrationNumberingTest` |

## 5. 改之前必读的三条

1. **已发布的迁移文件是只读的**：改一个字节 → checksum 不匹配 → 现有库下次启动校验失败。
   要改结构，就在**该 schema** 的目录里加一个更高版本号的新文件。
2. **不要往 `migration/` 根目录放 SQL**：会被当成全局迁移执行（`MigrationNumberingTest` 已守）。
3. **基线是生成的**：`node scripts/dev/arch/gen-r5-baseline.mjs`（`--check` 比对活迁移，漂移即红）。
   手改基线会在下一次重生成时被覆盖，且改的是「生成物」而不是「规则」——要改结构请改
   `backend/architecture/r5/{table-map,column-rules}.yaml`，再重新生成并评审 diff。

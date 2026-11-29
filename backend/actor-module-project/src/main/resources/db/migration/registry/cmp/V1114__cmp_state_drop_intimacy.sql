-- 目录库 schema cmp：亲密度权威迁到 cmp.companion_bond（V1113）
--
-- 为什么删列而不是保留：`cmp.companion_state` 由 CompanionLifeService 整行保存（心情/精力/相位），
-- 亲密度若也留在同一行、由 CompanionBondService 另一条路径写，JPA 整行更新会把刚涨的值写回旧值。
-- 两个服务写同一行是「同一件事两个入口」，删列是让它只剩一个入口。
-- 归档格式（.holzyn 的 state.json）不变：导入导出经 CompanionArchiveService 映射到 bond。

alter table cmp.companion_state drop column intimacy;
comment on table cmp.companion_state is '陪伴状态（心情基调 / 瞬态情绪 / 精力 / 作息相位；亲密度见 cmp.companion_bond）';

-- 目录库 schema cmp：养成流水补「模型/规则给的原始提议」
-- 为什么要有这一列：单轮钳制（亲密度 −6~+4）与单日上限都会改写实际生效值，而流水只记最终值，
-- 于是「模型提议 +20、被钳到 +4」与「模型就提议 +4」在库里长得一模一样，事后无法判断到底是
-- 判定保守还是服务端在拦。原始提议落库后，两者可区分，也为调参留下依据。

alter table cmp.companion_bond_log add column proposed_intimacy integer;
comment on column cmp.companion_bond_log.proposed_intimacy is '模型/规则给的原始亲密度提议（钳制前；历史行为空）';

alter table cmp.companion_bond_log add column proposed_rapport integer;
comment on column cmp.companion_bond_log.proposed_rapport is '模型/规则给的原始默契提议（钳制前；历史行为空）';

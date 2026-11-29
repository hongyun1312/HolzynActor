-- 陪伴角色的跨设备身份（目录库）
--
-- 为什么需要它：档案导出后要在另一台电脑上"还是同一个人"。主键 id 是本机自增的，换台机器
-- 必然不同；只靠名字判断"是不是同一个她"会在改名/同名时出错。因此给每个角色一个稳定的
-- 业务身份 companion_uid：创建时生成、永不改变，导出写进档案包，导入按它判断"本机是否已有她"。
--
-- 为什么不让它可空：可空意味着"有些角色没有身份"，而导入逻辑只能对没有身份的角色一律新建副本
-- ——用户会看到同一个她出现两份。旧数据在本次迁移里就地补齐。
alter table cmp.companion add column companion_uid varchar(36);
update cmp.companion set companion_uid = lower(random_uuid()) where companion_uid is null;
alter table cmp.companion alter column companion_uid set not null;
create unique index uk_companion_uid on cmp.companion (companion_uid);
comment on column cmp.companion.companion_uid is '跨设备稳定身份（创建时生成、永不改变；档案导出/导入的幂等依据）';

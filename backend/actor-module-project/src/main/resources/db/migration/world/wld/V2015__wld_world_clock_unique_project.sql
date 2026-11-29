-- 世界时钟「每项目唯一」约束补齐 + 存量重复行收敛
--
-- 为什么要这条约束：时钟行是懒创建的（首读/首推进时不存在就插一行），而创建路径是
-- 「先查后插」——引擎 tick、时钟接口、世界初始化三条线在新建世界的头几毫秒里同时查到
-- 「没有行」，于是各自插一行。实测新建世界后 wld.world_clock 里同一 project 出现 3 行，
-- 之后所有 findByProjectId 都抛 NonUniqueResultException：世界引擎每轮推进失败、
-- 初始化第 9 步「世界时间」直接卡死、时钟接口整片 500。
-- 表注释里一直写着 uk_world_clock_project，但基线迁移从未真正建过这个索引。
--
-- 收敛口径：同一 project 只保留「最权威」的一行——已消费位置最靠前的（世界时间不能倒退），
-- 位置相同取最近更新的，再相同取最大主键；其余行删除，避免同一个世界存在多个时间口径。
delete from wld.world_clock
 where id not in (
     select keep_id
       from (select id as keep_id,
                    row_number() over (partition by project_id
                                       order by coalesce(last_game_second, 0) desc,
                                                coalesce(updated_at, created_at) desc,
                                                id desc) as rn
               from wld.world_clock) ranked
      where rn = 1
 );

create unique index uk_world_clock_project on wld.world_clock (project_id);

-- 世界时间锚点标记（引擎推进闸门）
--
-- 为什么要这一列：世界初始化第 9 步才由 AI 依据世界观推断「当前世界历时间点」，并把时钟校准到该时刻
-- （alignWorldTimeSeconds）。此前的时钟位置是「纪元 0」起算的占位值。如果世界在这之前就开始推进
-- （实时决策已激活 / 页面打开即自转），角色计划、记忆、行动会以占位时间基写入；校准一落地，这些历史行
-- 与当前世界时间相差上千年（实测：世界时间为第 1109 年，9 条日计划记忆停在 30,832 游戏秒）。
-- 写入侧的时间源已经是单一的（WorldTimeListener 统一填充 game_second），所以问题不在写入路径，而在
-- 「历法起点未知时就允许产生历史」。本列把「历法起点是否已建立」变成时钟行上的事实，引擎据此拒绝推进。
--
-- 存量兼容：已经推进过的世界（位置 > 0 或起始游戏时刻 > 0）说明历法起点早已确定，直接标记为已锚定；
-- 位置为 0 的存量行保持未锚定，等世界初始化第 9 步建立起点后再开始推进。
alter table wld.world_clock add column if not exists time_anchored boolean not null default false;

comment on column wld.world_clock.time_anchored is '世界时间锚点是否已建立（false=历法起点未知，引擎不推进；true=可推进）';

update wld.world_clock
   set time_anchored = true
 where coalesce(last_game_second, 0) > 0
    or coalesce(world_start_game_hour, 0) > 0;

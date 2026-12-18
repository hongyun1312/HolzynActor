-- Companion mode removal: drop the companion shadow table and migrate companion mode rows to chat.

drop table if exists wld.companion_presence;

update wld.operating_mode set mode = 'chat' where lower(mode) = 'companion';

comment on table wld.operating_mode is '项目运行模式（世界/聊天）与它落定的开关预设快照';
comment on column wld.operating_mode.mode is '运行模式：world/chat（与 run_mode 正交）';

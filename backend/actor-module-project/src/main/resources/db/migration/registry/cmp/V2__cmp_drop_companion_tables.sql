-- Companion mode removal: drop the thirteen companion tables and their history.

drop table if exists cmp.companion_world_link;
drop table if exists cmp.companion_bond_log;
drop table if exists cmp.companion_bond;
drop table if exists cmp.companion_note;
drop table if exists cmp.companion_commitment;
drop table if exists cmp.companion_diary;
drop table if exists cmp.companion_mood_log;
drop table if exists cmp.companion_memory;
drop table if exists cmp.companion_schedule;
drop table if exists cmp.companion_state;
drop table if exists cmp.companion_message;
drop table if exists cmp.companion_thread;
drop table if exists cmp.companion;

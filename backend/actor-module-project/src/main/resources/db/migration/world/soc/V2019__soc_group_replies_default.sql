-- 群聊「每轮回复上限」旧默认值迁移（世界库）：把钉在库里的 5 抬到新默认 12
--
-- 与目录库 V1112 同一件事：世界库也有一份 soc.dialogue_config（世界挂载时读的就是它），
-- 旧版本按当时默认值 5 落库后，代码默认值改成 12 也不生效。判定与取舍见 V1112 注释。
update soc.dialogue_config set max_replies = 12 where max_replies = 5;

comment on column soc.dialogue_config.max_replies is '每轮最多连续回复的角色数（默认 12，可 1~20）';

-- 陪伴线程的上下文压缩水位（Agent 式压缩：更早的对话压成一段 checkpoint，近期消息原样保留）。
-- 唯一写入口：CompanionMessageService（notePromptTokens / saveSummary）。
alter table cmp.companion_thread add column summary_text text;
alter table cmp.companion_thread add column summary_upto_message_id bigint;
alter table cmp.companion_thread add column summary_at timestamp(6);
alter table cmp.companion_thread add column last_prompt_tokens integer;
alter table cmp.companion_thread add column last_prompt_tokens_at timestamp(6);

comment on column cmp.companion_thread.summary_text is '更早对话的压缩摘要（checkpoint；空=还没压缩过）';
comment on column cmp.companion_thread.summary_upto_message_id is '摘要覆盖到的最后一条消息 ID（该 ID 及更早的消息不再逐条进入上下文）';
comment on column cmp.companion_thread.summary_at is '最近一次压缩时刻';
comment on column cmp.companion_thread.last_prompt_tokens is '最近一次对话实际的输入 token 数（压缩阈值按实测值算，不用字符估算）';
comment on column cmp.companion_thread.last_prompt_tokens_at is '最近一次输入 token 的采样时刻';

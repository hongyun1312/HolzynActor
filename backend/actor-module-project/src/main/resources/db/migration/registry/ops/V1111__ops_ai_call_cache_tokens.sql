-- AI 调用缓存 token 账本（目录库同名表）：与 世界库 world/ops/V2016 同口径
--
-- 目录库里也会发生 AI 调用（设置页探针、向量化、全局提示词试跑等），这些行的
-- prompt_cache_hit_tokens / prompt_cache_miss_tokens 同样需要落账；只给世界库加列会让
-- 目录库版本落后，启动时被结构校验器当作「缺列」自动 ALTER，Flyway 与实体再次对不上。
alter table ops.ai_call_log add column if not exists cache_hit_tokens integer default 0 not null;
alter table ops.ai_call_log add column if not exists cache_miss_tokens integer default 0 not null;

comment on column ops.ai_call_log.cache_hit_tokens is '输入中命中上下文缓存的 token 数（prompt_cache_hit_tokens）';
comment on column ops.ai_call_log.cache_miss_tokens is '输入中未命中缓存的 token 数（prompt_cache_miss_tokens）';

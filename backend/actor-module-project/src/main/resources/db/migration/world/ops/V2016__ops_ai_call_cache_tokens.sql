-- AI 调用缓存 token 账本：把「命中多少 token」从布尔命中标志里分出来
--
-- 为什么新增列而不是把 cache_hit / cache_miss 改回整数：这两列在 R5 起按「有没有命中」
-- 的布尔语义被筛选与前端使用，历史行也只剩 true/false；改回整数等于让旧行的语义反转。
-- 新增两列只承载 token 数，旧列继续表示「有没有命中过」，两者各司其职。
--
-- 写入方：ops.AiCallTrace（DeepSeek 返回的 prompt_cache_hit_tokens / prompt_cache_miss_tokens）；
-- 读取方：调试总览、按游戏天聚合的缓存命中率。缺这两列时 token 账本只能按布尔计数，
-- 实测会把 38% 的命中率报成 0.01%。
alter table ops.ai_call_log add column if not exists cache_hit_tokens integer default 0 not null;
alter table ops.ai_call_log add column if not exists cache_miss_tokens integer default 0 not null;

comment on column ops.ai_call_log.cache_hit_tokens is '输入中命中上下文缓存的 token 数（prompt_cache_hit_tokens）';
comment on column ops.ai_call_log.cache_miss_tokens is '输入中未命中缓存的 token 数（prompt_cache_miss_tokens）';

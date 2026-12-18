-- One local account row per user.
-- The row is created lazily on first read and the browser issues several reads in parallel at
-- boot, so two transactions could both see nothing and both insert. Reads then failed with a
-- non-unique result and the first-run wizard could never finish. Databases that already hold
-- duplicates keep the oldest row per user before the index is created.

delete from sys.local_account
 where id not in (select keep_id from (select min(id) as keep_id from sys.local_account group by user_id) kept);

create unique index if not exists ux_sys_local_account_user on sys.local_account (user_id);

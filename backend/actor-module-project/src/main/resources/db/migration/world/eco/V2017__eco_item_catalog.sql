-- 物品目录：全局定义（project_id=0）+ 已有世界的占位行修正 + 全局配方
--
-- 为什么要这条迁移：I1–I4 的物品/市场/制作全部靠「懒建定义」兜底——任何字符串第一次出现时
-- 建一行 material / 0 价 / 无装备槽的占位。这套兜底让世界不至于空手，但它把「物品是什么」
-- 永远停在了空白：铁匠的柴刀和一块石头在数据里同样是一行 material、同样值 0 文、同样不能上身。
-- 结果是市场只能按 0 元成交、装备系统没有一件能穿的东西、制作系统没有任何配方可查。
--
-- 目录放在 project_id=0（既有两级查找口径：先本项目、再全局），不塞进每个世界：
-- 同一套常识物品（麦子/鱼/布/刀）在所有世界都一样，复制到每个世界只会让「改一次价」变成
-- 「改 N 个库」。
--
-- 价格口径：以「一文钱」为单位的小镇物价——一份口粮几文、一把好刀几十文。
-- 只求量级正确、能支撑交易与制作，不追求经济学精度。

insert into eco.item_def (project_id, item_key, name, category, stack_max, unit_weight, base_price,
                          decay_hours, equip_slot, game_second)
values
    (0, 'coin',   '铜钱',   'valuable', 9999, 0.01,   1, null, null, 0),
    (0, '水',     '水',     'food',       20, 1.00,   1, 6,    null, 0),
    (0, '麦子',   '麦子',   'material',  100, 1.00,   6, null, null, 0),
    (0, '米',     '米',     'food',      100, 1.00,  15, null, null, 0),
    (0, '面粉',   '面粉',   'material',  100, 1.00,  12, null, null, 0),
    (0, '面包',   '面包',   'food',       20, 0.30,  10, 48,   null, 0),
    (0, '鱼',     '鱼',     'food',       30, 0.80,   8, 12,   null, 0),
    (0, '鱼干',   '鱼干',   'food',       50, 0.40,  18, 720,  null, 0),
    (0, '肉',     '肉',     'food',       30, 1.00,  20, 24,   null, 0),
    (0, '菜',     '菜',     'food',       50, 0.50,   5, 48,   null, 0),
    (0, '盐',     '盐',     'material',   50, 0.50,   9, null, null, 0),
    (0, '药',     '药',     'medicine',   20, 0.10,  30, 2160, null, 0),
    (0, '布匹',   '布匹',   'material',   50, 1.00,  18, null, null, 0),
    (0, '粗布衣', '粗布衣', 'wearable',   10, 1.00,  35, null, 'body', 0),
    (0, '纸',     '纸',     'material',  100, 0.05,   4, null, null, 0),
    (0, '木头',   '木头',   'material',  100, 2.00,   3, null, null, 0),
    (0, '石头',   '石头',   'material',  100, 3.00,   1, null, null, 0),
    (0, '稻草',   '稻草',   'material',  100, 0.50,   1, null, null, 0),
    (0, '陶罐',   '陶罐',   'material',   20, 1.50,   6, null, null, 0),
    (0, '锄头',   '锄头',   'tool',        5, 2.50,  20, null, 'hand', 0),
    (0, '柴刀',   '柴刀',   'tool',        5, 1.20,  25, null, 'hand', 0),
    (0, '菜刀',   '菜刀',   'tool',        5, 0.90,  30, null, 'hand', 0),
    (0, '短刀',   '短刀',   'weapon',      5, 0.80,  45, null, 'hand', 0),
    (0, '猎弓',   '猎弓',   'weapon',      3, 1.50,  60, null, 'hand', 0),
    (0, '箭',     '箭',     'weapon',    100, 0.05,   2, null, null, 0);

-- 存量修正：早期世界已经懒建了一批占位行（material / 0 价 / 无槽位），它们在两级查找里
-- 优先级高于全局目录——不修就是「目录有了，读到的还是占位」。只修占位形态的行
-- （价格 0 且分类 material），用户/世界自己改过价的定义一律不动。
update eco.item_def p
   set category    = (select g.category    from eco.item_def g where g.project_id = 0 and g.item_key = p.item_key),
       stack_max   = (select g.stack_max   from eco.item_def g where g.project_id = 0 and g.item_key = p.item_key),
       unit_weight = (select g.unit_weight from eco.item_def g where g.project_id = 0 and g.item_key = p.item_key),
       base_price  = (select g.base_price  from eco.item_def g where g.project_id = 0 and g.item_key = p.item_key),
       decay_hours = (select g.decay_hours from eco.item_def g where g.project_id = 0 and g.item_key = p.item_key),
       equip_slot  = (select g.equip_slot  from eco.item_def g where g.project_id = 0 and g.item_key = p.item_key),
       name        = (select g.name        from eco.item_def g where g.project_id = 0 and g.item_key = p.item_key),
       updated_at  = current_timestamp
 where p.project_id <> 0
   and p.base_price = 0
   and p.category = 'material'
   and exists (select 1 from eco.item_def g where g.project_id = 0 and g.item_key = p.item_key);

-- 全局配方（project_id=0）：制作系统靠它回答「我会做什么」。
-- 设施类型留空=随处可做；有磨/灶/晒场这类设施的判定由设施表承担，配方本身不硬绑地点。
insert into eco.item_recipe (project_id, recipe_key, output_item_key, output_qty, inputs_json,
                             facility_type, duration_minutes, output_kind, enabled, game_second)
values
    (0, 'mill_flour',     '面粉',   1, '[{"itemKey":"麦子","qty":2}]',                   null, 30,  'item', true, 0),
    (0, 'bake_bread',     '面包',   1, '[{"itemKey":"面粉","qty":1},{"itemKey":"水","qty":1}]', null, 60, 'item', true, 0),
    (0, 'dry_fish',       '鱼干',   1, '[{"itemKey":"鱼","qty":2},{"itemKey":"盐","qty":1}]',   null, 240, 'item', true, 0),
    (0, 'weave_cloth',    '布匹',   1, '[{"itemKey":"稻草","qty":4}]',                   null, 180, 'item', true, 0),
    (0, 'sew_clothes',    '粗布衣', 1, '[{"itemKey":"布匹","qty":2}]',                   null, 120, 'item', true, 0),
    (0, 'fletch_arrow',   '箭',     5, '[{"itemKey":"木头","qty":1},{"itemKey":"石头","qty":1}]', null, 30, 'item', true, 0);

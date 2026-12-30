# SQL 练习题（针对 report_db）

> 数据：`mysql-init/seed-data.sql` 已导入，9 张表各 50 行。  
> **做完再看答案**。答案在文末分隔线之后，看到就废了。

## 怎么用

| 档位   | 题量 | 建议时间  | 目标               |
| ---- | -- | ----- | ---------------- |
| A 基础 | 5  | 15 分钟 | 找回手感：单表、条件、排序、聚合 |
| B 进阶 | 6  | 25 分钟 | 连接、子查询、条件聚合      |
| C 挑战 | 5  | 30 分钟 | 窗口函数、递归、执行计划     |

连库方式：Navicat 连 `127.0.0.1:3307`，库选 `report_db`。

---

## 数据速查

| 表                   | 一句话                                                 |
| ------------------- | --------------------------------------------------- |
| `biz_report`        | 50 张报表模板，`period_type` = MONTH/QUARTER/YEAR         |
| `biz_indicator`     | 50 个指标节点，只在 report_id 1–5 中；`node_type` 1 分组 / 2 指标 |
| `biz_report_task`   | 50 次上报活动，`status` 1草稿 2已发布 3已完成                     |
| `biz_fill_task`     | 50 条填报任务 = 上报任务 × 报表                                |
| `biz_fill_data`     | 50 份填报，每个填报任务 1 份（单主体，`org_id` 恒为 1），`biz_status` 0–6 |
| `biz_fill_item`     | 50 条指标值，只覆盖 fill_data 1–10                          |
| `biz_report_record` | 50 条上报批次，只覆盖 24 份已上报的填报，同一份可多条                      |
| `sys_outbox`        | 50 条本地消息，`biz_key` = 批次号                            |
| `file_artifact`     | 50 条文件产物，`batch_no` = 批次号                           |

**biz_status 对照**

| 值 | 含义  | 值 | 含义   |
| - | --- | - | ---- |
| 0 | 待填报 | 4 | 上报中  |
| 1 | 待审批 | 5 | 已上报  |
| 2 | 已退回 | 6 | 上报失败 |
| 3 | 待上报 |   |      |

---

# A 档 · 基础

**A1** 查出所有**季报**类型的报表，按 `sort_no` 升序，只要 id、编码、名称三列。

**A2** 查出 `report_id = 1` 的全部指标节点，按"先父后子"的顺序排列（根节点在前，同一父节点下按 `sort_no`）。

**A3** 查出所有**待审批**的填报，列出 id、填报单位 id、提交时间，按提交时间倒序。

**A4** 统计每种 `biz_status` 有多少条填报，要求把状态显示成中文（待填报/待审批/…），按状态值升序。

**A5** 查出 `fill_data_id = 1` 产生的所有上报批次，列出批次号和上报状态，按 id 升序。

**A5-补** 同事图省事，按批次号模糊查：`where batch_no like 'RPT_1%'`。请对比两种写法的结果——差异多少条、多出来的属于谁，并说明他错在哪。

---

# B 档 · 进阶

**B1** 每个上报任务下有几张报表（通过填报任务统计），列出任务名称和报表数量，数量多的在前。

**B2** 找出**还没生成任何填报数据**的上报任务，列出任务 id 和名称。

**B3** 按**上报任务**统计：应填报表数、已上报数（`biz_status = 5`）、完成率（百分比，保留 1 位小数），按完成率降序。

**B4** 查出每份填报的指标值，要求一行显示多个指标：`fill_data_id = 1`，把 5 个指标按**指标名称**展开成 5 列。

**B5** 找出被**多次上报**的填报（批次数量 > 1），列出填报 id 和批次数量，批次多的在前。

**B6** 统计每张报表的指标节点数（分组节点和指标节点分开计数），只统计有指标的报表。

---

# C 档 · 挑战

**C1** 每张报表里，取 `sort_no` 最大的 3 个**指标节点**（`node_type = 2`），显示报表 id、指标名、sort_no、排名。

**C2** 用递归 CTE 输出 `report_id = 1` 的完整指标树，要求：显示层级 depth，并按层级缩进（用空格），保持"父在子前"。

> 提示：光靠 `order by depth` 得不到正确顺序，想想怎么办。

**C3** 每份填报只取**最新一条**上报批次（按 id 最大），列出填报 id、批次号、上报状态。如果该填报当前 `biz_status = 6`，它的最新批次状态应该是 2（失败）—— 验证一下是否如此。

**C4** 找出被至少 3 份填报引用过的指标，列出指标 id、名称、被引用次数，次数多的在前。

**C5** 从 `biz_fill_item` 里"跳过前 40 条，取 10 条"，写出两种写法：`LIMIT ... OFFSET` 和延迟关联，并说明第二种为什么在大表上更快。

**C6** 对这条查询做 `EXPLAIN`：

```sql
select * from biz_fill_data where org_id = 10 and biz_status = 5 order by update_time desc limit 20;
```

说明：用了哪个索引？扫描行数多少？如果表里有 100 万行，你会怎么改？

> 提示：50 行时优化器可能直接全表扫，看 `possible_keys` 和 `type` 更有意义。

---

---

# 答案

## A1

```sql
select id, report_code, report_name
from biz_report
where period_type = 'QUARTER'
order by sort_no;
```

## A2

```sql
select id, parent_id, indicator_code, indicator_name, node_type, sort_no
from biz_indicator
where report_id = 1
order by parent_id, sort_no;
```

根节点 `parent_id = 0`，排序时自然排最前，所以一句 `order by` 就够。

## A3

```sql
select id, org_id, submit_time
from biz_fill_data
where biz_status = 1
order by submit_time desc;
```

## A4

```sql
select biz_status,
       case biz_status
         when 0 then '待填报' when 1 then '待审批' when 2 then '已退回'
         when 3 then '待上报' when 4 then '上报中' when 5 then '已上报'
         when 6 then '上报失败'
       end as status_name,
       count(*) as cnt
from biz_fill_data
group by biz_status
order by biz_status;
```

预期分布：`0:5, 1:8, 2:3, 3:10, 4:2, 5:20, 6:2`。

## A5

```sql
select id, batch_no, report_status
from biz_report_record
where fill_data_id = 1
order by id;
```

结果 3 条。**这才是正解** —— 题面问的是"某份填报的批次"，业务上就该用 `fill_data_id` 过滤，而且它走的是 `idx_fill_data` 索引。

## A5-补

两种写法实测对比：

| 写法 | 结果条数 | 命中的 fill_data_id |
|---|---|---|
| `where fill_data_id = 1` | **3** | 1 |
| `where batch_no like 'RPT_1%'` | **9** | 1、10、12、13 |

多出来的 6 条不是脏数据，是**别的填报的批次被误捞进来了**。

**原因**：`_` 在 LIKE 里是"任意单个字符"的通配符，不是字面下划线。`'RPT_1%'` 的实际含义是：

```
R P T  +  任意一个字符  +  1  +  任意内容
```

所以 `RPT_10_2026...`（第 4 位是 `_`，命中通配符；第 5 位是 `1`，命中字面 1）也被匹配了。

**正确写法**（如果确实只能按号段查）：

```sql
-- 方式一：转义下划线
where batch_no like 'RPT\_1\_2026%'

-- 方式二：避开下划线，用不含下划线的片段定位
where batch_no like 'RPT_1_2026%'
```

但**最好的写法还是第一种答案**：按 `fill_data_id` 查。理由是

1. 批次号是字符串，`like '%...%'` 用不上索引，数据一多就是全表扫
2. 号段规则一旦改（比如加上企业编码），所有 LIKE 查询全部失效
3. 你真正想表达的语义是"这份填报的批次"，不是"批次号长什么样"

**什么时候 LIKE 才合理**：手里只有一串批次号、不知道它属于哪份填报，比如用户报障说"RPT_1 开头的那批出问题了"——这时候按前缀查是对的，但必须转义下划线。

## B1

```sql
select t.task_name, count(*) as report_cnt
from biz_fill_task ft
join biz_report_task t on t.id = ft.report_task_id
group by t.id, t.task_name
order by report_cnt desc;
```

每个任务都是 5 张报表，所以结果全是 5 —— 数据造得均匀。真项目里不会这么整齐。

## B2

```sql
select t.id, t.task_name
from biz_report_task t
join biz_fill_task ft on ft.report_task_id = t.id
left join biz_fill_data d on d.fill_task_id = ft.id
where d.id is null
group by t.id, t.task_name
order by t.id;
```

`group by` 是为了去重 —— 一个任务有 5 条填报任务，会匹配出多行 NULL。

等价写法（通常更快）：

```sql
select t.id, t.task_name
from biz_report_task t
where exists (select 1 from biz_fill_task ft where ft.report_task_id = t.id)
  and not exists (
    select 1 from biz_fill_task ft
    join biz_fill_data d on d.fill_task_id = ft.id
    where ft.report_task_id = t.id
  );
```

## B3

```sql
select t.id as report_task_id,
       t.task_name,
       count(ft.id) as report_total,
       sum(d.biz_status = 5) as reported,
       round(sum(d.biz_status = 5) / count(ft.id) * 100, 1) as rate
from biz_report_task t
join biz_fill_task ft on ft.report_task_id = t.id
left join biz_fill_data d on d.fill_task_id = ft.id
group by t.id, t.task_name
order by rate desc;
```

**为什么用 `left join`**：应填报表数是 `count(ft.id)`（每张报表一条填报任务），但没生成填报数据的任务也要计入分母。用 `inner join` 会漏掉"一张表都没填"的任务。

**为什么 `count(ft.id)` 不是 `count(d.id)`**：单主体下每份填报只有 1 行，用 `count(d.id)` 当分母会让"待填报"的任务直接从结果里消失（`d` 为 NULL 不计入）。想清楚"分母是什么"，比写对语法重要。

`sum(d.biz_status = 5)` 是 MySQL 的简写：条件成立返回 1，不成立返回 0，求和就是计数。等价于 `sum(case when d.biz_status = 5 then 1 else 0 end)`。

## B4

```sql
select i.fill_data_id,
       max(case when n.indicator_name = '资产总额'   then i.`value` end) as 资产总额,
       max(case when n.indicator_name = '负债总额'   then i.`value` end) as 负债总额,
       max(case when n.indicator_name = '所有者权益' then i.`value` end) as 所有者权益,
       max(case when n.indicator_name = '营业收入'   then i.`value` end) as 营业收入,
       max(case when n.indicator_name = '营业成本'   then i.`value` end) as 营业成本
from biz_fill_item i
join biz_indicator n on n.id = i.indicator_id
where i.fill_data_id = 1
group by i.fill_data_id;
```

`max` 在这里不是求最大值，是"把每组里唯一那个非 NULL 值捞出来"。因为 group by 之后每个指标只剩一行。

**这也是转 XML 的雏形** —— 报文里每个指标就是一个标签，一行一个值。

## B5

```sql
select fill_data_id, count(*) as batches
from biz_report_record
group by fill_data_id
having count(*) > 1
order by batches desc;
```

`having` 过滤聚合后的结果，`where` 只能过滤聚合前的行 —— 这是必考区别。

## B6

```sql
select r.id, r.report_name,
       sum(i.node_type = 1) as group_cnt,
       sum(i.node_type = 2) as item_cnt
from biz_report r
join biz_indicator i on i.report_id = r.id
group by r.id, r.report_name
order by item_cnt desc;
```

预期：report 1–5 各 `2 / 8`。

## C1

```sql
select * from (
  select report_id, id, indicator_name, sort_no,
         row_number() over (partition by report_id order by sort_no desc) as rn
  from biz_indicator
  where node_type = 2
) t
where rn <= 3
order by report_id, rn;
```

窗口函数不能直接写在 `where` 里（执行顺序在 where 之后），所以必须套一层派生表。

## C2

```sql
with recursive tree as (
  select id, parent_id, indicator_code, indicator_name, node_type, sort_no,
         1 as depth,
         cast(lpad(id, 8, '0') as char(400)) as path
  from biz_indicator
  where report_id = 1 and parent_id = 0
  union all
  select c.id, c.parent_id, c.indicator_code, c.indicator_name, c.node_type, c.sort_no,
         t.depth + 1,
         cast(concat(t.path, '/', lpad(c.id, 8, '0')) as char(400))
  from biz_indicator c
  join tree t on c.parent_id = t.id
)
select concat(repeat('　', depth - 1), indicator_name) as 树,
       indicator_code, node_type, depth
from tree
order by path;
```

**关键点**：`order by depth` 只会让所有一级在前、所有二级在后，树就散架了。必须额外维护一个 `path`，按 path 排序才能保证"父在子前、兄弟按顺序"。

> MySQL 的 CTE 递归默认深度上限是 `cte_max_recursion_depth = 1000`。

## C3

```sql
select t.fill_data_id, t.batch_no, t.report_status, d.biz_status
from (
  select r.*, row_number() over (partition by fill_data_id order by id desc) as rn
  from biz_report_record r
) t
join biz_fill_data d on d.id = t.fill_data_id
where t.rn = 1
order by t.fill_data_id;
```

验证一致性：

```sql
select count(*) as mismatch
from (
  select fill_data_id, report_status,
         row_number() over (partition by fill_data_id order by id desc) rn
  from biz_report_record
) r
join biz_fill_data d on d.id = r.fill_data_id and r.rn = 1
where (d.biz_status = 5 and r.report_status <> 1)
   or (d.biz_status = 6 and r.report_status <> 2)
   or (d.biz_status = 4 and r.report_status <> 0);
```

应该返回 **0** —— 种子数据是这么造的。

## C4

```sql
select n.id, n.indicator_name, count(*) as used
from biz_fill_item i
join biz_indicator n on n.id = i.indicator_id
group by n.id, n.indicator_name
having count(*) >= 3
order by used desc;
```

## C5

```sql
-- 写法一：LIMIT OFFSET（简单，但深翻页会慢）
select * from biz_fill_item order by id limit 40, 10;

-- 写法二：延迟关联（先只取主键，再回表）
select f.*
from biz_fill_item f
join (select id from biz_fill_item order by id limit 40, 10) t on f.id = t.id;
```

**为什么第二种快**：`limit 40, 10` 要扫描 50 行再丢掉前 40 行，被丢掉的每一行都要回表取全部字段。延迟关联在索引上只读主键，扫 50 个 int 丢掉 40 个，只对最后 10 条回表。数据量越大差距越明显。

> 50 行时两者没区别。想看到差异，把种子数据扩到 5 万行再试。

## C6

```sql
explain select * from biz_fill_data where org_id = 10 and biz_status = 5 order by update_time desc limit 20;
```

**在你现在这个库里的实测结果**（不是我猜的，是跑出来的）：

```
type          ref                    ← 走索引了，不是全表扫
possible_keys idx_company_status
key           idx_company_status
key_len       9
rows          1
Extra         Using filesort         ← 排序没走索引
```

**这四条信息怎么读**：

1. `type = ref` —— 优化器选择了 `idx_company_status`，两列等值都命中
2. `rows = 1` —— 估算只要扫 1 行（因为每企业每种状态确实只有 1 条）
3. `Using filesort` —— **这才是问题所在**：索引里没有 `update_time`，取到行之后还要在内存里排一次序
4. `key_len = 9` —— 两个 `BIGINT UNSIGNED`（8 + 1 哨兵）都用上了

**100 万行时怎么改**：把索引改成三列

```sql
alter table biz_fill_data drop index idx_company_status;
alter table biz_fill_data add index idx_company_status (org_id, biz_status, update_time);
```

等值 + 等值 + 排序形成最左前缀完整匹配，`Extra` 里的 `filesort` 会消失，`type` 仍是 `ref` 但不再需要额外排序。

**这也是一个反直觉的点**：加了索引不等于不排序。索引能不能"顺带把排序做掉"，取决于排序列在不在索引里、在不在最左前缀的连续位置上。

> 50 行时优化器可能改主意。如果想看 "全表扫 vs 索引" 的对比，把数据扩到 5 万行再 `EXPLAIN` 一次，结果会变。**执行计划是随数据量变的，不是固定的** —— 这句话本身就值得记住。

---

## 想看到索引效果？

种子数据只有 50 行，优化器会直接全表扫。扩数据：

```bash
# 改生成脚本里的 50 为 5000，重跑（注意：主键固定，需先清表）
python .workbuddy/tmp/gen_seed.py
```

或者直接复制数据：

```sql
insert into biz_fill_item (fill_data_id, indicator_id, `value`)
select fill_data_id, indicator_id, `value` from biz_fill_item;
-- 反复执行 10 次，数据量翻 1000 倍
```

---

*创建于 2026-12-05。做完发我批改，我看的是"能不能用业务语言解释你的 SQL"，不是语法对不对。*
